/*
 * Vaultix — data:kdbx
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 *
 * ---------------------------------------------------------------------------
 * KDBX 库的**写回**（M2 阶段 B）。
 *
 * ## 与只读阶段的关系
 *
 * 阶段 A 只做「读成领域模型」；写回要做的是把**内存里的 `KeePassDatabase`**
 * （会话持有的那一份，可能已被改动）重新编码成 `.kdbx` 字节。
 *
 * ⇒ **不经领域模型往返**。这一点是关键：真正的写回只能是
 *   「改内存里的 `KeePassDatabase` → `encode`」，
 *   若走「领域模型 → 重建库」则必然丢掉所有未映射的东西
 *   （`KPEX_*`、未知自定义字段、附件、历史记录、自定义图标……）。
 *   本文件只负责**编码**这一步；「怎么改」由调用方对 `KeePassDatabase` 施加。
 *
 * ## 保真（`8.3-M2KDBX.md` 的铁律）
 *
 * 「插件字段（`KPEX_*`）与不认识的自定义字段一律原样保留」——
 * 已实测（`RoundTripTest`）：kotpass 的 `CustomData` 是 `Map<String, CustomDataValue>`，
 * **任意 key 都会往返保真**；条目自定义字段同理（`EntryFields` 也是 Map）。
 *
 * ⚠️ **但未知的 XML 顶层标签会被静默丢弃** —— kotpass 的 `Entry`/`Group` 解析是
 *   `when (childNode.nodeName) { … }` 且**没有 `else` 分支**。
 *   KDBX 4.1 的标准标签都被覆盖了，但**第三方扩展塞进来的新标签会消失**。
 *   ⇒ 这是 `KdbxFidelityReporter` 要登记的东西，**不能让"丢字段"是静默的**。
 * ---------------------------------------------------------------------------
 */
package io.vaultix.data.kdbx

import app.keemobile.kotpass.database.KeePassDatabase
import app.keemobile.kotpass.database.encode
import io.vaultix.model.VaultCard
import io.vaultix.model.VaultCustomField
import io.vaultix.model.VaultFido2Credential
import io.vaultix.model.VaultIdentity
import io.vaultix.model.VaultPasswordHistoryEntry
import io.vaultix.model.VaultSecureNote
import io.vaultix.model.VaultSshKey
import io.vaultix.model.VaultUri
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.UUID

/**
 * 把 [database] 编码成 KDBX 字节。
 *
 * 直接复用 [KDBX_CIPHER_PROVIDERS]（与解码同一个装配）——
 * **编解码两侧的密码套件必须一致**，否则会出现「自己写的库自己打不开」
 * （或更糟：用了默认套件写出一个丢失 Twofish 支持的文件）。
 *
 * ⚠️ `encode` 内部会先 `regenerateVectors(random, cipherProviders)`
 *   **重新生成 IV / 变换种子 / 加密随机流** ⇒ 同样的库编码两次字节必然不同。
 *   这是正确行为（每次写都换随机数），但意味着**不能用"字节相等"判断"内容没变"**，
 *   要比对的是**解码后的内容**（见 [KdbxRoundTrip]）。
 *
 *   🔴 **推论（#185）：内容哈希会随每次编码漂移，绝对不能拿来当基线。**
 *   详见 [contentFingerprint] 的说明 —— 那里有两个真实踩过的坑。
 *
 * @return 完整的 `.kdbx` 文件字节。
 */
internal object KdbxEncoder {

