/*
 * Vaultix — data:kdbx
 * Copyright (C) 2026 Vaultix contributors
 *
 * 通行密钥**写回**（W2 · JSON⇄KDBX 无损互转）单元测试。
 * 既有 `KdbxPasskeyCodecTest` 只覆盖读方向（阶段 A），本文件钉死写方向四条：
 *   ① 字段集 10 键（与 bw2keepass 并集）
 *   ② 多凭证 `_n` 后缀（此前只读得出第一条 = 丢凭证）
 *   ③ credentialId 的 base64url 落库 + 读侧原样保留（#293：不再回转标准 base64）
 *   ④ 私钥 PEM **受保护**写入（写明文 = KDBX 被别人打开即泄露私钥）
 *
 * 纯 JVM（kotpass 在 JVM 上可跑），不需要 Android 运行时。
 */
package io.vaultix.data.kdbx

import app.keemobile.kotpass.models.EntryFields
import app.keemobile.kotpass.models.EntryValue
import com.google.common.truth.Truth.assertThat
import io.vaultix.common.WebAuthn
import io.vaultix.model.VaultFido2Credential
import io.vaultix.model.VaultItem
import org.junit.Test

class KdbxPasskeyWritebackTest {

    @Test
    fun `fromCredential emits all ten keys`() {
        // 字段集 = 与 bw2keepass 的并集（施工单 §1.3）。
        // ✅ 2026-11-01 多一个 `VPX_PASSKEY_META`：KPEX_ 那 10 个键里没有
        //    counter / discoverable 的位子（见 KdbxPasskeyCodec.FIELD_META），
        //    不另开私有键就会在往返时把 Bitwarden 的原值改写成 0 / true。
        assertThat(KdbxPasskeyCodec.fromCredential(credential(), 0).keys).containsExactly(
            "KPEX_PASSKEY_USERNAME",
            "KPEX_PASSKEY_PRIVATE_KEY_PEM",
            "KPEX_PASSKEY_CREDENTIAL_ID",
            "KPEX_PASSKEY_USER_HANDLE",
            "KPEX_PASSKEY_RELYING_PARTY",
            "KPEX_PASSKEY_RP_NAME",
            "KPEX_PASSKEY_USER_DISPLAY_NAME",
            "KPEX_PASSKEY_CREATION_DATE",
            "KPEX_PASSKEY_FLAG_BE",
            "KPEX_PASSKEY_FLAG_BS",
            "VPX_PASSKEY_META",
        )
    }

    @Test
    fun `second credential keys carry index suffix`() {
        // 第 0 条不带后缀（兼容既有单凭证文件），第 n 条带 `_n`（对齐 bw2keepass）。
        assertThat(KdbxPasskeyCodec.fromCredential(credential(), 1).keys).containsExactly(
            "KPEX_PASSKEY_USERNAME_1",
            "KPEX_PASSKEY_PRIVATE_KEY_PEM_1",
            "KPEX_PASSKEY_CREDENTIAL_ID_1",
            "KPEX_PASSKEY_USER_HANDLE_1",
            "KPEX_PASSKEY_RELYING_PARTY_1",
            "KPEX_PASSKEY_RP_NAME_1",
            "KPEX_PASSKEY_USER_DISPLAY_NAME_1",
            "KPEX_PASSKEY_CREATION_DATE_1",
            "KPEX_PASSKEY_FLAG_BE_1",
            "KPEX_PASSKEY_FLAG_BS_1",
            "VPX_PASSKEY_META_1",
        )
    }

    @Test
    fun `suffixed names still count as passkey family`() {
        // 否则第 2 条凭证会被当成普通自定义字段 ⇒ 详情页明文展示私钥 PEM。
        assertThat(KdbxPasskeyCodec.isPasskeyFieldName("KPEX_PASSKEY_USERNAME_1")).isTrue()
        assertThat(KdbxPasskeyCodec.isPasskeyFieldName("KPEX_PASSKEY_PRIVATE_KEY_PEM_2")).isTrue()
        assertThat(KdbxPasskeyCodec.isPasskeyFieldName("MyNote")).isFalse()
    }

    @Test
    fun `only key material fields are protected`() {
        assertThat(KdbxPasskeyCodec.isProtectedField("KPEX_PASSKEY_PRIVATE_KEY_PEM")).isTrue()
        assertThat(KdbxPasskeyCodec.isProtectedField("KPEX_PASSKEY_CREDENTIAL_ID")).isTrue()
        assertThat(KdbxPasskeyCodec.isProtectedField("KPEX_PASSKEY_USER_HANDLE_1")).isTrue()
        assertThat(KdbxPasskeyCodec.isProtectedField("KPEX_PASSKEY_USERNAME")).isFalse()
    }

