/*
 * Vaultix — data:kdbx
 * Copyright (C) 2026 Vaultix contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 *
 * ---------------------------------------------------------------------------
 * **KDBX 条目写回**（M2 阶段 B · 批次 W1）。
 *
 * ## 唯一正确的做法：改内存里的 `KeePassDatabase`，不经领域模型重建
 *
 * 每条写操作都是「取现有库 → 只覆盖**领域模型承载的字段** → 返回新库」。
 * 之所以能保证不丢东西：kotpass 的模型是**不可变 data class**，
 * `copy(...)` 会原样带过所有我们没碰的字段（`KPEX_*`、未知自定义字段、附件、
 * 自定义图标、历史记录……）。⇒ **本文件任何地方都不允许"从领域模型重建一条 Entry"**
 * 那种写法 —— 重建必然丢掉领域模型没有建模的部分（見 8.3 保真铁律）。
 *
 * ## 三个容易出事的地方，各自的对策
 *
 * 1. **未变更的字段不重写**：例如 OTP。若把读出来的 otpauth URI 无条件写回 `otp` 字段，
 *    那些原本用 `TimeOtp-Secret-Hex` / `TOTP Seed` 存储的库会被**改写成另一种表示** ——
 *    值也许等价，但文件内容变了、别的工具的展示也随之变。⇒ **只在"用户确实改了"时才动它**，
 *    这就必须拿到 `before`（所以 [updateEntry] 要两个 item 参数，而不是只有一个）。
 * 2. **`moveEntry` 是"先删后加"**：目标组若不存在，条目会被删掉、加不回来 ⇒ **静默丢数据**。
 *    ⇒ 所有移动前都先确认目标组存在（[existingGroupUuid]），否则退回根组。
 * 3. **改条目必须留历史**（KeePass 语义）：走 `withHistory`，且**不可事后补**
 *    （见施工单 §2.7）。
 * ---------------------------------------------------------------------------
 */
package io.vaultix.data.kdbx

import app.keemobile.kotpass.constants.BasicField
import app.keemobile.kotpass.cryptography.EncryptedValue
import app.keemobile.kotpass.database.KeePassDatabase
import app.keemobile.kotpass.database.getEntry
import app.keemobile.kotpass.database.modifiers.binaries
import app.keemobile.kotpass.database.modifiers.modifyBinaries
import app.keemobile.kotpass.database.modifiers.modifyEntry
import app.keemobile.kotpass.database.modifiers.modifyEntries
import app.keemobile.kotpass.database.modifiers.modifyGroup
import app.keemobile.kotpass.database.modifiers.modifyParentGroup
import app.keemobile.kotpass.database.modifiers.moveEntry
import app.keemobile.kotpass.database.modifiers.removeEntry
import app.keemobile.kotpass.database.modifiers.removeGroup
import app.keemobile.kotpass.database.modifiers.removeUnusedBinaries
import app.keemobile.kotpass.database.modifiers.withHistory
import app.keemobile.kotpass.database.modifiers.withRecycleBin
import app.keemobile.kotpass.models.BinaryData
import app.keemobile.kotpass.models.BinaryReference
import app.keemobile.kotpass.models.Entry
import app.keemobile.kotpass.models.EntryFields
import app.keemobile.kotpass.models.EntryValue
import app.keemobile.kotpass.models.Group
import app.keemobile.kotpass.models.TimeData
import io.vaultix.common.logging.VaultixLog
import io.vaultix.model.CustomFieldType
import io.vaultix.model.ItemTags
import io.vaultix.model.VaultItem
import io.vaultix.model.VaultItemType
import io.vaultix.model.VaultReprompt
import java.time.Instant
import java.util.UUID

/** 一次写操作的结果：新库 + 受影响的条目 uuid + **改动是否真的发生了**。 */
internal class KdbxWriteResult(
    val database: KeePassDatabase,
    /** 受影响的条目 uuid；null = 连 id 都解析不出来（调用方据此报错，而不是假装成功）。 */
    val entryUuid: UUID?,
    /**
     * 这次改动**是否真的发生了**。
     *
     * ⚠️ 与 [entryUuid] 分工不同：`entryUuid` 只表达"能不能解析出条目 id"，
     * 而 `applied = false` 还覆盖「**解析得出、但库里没有这一条**」——
     * 上游的 `modifyEntry` / `moveEntry` 找不到目标时**原样返回旧库、不抛异常**。
     * ⇒ 只看 `entryUuid` 会把"什么都没改"当成成功：上层随即落盘一份**内容未变**的文件，
     * 用户看到"保存成功"，而他的改动一个字都没进去（这类静默失败最难查）。
     */
    val applied: Boolean = true,
    /**
     * 删除分组时**被连带删掉的东西**（只有 [KdbxItemWriter.removeGroup] 会填）。
     *
     * 为什么由写操作自己算：UI 要在确认框里显示"这里面还有 N 条 / M 个子组"。
     * 让 UI 再走一遍树去数是**第二套数法**，两处必然漂移（本项目已因"同一事实存两份"
     * 栽过多次），而漂移的后果是**确认框少报** —— 用户以为只删了个空组。
     */
    val affected: GroupDeletion? = null,
)

/** 一次分组删除的**代价**（用于确认框，见 [KdbxWriteResult.affected]）。 */
data class GroupDeletion(
    /** 子孙分组的数量（不含被删的这个组自身）。 */
    val subGroups: Int,
    /** 整棵子树里的条目总数（含所有子组里的）。 */
    val entries: Int,
)

/** 条目在**回收站里**的说明（供 UI 文案用；我们按"是否位于回收站子树"判定）。 */
internal object KdbxItemWriter {

    /**
     * 新建条目。
     *
     * @param folderId 目标分组（`kdbx-group:<uuid>`）；null = 根组。
     *   ⚠️ 分组不存在时退回**根组**而不是静默失败：`modifyGroup` 找不到 uuid 就原样返回，
     *   那样条目会**看起来保存成功但哪里都没有**（list 里永远不出现）。
     * @param extraFields 与领域字段**一起写进去**的附加字段（转换器的 provenance 用）。
     *   ⚠️ 必须走这个口子，**不能**建完再 `modifyEntry` 补写（2026-11-01 修正）：
     *   kotpass 的 `modifyEntry` 会把 `lastAccessTime` / `lastModificationTime`
     *   强制重置成 `Instant.now()`（反编译 `EntryKt.modifyEntry` 核实过）⇒
     *   "建好再补一个字段"会把刚写进去的 `updatedAt` 抹成当前时间。
     *   转换器此前正是这么干的：`createdAt` 保住了、`updatedAt` 静默变成导入时刻。
     */
    fun createEntry(
        database: KeePassDatabase,
        folderId: String?,
        item: VaultItem,
        extraFields: Map<String, EntryValue> = emptyMap(),
        forcedUuid: UUID? = null,
    ): KdbxWriteResult {
        // WAL 预写日志重放幂等：预分配固定 UUID 时，库内已有同 UUID 条目说明本次创建已生效过，
        // 直接返回成功且不重复插入（杀后台恢复时绝不把同一条目重放成两条）。
        if (forcedUuid != null && database.getEntry { it.uuid == forcedUuid } != null) {
            return KdbxWriteResult(database, forcedUuid)
        }
        // ★ 导入的条目带原始时间（M3）：KDBX 的 times 是我们能保真的；
        //   Bitwarden 服务端不接受客户端时间，只能在本地 DTO 暂存。
        //   没有 item.createdAt 时退回 now（与 Entry 默认一致）；
        //   更新侧的时间戳仍由 kotpass 负责（见 [updateEntry] 的查证记录）。
        val created = Instant.ofEpochMilli(item.createdAt ?: System.currentTimeMillis())
        val modified = item.updatedAt?.let(Instant::ofEpochMilli) ?: created
        val domainFields = applyDomainFields(
            existing = EntryFields.createDefault(), item = item, before = null,
        )
        val entry = Entry(
            uuid = forcedUuid ?: UUID.randomUUID(),
            times = TimeData.create(now = created).copy(
                lastAccessTime = modified,
                lastModificationTime = modified,
                locationChanged = modified,
            ),
            fields = domainFields + extraFields,
            // 标签（2026-12-23）：KDBX 原生 `<Tags>`（kotpass 序列化为 `;` 分隔，KeePassXC
            // 读侧 `[,;\t]` 认它）。与收藏的 `VPX_FAVORITE` 工具字段互不混用。
            tags = ItemTags.normalize(item.tags),
        )
        val target = existingGroupUuid(database, folderId)
        val updated = if (target == null) {
            database.modifyParentGroup { copy(entries = entries + entry) }
        } else {
            database.modifyGroup(target) { copy(entries = entries + entry) }
        }
        return KdbxWriteResult(updated, entry.uuid)
    }