    /**
     * 编码并**把这一遍 KDF 的结果送进派生密钥缓存**（#248）。
     *
     * ## 为什么现在必须显式传 kdfProvider
     *
     * 早先这里写的是「其余参数用 kotpass 默认值，显式传反而会引入两处装配漂移」——
     * 那条判断在**只读**时代成立，接了缓存之后就不成立了：
     *
     * - `encode` 内部 `regenerateVectors` 换掉 KDF 种子 → `KeyTransform.transformedKey`
     *   跑一遍 Argon2（真机 ≈30 秒）；
     * - 紧接着 `KdbxRoundTrip.verifyEncoded` 解码这份**新字节**时，
     *   `providerFor(bytes)` 查不到条目 ⇒ 又跑一遍（再 30 秒）。
     *   ⇒ 一次保存 = 60 秒，用户体感就是「点完覆盖卡在页面不动」。
     *
     * 传进去的 `CapturedKdf` 委托给 `BaseKdfProvider.INSTANCE`
     * （**正是 kotpass `encode$default` 的缺省值**，已用 javap 核对），
     * 所以加密行为一字未改，只是把派生结果记下来；产完字节立刻
     * `commitCaptured` 按新字节写入缓存，往返自检与下次打开（含冷启动）都直接命中。
     *
     * ⚠️ 捕获错了**不会**写坏库：`verifyEncoded` 会用这份缓存去解自己刚写的字节，
     *   密钥不对就解不开 ⇒ `isSafeToWrite = false`，一个字节都不会落盘。
     */
    fun encode(database: KeePassDatabase, bridge: KdbxDerivedKeyBridge? = null): ByteArray {
        val out = ByteArrayOutputStream()
        if (bridge != null) {
            database.encode(
                outputStream = out,
                cipherProviders = KDBX_CIPHER_PROVIDERS,
                kdfProvider = bridge.providerForEncode(),
            )
            val encoded = out.toByteArray()
            bridge.commitEncoded(encoded)
            return encoded
        }
        val capture = KdbxTransformKeyCache.captureProvider()
        database.encode(
            outputStream = out,
            cipherProviders = KDBX_CIPHER_PROVIDERS,
            kdfProvider = capture,
        )
        val bytes = out.toByteArray()
        KdbxTransformKeyCache.commitCaptured(capture, bytes)
        return bytes
    }