    @Test
    fun `credentialId round trips through base64url`() {
        val written = KdbxPasskeyCodec.fromCredential(credential(), 0)
        // 标准 base64 的 "////" 落库时转成 base64url 的 "____"。
        assertThat(written["KPEX_PASSKEY_CREDENTIAL_ID"]).isEqualTo("____")
        val read = KdbxPasskeyCodec.toCredential(
            KdbxPasskeyCodec.fromFieldMap(written),
            title = "Example",
        )
        // #293：读侧原样保留 KDBX 的 base64url 文本，不再回转成标准 base64 "////"。
        // 断言链路要的是「注册时那份文本」，文本形态由 KDBX 约定决定；字节仍恒等，
        // 故不是丢凭证。再写一次也幂等（base64url 文本原样落库，不二次变形）。
        assertThat(read?.credentialId).isEqualTo("____")
        assertThat(WebAuthn.decodeBase64UrlOrStandard(read!!.credentialId))
            .isEqualTo(WebAuthn.decodeBase64UrlOrStandard(CREDENTIAL_ID_B64))
        assertThat(
            KdbxPasskeyCodec.fromCredential(read, 0)["KPEX_PASSKEY_CREDENTIAL_ID"],
        ).isEqualTo("____")
    }

    @Test
    fun `groupPasskeyFields splits multiple credentials`() {
        val raw = LinkedHashMap<String, String>()
        raw.putAll(KdbxPasskeyCodec.fromCredential(credential(), 0))
        raw.putAll(KdbxPasskeyCodec.fromCredential(secondCredential(), 1))
        val groups = KdbxPasskeyCodec.groupPasskeyFields(raw)
        assertThat(groups).hasSize(2)
        // 组内键名已还原成无后缀的规范名（下标只用于分组，不进字段集）。
        assertThat(groups[0]).containsKey(KdbxPasskeyCodec.FIELD_USERNAME)
        assertThat(groups[1]).containsKey(KdbxPasskeyCodec.FIELD_USERNAME)
        assertThat(groups[0][KdbxPasskeyCodec.FIELD_USERNAME]).isEqualTo("alice@example.com")
        assertThat(groups[1][KdbxPasskeyCodec.FIELD_USERNAME]).isEqualTo("bob@example.com")
    }

    @Test
    fun `applyPasskeys writes private key encrypted`() {
        val result = KdbxItemWriter.applyPasskeys(
            EntryFields.createDefault(),
            itemWith(listOf(credential())),
            null,
        )
        val pem = result[KdbxPasskeyCodec.FIELD_PRIVATE_KEY]
        assertThat(pem).isInstanceOf(EntryValue.Encrypted::class.java)
        assertThat(pem?.content).isEqualTo(PEM)
        // KeePassDX 的空占位标记：表示「这个条目是通行密钥条目」。
        assertThat(result[KdbxPasskeyCodec.FIELD_PASSKEY]?.content).isEqualTo("")
    }

    @Test
    fun `applyPasskeys writes every credential with its own suffix`() {
        val result = KdbxItemWriter.applyPasskeys(
            EntryFields.createDefault(),
            itemWith(listOf(credential(), secondCredential())),
            null,
        )
        assertThat(result["KPEX_PASSKEY_USERNAME"]?.content).isEqualTo("alice@example.com")
        assertThat(result["KPEX_PASSKEY_USERNAME_1"]?.content).isEqualTo("bob@example.com")
    }

    @Test
    fun `applyPasskeys removes a credential that disappeared`() {
        val before = itemWith(listOf(credential(), secondCredential()))
        val after = itemWith(listOf(credential()))
        val existing = KdbxItemWriter.applyPasskeys(EntryFields.createDefault(), before, null)
        val result = KdbxItemWriter.applyPasskeys(existing, after, before)
        assertThat(result["KPEX_PASSKEY_USERNAME"]).isNotNull()
        assertThat(result["KPEX_PASSKEY_USERNAME_1"]).isNull()
    }

    /**
     * #284 契约：写入侧造出**完整**凭证（含 userHandle）时，KDBX 往返不丢。
     *
     * 管理页 `SavePasskeyDialog` 手工录入现在由 `WebAuthn.randomUserHandle()` 兜底，
     * 正是为了让这条链路成立；本用例把「读侧为什么要那个字段」固化成测试。
     */
    @Test
    fun `credential with userHandle survives KDBX round trip`() {
        val manual = credential().copy(userHandle = "Z2VuZXJhdGVkLXVzZXItaGFuZGxl")
        val written = KdbxPasskeyCodec.fromCredential(manual, 0)
        assertThat(written).containsKey(KdbxPasskeyCodec.FIELD_USER_HANDLE)
        val read = KdbxPasskeyCodec.toCredential(
            KdbxPasskeyCodec.fromFieldMap(written),
            title = "Example",
        )
        assertThat(read).isNotNull()
        assertThat(read!!.userHandle).isEqualTo(manual.userHandle)
        assertThat(read.userName).isEqualTo("alice@example.com")
    }