    /**
     * 修改条目 —— **走 `withHistory`**（改前那一版进历史，KeePass/XC 里能看到）。
     *
     * @param before 改动前的领域模型（**必须提供**）：用来判定"哪些字段真的变了"，
     *   从而做到"没变的不重写"（见文件头第 1 条）。拿不到 before 就只能全量覆盖，
     *   那会把 OTP 等字段的原始表示改掉。
     * @return 目标条目不存在时**原样返回**（调用方据此报"条目不存在"，
     *   而不是写出一份看起来成功、实际什么都没改的结果）。
     */
    fun updateEntry(database: KeePassDatabase, before: VaultItem, after: VaultItem): KdbxWriteResult {
        val uuid = entryUuidOf(after.id) ?: return KdbxWriteResult(database, null, applied = false)
        val existing = database.getEntry { it.uuid == uuid }?.second
            ?: return KdbxWriteResult(database, uuid, applied = false)
        // 标签（2026-12-23）：「没变就不重写」—— 两边规范后相等时保留原 `Entry.tags`
        // （KeePassXC 等第三方写入的原始顺序/形态一字不动），只有真改过才写新列表。
        val beforeTags = ItemTags.normalize(before.tags)
        val afterTags = ItemTags.normalize(after.tags)

        val updated = database.modifyEntry(uuid) {
            // ⚠️ `withHistory` 必须在**最外层**：它把"改前这一版"存成快照，
            //    再返回修改结果并把快照追加进结果的 history。
            //
            // ⚠️ 时间戳**不用我们管**（2026-10-16 查证，别"修"）：kotpass 的
            //    `Group.modifyEntry` 内部就会 `times?.copy(lastAccessTime = now,
            //    lastModificationTime = now) ?: TimeData.create()` —— 我们写的
            //    times 会被上游用**原条目的** times 重算后整个盖掉。同理
            //    `createEntry` 靠 `Entry` 数据类默认 `TimeData.create()`（now），
            //    `moveEntry` 刷 `locationChanged`。三处合计：时间戳全链路已有。
            withHistory {
                copy(
                    fields = applyDomainFields(existing = fields, item = after, before = before),
                    tags = if (afterTags == beforeTags) tags else afterTags,
                )
            }
        }
        // ★ 毫秒余数要在**上游盖完时间戳之后**重算（2026-11-20）：
        //   上一行的 `modifyEntry` 会把 `lastModificationTime` 强制重置成 `Instant.now()`
        //   （反编译 kotpass 的 `EntryKt.modifyEntry` 核实过），所以
        //   `applyDomainFields` 里按 `after.updatedAt` 算出的余数**必然过期** ——
        //   落盘后会变成「秒是新的、毫秒余数是旧的」，读回的时间戳自相矛盾。
        //   ⇒ 这里再进一次 `modifyEntries`，用上游刚刚写入的真实时间重算余数。
        //   ⚠️ `modifyEntries` 的 lambda 是**接收者** lambda（`Entry.() -> Entry`，用 `this`），
        //   不是 `(Entry) -> Entry`；同时它遍历**全库**条目 ⇒ 必须自己按 uuid 守卫。
        //   混用两种 lambda 形态本项目已栽过（见 `restoreFromRecycleBin` 的注释）。
        //   ⚠️ 把目标 uuid 存成局部变量：接收者 lambda 里 `uuid` 会被解析成 `Entry.uuid`（`this.uuid`），
        //   恰好是"看起来对、其实取的是当前条目"的那类隐蔽写法，显式命名避免歧义。
        val targetUuid = uuid
        // 先搬分组、再补毫秒余数：`moveEntry` 会刷新 `locationChanged` 等时间戳，
        // 余数必须按**最终**那个 `Entry.times` 计算，否则落盘后会出现
        // 「秒是新的、毫秒余数是旧的」这类自相矛盾的时间戳。
        val relocated = relocate(updated, uuid, before, after)
        val withMillis = relocated.modifyEntries {
            if (uuid != targetUuid) {
                this
            } else {
                val times = this.times
                copy(
                    fields = fields + (
                        KdbxToolFields.TIME_MS to EntryValue.Plain(
                            KdbxToolFields.encodeTimeMillis(
                                times?.creationTime?.toEpochMilli(),
                                times?.lastModificationTime?.toEpochMilli(),
                            ),
                        )
                        ),
                )
            }
        }
        return KdbxWriteResult(withMillis, uuid)
    }

    /**
     * ★ **换文件夹**：KDBX 的分组归属是**结构**（条目挂在 `Group.entries` 下），
     * 不是某个字段。[applyDomainFields] 只改 `fields`，改不到它 —— 此前 UI 里选了
     * 新文件夹、保存也成功，条目却还留在原组（电脑上 KeePassXC 里看得一清二楚）。
     *
     * ⚠️ `moveEntry` 是"先删后加"：目标组不存在时条目会**消失**。所以目标一律先经
     *    [existingGroupUuid] 确认在库里；`null`（移到根）/ 目标组已被删 ⇒ 退回**根组**，
     *    与 [createEntry] 的口径一致（文件头第 2 条）。
     * ⚠️ 调用点把它放在 `withHistory` 字段改写**之后**、毫秒余数补写**之前**：
     *    `withHistory` 快照要留在原条目上，而毫秒余数要按搬完之后的最终时间戳算。
     */
    private fun relocate(
        database: KeePassDatabase,
        uuid: UUID,
        before: VaultItem,
        after: VaultItem,
    ): KeePassDatabase {
        if (before.folderId == after.folderId) return database
        val target = existingGroupUuid(database, after.folderId) ?: database.content.group.uuid
        return database.moveEntry(uuid, target)
    }

    /**
     * 删除 = **移进回收站**（KDBX 的语义；对齐 Bitwarden 的"软删除进回收站"）。
     *
     * 库还没有回收站时先建（`withRecycleBin` 幂等）。
     */
    fun moveToRecycleBin(database: KeePassDatabase, itemId: String): KdbxWriteResult {
        val uuid = entryUuidOf(itemId) ?: return KdbxWriteResult(database, null, applied = false)
        // 🔴 存在性守卫（2026-10-02 审计修复）：缺了它，删一个**不存在的**条目会
        //    静默"成功" —— `moveEntry` 找不到目标时**不抛异常、原样返回旧库**，
        //    于是 `applied` 保持默认 true ⇒ 上层去落盘一份内容完全没变的文件，
        //    而用户看到「已移入回收站」（其实什么都没发生）。
        //    对密码管理器而言最坏的一种错：**谎报成功**。
        database.getEntry { it.uuid == uuid }
            ?: return KdbxWriteResult(database, uuid, applied = false)
        // ⚠️ `withRecycleBin` 的 block 必须返回**库**（它自己的返回类型就是库），
        //    所以先把库算出来、再包成结果 —— 别想着在 block 里直接返回 KdbxWriteResult。
        val moved = database.withRecycleBin { recycleBinUuid -> moveEntry(uuid, recycleBinUuid) }
        return KdbxWriteResult(moved, uuid)
    }

