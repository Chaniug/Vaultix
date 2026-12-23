package io.vaultix.vaultix.ui.items

import com.google.common.truth.Truth.assertThat
import io.vaultix.model.BarcodeEntry
import io.vaultix.model.VaultBarcodeMeta
import io.vaultix.model.VaultCustomField
import io.vaultix.model.VaultFido2Credential
import io.vaultix.model.VaultItem
import io.vaultix.model.VaultItemType
import io.vaultix.model.VaultWifiMeta
import io.vaultix.model.WifiEntry
import org.junit.Test

/**
 * 快捷筛选谓词单测（顶栏点库名展开的那一排 chip）。
 *
 * 这些断言的价值在于**口径**：筛选结果必须与对应二级页（验证码页 / 通行密钥页）一致，
 * 否则用户会看到「筛出 3 条、点进去只有 2 条」这种自相矛盾的结果。
 */
class ItemsQuickFilterTest {

    private val login = VaultItem(id = "1", title = "登录", username = "u", password = "p")
    private val withTotp = login.copy(id = "2", title = "带验证码", totp = "JBSWY3DPEHPK3PXP")
    private val passkey = login.copy(
        id = "3",
        title = "带通行密钥",
        fido2Credentials = listOf(VaultFido2Credential(credentialId = "c", rpId = "x.com")),
    )
    private val ssh = VaultItem(id = "4", title = "服务器", type = VaultItemType.SshKey)
    private val note = VaultItem(id = "5", title = "备忘", type = VaultItemType.SecureNote)
    private val favorite = login.copy(id = "6", title = "常用", favorite = true)

    private val all = listOf(login, withTotp, passkey, ssh, note, favorite)

    @Test
    fun allReturnsEverythingUntouched() {
        // All 必须**原样返回**（不复制、不重排）：列表顺序由分组 / 仓库决定
        assertThat(all.applyQuickFilter(ItemsQuickFilter.All)).isSameInstanceAs(all)
    }

    @Test
    fun totpFilterMatchesNonBlankSecretOnly() {
        // 空白字符串不算「有验证码」（服务端可能给空串，口径与验证码页一致）
        val blankTotp = login.copy(id = "7", title = "空密钥", totp = "")
        val items = all + blankTotp
        val result = items.applyQuickFilter(ItemsQuickFilter.Totp)

        assertThat(result.map { it.id }).containsExactly("2")
    }

    @Test
    fun passkeyFilterMatchesAnyCredential() {
        val result = all.applyQuickFilter(ItemsQuickFilter.Passkey)

        assertThat(result.map { it.id }).containsExactly("3")
    }

    @Test
    fun typeFiltersMatchTheirOwnType() {
        assertThat(all.applyQuickFilter(ItemsQuickFilter.Ssh).map { it.id }).containsExactly("4")
        assertThat(all.applyQuickFilter(ItemsQuickFilter.Note).map { it.id }).containsExactly("5")
    }

    @Test
    fun wifiFilterMatchesMarkerEvenWhenMetaIsDamaged() {
        // WiFi 是 Login + marker，不能按 type 筛；marker 存在即判定（与详情页口径一致）
        val wifi = login.copy(
            id = "7",
            title = "家里 WiFi",
            customFields = WifiEntry.withMeta(emptyList(), VaultWifiMeta(auth = "WPA")),
        )
        val damaged = login.copy(
            id = "8",
            title = "标记损坏的 WiFi",
            customFields = listOf(VaultCustomField(name = WifiEntry.MARKER, value = "not-json")),
        )
        val barcode = note.copy(
            id = "9",
            title = "会员码",
            customFields = BarcodeEntry.withMeta(emptyList(), VaultBarcodeMeta()),
        )
        val items = all + wifi + damaged + barcode

        assertThat(items.applyQuickFilter(ItemsQuickFilter.Wifi).map { it.id })
            .containsExactly("7", "8")
    }

    @Test
    fun barcodeFilterMatchesMarkerOnly() {
        val wifi = login.copy(
            id = "7",
            title = "家里 WiFi",
            customFields = WifiEntry.withMeta(emptyList(), VaultWifiMeta()),
        )
        val barcode = note.copy(
            id = "9",
            title = "会员码",
            customFields = BarcodeEntry.withMeta(emptyList(), VaultBarcodeMeta()),
        )
        val items = all + wifi + barcode

        assertThat(items.applyQuickFilter(ItemsQuickFilter.Barcode).map { it.id })
            .containsExactly("9")
    }

    @Test
    fun favoriteFilterMatchesFavoriteFlag() {
        assertThat(all.applyQuickFilter(ItemsQuickFilter.Favorite).map { it.id })
            .containsExactly("6")
    }

    @Test
    fun filtersComposeAsIntersectionWithSearch() {
        // 先筛选再搜索是 AND 语义：筛选出「有验证码」的集合里再按标题搜
        val filtered = all.applyQuickFilter(ItemsQuickFilter.Totp)
        val searched = io.vaultix.vaultix.ui.common.ItemFilter.filter(filtered, "登录")

        // "带验证码" 的标题不含「登录」→ 交集为空（这正是 AND 的证据）
        assertThat(searched).isEmpty()
    }