    /**
     * **内容指纹**：对库的**明文映射内容**做 SHA-256，而不是对编码后的字节。
     *
     * ## 为什么不能直接哈希 [encode] 的结果（两个真实踩过的坑，2026-10-25 · #185）
     *
     * 1. **编码不确定**：见类头 —— 每次 `encode` 都重派生内容密钥、重生成 IV / 随机流，
     *    同一份库编两次字节不同 ⇒ 拿它当"内容有没有变"的判据，**所有库永远算"变过"**。
     * 2. **编码太贵**：一次 `encode` 与一次解锁（KDF）同级。为了"比一下指纹"再编码一遍，
     *    等于每次保存多付数百毫秒 —— 这种代价迟早被人关掉，而它关掉的那一刻
     *    防线就没了（与 `verifyWrite` 那套"太贵所以被跳过"是同一类教训）。
     *
     * ## 为什么可以用 [KdbxMappedContent]
     *
     * 它是**读路径的唯一出口**（`contentOf` 也给这一份），来自会话里那个库的当前内容：
     * 内容没变 ⇒ 映射没变 ⇒ 指纹不变；内容变了 ⇒ 几乎必然不同。
     * 这与 `KdbxRoundTrip` 的取舍一致 —— 那个类比对的就是解码后的内容，
     * 因为"字节相等"在 KDBX 里根本不成立。
     *
     * ## 🔴 为什么**不**把 `updatedAt` 算进去（第三个坑，实测踩到）
     *
     * 首次实现把 `updatedAt` 一起喂进摘要，结果**连"同一份内容编两次"都对不上**：
     * 远端那份是别的设备重编码的，它的 `<Times>` 与本地完全是两回事 ——
     * 于是"远端只是重新编码、内容一模一样"会被判成"内容变了"，
     * 本该省掉的一次「请先同步」照样弹出来（防线变成纯噪音）。
     *
     * 更要命的是**它挡不住真正的危险**：覆盖远端丢失的是"别人改的字段值"，
     * 而字段值已经逐字进了摘要；时间戳就算对不上，也不会让你丢一条密码。
     * ⇒ 取舍很清楚：**宁可在时间戳上宽一点，也不能在字段值上漏一点。**
     *
     * @return 十六进制指纹；**同一进程内可比**，不承诺跨版本稳定（升级后应视为"没记录"）。
     */
    fun contentFingerprint(content: KdbxMappedContent): String {
        val digest = MessageDigest.getInstance("SHA-256")
        // ⚠️ 必须把**回收站子树**一起算进去：在回收站里删/恢复也不会改动 [items]，
        //    漏掉它就会出现"内容其实变了、指纹却没变"的假阴性 —— 而假阴性在这里的
        //    直接后果是**放过一次可能覆盖远端改动的写入**（比假阳性危险得多）。
        val living = content.items.asSequence().map { it to false }
        val trashed = content.trashItems.asSequence().map { it.item to true }
        (living + trashed).forEach { (item, inTrash) ->
            digest.update(if (inTrash) TRASHED_MARK else LIVING_MARK)
            update(digest, item.id, item.title, item.username, item.password, item.notes)
            // ⚠️ 这里**刻意不 digest `updatedAt`**：见 KDoc「为什么不把 updatedAt 算进去」。
            digest.update(item.type.name.toByteArray(Charsets.UTF_8))
            digest.update(item.folderId.orEmpty().toByteArray(Charsets.UTF_8))
            digest.update(if (item.favorite) FAVORITE_MARK else NOT_FAVORITE_MARK)
            digest.update(item.reprompt.name.toByteArray(Charsets.UTF_8))
            fingerprintUris(digest, item.uris)
            digest.update(item.totp.orEmpty().toByteArray(Charsets.UTF_8))
            fingerprintFido2(digest, item.fido2Credentials)
            fingerprintCard(digest, item.card)
            fingerprintSshKey(digest, item.sshKey)
            fingerprintIdentity(digest, item.identity)
            fingerprintCustomFields(digest, item.customFields)
            // 标签（2026-12-23）：漏掉会让「只改标签」在同步对账里被误判成内容没变
            // （`adoptBaselineIfMatches` 返回 true ⇒ 直接记 IN_SYNC、跳过上传），
            // 真机表现是手机加了标签后电脑 KeePassXC 永远看不到，而提示已同步。
            fingerprintTags(digest, item.tags)
            fingerprintSecureNote(digest, item.secureNote)
            fingerprintPasswordHistory(digest, item.passwordHistory)
        }
        content.folders.forEach { folder ->
            digest.update(folder.id.toByteArray(Charsets.UTF_8))
            digest.update(folder.name.toByteArray(Charsets.UTF_8))
        }
        // ★ 分组树（#235）：光算 [content.folders] 不够 —— 见 [fingerprintGroupTree] 的 KDoc。
        fingerprintGroupTree(digest, content.groupPaths, content.rootGroupUuid)
        digest.update(content.recycleBinCount.toString().toByteArray(Charsets.UTF_8))
        // 附件的"有哪些、叫什么"也是内容：远端新增/删掉一个附件同样是内容变化。
        // 按 hash 排序消除 Map 迭代顺序带来的不确定性（HashMap 顺序不保证稳定，
        // 若直接按 entrySet 迭代，同一份内容可能算出不同指纹 = 假阳性）。
        content.binaryNames.entries
            .sortedBy { it.key }
            .forEach { (hash, name) -> update(digest, hash, name) }
        return digest.digest().joinToString(separator = "") { byte -> "%02x".format(byte) }
    }

    /**
     * 逐串喂入摘要，并在**每个字段之间**插入分隔符。
     *
     * ## 为什么必须有分隔符（无分隔符的摘要拼接是可构造的碰撞）
     *
     * 若直接连续 `digest.update("ab"); digest.update("c")` 与 `"a" + "bc"`，
     * 字节流完全一样 ⇒ 两份**不同内容**算出同一个指纹 ⇒ 假阴性 ⇒ 放过一次覆盖。
     * 这在真实数据上不是理论问题：标题 `"ab"` + 用户名 `"c"` 与标题 `"a"` + 用户名 `"bc"`
     * 都是普通用户打得出来的组合。
     *
     * 用 `0x00`（不可能出现在这些字符串里 —— 它们来自 JSON/XML 解析，NUL 会被拒绝或转义）
     * 作为域分隔，并**在每次 update 前后都写**，形成 `值值` 的形式。
     */
    private fun update(digest: MessageDigest, vararg values: String) {
        values.forEach { value ->
            digest.update(FIELD_SEPARATOR)
            digest.update(value.toByteArray(Charsets.UTF_8))
        }
    }