    /**
     * 从回收站恢复。
     *
     * 回**原分组**（`Entry.previousParentGroup`，由 `moveEntry` 写入）；
     * 原分组已经不在了就退回根组。
     *
     * ⚠️ 这个守卫是必须的：`moveEntry` 是"先删后加"，目标组不存在时条目会**消失**。
     */
    fun restoreFromRecycleBin(database: KeePassDatabase, itemId: String): KdbxWriteResult {
        val uuid = entryUuidOf(itemId) ?: return KdbxWriteResult(database, null, applied = false)
        // ⚠️ `getEntry` 的谓词是**普通** lambda（`(Entry) -> Boolean`）⇒ 用 `it`；
        //    而下面 `getGroupBy` 的是**接收者** lambda（`Group.() -> Boolean`）⇒ 用 `this`。
        //    两者只差一个 `Get`/`By` 后缀，混用会直接编译不过（本项目实测过两次）。
        val entry = database.getEntry { it.uuid == uuid }?.second
            ?: return KdbxWriteResult(database, uuid, applied = false)
        val previousGroup = entry.previousParentGroup
        val target = previousGroup
            // 同样不用 `getGroupBy`（见 [existingGroupUuid] 的说明）。
            ?.takeIf { previous -> database.content.group.containsGroup(previous) }
            ?: database.content.group.uuid
        // ★ 2026-11-08 真机「恢复好像有问题」：writer 层以前一行日志都没有，
        //    看不出恢复是回原组、还是因 previousParentGroup 丢失被退回根组。
        val outcome = if (previousGroup == null || target != previousGroup) "未回原组" else "回原组"
        VaultixLog.d(TAG) {
            "回收站恢复：uuid=$uuid，记录的父组=$previousGroup，目标组=$target（$outcome）"
        }
        return KdbxWriteResult(database.moveEntry(uuid, target), uuid)
    }

    /**
     * 永久删除（不进回收站）。
     *
     * ⚠️ 上游会**同时写墓碑** `DeletedObjects` —— 那是给同步用的"这条没了"记录，
     * 别以为它多余而清掉。
     */
    fun permanentDelete(database: KeePassDatabase, itemId: String): KdbxWriteResult {
        val uuid = entryUuidOf(itemId) ?: return KdbxWriteResult(database, null, applied = false)
        // 🔴 存在性守卫（2026-10-02 审计修复）：与 [moveToRecycleBin] 同源 ——
        //    `removeEntry` 找不到 uuid 时同样静默返回旧库，`applied` 仍旧为 true
        //    ⇒ 用户看到"已永久删除"，条目却还在原地（下次打开还在列表里）。
        database.getEntry { it.uuid == uuid }
            ?: return KdbxWriteResult(database, uuid, applied = false)
        return KdbxWriteResult(database.removeEntry(uuid), uuid)
    }

    // ------------------------------------------------------------ 附件（P2 · 2026-11-28）

    /**
     * 给条目新增一个附件（KDBX binary）。
     *
     * ## 为什么在同一次调用里同时改库级 binaries 与条目引用
     *
     * KDBX 把附件内容存在库级 `Meta.binaries`（hash → 二进制），条目里只存
     * `BinaryReference(hash, name)` 引用。两步缺一不可：只加库级 = 内容在但没有任何条目
     * 引用（会被 `removeUnusedBinaries` 清掉）；只加引用 = 条目指向不存在的 hash（KeePassXC
     * 打开发现附件为空）。这里与 [removeAttachment] 一样，作为**一次 mutator** 整体返回，
     * 复用 `Kdbx.mutate` 的指纹 / 回滚 / 落盘链路。
     *
     * `BinaryData.Uncompressed(false, plain)` 的构造会按内容算 SHA-256 hash —— 同名/同内容
     * 天然去重，不需要我们自己算。
     *
     * @param attachmentId 直接传明文字节；调用方负责大小上限与读取。
     */
    fun addAttachment(
        database: KeePassDatabase,
        itemId: String,
        fileName: String,
        plain: ByteArray,
    ): KdbxWriteResult {
        val uuid = entryUuidOf(itemId) ?: return KdbxWriteResult(database, null, applied = false)
        database.getEntry { it.uuid == uuid }
            ?: return KdbxWriteResult(database, uuid, applied = false)

        val binary = BinaryData.Uncompressed(false, plain)
        val reference = BinaryReference(binary.hash, fileName)
        // ① 库级内容表；② 条目引用表（withHistory 留历史，且不碰其它字段 —— 保真铁律）。
        val withContent = database.modifyBinaries { current -> current + (binary.hash to binary) }
        val withRef = withContent.modifyEntry(uuid) {
            withHistory { copy(binaries = binaries + reference) }
        }
        return KdbxWriteResult(withRef, uuid)
    }

    /**
     * 从条目删除一个附件，并调用 `removeUnusedBinaries()` 清掉**完全无人引用**的二进制内容。
     *
     * ⚠️ **被删的附件通常不会立刻从文件消失**：`withHistory` 把改动前的条目存成历史快照，
     *   而 kotpass 的 `removeUnusedBinaries()` 把 `history + 当前条目` 一起算作「仍在引用」。
     *   这是 KeePass 的正确语义（历史版本里的附件仍要能打开），与 KeePassXC 一致 ——
     *   二进制会在该条目的历史被 KeePass 清理后、下一次 `removeUnusedBinaries()` 时回收。
     *   所以这里的 `removeUnusedBinaries()` 只在「连历史都没引用」时（例如新建后立刻删、
     *   未产生历史）才真正抹掉字节，属于**机会式回收**，不是删除的必然后果。
     *
     * @param attachmentId 附件的 hash hex（即 `VaultAttachment.id`）。
     *   ⚠️ 用 hash 而非文件名定位：同名附件可能有多份，文件名不是唯一标识。
     */
    fun removeAttachment(
        database: KeePassDatabase,
        itemId: String,
        attachmentId: String,
    ): KdbxWriteResult {
        val uuid = entryUuidOf(itemId) ?: return KdbxWriteResult(database, null, applied = false)
        val hash = parseHashHex(attachmentId)
            ?: return KdbxWriteResult(database, uuid, applied = false)
        val entry = database.getEntry { it.uuid == uuid }?.second
            ?: return KdbxWriteResult(database, uuid, applied = false)
        if (entry.binaries.none { it.hash == hash }) {
            // 目标引用不存在：applied=false，避免上层写出一份"看着成功、其实啥都没删"的库。
            return KdbxWriteResult(database, uuid, applied = false)
        }

        val withoutRef = database.modifyEntry(uuid) {
            withHistory { copy(binaries = binaries.filterNot { it.hash == hash }) }
        }
        // 只清无引用内容：别的条目仍引用同一 hash 时会被 removeUnusedBinaries 保留。
        return KdbxWriteResult(withoutRef.removeUnusedBinaries(), uuid)
    }

