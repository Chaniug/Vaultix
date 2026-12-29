/*
 * Vaultix — data:repository
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 *
 * ---------------------------------------------------------------------------
 * 溯源声明（GPL-3.0 合规）
 * JSON 侧的加解密形状由 data:bitwarden 的 `export/BitwardenExportFacade`
 * （对齐 bitwarden/sdk-internal → bitwarden-exporters）承担；KDBX 侧的编码 /
 * 解码由 data:kdbx 的 [Kdbx] 门面（kotpass）承担。本实现只做**编排**：
 *   正向：BW JSON →（facade.parse）领域模型 →（Kdbx.buildFromItems）kdbx 字节；
 *   反向：kdbx 字节 →（Kdbx.readForConversion）领域模型 →（facade.export）加密 JSON。
 * 落盘 / 读盘一律在 app 层经 SAF 完成，本类不碰文件系统（对齐 Docs/09）。
 * ---------------------------------------------------------------------------
 */
package io.vaultix.data.repository

import io.vaultix.crypto.di.CryptoDispatcher
import io.vaultix.data.bitwarden.export.BitwardenExportFacade
import io.vaultix.data.bitwarden.export.BitwardenImportException
import io.vaultix.data.kdbx.Kdbx
import io.vaultix.data.kdbx.KdbxFailure
import io.vaultix.data.kdbx.KdbxOpenError
import io.vaultix.data.kdbx.KdbxWriteFailure
import io.vaultix.domain.ConversionOutput
import io.vaultix.domain.ConversionStats
import io.vaultix.domain.JsonImportPreview
import io.vaultix.domain.VaultConverterRepository
import io.vaultix.domain.VaultConversionException
import io.vaultix.model.VaultFolder
import io.vaultix.model.VaultItem
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 格式转换编排（W5 · JSON⇄KDBX）。
 *
 * ## 两个方向的对称性（2026-11-01 补齐）
 *
 * | 方向 | 文件夹 | id / 类型 | 载荷 |
 * |---|---|---|---|
 * | JSON → KDBX | **分组**：按名字里的 `/` 逐级建（对齐 KeePassXC） | `VPX_BW_ID` / `VPX_BW_TYPE` 旁路 | 全写 `VPX_*` |
 * | KDBX → JSON | 分组 → folders（id 重映射为 UUID） | 取 `VPX_BW_ID`，无则裸 uuid | 同上，读侧原样读回 |
 *
 * 载荷 = 银行卡 / 身份信息 / SSH 密钥 / 密码历史 / 二次验证。
 *
 * ⚠️ 2026-10-31 之前正向是「平铺丢文件夹 + 卡/身份/SSH 只剩标题备注」——
 *    用户明确要求对齐 KeePassXC 的无损转换，故两侧一起补齐。改动必须成对：
 *    **只补写侧 = 数据进了文件但读不回来（静默丢）；只补读侧 = 读不到任何东西。**
 */