    /**
     * ★ 分组树的指纹（#235）。
     *
     * ## 只哈希 `content.folders` 为什么不够
     *
     * 那份列表由 `KdbxItemMapper.walk` **递归遍历**生成，于是：
     * - 它带着"遍历顺序"，却**不带父子关系**。把子组 A 从"父 P 下"挪到"父 Q 下"，
     *   路径字符串会变（`P/A` → `Q/A`）⇒ 能看出来 ✅；
     * - 但**同一个父组下的顺序**（`[A, B]` → `[B, A]`）在 `folders` 里看不出来 ——
     *   两条记录的 `id` / `name` 都没变，只是顺序不同 ⇒ 指纹不变 ⇒ **假阴性**；
     * - 更糟的是"**把分组整体上移一层**"：`["A", "A/B"]` → `["A/B"]` 时，
     *   `A/B` 的路径从 `A/B` 变成 `B` —— 这个会变 ✅。但 `["A"]` → `["A"]`（名字没变、
     *   却在树里换了位置）这种，**路径字符串相同** ⇒ 完全看不出来 ❌。
     *
     * ⇒ 指纹必须直接算"**树**"：每个节点的 `uuid` + **完整路径**
     *   （路径里含所有祖先的名字，所以祖先改名也会被捕获）。
     *
     * ## ⚠️ 能捕获什么、捕获不了什么（如实写清，别夸大）
     *
     * | 变化 | 捕获？ | 为什么 |
     * |---|---|---|
     * | 新建 / 删除分组 | ✅ | 路径集合变了 |
     * | 分组改名 | ✅ | 路径里含名字 |
     * | 分组换父级 | ✅ | 完整路径变了 |
     * | **同父下重新排序** | ❌ | 路径集合完全相同 |
     *
     * 排序捕获不了是**有意的取舍**：`groupPaths` 里没有"同级第几个"这个信息，
     * 硬从遍历顺序里推一个 index 出来，会在子树存在时算错（遍历顺序 ≠ 同级顺序），
     * 那比"漏报"更糟 —— 它会产生**假阳性**，每次同步都报"远端变了"。
     * ⇒ 排序变化交给**写回基线**那条更精确的路去兜（#185 的 `baselineAligned`：
     *   改完能对得上就推进基线，对不上就停下），**不**靠指纹猜。
     *
     * ## 为什么按 uuid 排序遍历
     *
     * `groupPaths` 是 `Map`，迭代顺序不可依赖；key（uuid）唯一 ⇒ 排序只决定"先喂谁"，
     * 不改变"每个元素是什么"。**这里排序的是 map 的遍历顺序，不是树的结构顺序** ——
     * 两者别混。
     */
    private fun fingerprintGroupTree(
        digest: MessageDigest,
        groupPaths: Map<UUID, String>,
        rootGroupUuid: UUID?,
    ) {
        // ★ 跳过根分组：它的 uuid 由引擎**随机生成**（见 `KdbxMappedContent.rootGroupUuid`），
        //   算进去会让"同一份内容建两次"的库指纹不同 ⇒ 写回基线每次保存都误判"内容过期"。
        //   ⚠️ 这个错法在本函数单测里**看不出来**：单测用的是同一份 `groupPaths`。
        //      它是被 `KdbxWriteBaselineTest`（跨两次建库）抓出来的（2026-11-03 实测）。
        val nodes = groupPaths.filterKeys { it != rootGroupUuid }
        digest.update(nodes.size.toString().toByteArray(Charsets.UTF_8))
        nodes.entries
            .sortedBy { it.key.toString() }
            .forEach { (uuid, path) -> update(digest, uuid.toString(), path) }
    }

    /** 网址：`uri` + 匹配规则。规则不同 = 填充行为不同，必须算内容。 */
    private fun fingerprintUris(digest: MessageDigest, uris: List<VaultUri>) {
        digest.update(uris.size.toString().toByteArray(Charsets.UTF_8))
        uris.forEach { uri ->
            update(digest, uri.uri, uri.match?.name.orEmpty())
        }
    }