    /** hex hash → ByteString（与 `Kdbx.attachmentBytes` 的解析口径一致）。 */
    private fun parseHashHex(hex: String): okio.ByteString? {
        if (hex.isEmpty() || hex.length % 2 != 0) return null
        val bytes = ByteArray(hex.length / 2) { i ->
            val hi = Character.digit(hex[i * 2], HEX_RADIX)
            val lo = Character.digit(hex[i * 2 + 1], HEX_RADIX)
            if (hi < 0 || lo < 0) return null
            ((hi shl 4) or lo).toByte()
        }
        return okio.ByteString.of(*bytes)
    }

    // ------------------------------------------------------------------ 分组（文件夹）

    /**
     * **新建分组**（2026-10-27 · 文件夹 CRUD）。
     *
     * @param parentFolderId 父分组（`kdbx-group:<uuid>`）；null = 建在**根**下。
     *   ⚠️ 父分组不存在时**落到根**（与 [createEntry] 同口径）：`modifyGroup` 找不到 uuid
     *   会原样返回，那样新建的组会"保存成功但哪里都没有"。
     * @return `entryUuid` 位放的是**新组的 uuid** —— 字段名沿用（同一个"受影响对象 uuid"），
     *   调用方据此拿到新 id（KDBX 没有额外的新建回执通道）。
     */
    fun createGroup(database: KeePassDatabase, parentFolderId: String?, name: String): KdbxWriteResult {
        val group = Group(uuid = UUID.randomUUID(), name = name)
        val parent = existingGroupUuid(database, parentFolderId)
        val updated = if (parent == null) {
            database.modifyParentGroup { copy(groups = groups + group) }
        } else {
            database.modifyGroup(parent) { copy(groups = groups + group) }
        }
        return KdbxWriteResult(updated, group.uuid)
    }

    /**
     * **重命名分组**（只改组名，不动结构）。
     *
     * ⚠️ 子组与条目**必须原样保留** —— 所以这里只能 `copy(name = ...)`，
     * 绝不能"新建一个同名的组再把内容搬过去"：那样会丢掉组上的
     * 自定义图标 / 自定义数据 / 展开状态 / 自动填充设置（领域模型没有建模这些）。
     *
     * 守卫与条目侧同源（见 [permanentDelete] 的说明）：目标不存在 / 是回收站组 ⇒ `applied = false`。
     */
    fun renameGroup(database: KeePassDatabase, folderId: String, name: String): KdbxWriteResult {
        val uuid = guardedGroupUuid(database, folderId)
            ?: return KdbxWriteResult(database, null, applied = false)
        return KdbxWriteResult(database.modifyGroup(uuid) { copy(name = name) }, uuid)
    }

    /**
     * **删除分组** —— ⚠️ 上游 [removeGroup] 是**递归删整棵子树**（子组 + 组内条目一起没）。
     *
     * ## 为什么这里不替用户拦截
     *
     * "删一个空组"和"删一整棵子树"是两种完全不同的意图，判据只在用户手上。
     * 强行拦住非空组会逼用户先逐条搬走再删（KeePass 官方就是要人确认，不是禁止）。
     * ⇒ 正确做法是**把代价算出来交给 UI 确认**：见 [KdbxWriteResult.affected]。
     *
     * ## 为什么也不搬空
     *
     * 把组内条目移到父组再删组，看起来"更安全"，但那是**用户没要求的副作用**：
     * 一次性删 40 条时会把它们全倒进父组，用户还得再整理一遍。
     */
    fun removeGroup(database: KeePassDatabase, folderId: String): KdbxWriteResult {
        val uuid = guardedGroupUuid(database, folderId)
            ?: return KdbxWriteResult(database, null, applied = false)
        val cost = deletionCostOf(database, folderId)
            ?: return KdbxWriteResult(database, uuid, applied = false)
        return KdbxWriteResult(
            database = database.removeGroup(uuid),
            entryUuid = uuid,
            affected = cost,
        )
    }

    /**
     * **只读**地算一次删除的代价（供删除确认框在**动手之前**展示）。
     *
     * 返回 null = 这个 id 不是库里真实存在的分组（或指向回收站组）——
     * 此时 UI **不显示具体数字**，而不是显示 0（"0 条"会让用户以为是个空组）。
     *
     * ⚠️ 数法与 [removeGroup] 必须同源：两边都走 [countDescendantGroups] /
     * [countEntriesInSubtree]，绝不能在别处再写一遍。
     */
    fun deletionCostOf(database: KeePassDatabase, folderId: String): GroupDeletion? {
        val uuid = guardedGroupUuid(database, folderId) ?: return null
        val target = database.content.group.findGroup(uuid) ?: return null
        return GroupDeletion(
            subGroups = target.countDescendantGroups(),
            entries = target.countEntriesInSubtree(),
        )
    }

    /**
     * 分组写操作的统一守卫：能解析出 uuid、**组确实在库里**、且**不是回收站组**。
     *
     * ⚠️ 回收站组必须排除：它是 KDBX 的**功能组**（`meta.recycleBinUuid`），
     * 改名/删除会让"移入回收站"这条路径整体失效（`withRecycleBin` 会再建一个，
     * 旧的回收站里的条目就变成了普通组里的普通条目 —— 用户以为删掉的东西全都回来了）。
     */
    private fun guardedGroupUuid(database: KeePassDatabase, folderId: String): UUID? {
        val uuid = groupUuidOf(folderId) ?: return null
        if (uuid == database.content.meta.recycleBinUuid) return null
        return uuid.takeIf { candidate -> database.content.group.containsGroup(candidate) }
    }

    // ------------------------------------------------------------------ 字段映射

    /**
     * 把**领域模型承载的字段**覆盖到 [existing] 上；其余字段一律原样保留。
     *
     * @param before 改动前的领域模型；null = 新建（没有"变没变"可言，OTP 全量按 after 写）。
     */
    private fun applyDomainFields(
        existing: EntryFields,
        item: VaultItem,
        before: VaultItem?,
    ): EntryFields {
        var fields = existing
        // ⚠️ 四个标准字段一律走 [protectedAware]（A6 · 2026-10-16）：原字段带
        //    `Protected="True"`（内存保护，KeePassXC/DX 可给任意字段标）就必须继续带。
        //    此前只有密码做了保留（一个 `existing.password is Encrypted` 分支），
        //    Title/UserName/Notes 无条件写 Plain ⇒ 第三方库里受保护的用户名/备注
        //    被**静默剥掉保护**——值不丢，但内存里不再受流密码保护，
        //    对密码管理器是保真度事故。
        fields = fields + (BasicField.Title.key to protectedAware(existing, BasicField.Title.key, item.title))
        fields = fields + (BasicField.UserName.key to protectedAware(existing, BasicField.UserName.key, item.username))
        fields = fields + (BasicField.Password.key to protectedAware(existing, BasicField.Password.key, item.password))
        fields = fields + (BasicField.Notes.key to protectedAware(existing, BasicField.Notes.key, item.notes))
        fields = applyUris(fields, item = item, before = before)
        fields = applyTotp(fields, item = item, before = before)
        fields = applyPasskeys(fields, item = item, before = before)
        fields = applyFavorite(fields, item = item, before = before)
        fields = applySecureNote(fields, item = item, before = before)
        // ★ 2026-11-01：载荷区（卡 / 身份 / SSH / 密码历史 / 二次验证）。
        //   此前这些字段**一律不写** ⇒ Bitwarden 的银行卡、身份、SSH 条目转成
        //   KDBX 后只剩标题与备注（`ConversionStats.typeDegradedCount` 就是为这个
        //   计数而存在的）。现在写进 `VPX_*` 专属区，读侧 `KdbxItemMapper` 原样读回。
        fields = applyPayloads(fields, item = item, before = before)
        fields = applyTimeMillis(fields, item = item)
        return applyCustomFields(fields, item = item, before = before)
    }