    @Test
    fun storageKeyRoundTrip() {
        ItemsQuickFilter.entries.forEach { filter ->
            assertThat(ItemsQuickFilter.from(filter.storageKey)).isEqualTo(filter)
        }
        // 未知 / 历史值一律回落 All（绝不落到空筛选把条目藏起来）
        assertThat(ItemsQuickFilter.from("unknown")).isEqualTo(ItemsQuickFilter.All)
        assertThat(ItemsQuickFilter.from(null)).isEqualTo(ItemsQuickFilter.All)
    }

    // ---- 组织筛选（2026-10-21，P1 组织视图）----

    @Test
    fun organizationFilterNullReturnsEverythingUntouched() {
        // null = 不限组织，必须**原样返回**（不复制），与 All 的契约一致
        assertThat(all.applyOrganizationFilter(null)).isSameInstanceAs(all)
    }

    @Test
    fun organizationFilterKeepsOnlyThatOrganization() {
        val orgA = login.copy(id = "10", title = "组织 A 条目", organizationId = "org-a")
        val orgB = login.copy(id = "11", title = "组织 B 条目", organizationId = "org-b")
        val items = all + orgA + orgB

        val result = items.applyOrganizationFilter("org-a")

        // ★ 关键：个人条目（organizationId = null）**不能**混进组织视图
        assertThat(result.map { it.id }).containsExactly("10")
    }

    @Test
    fun organizationFilterComposesWithSearchAsIntersection() {
        val orgA = login.copy(id = "10", title = "组织 A 条目", organizationId = "org-a")
        val items = all + orgA

        val filtered = items.applyOrganizationFilter("org-a")
        val searched = io.vaultix.vaultix.ui.common.ItemFilter.filter(filtered, "组织")

        assertThat(searched.map { it.id }).containsExactly("10")
    }

    // ------------------------------------------------ 计数（2026-12-23）

    @Test
    fun countsByQuickFilterMatchFilterPredicate() {
        val counts = all.countsByQuickFilter()
        // 与 applyQuickFilter 同口径：计数即点进去能看到的条数
        ItemsQuickFilter.entries.forEach { mode ->
            assertThat(counts[mode]).isEqualTo(all.applyQuickFilter(mode).size)
        }
        assertThat(counts[ItemsQuickFilter.All]).isEqualTo(6)
        assertThat(counts[ItemsQuickFilter.Totp]).isEqualTo(1)
        assertThat(counts[ItemsQuickFilter.Passkey]).isEqualTo(1)
        assertThat(counts[ItemsQuickFilter.Ssh]).isEqualTo(1)
        assertThat(counts[ItemsQuickFilter.Note]).isEqualTo(1)
        assertThat(counts[ItemsQuickFilter.Favorite]).isEqualTo(1)
    }

    @Test
    fun countsByOrganizationMatchFilterPredicate() {
        val orgA = login.copy(id = "10", organizationId = "org-a")
        val orgA2 = login.copy(id = "12", organizationId = "org-a")
        val orgB = login.copy(id = "11", organizationId = "org-b")
        val items = all + orgA + orgA2 + orgB

        val counts = items.countsByOrganization(listOf("org-a", "org-b", "org-empty"))
        assertThat(counts).containsExactly("org-a", 2, "org-b", 1, "org-empty", 0)
        assertThat(counts.getValue("org-a")).isEqualTo(items.applyOrganizationFilter("org-a").size)
    }

    // ------------------------------------------------ 标签筛选（Phase 4，2026-12-23）

    @Test
    fun applyTagFilterNullReturnsEverythingUntouched() {
        assertThat(all.applyTagFilter(null)).isSameInstanceAs(all)
    }

    @Test
    fun applyTagFilterKeepsExactTagMatches() {
        val work = login.copy(id = "t1", title = "工作号", tags = listOf("工作"))
        val family = login.copy(id = "t2", title = "家庭号", tags = listOf("家庭", "工作"))
        val other = login.copy(id = "t3", title = "无标签")
        val items = listOf(work, family, other)

        assertThat(items.applyTagFilter("工作").map { it.id }).containsExactly("t1", "t2")
        assertThat(items.applyTagFilter("家庭").map { it.id }).containsExactly("t2")
        // 精确匹配：子串不算（与结构化 tag: 谓词同口径）
        assertThat(items.applyTagFilter("工")).isEmpty()
        // 组合仍按 AND：标签筛选叠加 quickFilter / 搜索
        assertThat(
            items.applyTagFilter("工作").applyQuickFilter(ItemsQuickFilter.Favorite).map { it.id },
        ).isEmpty()
    }

    @Test
    fun tagFilterOptionsSortsByCountDescThenNameAndCountsDistinctItems() {
        val a = login.copy(id = "1", tags = listOf("工作", "财务"))
        val b = login.copy(id = "2", tags = listOf("工作"))
        val c = login.copy(id = "3", tags = listOf("家庭"))
        val options = listOf(a, b, c).tagFilterOptions()

        assertThat(options.map { it.first }).containsExactly("工作", "家庭", "财务").inOrder()
        assertThat(options.first { it.first == "工作" }.second).isEqualTo(2)
        assertThat(options.first { it.first == "财务" }.second).isEqualTo(1)
    }
}