    /** 通行密钥：全字段（凭证 id / RP / 用户名 / 公私钥 / 算法…）—— 少一个就可能漏掉一次改密钥。 */
    private fun fingerprintFido2(digest: MessageDigest, items: List<VaultFido2Credential>) {
        digest.update(items.size.toString().toByteArray(Charsets.UTF_8))
        items.forEach { c ->
            update(
                digest,
                c.credentialId,
                c.rpId,
                c.rpName,
                c.userName,
                c.userDisplayName,
                c.userHandle.orEmpty(),
                c.keyAlgorithm.orEmpty(),
                c.creationDate.orEmpty(),
                c.keyType.orEmpty(),
                c.keyCurve.orEmpty(),
                c.keyValue.orEmpty(),
            )
        }
    }

    private fun fingerprintCard(digest: MessageDigest, card: VaultCard?) {
        digest.update(if (card == null) ABSENT_MARK else PRESENT_MARK)
        card ?: return
        update(
            digest,
            card.cardholderName,
            card.brand,
            card.number,
            card.expMonth,
            card.expYear,
            card.code,
        )
    }

    private fun fingerprintSshKey(digest: MessageDigest, sshKey: VaultSshKey?) {
        digest.update(if (sshKey == null) ABSENT_MARK else PRESENT_MARK)
        sshKey ?: return
        update(digest, sshKey.privateKey, sshKey.publicKey, sshKey.keyFingerprint)
    }

    private fun fingerprintIdentity(digest: MessageDigest, identity: VaultIdentity?) {
        digest.update(if (identity == null) ABSENT_MARK else PRESENT_MARK)
        identity ?: return
        // `toString()` 会按**声明顺序**枚举全部字段 —— 这正是我们要的"全字段"语义，
        // 且将来给 VaultIdentity 加字段时这里自动跟上（不会像手写列表那样漏）。
        update(digest, identity.toString())
    }

    private fun fingerprintCustomFields(digest: MessageDigest, fields: List<VaultCustomField>) {
        digest.update(fields.size.toString().toByteArray(Charsets.UTF_8))
        fields.forEach { field ->
            update(
                digest,
                field.name,
                field.value,
                field.type.name,
                field.linkedId?.toString().orEmpty(),
            )
        }
    }

    /** 标签（2026-12-23）：数量 + 逐项（`update` 自带分隔符，避免拼接碰撞）。 */
    private fun fingerprintTags(digest: MessageDigest, tags: List<String>) {
        update(digest, tags.size.toString())
        tags.forEach { tag -> update(digest, tag) }
    }

    private fun fingerprintSecureNote(digest: MessageDigest, note: VaultSecureNote?) {
        digest.update(if (note == null) ABSENT_MARK else PRESENT_MARK)
        note ?: return
        digest.update(note.type.toString().toByteArray(Charsets.UTF_8))
    }

    private fun fingerprintPasswordHistory(
        digest: MessageDigest,
        history: List<VaultPasswordHistoryEntry>,
    ) {
        digest.update(history.size.toString().toByteArray(Charsets.UTF_8))
        history.forEach { entry ->
            update(digest, entry.password, entry.lastUsedAt?.toString().orEmpty())
        }
    }

    /** 在用 / 回收站标记：同一条目从"在用"挪进回收站，指纹也必须跟着变。 */
    private const val LIVING_MARK = 0.toByte()
    private const val TRASHED_MARK = 1.toByte()

    /** 可选段存在性标记（card / sshKey / identity / secureNote 为 null 时也要参与摘要）。 */
    private const val ABSENT_MARK = 0.toByte()
    private const val PRESENT_MARK = 1.toByte()

    /** 收藏标记。 */
    private const val NOT_FAVORITE_MARK = 0.toByte()
    private const val FAVORITE_MARK = 1.toByte()

    /**
     * 字段分隔符。
     *
     * ⚠️ 不是可选项：无分隔符的连续 `update` 让「标题 ab + 用户名 c」与
     * 「标题 a + 用户名 bc」字节流相同 ⇒ 不同内容同指纹 ⇒ 假阴性。见 [update]。
     */
    private const val FIELD_SEPARATOR = 0.toByte()
}