    /**
     * 毫秒余数（2026-11-20）：加密 v4 的 `<Times>` 只到**整秒**，
     * 见 [KdbxToolFields.TIME_MS] 的 KDoc。这里把秒以下的余数补存到工具字段。
     *
     * ⚠️ 恒写（余数为 0 也写 `0:0`）：这样「转换来的条目」（余数恰好 0）与
     *   「KDBX 原生条目」（无此键）在语义上等价，读侧不需要靠猜区分。
     *   **不做"没变就跳过"的优化** —— 条目被 `updateEntry` 改过时间后余数可能变化，
     *   跳过就会留下**上一次的旧余数**（第 7 类「不报错的错」）。
     */
    private fun applyTimeMillis(fields: EntryFields, item: VaultItem): EntryFields {
        val encoded = KdbxToolFields.encodeTimeMillis(item.createdAt, item.updatedAt)
        return fields + (KdbxToolFields.TIME_MS to EntryValue.Plain(encoded))
    }

    /**
     * 载荷区写出：卡 / 身份 / SSH / 密码历史 / 二次验证。
     *
     * ## 与 [applyCustomFields] 的分工
     *
     * 这些键**都在 `VPX_` 工具区**，读侧 `customFieldsOf` 会按前缀把它们从
     * 「用户自定义字段」里排除 ⇒ 不会在详情页重复展示，用户也改不到它们。
     * 写侧因此必须自己负责清理：**载荷没了就删键**，否则用户把一条银行卡
     * 改成登录条目后，旧的 `VPX_CARD_number` 会永远留在文件里。
     *
     * ## 删除判据（沿用全文件口径）
     *
     * 「before 里有、after 里没有」才删。差别在于这里多一条：
     * 载荷区是**整体**语义（类型离开 Card 就该整片消失），所以按
     * 「上一个载荷存在 && 本载荷为 null」整片删，而不是逐个键比对 ——
     * 逐个比对会把"from Card 改成 Login、但恰好保留了 `brand` 字段"这种情况判成没删。
     */
    private fun applyPayloads(
        fields: EntryFields,
        item: VaultItem,
        before: VaultItem?,
    ): EntryFields {
        var result = fields
        result = replacePayload(
            fields = result,
            prefix = KdbxToolFields.CARD_PREFIX,
            knownKeys = KdbxToolFields.cardKeys(),
            legacyPrefix = KdbxToolFields.LEGACY_CARD_PREFIX,
            desired = item.card?.let { card ->
                val values = listOf(
                    card.cardholderName, card.brand, card.number, card.expMonth, card.expYear, card.code,
                )
                KdbxToolFields.cardKeys().zip(values).toMap()
            },
            hadBefore = before?.card != null,
        )
        result = replacePayload(
            fields = result,
            prefix = KdbxToolFields.IDENTITY_PREFIX,
            knownKeys = KdbxToolFields.identityOwnedKeys(),
            legacyPrefix = KdbxToolFields.LEGACY_IDENTITY_PREFIX,
            desired = item.identity?.let { identity ->
                val values = listOf(
                    identity.title, identity.firstName, identity.middleName, identity.lastName,
                    identity.address1, identity.address2, identity.address3, identity.city,
                    identity.state, identity.postalCode, identity.country, identity.company,
                    identity.email, identity.phone, identity.ssn, identity.username,
                    identity.passportNumber, identity.licenseNumber,
                )
                KdbxToolFields.identityKeys().zip(values).toMap()
            },
            hadBefore = before?.identity != null,
        )
        result = replacePayload(
            fields = result,
            prefix = KdbxToolFields.SSH_PREFIX,
            knownKeys = KdbxToolFields.sshKeys(),
            legacyPrefix = null,
            desired = item.sshKey?.let { key ->
                KdbxToolFields.sshKeys()
                    .zip(listOf(key.privateKey, key.publicKey, key.keyFingerprint))
                    .toMap()
            },
            hadBefore = before?.sshKey != null,
        )

        // 密码历史 / 二次验证：**每次都重算**（它们不像卡那样"整片有/无"，
        // 而是列表 / 布尔，逐键比对反而更容易错）。这两个区都很小。
        result = result.minus(result.keys.filter { it.startsWith(KdbxToolFields.PW_HISTORY_PREFIX) })
        item.passwordHistory.forEachIndexed { index, history ->
            result = result + (
                "${KdbxToolFields.PW_HISTORY_PREFIX}${index + 1}" to
                    EntryValue.Plain(KdbxToolFields.encodeHistory(history.lastUsedAt, history.password))
                )
        }
        val repromptKey = result.keys.firstOrNull {
            it.equals(KdbxToolFields.REPROMPT, ignoreCase = true)
        }
        result = if (item.reprompt == VaultReprompt.Password) {
            result + (KdbxToolFields.REPROMPT to EntryValue.Plain(KdbxToolFields.SECURE_NOTE_TRUE))
        } else {
            repromptKey?.let { result.minus(it) } ?: result
        }
        return result
    }

    /**
     * 整片替换一个载荷前缀的字段。
     *
     * @param knownKeys 该载荷的**全部合法字段名**（去前缀），如 [KdbxToolFields.cardKeys]。
     * @param legacyPrefix 旧版键前缀（私有），有则清理时一并删除；无 legacy 传 null。
     * @param desired 本条目应有的「字段名（去前缀）→ 值」；null = 本条目没有这类载荷。
     * @param hadBefore 上一个状态是否有这类载荷；有而 now 为 null ⇒ 整片删。
     *
     * ## ⚠️ 为什么清理必须按「已知键名」而不是「前缀」
     *
     * `card_` / `identity_` 是 **KeePassXC 的标准键名**（见 [KdbxToolFields.CARD_PREFIX]），
     * 不带私有前缀 ⇒ 用户完全可以自己建一个叫 `card_我的备注` 的自定义字段。
     * 若按 `startsWith("card_")` 整片删，用户那条字段会在一次保存里**无声消失**，
     * 而它跟卡号毫无关系。
     *
     * 所以：新前缀只删 [knownKeys] 里那几条**完整键名**；旧前缀（`VPX_CARD_`）是私有
     * 命名空间，整片删安全，顺便把上一次转换留下的旧键清干净。
     *
     * ⚠️ 空值**不写字段**（`brand` 为空就不产出 `card_brand`）：KDBX 里
     *    "字段存在但值为空"与"没有这个字段"在 UI 上一样，多写的空字段只会让
     *    文件变脏、并让别的工具以为"用户清空过这一项"。
     */
    private fun replacePayload(
        fields: EntryFields,
        prefix: String,
        knownKeys: List<String>,
        legacyPrefix: String?,
        desired: Map<String, String>?,
        hadBefore: Boolean,
    ): EntryFields {
        fun owned(key: String): Boolean =
            knownKeys.any { key.equals(prefix + it, ignoreCase = true) } ||
                (legacyPrefix != null && key.startsWith(legacyPrefix, ignoreCase = true))

        if (desired == null) {
            if (!hadBefore) return fields
            return fields.minus(fields.keys.filter(::owned))
        }
        var result = fields
        desired.forEach { (name, value) ->
            val key = prefix + name
            val existingKey = result.keys.firstOrNull { it.equals(key, ignoreCase = true) }
            if (value.isEmpty()) {
                // 本次为空 ⇒ 清掉旧值（用户确实把卡号删了）。
                if (existingKey != null && existingKey != key) result = result.minus(existingKey)
                if (existingKey != null) result = result.minus(key)
                return@forEach
            }
            if (result[key]?.content == value) return@forEach
            result = result + (
                key to if (KdbxToolFields.isPayloadProtected(name)) {
                    EntryValue.Encrypted(EncryptedValue.fromString(value))
                } else {
                    EntryValue.Plain(value)
                }
                )
        }
        return result
    }