@Singleton
class VaultConverterRepositoryImpl @Inject constructor(
    private val facade: BitwardenExportFacade,
    @CryptoDispatcher private val cryptoDispatcher: CoroutineDispatcher,
) : VaultConverterRepository {

    override suspend fun previewJsonImport(
        fileContent: String,
        filePassword: String,
    ): JsonImportPreview = withContext(cryptoDispatcher) {
        val parsed = try {
            facade.parse(fileContent, filePassword)
        } catch (error: BitwardenImportException) {
            throw error.toConversionException()
        }
        JsonImportPreview(
            folders = parsed.folders,
            items = parsed.items,
            stats = statsOf(parsed.items, skippedCount = parsed.skippedCount),
        )
    }

    override suspend fun convertJsonToKdbx(
        preview: JsonImportPreview,
        outputPassword: String,
        databaseName: String,
    ): ConversionOutput = withContext(cryptoDispatcher) {
        // 注意：这里**不再解析 JSON** —— 解密发生在 preview 阶段，文件密码那时已弃。
        // 重新解析就要把文件密码再留到转换，违背"用完即弃"（Docs/09）。
        // 文件夹随 preview 一起带过来（2026-11-01）：层级要在这里映射成 KDBX 分组。
        val bytes = Kdbx.buildFromItems(
            name = databaseName,
            password = outputPassword,
            items = preview.items,
            folders = preview.folders,
        ).getOrElse { error -> throw error.toConversionException() }
        ConversionOutput(bytes = bytes, stats = statsOf(preview.items))
    }

    override suspend fun convertKdbxToJson(
        fileBytes: ByteArray,
        filePassword: String,
        exportPassword: String,
    ): ConversionOutput = withContext(cryptoDispatcher) {
        val content = Kdbx.readForConversion(fileBytes, filePassword)
            .getOrElse { error -> throw error.toConversionException() }
        // ★ id 重映射（不是可选优化）：KDBX 侧的 folder id 是 `kdbx-group:<uuid>`、
        //   item id 是 `kdbx-entry:<uuid>`（KdbxMappedContent 的前缀约定），而
        //   Bitwarden 官方导入器要求 id 是**合法 UUID 形态**（BitwardenExportFolder.id
        //   的注释：非 UUID 在反序列化阶段直接报错）⇒ 不过这一关，产出的 JSON
        //   官方客户端根本读不进去。条目侧 id 已由 KdbxConversionEngine 还原成
        //   裸 UUID / VPX_BW_ID，这里只处理文件夹。
        val (folders, folderIdRemap) = remapFolderIds(content.folders)
        val items = content.items.map { item ->
            item.copy(folderId = item.folderId?.let { folderIdRemap[it] ?: it })
        }
        val json = facade.export(folders = folders, items = items, exportPassword = exportPassword)
        // KDBX→Bitwarden：标签是已知有损项（官方暂无 tags 字段），在统计里显式登记、预览页提示。
        ConversionOutput(
            bytes = json.toByteArray(Charsets.UTF_8),
            stats = statsOf(items, tagLossCount = items.count { it.tags.isNotEmpty() }),
        )
    }

    // ------------------------------------------------------------------ 计数

    /**
     * 转换计数（预览与产物共用一套口径）。
     *
     * ⚠️ `typeDegradedCount` 现在恒为 0（2026-11-01）。它此前统计「卡片 / 身份 /
     *    SSH 三类转过去只剩标题与备注」的条目数 —— 那三类的载荷现在已经写进
     *    `VPX_CARD_*` / `VPX_IDENTITY_*` / `VPX_SSH_*` 并能在读侧原样读回，
     *    **已无降级**。保留这个字段是为了 UI/统计模型的兼容（改签名会牵动
     *    `ConversionStats` 与两个 ViewModel 的测试），但语义改成"**仍**有降级
     *    的条目数"，当前没有这类条目 ⇒ 恒 0。将来若出现新的降级（如附件），
     *    在这里把它算进来即可，UI 文案无需改。
     */
    private fun statsOf(
        items: List<VaultItem>,
        skippedCount: Int = 0,
        /** 仅 KDBX→Bitwarden 传：Bitwarden 无原生标签，带标签条目必丢（有损须显式告知）。 */
        tagLossCount: Int = 0,
    ): ConversionStats =
        ConversionStats(
            itemCount = items.size,
            totpCount = items.count { !it.totp.isNullOrBlank() },
            passkeyCount = items.sumOf { it.fido2Credentials.size },
            skippedCount = skippedCount,
            typeDegradedCount = 0,
            tagLossCount = tagLossCount,
        )

    // ------------------------------------------------------------------ id 重映射

    /**
     * `kdbx-group:<uuid>` → 全新 UUID（BW JSON 的合法 id 形态）。
     *
     * @return 重映射后的文件夹列表 + 「旧 id → 新 id」对照（条目侧要用）。
     *
     * ⚠️ `internal` 而不是 private：这是"产出合法性"的关键一跳（BW 官方导入器
     *    对非 UUID id 直接报错），值得被单测直接钉住。
     */
    internal fun remapFolderIds(folders: List<VaultFolder>): Pair<List<VaultFolder>, Map<String, String>> {
        val remap = folders.associate { it.id to UUID.randomUUID().toString() }
        return folders.map { it.copy(id = remap.getValue(it.id)) } to remap
    }

    // ------------------------------------------------------------------ 异常翻译

    /**
     * data 层异常 → [VaultConversionException]（domain 不引 data 类型，同
     * `VaultExportRepositoryImpl.parseEncryptedJson` 的分层理由）。
     *
     * ⚠️ 两类"密码错"必须合成一个 [VaultConversionException.WrongPassword]：
     *   JSON 文件密码与 KDBX 主密码在 UI 上是两个不同的输入框，但失败时用户
     *   看到的应该是"这个密码不对"并指向**当前正在填的那个框** —— 由 UI 层
     *   根据所在分区给文案，域层只负责归类。
     */
    private fun Throwable.toConversionException(): VaultConversionException = when (this) {
        is VaultConversionException -> this
        is BitwardenImportException -> when (this) {
            is BitwardenImportException.WrongPassword -> VaultConversionException.WrongPassword()
            is BitwardenImportException.UnsupportedKdf -> VaultConversionException.UnsupportedKdf()
            else -> VaultConversionException.MalformedJson()
        }
        is KdbxWriteFailure.RoundTripFailed -> VaultConversionException.WriteCheckFailed(
            result.mismatches.joinToString("；"),
        )
        is KdbxFailure -> fromKdbxFailure()
        else -> VaultConversionException.Generic(message.orEmpty())
    }

    /**
     * [KdbxFailure] 的分支翻译（从 [toConversionException] 拆出：合在一起的圈复杂度
     * 超了 detekt 阈值 14，而两组分支各自都是完整语义单元，拆开更可读）。
     */
    private fun KdbxFailure.fromKdbxFailure(): VaultConversionException =
        when (val error = this.error) {
            is KdbxOpenError.NotKdbxFile -> VaultConversionException.NotKdbxFile()
            // 空文件归到「不是 KDBX 格式」这一档（转换路径里没有"重建"这个动作，
            // 用户能做的只有换一个文件）—— 但它必须**显式列出来**，否则会掉进
            // 下面的 `else` 变成一条带原始 message 的 Generic，反而更含糊。
            is KdbxOpenError.EmptyFile -> VaultConversionException.NotKdbxFile()
            is KdbxOpenError.ResourceLimitExceeded -> VaultConversionException.Generic(error.guidance)
            is KdbxOpenError.UnsupportedVersion -> VaultConversionException.UnsupportedKdbxVersion(error.version)
            is KdbxOpenError.InvalidCredentials -> VaultConversionException.WrongPassword()
            is KdbxOpenError.Unknown -> VaultConversionException.Generic(error.detail)
            is KdbxOpenError.SourceUnavailable -> VaultConversionException.Generic(error.detail)
            // NotUnlocked / RemoteCredentialsMismatch：转换路径没有"已解锁库"概念，
            // 真出现即编程错误，连同 message 一起归入 Generic 便于定位。
            else -> VaultConversionException.Generic(this.message.orEmpty())
        }
}
