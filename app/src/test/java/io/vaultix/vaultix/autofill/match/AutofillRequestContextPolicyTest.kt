package io.vaultix.vaultix.autofill.match

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * 包名匹配闸门：浏览器里若 WebView 没上报域名，请求的包名是**浏览器自己**的包名——
 * 此时必须关掉包名退化，否则会把浏览器当成条目身份来匹配。
 */
class AutofillRequestContextPolicyTest {

    @Test
    fun packageMatchingAllowed_whenDomainPresent() {
        assertThat(
            AutofillRequestContextPolicy.allowPackageMatching("com.microsoft.emmx", "example.com", true),
        ).isTrue()
    }

    @Test
    fun packageMatchingBlocked_forBrowserWithoutDomain() {
        assertThat(
            AutofillRequestContextPolicy.allowPackageMatching("com.microsoft.emmx", null, false),
        ).isFalse()
        assertThat(AutofillRequestContextPolicy.allowPackageMatching("com.android.chrome", "", false)).isFalse()
    }

    @Test
    fun packageMatchingBlocked_forWebViewWithoutDomain() {
        assertThat(
            AutofillRequestContextPolicy.allowPackageMatching("com.unknown.app", null, isWebView = true),
        ).isFalse()
    }

    @Test
    fun packageMatchingAllowed_forNativeApp() {
        assertThat(
            AutofillRequestContextPolicy.allowPackageMatching("com.example.shop", null, false),
        ).isTrue()
        assertThat(AutofillRequestContextPolicy.allowPackageMatching(null, null, false)).isFalse()
    }

    @Test
    fun exactPackageMatchAllowed_forFileSchemeWebView() {
        // App 内嵌本地 H5（file:///android_asset/login.html）：域名拿不到，
        // 但请求包名就是 App 自己 ⇒ 精确包名匹配必须放行（Bastion 同款例外）。
        assertThat(
            AutofillRequestContextPolicy.allowExactPackageMatching(
                "com.example.shop", null, isWebView = true, webScheme = "file",
            ),
        ).isTrue()
        assertThat(
            AutofillRequestContextPolicy.allowExactPackageMatching(
                "com.example.shop", "", isWebView = true, webScheme = "FILE",
            ),
        ).isTrue()
    }

    @Test
    fun exactPackageMatchBlocked_forHttpWebViewWithoutDomain() {
        // http(s) 的 WebView 页面身份仍是那个网站，不能拿 App 包名顶替网站条目。
        assertThat(
            AutofillRequestContextPolicy.allowExactPackageMatching(
                "com.example.shop", null, isWebView = true, webScheme = "https",
            ),
        ).isFalse()
        assertThat(
            AutofillRequestContextPolicy.allowExactPackageMatching(
                "com.example.shop", null, isWebView = false, webScheme = "file",
            ),
        ).isFalse()
    }

    @Test
    fun exactPackageMatchBlocked_forBrowserAndBlankPackage() {
        assertThat(
            AutofillRequestContextPolicy.allowExactPackageMatching(
                "com.microsoft.emmx", null, isWebView = true, webScheme = "file",
            ),
        ).isFalse()
        assertThat(
            AutofillRequestContextPolicy.allowExactPackageMatching(
                null, null, isWebView = true, webScheme = "file",
            ),
        ).isFalse()
    }

    @Test
    fun domainlessFallbackOnlyForKnownBrowsers() {
        // Firefox 拿不到域名是平台限制 → 允许「列全库」兜底。
        assertThat(
            AutofillRequestContextPolicy.allowDomainlessFallback("org.mozilla.firefox"),
        ).isTrue()
        // 原生 App 本来就没有域名 → 绝不能列全库（否则把别的站点密码摊在它面前）。
        assertThat(
            AutofillRequestContextPolicy.allowDomainlessFallback("com.example.shop"),
        ).isFalse()
        assertThat(AutofillRequestContextPolicy.allowDomainlessFallback(null)).isFalse()
    }

    @Test
    fun firefoxFamilyAndChromium_knownForDomainlessFallback() {
        // P0 名单对齐：BrowserUrlBars.URL_BARS 里的 Firefox 全渠道与原生 Chromium
        // 必须同时进入 KNOWN_BROWSER_PACKAGES，否则缺域名时拿不到无域名降级。
        val browsers = listOf(
            "org.mozilla.firefox",
            "org.mozilla.firefox_beta",
            "org.mozilla.fenix",
            "org.mozilla.fenix.nightly",
            "org.mozilla.fennec_aurora",
            "org.mozilla.fennec_fdroid",
            "org.mozilla.focus",
            "org.mozilla.klar",
            "org.mozilla.rocket",
            "org.mozilla.reference.browser",
            "org.mozilla.fennec_dos",
            "us.spotco.fennec_dos",
            "org.chromium.chrome",
        )
        browsers.forEach { pkg ->
            assertThat(AutofillRequestContextPolicy.isKnownBrowser(pkg)).isTrue()
            assertThat(AutofillRequestContextPolicy.allowDomainlessFallback(pkg)).isTrue()
        }
    }

    @Test
    fun blockedPackages_coversSystemAndSelf() {
        assertThat(AutofillRequestContextPolicy.isBlockedPackage("android", "io.vaultix.vaultix")).isTrue()
        assertThat(AutofillRequestContextPolicy.isBlockedPackage("com.android.settings", "io.vaultix.vaultix")).isTrue()
        assertThat(
            AutofillRequestContextPolicy.isBlockedPackage("io.vaultix.vaultix", "io.vaultix.vaultix"),
        ).isTrue()
        assertThat(
            AutofillRequestContextPolicy.isBlockedPackage("com.example.shop", "io.vaultix.vaultix"),
        ).isFalse()
    }
}