    /**
     * URI 的**无损降级**（W4）：第 1 条进标准 `Url`，其余进 `VPX_URL_n`。
     *
     * ## 为什么不能只取第一条
     *
     * KDBX 的 `Url` 字段**只装一条**。此前 `applyDomainFields` 直接取
     * `item.uris.firstOrNull()`，多出来的 URL **在写回时凭空消失** ——
     * 一条挂 3 个网址的登录，改一次标题就被抹掉 2 个网址，且无任何提示。
     *
     * ## 为什么应用 URI（`androidapp://`）要另走字段
     *
     * 把 `androidapp://com.example` 塞进标准 `Url`，KeePassXC/DX 会**当域名去匹配**
     * （永远匹配不上）⇒ 自动填充对 Android 应用**整体失效**。KeePassDX 的做法是
     * 写进 `App Package Name` 字段；Bastion 读的也正是这个键（GPL-3.0，
     * `reference/bastion/.../KeePassKdbxService.kt:3779`，兼容 `PackageName` 等别名）。
     *
     * ## 删除判据
     *
     * 沿用另两处的「before 有、after 没有才是真删除」：清掉**本次不再产生**的
     * `VPX_URL_n` / `VPX_MATCH_n`，但第三方工具写进来的、我们不产出的工具字段一律不动。
     * ⚠️ 下标重排要**整段替换**（见下）—— 用户把 3 条 URL 删到 2 条时，
     * 旧 `VPX_URL_2` 会变成新 `VPX_URL_1` 的值，若只按键名增删，
     * 留下的会是**错位的旧值**（比丢数据更坏：网址还在，但对应关系错了）。
     */
    internal fun applyUris(
        fields: EntryFields,
        item: VaultItem,
        before: VaultItem?,
    ): EntryFields {
        val usable = item.uris.filter { it.uri.isNotBlank() }
        val appFields = KdbxToolFields.appFieldsOf(usable)
        // 标准 Url 只收**非应用** URI（见 KdbxToolFields.appFieldsOf 的说明：
        // KeePassXC/DX 会把 `androidapp://` 当域名匹配）。应用 URI 的值仍完整落在
        // `VPX_URL_n` 里，标准 Url 只是给外部工具看的副本。
        val primaryUri = usable.firstOrNull { !KdbxToolFields.isAndroidAppUri(it.uri) }
        val desired = LinkedHashMap<String, String>()
        desired.putAll(KdbxToolFields.fromUris(usable))
        desired.putAll(appFields)

        // ① 清：上一轮产生、本轮不再需要的工具键（含应用字段对）。
        //    ⚠️ 整段删除而不是按键名增删 —— 下标重排时旧 `VPX_URL_2` 的值
        //    会变成新 `VPX_URL_1`，按键名删会留下**错位的旧值**。
        var result = fields.minus(previousToolKeys(before).filter { key -> key !in desired })

        // ② 标准 Url：值未变则**一个字都不动**（同 applyTotp 的纪律）。
        val primary = primaryUri?.uri.orEmpty()
        if (result[BasicField.Url.key]?.content != primary) {
            result = result + (BasicField.Url.key to EntryValue.Plain(primary))
        }

        // ③ 增改：值确实变了才写。
        desired.forEach { (key, value) ->
            if (result[key]?.content == value) return@forEach
            result = result + (key to EntryValue.Plain(value))
        }
        return result
    }

    /**
     * 上一轮（`before`）会产出的全部工具区键名（`KP2A_URL_n` / `VPX_MATCH_n` / 应用字段对），
     * **外加历史口径的 `VPX_URL_n`**（只清不写，见 [KdbxToolFields.legacyUrlKeys]）。
     *
     * 全部走 [KdbxToolFields] 的产出函数重算一遍 —— **不另抄一份键名清单**，
     * 抄一份就会与写侧漂移（那正是 W1 立 `KdbxFieldKeys` 单一真源要治的病）。
     *
     * ⚠️ 不清理历史键的后果不是"多几个字段"：[KdbxToolFields.extras] 对同一 n
     *    是历史前缀优先，残留的 `VPX_URL_2` 会把新写下的 `KP2A_URL_2` 盖掉。
     */
    private fun previousToolKeys(before: VaultItem?): List<String> {
        if (before == null) return emptyList()
        return LinkedHashSet<String>().apply {
            addAll(KdbxToolFields.fromUris(before.uris).keys)
            addAll(KdbxToolFields.legacyUrlKeys(before.uris))
            addAll(KdbxToolFields.appFieldsOf(before.uris).keys)
        }.toList()
    }

    /**
     * 标准字段的写入值（A6 · 2026-10-16）：**原字段带内存保护就继续带**。
     *
     * KDBX 的 `Protected="True"` 是**内存保护**标记（值在进程内存里过流密码），
     * KeePassXC / KeePassDX 允许给**任意**字段标，不只密码。kotpass 用
     * [EntryValue.Encrypted] 表达这个状态，[EntryValue.Plain] 则是裸值。
     *
     * 读方向用 `.content` 两种都能读（受保护的自动解密）⇒ "读得到"不代表
     * "应该改写成哪种"：原本受保护的继续受保护、原本明文的保持明文。
     *
     * 此前的写法只有密码做了保留（一个 `existing.password is Encrypted` 分支），
     * Title / UserName / Notes 无条件写 Plain ⇒ 第三方库里受保护的用户名 /
     * 备注被**静默剥掉保护**：值不丢，但保护属性丢了 —— 对密码管理器是
     * 保真度事故，且用户无从察觉。
     *
     * ⚠️ 语义与 Kotlin 侧的 typed accessor（`EntryFields.password` 等）逐字等价：
     * 都是 `fields[BasicField.X.key]` 的 Map.get（大小写敏感，已知坑，见
     * [KdbxToolFields.extras] 的说明）—— 泛化不改变任何既有行为。
     */
    private fun protectedAware(existing: EntryFields, key: String, value: String): EntryValue =
        if (existing[key] is EntryValue.Encrypted) {
            EntryValue.Encrypted(EncryptedValue.fromString(value))
        } else {
            EntryValue.Plain(value)
        }

    /**
     * TOTP：**只在真的变了的时候才动**（见文件头第 1 条）。
     *
     * 写法用 `otp` 字段装 `otpauth://` URI —— 那是 KeePassXC 的现行约定，我们自己的读方向
     * （`KdbxTotpCodec.toOtpAuthUri` 认 `FIELD_OTP`）也认。**同时清掉**旧的
     * `TimeOtp-*` / `TOTP Seed` 系列：同一个库里有两种表示且在打架时，
     * 不同工具会各读各的、显示出两个不同的验证码。
     *
     * 判据用"值与 before 是否相同"而不是"字段在不在"：读方向已经把各种形态归一成了 URI，
     * 所以**值相同 ⇒ 用户没改过** ⇒ 一个字都不动（原来用 Hex 存法的继续用 Hex）。
     */
    private fun applyTotp(fields: EntryFields, item: VaultItem, before: VaultItem?): EntryFields {
        val unchanged = before != null && before.totp == item.totp
        if (unchanged) return fields

        // ⚠️ 必须按**实际键名**筛，不能 `minus(OTP_FIELD_NAMES)`：
        //    `OTP_FIELD_NAMES` 里全是**小写**（`isOtpFieldName` 会先 lowercase 再比），
        //    而 `EntryFields.minus` 是**精确匹配** ⇒ 拿它去减 `TimeOtp-Secret-Hex`
        //    这种混合大小写的真实键名，一个都减不掉（本文件单测实测：字段没被清掉）。
        //    ⇒ 统一用码本的判据 `isOtpFieldName`（读方向也用它），别再抄一份键名清单。
        val otpKeys = fields.keys.filter { KdbxTotpCodec.isOtpFieldName(it) }
        val cleared = fields.minus(otpKeys)
        val secret = item.totp?.takeIf { it.isNotBlank() } ?: return cleared
        return cleared + (KdbxTotpCodec.FIELD_OTP to EntryValue.Plain(secret))
    }