    /**
     * #284 反例（**故意钉住失败形态**）：写入侧漏带 userHandle 时，
     * `fromCredential` 不写该键，`toCredential` 必然返回 null。
     *
     * 这就是「手工录入保存成功、重开 KDBX 库后通行密钥静默消失」的根因。
     * 别把这条断言当成待修 bug 去"放宽 toCredential"—— 缺字段的凭证在
     * 断言流程里本就是半截数据，正确做法是让**写入侧**产出完整凭证。
     */
    @Test
    fun `missing userHandle is silently dropped on KDBX read`() {
        val incomplete = credential().copy(userHandle = null)
        val written = KdbxPasskeyCodec.fromCredential(incomplete, 0)
        assertThat(written).doesNotContainKey(KdbxPasskeyCodec.FIELD_USER_HANDLE)
        assertThat(
            KdbxPasskeyCodec.toCredential(KdbxPasskeyCodec.fromFieldMap(written)),
        ).isNull()
    }

    // ------------------------------------------------------------ A1 · BE/BS 落库值

    /**
     * A1（2026-12-04）：KeePass 生态约定 `KPEX_PASSKEY_FLAG_BE/BS` 写 `1`/`0`。
     *
     * 写 Kotlin 布尔字面量 `true`/`false` 是 `next-steps.md` 已登记的互操作硬 bug：
     * KeePassXC / KeePassDX 读到非规范值，可能当成"未设置"或解析失败。
     */
    @Test
    fun `flag BE BS are written as one and zero not booleans`() {
        val on = KdbxPasskeyCodec.fromCredential(credential(), 0)
        assertThat(on[KdbxPasskeyCodec.FIELD_FLAG_BE]).isEqualTo("1")
        assertThat(on[KdbxPasskeyCodec.FIELD_FLAG_BS]).isEqualTo("1")

        val off = KdbxPasskeyCodec.fromCredential(
            credential(), index = 0, backupEligible = false, backedUp = false,
        )
        assertThat(off[KdbxPasskeyCodec.FIELD_FLAG_BE]).isEqualTo("0")
        assertThat(off[KdbxPasskeyCodec.FIELD_FLAG_BS]).isEqualTo("0")
    }

    /** 老库（Vaultix 自己写过的 true/false）与第三方 yes/no 都必须照常读 —— A1 不许退化读侧。 */
    @Test
    fun `flag reading stays backward compatible`() {
        fun flags(be: String, bs: String) = KdbxPasskeyCodec.fromFieldMap(
            mapOf(
                KdbxPasskeyCodec.FIELD_FLAG_BE to be,
                KdbxPasskeyCodec.FIELD_FLAG_BS to bs,
            ),
        )

        assertThat(KdbxPasskeyCodec.isBackupEligible(flags("1", "0"))).isTrue()
        assertThat(KdbxPasskeyCodec.isBackedUp(flags("1", "0"))).isFalse()
        assertThat(KdbxPasskeyCodec.isBackupEligible(flags("true", "false"))).isTrue()
        assertThat(KdbxPasskeyCodec.isBackedUp(flags("true", "false"))).isFalse()
        assertThat(KdbxPasskeyCodec.isBackupEligible(flags("yes", "no"))).isTrue()
        assertThat(KdbxPasskeyCodec.isBackedUp(flags("yes", "no"))).isFalse()
    }

    private fun itemWith(credentials: List<VaultFido2Credential>) = VaultItem(
        id = "kdbx-entry:00000000-0000-0000-0000-000000000001",
        title = "Example",
        fido2Credentials = credentials,
    )

    private fun credential() = VaultFido2Credential(
        credentialId = CREDENTIAL_ID_B64,
        rpId = "example.com",
        rpName = "Example",
        userName = "alice@example.com",
        userDisplayName = "Alice",
        userHandle = "dXNlci1oYW5kbGU=",
        keyValue = PEM,
        creationDate = "2026-10-06T00:00:00.000Z",
    )

    private fun secondCredential() = credential().copy(
        credentialId = "AAAA",
        userName = "bob@example.com",
    )

    private companion object {
        /** 标准 base64（含 `/`）⇒ 落库需转成 base64url，用于验证往返。 */
        const val CREDENTIAL_ID_B64 = "////"
        const val PEM = "-----BEGIN PRIVATE KEY-----\nMIGHAgEAMBMG\n-----END PRIVATE KEY-----"
    }
}