    /**
     * 自定义字段：**按名字逐个对齐**，不是整体替换。
     *
     * 保留的键（5 个标准字段 + OTP 系列 + 通行密钥系列）**绝不触碰** ——
     * 它们在领域模型里各有专属载体，若被当成"用户删掉的自定义字段"清理掉，
     * 后果是**通行密钥静默失效**（`KPEX_*` 一丢，条目上的 passkey 就没了，不可逆）。
     *
     * 删除判据是"**在 before 里有、在 after 里没有**"（真正的删除动作），
     * 而不是"不在 after 里"（那会把第三方工具写进来的、领域模型没读出来的键一起清掉）。
     */
    internal fun applyCustomFields(fields: EntryFields, item: VaultItem, before: VaultItem?): EntryFields {
        val desired = item.customFields
            .filter { it.name.isNotBlank() }
            .associate { it.name to it }

        // ① 删：只删"上次有、这次没有了"的那几个。
        val removed = before?.customFields.orEmpty()
            .map { it.name }
            .filter { name -> name.isNotBlank() && name !in desired }
        var result = fields.minus(removed)
        // ⚠️ 字段删了、它的**类型元数据**也必须跟着删：留下一个指向不存在字段的
        //    `VPX_FIELD_META_x` 本身无害（读侧会忽略），但用户下次建一个同名同类型
        //    之外的字段时，那个陈旧 meta 会把新字段的类型**改回去**。
        removed.forEach { name -> result = result.minus(KdbxToolFields.fieldMetaKey(name)) }

        // ② 增改：值或可见性任一变过才写（没变的不动，保持原表示）。
        val previousByName = before?.customFields.orEmpty().associateBy { it.name }
        desired.values.forEach { field ->
            // R1 铁律（W1）：保留键（标准 / OTP / 通行密钥）不可被自定义字段覆盖。
            // kotpass 键名大小写敏感，判区必须自己折叠大小写；名为 "Title"/"title" 的
            // 自定义字段会直接覆盖库名（现网 bug，数据毁），命中即跳过，绝不写入。
            if (KdbxFieldKeys.isReserved(field.name)) {
                return@forEach
            }
            val metaKey = KdbxToolFields.fieldMetaKey(field.name)
            // ★ 类型元数据（2026-11-01）：Boolean / Linked 在 KDBX 侧没有对应的
            //   存储形态（只有"明文 / 受保护"两态）⇒ 不存就**静默降级成 Text**。
            //   每次都要写（不能"没变就跳过"）：用户可能只改了值没改类型，
            //   此时若跳过 meta，而 meta 又恰好缺失，类型就永久丢了。
            KdbxToolFields.encodeFieldMeta(field.type, field.linkedId)?.let { meta ->
                if (result[metaKey]?.content != meta) {
                    result = result + (metaKey to EntryValue.Plain(meta))
                }
            } ?: run {
                // Text / Hidden 不需要元数据 ⇒ 顺手清掉可能残留的旧值（类型从
                // Boolean 改回 Text 时，旧 meta 必须消失，否则读回来还是 Boolean）。
                result.keys.firstOrNull { it.equals(metaKey, ignoreCase = true) }
                    ?.let { result = result.minus(it) }
            }
            val previous = previousByName[field.name]
            if (previous != null && previous.value == field.value && previous.type == field.type) {
                return@forEach
            }
            result = result + (
                field.name to if (field.type == CustomFieldType.Hidden) {
                    EntryValue.Encrypted(EncryptedValue.fromString(field.value))
                } else {
                    EntryValue.Plain(field.value)
                }
                )
        }
        return result
    }

    /**
     * 通行密钥写回（W2）：把 [VaultItem.fido2Credentials] 写成 `KPEX_PASSKEY_*` 字段。
     *
     * ⚠️ 必须走**专属通道**，不能塞进 [applyCustomFields]：后者按 R1 跳过保留键，
     *   而通行密钥区正是保留区；反过来若走自定义字段，私钥 PEM 又会被明文展示在详情页。
     *
     * ⚠️ 私钥 PEM / credentialId / userHandle 按 [KdbxPasskeyCodec.isProtectedField]
     *   **受保护**写入（`EntryValue.Encrypted`）：写明文等于
     *   「KDBX 被别人打开即泄露私钥」（施工单 §4 风险表）。
     */
    internal fun applyPasskeys(
        fields: EntryFields,
        item: VaultItem,
        before: VaultItem?,
    ): EntryFields {
        val desired = LinkedHashMap<String, String>()
        item.fido2Credentials.forEachIndexed { index, credential ->
            desired.putAll(KdbxPasskeyCodec.fromCredential(credential, index))
        }
        // KeePassDX 的空占位标记：表示「这个条目是通行密钥条目」。
        if (item.fido2Credentials.isNotEmpty()) {
            desired[KdbxPasskeyCodec.FIELD_PASSKEY] = ""
        }
        // 删除判据沿用 applyCustomFields：「before 有、after 没有」才是真删除 ——
        // 第三方工具写进来的、领域模型没读出来的键一律不动。
        val previous = ArrayList<String>()
        if (before?.fido2Credentials?.isNotEmpty() == true) {
            previous += KdbxPasskeyCodec.FIELD_PASSKEY
        }
        before?.fido2Credentials.orEmpty().forEachIndexed { index, credential ->
            previous += KdbxPasskeyCodec.fromCredential(credential, index).keys
        }
        var result = fields.minus(previous.filter { key -> key !in desired })
        desired.forEach { (key, value) ->
            if (result[key]?.content == value) return@forEach
            result = result + (key to if (KdbxPasskeyCodec.isProtectedField(key)) {
                EntryValue.Encrypted(EncryptedValue.fromString(value))
            } else {
                EntryValue.Plain(value)
            })
        }
        return result
    }

    /**
     * 收藏（A1 · 2026-10-13）：[VaultItem.favorite] ⇄ `VPX_FAVORITE` 工具字段。
     *
     * ## 写入纪律（与另几个区同构）
     *
     * 1. **值未变则一个字都不动**：`before.favorite == after.favorite` 直接返回 ——
     *    保持字段的原始形态（别的工具/旧版本写的 `"1"` 继续是 `"1"`，
     *    一次无关编辑不该把用户的库改写得满是 `"true"`）；
     * 2. **收藏 ⇒ 写 `"true"`**（不写 `"false"`，见 [KdbxToolFields.FAVORITE] 的 KDoc）；
     * 3. **取消收藏 ⇒ 删键**：缺失即假，与"从未收藏"在文件里同形。
     *
     * ## 为什么不过 R1 保留区、也不进自定义字段
     *
     * 它有**专属通道**（同通行密钥）：`VPX_` 前缀不在 [KdbxFieldKeys.isReserved]
     * 的判区里（那会让它被 `applyCustomFields` 跳过而永远写不进去），
     * 读侧 `customFieldsOf` 又按工具区把它排除（不会以自定义字段身份出现在详情页）。
     * 两个方向都不漏，正是"专属键区"的结构性好处。
     */
    internal fun applyFavorite(
        fields: EntryFields,
        item: VaultItem,
        before: VaultItem?,
    ): EntryFields {
        // ① 没变过就不碰（含新建时 before == null 的全量路径）。
        if (before != null && before.favorite == item.favorite) return fields
        val existingKey = fields.keys.firstOrNull {
            it.equals(KdbxToolFields.FAVORITE, ignoreCase = true)
        }
        return when {
            item.favorite -> {
                if (fields[KdbxToolFields.FAVORITE]?.content == KdbxToolFields.FAVORITE_TRUE) {
                    fields
                } else {
                    fields + (KdbxToolFields.FAVORITE to EntryValue.Plain(KdbxToolFields.FAVORITE_TRUE))
                }
            }
            // ② 取消收藏：删键（含第三方可能写的大小写变体）。
            existingKey != null -> fields.minus(existingKey)
            else -> fields
        }
    }

    /**
     * 安全笔记类型标记（A4 · 2026-10-16）：[VaultItem.type] ⇄ `VPX_SECURE_NOTE` 工具字段。
     *
     * ## 为什么必须显式存类型
     *
     * KDBX 没有条目类型，读侧只能推导。推导规则（无用户名 + 无密码 + 有笔记）在
     * **空笔记的安全笔记**上静默翻转：三个标准字段全空 ⇒ 读回变成登录
     * （用户明明建的是安全笔记）。⇒ Vaultix 自建的条目带标记，读侧 marker 优先；
     * 第三方条目没有标记，仍走启发式（兼容不动）。
     *
     * ## 写入纪律（与 [applyFavorite] 同构）
     *
     * 1. **类型未变则一个字都不动**（`before.type == after.type` 直接返回）——
     *    一次无关编辑不重写标记，第三方写的 `"1"` 原样保留；
     * 2. **安全笔记 ⇒ 写 `"true"`**（已是真值则不碰）；
     * 3. **类型离开安全笔记 ⇒ 删键**（含第三方可能写的大小写变体）——
     *    删了才回落到启发式，与"从未标记"同形。
     *
     * ⚠️ 与收藏不同，这里**不写 `"false"`**的理由见 [KdbxToolFields.SECURE_NOTE] 的 KDoc：
     * 缺失不等于登录（第三方笔记型条目靠启发式），给每条登录镶恒假字段纯属噪音。
     */
    internal fun applySecureNote(
        fields: EntryFields,
        item: VaultItem,
        before: VaultItem?,
    ): EntryFields {
        // ① 没变过就不碰（含新建时 before == null 的全量路径）。
        if (before != null && before.type == item.type) return fields
        val existingKey = fields.keys.firstOrNull {
            it.equals(KdbxToolFields.SECURE_NOTE, ignoreCase = true)
        }
        return when {
            item.type == VaultItemType.SecureNote -> {
                if (fields[KdbxToolFields.SECURE_NOTE]?.content == KdbxToolFields.SECURE_NOTE_TRUE) {
                    fields
                } else {
                    fields + (KdbxToolFields.SECURE_NOTE to EntryValue.Plain(KdbxToolFields.SECURE_NOTE_TRUE))
                }
            }
            // ② 类型离开安全笔记：删键（回落到启发式，与"从未标记"同形）。
            existingKey != null -> fields.minus(existingKey)
            else -> fields
        }
    }

    // ------------------------------------------- 数据完整性门禁（B7 · 2026-12-04）

    /**
     * 扫出**当前条目之间**重复的 UUID（KeePassDX #2716：多次编辑 / 删历史后，
     * 外部工具会产出这种库）。
     *
     * ## 为什么必须拦
     *
     * - `getEntry { it.uuid == target }` 会命中**第一条**：两条不同条目同 UUID 时，
     *   改 A 会静默改到 B，用户完全看不出；
     * - 照原样写回等于把外部工具造出的坏状态**固化**，下次别的工具打开继续出问题。
     *
     * ## ⚠️ 为什么只扫 `entries`、绝不扫 `history`
     *
     * 历史快照与它所属的当前条目 UUID **必然相同** —— 那是 KeePass 的正常语义
     * （`withHistory` 存的就是同一条的前一版）。把 history 算进去会**每一条有历史的
     * 条目都误报**，等于让所有编辑都写不回去。
     *
     * @return 出现两次及以上的 UUID 集合；空 = 库健康。
     */
    internal fun duplicateEntryUuids(database: KeePassDatabase): Set<UUID> {
        val seen = HashSet<UUID>()
        val duplicates = LinkedHashSet<UUID>()
        fun collect(group: Group) {
            group.entries.forEach { entry ->
                if (!seen.add(entry.uuid)) duplicates += entry.uuid
            }
            group.groups.forEach(::collect)
        }
        collect(database.content.group)
        return duplicates
    }

    // ------------------------------------------------------------------ 解析

    /**
     * `kdbx-group:<uuid>` → uuid；**并确认这个组在库里真的存在**。
     *
     * 不存在就返回 null（= 落到根组）。这个守卫针对的是上游 `modifyGroup` 的行为：
     * 匹配不到 uuid 时**原样返回**，于是条目"保存成功"却哪里都不在。
     *
     * ## ⚠️ 为什么存在性判断自己遍历，不用上游的 `getGroupBy`
     *
     * 单测里实测到 **`KeePassDatabase.getGroupBy` 会返回 null，即使谓词对根组恒真**
     * 且该组确实在 `content.group.groups` 里（同一份数据上 `content.group.groups.any {...}`
     * 是 true，而 `getGroupBy { uuid == 那个 uuid }` 是 false）。
     * 上游源码看着没问题（`if (predicate(root)) root else findChildGroup(...)`），
     * 但**行为与源码不符的第三方 API 不能拿来做数据安全判断** ——
     * 用它的后果是"分组找不到 ⇒ 静默落到根组"，正是本守卫要防的那件事。
     * ⇒ 自己走一遍树：逻辑只有几行，且**确定性**由我们掌握。
     */
    private fun existingGroupUuid(database: KeePassDatabase, folderId: String?): UUID? {
        val uuid = groupUuidOf(folderId) ?: return null
        return uuid.takeIf { candidate -> database.content.group.containsGroup(candidate) }
    }

    /** 深度优先找分组（含根组自身）。 */
    private fun Group.containsGroup(target: UUID): Boolean {
        if (uuid == target) return true
        return groups.any { it.containsGroup(target) }
    }

    /** 深度优先取分组**对象**（含根组自身）；找不到返回 null。理由同 [existingGroupUuid]。 */
    private fun Group.findGroup(target: UUID): Group? {
        if (uuid == target) return this
        return groups.firstNotNullOfOrNull { it.findGroup(target) }
    }

    /** 子孙分组数量（不含自身）。 */
    private fun Group.countDescendantGroups(): Int = groups.sumOf { 1 + it.countDescendantGroups() }

    /** 整棵子树的条目总数（含所有子组里的）。 */
    private fun Group.countEntriesInSubtree(): Int = entries.size + groups.sumOf { it.countEntriesInSubtree() }
}

/** 与 [folderIdOf] 同源（改一处要改两处 —— 两个函数放在同一个文件里就是为了这个）。 */
internal fun groupUuidOf(folderId: String?): UUID? =
    folderId?.removePrefix(FOLDER_ID_PREFIX)?.let { runCatching { UUID.fromString(it) }.getOrNull() }

/** 与 [itemIdOf] 同源。 */
internal fun entryUuidOf(itemId: String): UUID? =
    itemId.removePrefix(ENTRY_ID_PREFIX).let { runCatching { UUID.fromString(it) }.getOrNull() }

private const val TAG = "VaultixKdbxWrite"
private const val FOLDER_ID_PREFIX = "kdbx-group:"
private const val ENTRY_ID_PREFIX = "kdbx-entry:"
private const val HEX_RADIX = 16
