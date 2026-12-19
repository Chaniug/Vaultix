/*
 * Vaultix — app:ui:common
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free
 * Software Foundation, either version 3 of the License, or (at your option)
 * any later version.
 *
 * ---------------------------------------------------------------------------
 * **离线品牌图标目录**（`app/src/main/res/drawable/brand_*.xml` 的索引）。
 *
 * ⚠️ 本文件由 `tools/brand-icons/generate.py` 生成，**不要手改**。
 *    要加图标：改 `tools/brand-icons/slugs.txt` 后重跑脚本 ——
 *    否则"文件在、索引里没有"= 永远不会被用到（不报错，只是静默不生效）。
 *
 * ## 图标从哪来
 *
 * | 来源 | 用途 | 许可 |
 * |---|---|---|
 * | simple-icons v16.36.0 | 主来源 | CC0-1.0 |
 * | Font Awesome Free 6（brands） | 补齐 simple-icons 因商标下掉的那批 | CC BY 4.0 |
 *
 * 商标归各品牌所有，此处仅用于**识别用户自己保存的登录站点**（与浏览器 favicon 同性质）。
 * 详见仓库根 `NOTICE`。
 *
 * ## 为什么是精选子集而不是全集
 *
 * 「不要让 app 体积膨胀太多」是硬前提：simple-icons 全集 3467 个 ≈ 4–6 MB，
 * 这里是 408 个常用站点，覆盖绝大多数密码条目。表外站点仍走网络图标或首字母兜底 ——
 * **不影响功能，只少一个标志**。
 * ---------------------------------------------------------------------------
 */

// 品牌色是**数据**（408 条 ARGB 字面量），逐个提成常量只会把表拆散、更难核对。
@file:Suppress("MagicNumber")

package io.vaultix.vaultix.ui.common

import io.vaultix.vaultix.R

/** 一个离线品牌图标：[drawableRes] 是白色单色路径，[color] 是品牌色（ARGB，用来画圆形底衬）。 */
internal class BrandIcon(
    val drawableRes: Int,
    val color: Long,
)

/**
 * 品牌 slug → 离线图标（只读表）。
 *
 * slug 就是 simple-icons 的文件名（如 `github`、`google`、`playstation`）。
 * 域名到 slug 的换算**不在这里**（见 [brandSlugForHost]）—— 两者分开才能各自单测：
 * 一个是"包里有啥"，一个是"这个域名像谁"。
 */
internal object BrandIconCatalog {

    private val icons: Map<String, BrandIcon> = buildMap(CAPACITY) {
        putAll(chunk0())
        putAll(chunk1())
        putAll(chunk2())
        putAll(chunk3())
        putAll(chunk4())
        putAll(chunk5())
        putAll(chunk6())
        putAll(chunk7())
        putAll(chunk8())
    }

    /** 查图标；null = 包里没有这个品牌（**不是错误**，调用方回退）。 */
    fun of(slug: String): BrandIcon? = icons[slug]

    /**
     * 全部已知 slug，**按长度降序**（供 [brandSlugForHost] 做前缀匹配）。
     *
     * ⚠️ 必须最长优先：否则 `microsoft` 会抢走 `microsoftazure` 这类更具体的前缀。
     * 这条约束是结构性的，不依赖当前数据长什么样。
     */
    val slugsLongestFirst: List<String> by lazy {
        icons.keys.sortedByDescending { it.length }
    }

    /** 图标总数（单测用它拦住"生成跑了一半 / 资源被误删"）。 */
    val size: Int get() = icons.size

    private const val CAPACITY = 408

    private fun chunk0(): Map<String, BrandIcon> = mapOf(
        "1password" to BrandIcon(R.drawable.brand_1password, 0xFF3B66BC),
        "acer" to BrandIcon(R.drawable.brand_acer, 0xFF83B81A),
        "adidas" to BrandIcon(R.drawable.brand_adidas, 0xFF000000),
        "airbnb" to BrandIcon(R.drawable.brand_airbnb, 0xFFFF5A5F),
        "airtable" to BrandIcon(R.drawable.brand_airtable, 0xFF18BFFF),
        "alibabacloud" to BrandIcon(R.drawable.brand_alibabacloud, 0xFFFF6A00),
        "alibabadotcom" to BrandIcon(R.drawable.brand_alibabadotcom, 0xFFFF6A00),
        "aliexpress" to BrandIcon(R.drawable.brand_aliexpress, 0xFFFF4747),
        "alipay" to BrandIcon(R.drawable.brand_alipay, 0xFF1677FF),
        "amazon" to BrandIcon(R.drawable.brand_amazon, 0xFFFF9900),
        "amd" to BrandIcon(R.drawable.brand_amd, 0xFFED1C24),
        "americanexpress" to BrandIcon(R.drawable.brand_americanexpress, 0xFF2E77BC),
        "android" to BrandIcon(R.drawable.brand_android, 0xFF3DDC84),
        "androidstudio" to BrandIcon(R.drawable.brand_androidstudio, 0xFF3DDC84),
        "angular" to BrandIcon(R.drawable.brand_angular, 0xFF0F0F11),
        "ansible" to BrandIcon(R.drawable.brand_ansible, 0xFFEE0000),
        "anthropic" to BrandIcon(R.drawable.brand_anthropic, 0xFF191919),
        "anytype" to BrandIcon(R.drawable.brand_anytype, 0xFFFF6A7B),
        "apache" to BrandIcon(R.drawable.brand_apache, 0xFFD22128),
        "apachekafka" to BrandIcon(R.drawable.brand_apachekafka, 0xFF231F20),
        "apachetomcat" to BrandIcon(R.drawable.brand_apachetomcat, 0xFFF8DC75),
        "apple" to BrandIcon(R.drawable.brand_apple, 0xFF000000),
        "applemusic" to BrandIcon(R.drawable.brand_applemusic, 0xFFFA243C),
        "applepay" to BrandIcon(R.drawable.brand_applepay, 0xFF000000),
        "appletv" to BrandIcon(R.drawable.brand_appletv, 0xFF000000),
        "appstore" to BrandIcon(R.drawable.brand_appstore, 0xFF0D96F6),
        "arc" to BrandIcon(R.drawable.brand_arc, 0xFFFCBFBD),
        "archlinux" to BrandIcon(R.drawable.brand_archlinux, 0xFF1793D1),
        "arduino" to BrandIcon(R.drawable.brand_arduino, 0xFF00878F),
        "arm" to BrandIcon(R.drawable.brand_arm, 0xFF0091BD),
        "asana" to BrandIcon(R.drawable.brand_asana, 0xFFF06A6A),
        "asus" to BrandIcon(R.drawable.brand_asus, 0xFF000000),
        "audible" to BrandIcon(R.drawable.brand_audible, 0xFFF8991C),
        "autodesk" to BrandIcon(R.drawable.brand_autodesk, 0xFF000000),
        "avast" to BrandIcon(R.drawable.brand_avast, 0xFFFF7800),
        "baidu" to BrandIcon(R.drawable.brand_baidu, 0xFF2932E1),
        "battledotnet" to BrandIcon(R.drawable.brand_battledotnet, 0xFF5E5E5E),
        "bilibili" to BrandIcon(R.drawable.brand_bilibili, 0xFF00A1D6),
        "binance" to BrandIcon(R.drawable.brand_binance, 0xFFF0B90B),
        "bitbucket" to BrandIcon(R.drawable.brand_bitbucket, 0xFF0052CC),
        "bitdefender" to BrandIcon(R.drawable.brand_bitdefender, 0xFFED1C24),
        "bitwarden" to BrandIcon(R.drawable.brand_bitwarden, 0xFF175DDC),
        "blender" to BrandIcon(R.drawable.brand_blender, 0xFFE87D0D),
        "blogger" to BrandIcon(R.drawable.brand_blogger, 0xFFFF5722),
        "bluesky" to BrandIcon(R.drawable.brand_bluesky, 0xFF1185FE),
        "bookingdotcom" to BrandIcon(R.drawable.brand_bookingdotcom, 0xFF5E5E5E),
    )

    private fun chunk1(): Map<String, BrandIcon> = mapOf(
        "box" to BrandIcon(R.drawable.brand_box, 0xFF0061D5),
        "brave" to BrandIcon(R.drawable.brand_brave, 0xFFFB542B),
        "broadcom" to BrandIcon(R.drawable.brand_broadcom, 0xFFE31837),
        "buildkite" to BrandIcon(R.drawable.brand_buildkite, 0xFF14CC80),
        "bun" to BrandIcon(R.drawable.brand_bun, 0xFF000000),
        "bytedance" to BrandIcon(R.drawable.brand_bytedance, 0xFF3C8CFF),
        "caddy" to BrandIcon(R.drawable.brand_caddy, 0xFF1F88C0),
        "cashapp" to BrandIcon(R.drawable.brand_cashapp, 0xFF00C244),
        "centos" to BrandIcon(R.drawable.brand_centos, 0xFF262577),
        "cinema4d" to BrandIcon(R.drawable.brand_cinema4d, 0xFF011A6A),
        "circleci" to BrandIcon(R.drawable.brand_circleci, 0xFF343434),
        "claude" to BrandIcon(R.drawable.brand_claude, 0xFFD97757),
        "clickup" to BrandIcon(R.drawable.brand_clickup, 0xFF7B68EE),
        "cloudflare" to BrandIcon(R.drawable.brand_cloudflare, 0xFFF38020),
        "cloudflarepages" to BrandIcon(R.drawable.brand_cloudflarepages, 0xFFF38020),
        "codeberg" to BrandIcon(R.drawable.brand_codeberg, 0xFF2185D0),
        "coinbase" to BrandIcon(R.drawable.brand_coinbase, 0xFF0052FF),
        "composer" to BrandIcon(R.drawable.brand_composer, 0xFF885630),
        "corsair" to BrandIcon(R.drawable.brand_corsair, 0xFF231F20),
        "coze" to BrandIcon(R.drawable.brand_coze, 0xFF4D53E8),
        "crunchyroll" to BrandIcon(R.drawable.brand_crunchyroll, 0xFFFF5E00),
        "csdn" to BrandIcon(R.drawable.brand_csdn, 0xFFFC5531),
        "cursor" to BrandIcon(R.drawable.brand_cursor, 0xFF000000),
        "dailymotion" to BrandIcon(R.drawable.brand_dailymotion, 0xFF0A0A0A),
        "dart" to BrandIcon(R.drawable.brand_dart, 0xFF0175C2),
        "dashlane" to BrandIcon(R.drawable.brand_dashlane, 0xFF0E353D),
        "dazhongdianping" to BrandIcon(R.drawable.brand_dazhongdianping, 0xFFFF6633),
        "debian" to BrandIcon(R.drawable.brand_debian, 0xFFA81D33),
        "deepseek" to BrandIcon(R.drawable.brand_deepseek, 0xFF5786FE),
        "deezer" to BrandIcon(R.drawable.brand_deezer, 0xFF5E5E5E),
        "dell" to BrandIcon(R.drawable.brand_dell, 0xFF007DB8),
        "deno" to BrandIcon(R.drawable.brand_deno, 0xFF000000),
        "dify" to BrandIcon(R.drawable.brand_dify, 0xFF0033FF),
        "digitalocean" to BrandIcon(R.drawable.brand_digitalocean, 0xFF0080FF),
        "discord" to BrandIcon(R.drawable.brand_discord, 0xFF5865F2),
        "discover" to BrandIcon(R.drawable.brand_discover, 0xFFFF6000),
        "dji" to BrandIcon(R.drawable.brand_dji, 0xFF000000),
        "docker" to BrandIcon(R.drawable.brand_docker, 0xFF2496ED),
        "dota2" to BrandIcon(R.drawable.brand_dota2, 0xFFBF2E1A),
        "douban" to BrandIcon(R.drawable.brand_douban, 0xFF2D963D),
        "doubanread" to BrandIcon(R.drawable.brand_doubanread, 0xFF24D2C8),
        "dropbox" to BrandIcon(R.drawable.brand_dropbox, 0xFF0061FF),
        "duckduckgo" to BrandIcon(R.drawable.brand_duckduckgo, 0xFFDE5833),
        "ea" to BrandIcon(R.drawable.brand_ea, 0xFF000000),
        "ebay" to BrandIcon(R.drawable.brand_ebay, 0xFFE53238),
        "eclipseide" to BrandIcon(R.drawable.brand_eclipseide, 0xFF2C2255),
    )

    private fun chunk2(): Map<String, BrandIcon> = mapOf(
        "elasticsearch" to BrandIcon(R.drawable.brand_elasticsearch, 0xFF005571),
        "emby" to BrandIcon(R.drawable.brand_emby, 0xFF52B54B),
        "enpass" to BrandIcon(R.drawable.brand_enpass, 0xFF0D47A1),
        "epicgames" to BrandIcon(R.drawable.brand_epicgames, 0xFF313131),
        "espressif" to BrandIcon(R.drawable.brand_espressif, 0xFFE7352C),
        "etsy" to BrandIcon(R.drawable.brand_etsy, 0xFFF16521),
        "evernote" to BrandIcon(R.drawable.brand_evernote, 0xFF00A82D),
        "expedia" to BrandIcon(R.drawable.brand_expedia, 0xFF191E3B),
        "expressvpn" to BrandIcon(R.drawable.brand_expressvpn, 0xFFDA3940),
        "facebook" to BrandIcon(R.drawable.brand_facebook, 0xFF0866FF),
        "fandom" to BrandIcon(R.drawable.brand_fandom, 0xFFFA005A),
        "fedora" to BrandIcon(R.drawable.brand_fedora, 0xFF51A2DA),
        "figma" to BrandIcon(R.drawable.brand_figma, 0xFFF24E1E),
        "files" to BrandIcon(R.drawable.brand_files, 0xFF4285F4),
        "firebase" to BrandIcon(R.drawable.brand_firebase, 0xFFDD2C00),
        "firefox" to BrandIcon(R.drawable.brand_firefox, 0xFFFF7139),
        "flutter" to BrandIcon(R.drawable.brand_flutter, 0xFF02569B),
        "flydotio" to BrandIcon(R.drawable.brand_flydotio, 0xFF24175B),
        "freenas" to BrandIcon(R.drawable.brand_freenas, 0xFF343434),
        "fujifilm" to BrandIcon(R.drawable.brand_fujifilm, 0xFFFB0020),
        "ghost" to BrandIcon(R.drawable.brand_ghost, 0xFF15171A),
        "gitea" to BrandIcon(R.drawable.brand_gitea, 0xFF609926),
        "gitee" to BrandIcon(R.drawable.brand_gitee, 0xFFC71D23),
        "github" to BrandIcon(R.drawable.brand_github, 0xFF181717),
        "githubactions" to BrandIcon(R.drawable.brand_githubactions, 0xFF2088FF),
        "githubcopilot" to BrandIcon(R.drawable.brand_githubcopilot, 0xFF000000),
        "gitlab" to BrandIcon(R.drawable.brand_gitlab, 0xFFFC6D26),
        "gmail" to BrandIcon(R.drawable.brand_gmail, 0xFFEA4335),
        "godaddy" to BrandIcon(R.drawable.brand_godaddy, 0xFF1BDBDB),
        "gogdotcom" to BrandIcon(R.drawable.brand_gogdotcom, 0xFF5E5E5E),
        "golang" to BrandIcon(R.drawable.brand_golang, 0xFF00ADD8),
        "google" to BrandIcon(R.drawable.brand_google, 0xFF4285F4),
        "googleanalytics" to BrandIcon(R.drawable.brand_googleanalytics, 0xFFE37400),
        "googlecalendar" to BrandIcon(R.drawable.brand_googlecalendar, 0xFF4285F4),
        "googlechrome" to BrandIcon(R.drawable.brand_googlechrome, 0xFF4285F4),
        "googlecloud" to BrandIcon(R.drawable.brand_googlecloud, 0xFF4285F4),
        "googledocs" to BrandIcon(R.drawable.brand_googledocs, 0xFF4285F4),
        "googledrive" to BrandIcon(R.drawable.brand_googledrive, 0xFF4285F4),
        "googlegemini" to BrandIcon(R.drawable.brand_googlegemini, 0xFF8E75B2),
        "googlekeep" to BrandIcon(R.drawable.brand_googlekeep, 0xFFFFBB00),
        "googlemaps" to BrandIcon(R.drawable.brand_googlemaps, 0xFF4285F4),
        "googlemeet" to BrandIcon(R.drawable.brand_googlemeet, 0xFF00897B),
        "googleplay" to BrandIcon(R.drawable.brand_googleplay, 0xFF414141),
        "googlesheets" to BrandIcon(R.drawable.brand_googlesheets, 0xFF34A853),
        "gotomeeting" to BrandIcon(R.drawable.brand_gotomeeting, 0xFFF68D2E),
        "gradle" to BrandIcon(R.drawable.brand_gradle, 0xFF02303A),
    )

    private fun chunk3(): Map<String, BrandIcon> = mapOf(
        "grafana" to BrandIcon(R.drawable.brand_grafana, 0xFFF46800),
        "hashnode" to BrandIcon(R.drawable.brand_hashnode, 0xFF2962FF),
        "hbomax" to BrandIcon(R.drawable.brand_hbomax, 0xFF000000),
        "helm" to BrandIcon(R.drawable.brand_helm, 0xFF0F1689),
        "hetzner" to BrandIcon(R.drawable.brand_hetzner, 0xFFD50C2D),
        "hey" to BrandIcon(R.drawable.brand_hey, 0xFF5522FA),
        "hilton" to BrandIcon(R.drawable.brand_hilton, 0xFF231F20),
        "homeassistant" to BrandIcon(R.drawable.brand_homeassistant, 0xFF18BCF2),
        "honor" to BrandIcon(R.drawable.brand_honor, 0xFF000000),
        "hp" to BrandIcon(R.drawable.brand_hp, 0xFF0096D6),
        "huawei" to BrandIcon(R.drawable.brand_huawei, 0xFFFF0000),
        "huggingface" to BrandIcon(R.drawable.brand_huggingface, 0xFFFFD21E),
        "hugo" to BrandIcon(R.drawable.brand_hugo, 0xFFFF4088),
        "icloud" to BrandIcon(R.drawable.brand_icloud, 0xFF3693F3),
        "iheartradio" to BrandIcon(R.drawable.brand_iheartradio, 0xFFC6002B),
        "ikea" to BrandIcon(R.drawable.brand_ikea, 0xFF0058A3),
        "immich" to BrandIcon(R.drawable.brand_immich, 0xFF4250AF),
        "instagram" to BrandIcon(R.drawable.brand_instagram, 0xFFFF0069),
        "intel" to BrandIcon(R.drawable.brand_intel, 0xFF0071C5),
        "intellijidea" to BrandIcon(R.drawable.brand_intellijidea, 0xFF000000),
        "java" to BrandIcon(R.drawable.brand_java, 0xFF007396),
        "javascript" to BrandIcon(R.drawable.brand_javascript, 0xFFF7DF1E),
        "jcb" to BrandIcon(R.drawable.brand_jcb, 0xFF0B4EA2),
        "jekyll" to BrandIcon(R.drawable.brand_jekyll, 0xFFCC0000),
        "jellyfin" to BrandIcon(R.drawable.brand_jellyfin, 0xFF00A4DC),
        "jenkins" to BrandIcon(R.drawable.brand_jenkins, 0xFFD24939),
        "jetbrains" to BrandIcon(R.drawable.brand_jetbrains, 0xFF000000),
        "jetpackcompose" to BrandIcon(R.drawable.brand_jetpackcompose, 0xFF4285F4),
        "joplin" to BrandIcon(R.drawable.brand_joplin, 0xFF1071D3),
        "juejin" to BrandIcon(R.drawable.brand_juejin, 0xFF007FFF),
        "kakaotalk" to BrandIcon(R.drawable.brand_kakaotalk, 0xFFFFCD00),
        "kaspersky" to BrandIcon(R.drawable.brand_kaspersky, 0xFF006D5C),
        "keepassxc" to BrandIcon(R.drawable.brand_keepassxc, 0xFF6CAC4D),
        "keeper" to BrandIcon(R.drawable.brand_keeper, 0xFFFFC700),
        "kimi" to BrandIcon(R.drawable.brand_kimi, 0xFF000000),
        "kotlin" to BrandIcon(R.drawable.brand_kotlin, 0xFF7F52FF),
        "ktor" to BrandIcon(R.drawable.brand_ktor, 0xFF087CFA),
        "kuaishou" to BrandIcon(R.drawable.brand_kuaishou, 0xFFFF4906),
        "kubernetes" to BrandIcon(R.drawable.brand_kubernetes, 0xFF326CE5),
        "kucoin" to BrandIcon(R.drawable.brand_kucoin, 0xFF01BC8D),
        "lastpass" to BrandIcon(R.drawable.brand_lastpass, 0xFFD32D27),
        "leagueoflegends" to BrandIcon(R.drawable.brand_leagueoflegends, 0xFFC28F2C),
        "lenovo" to BrandIcon(R.drawable.brand_lenovo, 0xFFE2231A),
        "lg" to BrandIcon(R.drawable.brand_lg, 0xFFA50034),
        "line" to BrandIcon(R.drawable.brand_line, 0xFF00C300),
        "linkedin" to BrandIcon(R.drawable.brand_linkedin, 0xFF0A66C2),
    )

    private fun chunk4(): Map<String, BrandIcon> = mapOf(
        "linode" to BrandIcon(R.drawable.brand_linode, 0xFF00A95C),
        "linux" to BrandIcon(R.drawable.brand_linux, 0xFFFCC624),
        "linuxmint" to BrandIcon(R.drawable.brand_linuxmint, 0xFF86BE43),
        "lmstudio" to BrandIcon(R.drawable.brand_lmstudio, 0xFF000000),
        "logseq" to BrandIcon(R.drawable.brand_logseq, 0xFF85C8C8),
        "lyft" to BrandIcon(R.drawable.brand_lyft, 0xFFFF00BF),
        "macos" to BrandIcon(R.drawable.brand_macos, 0xFF000000),
        "maildotru" to BrandIcon(R.drawable.brand_maildotru, 0xFF5E5E5E),
        "malwarebytes" to BrandIcon(R.drawable.brand_malwarebytes, 0xFF0D3ECC),
        "mariadb" to BrandIcon(R.drawable.brand_mariadb, 0xFF003545),
        "marriott" to BrandIcon(R.drawable.brand_marriott, 0xFFA70023),
        "mastercard" to BrandIcon(R.drawable.brand_mastercard, 0xFFEB001B),
        "mastodon" to BrandIcon(R.drawable.brand_mastodon, 0xFF6364FF),
        "max" to BrandIcon(R.drawable.brand_max, 0xFF525252),
        "mcafee" to BrandIcon(R.drawable.brand_mcafee, 0xFFC01818),
        "mediatek" to BrandIcon(R.drawable.brand_mediatek, 0xFFEC9430),
        "medium" to BrandIcon(R.drawable.brand_medium, 0xFF000000),
        "mega" to BrandIcon(R.drawable.brand_mega, 0xFFD9272E),
        "meituan" to BrandIcon(R.drawable.brand_meituan, 0xFFFFD100),
        "meizu" to BrandIcon(R.drawable.brand_meizu, 0xFFFF4132),
        "mercadopago" to BrandIcon(R.drawable.brand_mercadopago, 0xFF00B1EA),
        "messenger" to BrandIcon(R.drawable.brand_messenger, 0xFF0866FF),
        "meta" to BrandIcon(R.drawable.brand_meta, 0xFF0467DF),
        "metaai" to BrandIcon(R.drawable.brand_metaai, 0xFF9844FF),
        "microsoft" to BrandIcon(R.drawable.brand_microsoft, 0xFF5E5E5E),
        "minimax" to BrandIcon(R.drawable.brand_minimax, 0xFFE73562),
        "mistralai" to BrandIcon(R.drawable.brand_mistralai, 0xFFFA520F),
        "modelscope" to BrandIcon(R.drawable.brand_modelscope, 0xFF624AFF),
        "mongodb" to BrandIcon(R.drawable.brand_mongodb, 0xFF47A248),
        "monzo" to BrandIcon(R.drawable.brand_monzo, 0xFF14233C),
        "moonshotai" to BrandIcon(R.drawable.brand_moonshotai, 0xFF000000),
        "motorola" to BrandIcon(R.drawable.brand_motorola, 0xFFE1140A),
        "msi" to BrandIcon(R.drawable.brand_msi, 0xFFFF0000),
        "mullvad" to BrandIcon(R.drawable.brand_mullvad, 0xFF294D73),
        "mysql" to BrandIcon(R.drawable.brand_mysql, 0xFF4479A1),
        "n26" to BrandIcon(R.drawable.brand_n26, 0xFF48AC98),
        "namecheap" to BrandIcon(R.drawable.brand_namecheap, 0xFFDE3723),
        "neovim" to BrandIcon(R.drawable.brand_neovim, 0xFF57A143),
        "neteasecloudmusic" to BrandIcon(R.drawable.brand_neteasecloudmusic, 0xFFD43C33),
        "netflix" to BrandIcon(R.drawable.brand_netflix, 0xFFE50914),
        "netlify" to BrandIcon(R.drawable.brand_netlify, 0xFF00C7B7),
        "newegg" to BrandIcon(R.drawable.brand_newegg, 0xFFE05E00),
        "nextcloud" to BrandIcon(R.drawable.brand_nextcloud, 0xFF0082C9),
        "nginx" to BrandIcon(R.drawable.brand_nginx, 0xFF009639),
        "nike" to BrandIcon(R.drawable.brand_nike, 0xFF111111),
        "nikon" to BrandIcon(R.drawable.brand_nikon, 0xFFFFE100),
    )

    private fun chunk5(): Map<String, BrandIcon> = mapOf(
        "nodedotjs" to BrandIcon(R.drawable.brand_nodedotjs, 0xFF5E5E5E),
        "nordvpn" to BrandIcon(R.drawable.brand_nordvpn, 0xFF4687FF),
        "norton" to BrandIcon(R.drawable.brand_norton, 0xFFFFE01A),
        "notion" to BrandIcon(R.drawable.brand_notion, 0xFF000000),
        "npm" to BrandIcon(R.drawable.brand_npm, 0xFFCB3837),
        "nvidia" to BrandIcon(R.drawable.brand_nvidia, 0xFF76B900),
        "obsidian" to BrandIcon(R.drawable.brand_obsidian, 0xFF7C3AED),
        "okx" to BrandIcon(R.drawable.brand_okx, 0xFF000000),
        "ollama" to BrandIcon(R.drawable.brand_ollama, 0xFF000000),
        "oneplus" to BrandIcon(R.drawable.brand_oneplus, 0xFFF5010C),
        "openmediavault" to BrandIcon(R.drawable.brand_openmediavault, 0xFF5DACDF),
        "openrouter" to BrandIcon(R.drawable.brand_openrouter, 0xFF94A3B8),
        "openstack" to BrandIcon(R.drawable.brand_openstack, 0xFFED1944),
        "opensuse" to BrandIcon(R.drawable.brand_opensuse, 0xFF73BA25),
        "openvpn" to BrandIcon(R.drawable.brand_openvpn, 0xFFEA7E20),
        "openwrt" to BrandIcon(R.drawable.brand_openwrt, 0xFF00B5E2),
        "opera" to BrandIcon(R.drawable.brand_opera, 0xFFFF1B2D),
        "oppo" to BrandIcon(R.drawable.brand_oppo, 0xFF2D683D),
        "origin" to BrandIcon(R.drawable.brand_origin, 0xFFF56C2D),
        "ovh" to BrandIcon(R.drawable.brand_ovh, 0xFF123F6D),
        "owncloud" to BrandIcon(R.drawable.brand_owncloud, 0xFF041E42),
        "panasonic" to BrandIcon(R.drawable.brand_panasonic, 0xFF0049AB),
        "pandora" to BrandIcon(R.drawable.brand_pandora, 0xFF224099),
        "paramountplus" to BrandIcon(R.drawable.brand_paramountplus, 0xFF0064FF),
        "patreon" to BrandIcon(R.drawable.brand_patreon, 0xFF000000),
        "payoneer" to BrandIcon(R.drawable.brand_payoneer, 0xFFFF4800),
        "paypal" to BrandIcon(R.drawable.brand_paypal, 0xFF003087),
        "paytm" to BrandIcon(R.drawable.brand_paytm, 0xFF20336B),
        "perplexity" to BrandIcon(R.drawable.brand_perplexity, 0xFF1FB8CD),
        "php" to BrandIcon(R.drawable.brand_php, 0xFF777BB4),
        "pinterest" to BrandIcon(R.drawable.brand_pinterest, 0xFFBD081C),
        "planetscale" to BrandIcon(R.drawable.brand_planetscale, 0xFF000000),
        "playstation" to BrandIcon(R.drawable.brand_playstation, 0xFF0070D1),
        "plex" to BrandIcon(R.drawable.brand_plex, 0xFFEBAF00),
        "pnpm" to BrandIcon(R.drawable.brand_pnpm, 0xFFF69220),
        "podman" to BrandIcon(R.drawable.brand_podman, 0xFF892CA0),
        "popos" to BrandIcon(R.drawable.brand_popos, 0xFF48B9C7),
        "postgresql" to BrandIcon(R.drawable.brand_postgresql, 0xFF4169E1),
        "prometheus" to BrandIcon(R.drawable.brand_prometheus, 0xFFE6522C),
        "protoncalendar" to BrandIcon(R.drawable.brand_protoncalendar, 0xFF50B0E9),
        "protondrive" to BrandIcon(R.drawable.brand_protondrive, 0xFFEB508D),
        "protonmail" to BrandIcon(R.drawable.brand_protonmail, 0xFF6D4AFF),
        "protonvpn" to BrandIcon(R.drawable.brand_protonvpn, 0xFF66DEB1),
        "proxmox" to BrandIcon(R.drawable.brand_proxmox, 0xFFE57000),
        "puma" to BrandIcon(R.drawable.brand_puma, 0xFF242B2F),
        "pycharm" to BrandIcon(R.drawable.brand_pycharm, 0xFF000000),
    )

    private fun chunk6(): Map<String, BrandIcon> = mapOf(
        "pypi" to BrandIcon(R.drawable.brand_pypi, 0xFF3775A9),
        "python" to BrandIcon(R.drawable.brand_python, 0xFF3776AB),
        "qnap" to BrandIcon(R.drawable.brand_qnap, 0xFF0C2E82),
        "qq" to BrandIcon(R.drawable.brand_qq, 0xFF1EBAFC),
        "qualcomm" to BrandIcon(R.drawable.brand_qualcomm, 0xFF3253DC),
        "quickbooks" to BrandIcon(R.drawable.brand_quickbooks, 0xFF2CA01C),
        "quora" to BrandIcon(R.drawable.brand_quora, 0xFFB92B27),
        "qwen" to BrandIcon(R.drawable.brand_qwen, 0xFF6950EF),
        "qzone" to BrandIcon(R.drawable.brand_qzone, 0xFFFECE00),
        "rabbitmq" to BrandIcon(R.drawable.brand_rabbitmq, 0xFFFF6600),
        "railway" to BrandIcon(R.drawable.brand_railway, 0xFF0B0D0E),
        "raspberrypi" to BrandIcon(R.drawable.brand_raspberrypi, 0xFFA22846),
        "razer" to BrandIcon(R.drawable.brand_razer, 0xFF00FF00),
        "react" to BrandIcon(R.drawable.brand_react, 0xFF61DAFB),
        "reddit" to BrandIcon(R.drawable.brand_reddit, 0xFFFF4500),
        "redhat" to BrandIcon(R.drawable.brand_redhat, 0xFFEE0000),
        "redis" to BrandIcon(R.drawable.brand_redis, 0xFFFF4438),
        "reebok" to BrandIcon(R.drawable.brand_reebok, 0xFFE41D1B),
        "render" to BrandIcon(R.drawable.brand_render, 0xFF000000),
        "revolut" to BrandIcon(R.drawable.brand_revolut, 0xFF191C1F),
        "riotgames" to BrandIcon(R.drawable.brand_riotgames, 0xFFEB0029),
        "roamresearch" to BrandIcon(R.drawable.brand_roamresearch, 0xFF343A40),
        "rockstargames" to BrandIcon(R.drawable.brand_rockstargames, 0xFFFCAF17),
        "ruby" to BrandIcon(R.drawable.brand_ruby, 0xFFCC342D),
        "rubygems" to BrandIcon(R.drawable.brand_rubygems, 0xFFE9573F),
        "rust" to BrandIcon(R.drawable.brand_rust, 0xFF000000),
        "safari" to BrandIcon(R.drawable.brand_safari, 0xFF006CFF),
        "samsclub" to BrandIcon(R.drawable.brand_samsclub, 0xFF0067A0),
        "samsung" to BrandIcon(R.drawable.brand_samsung, 0xFF1428A0),
        "scaleway" to BrandIcon(R.drawable.brand_scaleway, 0xFF4F0599),
        "seafile" to BrandIcon(R.drawable.brand_seafile, 0xFFFF9800),
        "seagate" to BrandIcon(R.drawable.brand_seagate, 0xFF6EBE49),
        "shopee" to BrandIcon(R.drawable.brand_shopee, 0xFFEE4D2D),
        "shopify" to BrandIcon(R.drawable.brand_shopify, 0xFF7AB55C),
        "signal" to BrandIcon(R.drawable.brand_signal, 0xFF3B45FD),
        "sinaweibo" to BrandIcon(R.drawable.brand_sinaweibo, 0xFFE6162D),
        "sketch" to BrandIcon(R.drawable.brand_sketch, 0xFFF7B500),
        "skype" to BrandIcon(R.drawable.brand_skype, 0xFF00AFF0),
        "slack" to BrandIcon(R.drawable.brand_slack, 0xFF4A154B),
        "snapchat" to BrandIcon(R.drawable.brand_snapchat, 0xFFFFFC00),
        "sogou" to BrandIcon(R.drawable.brand_sogou, 0xFFFB6022),
        "sony" to BrandIcon(R.drawable.brand_sony, 0xFFFFFFFF),
        "soundcloud" to BrandIcon(R.drawable.brand_soundcloud, 0xFFFF5500),
        "sourceforge" to BrandIcon(R.drawable.brand_sourceforge, 0xFFFF6600),
        "spotify" to BrandIcon(R.drawable.brand_spotify, 0xFF1ED760),
        "sqlite" to BrandIcon(R.drawable.brand_sqlite, 0xFF003B57),
    )

    private fun chunk7(): Map<String, BrandIcon> = mapOf(
        "squarespace" to BrandIcon(R.drawable.brand_squarespace, 0xFF000000),
        "stackexchange" to BrandIcon(R.drawable.brand_stackexchange, 0xFF1E5397),
        "stackoverflow" to BrandIcon(R.drawable.brand_stackoverflow, 0xFFF58025),
        "steam" to BrandIcon(R.drawable.brand_steam, 0xFF000000),
        "stripe" to BrandIcon(R.drawable.brand_stripe, 0xFF635BFF),
        "sublimetext" to BrandIcon(R.drawable.brand_sublimetext, 0xFFFF9800),
        "substack" to BrandIcon(R.drawable.brand_substack, 0xFFFF6719),
        "supabase" to BrandIcon(R.drawable.brand_supabase, 0xFF3FCF8E),
        "superuser" to BrandIcon(R.drawable.brand_superuser, 0xFF38A1CE),
        "surfshark" to BrandIcon(R.drawable.brand_surfshark, 0xFF1EBFBF),
        "svelte" to BrandIcon(R.drawable.brand_svelte, 0xFFFF3E00),
        "swift" to BrandIcon(R.drawable.brand_swift, 0xFFF05138),
        "synology" to BrandIcon(R.drawable.brand_synology, 0xFFB5B5B6),
        "tailscale" to BrandIcon(R.drawable.brand_tailscale, 0xFF242424),
        "taobao" to BrandIcon(R.drawable.brand_taobao, 0xFFE94F20),
        "target" to BrandIcon(R.drawable.brand_target, 0xFFCC0000),
        "telegram" to BrandIcon(R.drawable.brand_telegram, 0xFF26A5E4),
        "terraform" to BrandIcon(R.drawable.brand_terraform, 0xFF844FBA),
        "threads" to BrandIcon(R.drawable.brand_threads, 0xFF000000),
        "tidal" to BrandIcon(R.drawable.brand_tidal, 0xFF000000),
        "tiktok" to BrandIcon(R.drawable.brand_tiktok, 0xFF000000),
        "todoist" to BrandIcon(R.drawable.brand_todoist, 0xFFE44332),
        "toshiba" to BrandIcon(R.drawable.brand_toshiba, 0xFFFF0000),
        "trae" to BrandIcon(R.drawable.brand_trae, 0xFF32F08C),
        "travisci" to BrandIcon(R.drawable.brand_travisci, 0xFF3EAAAF),
        "trello" to BrandIcon(R.drawable.brand_trello, 0xFF0052CC),
        "tripadvisor" to BrandIcon(R.drawable.brand_tripadvisor, 0xFF34E0A1),
        "tripdotcom" to BrandIcon(R.drawable.brand_tripdotcom, 0xFF287DFA),
        "trivago" to BrandIcon(R.drawable.brand_trivago, 0xFFE32851),
        "truenas" to BrandIcon(R.drawable.brand_truenas, 0xFF0095D5),
        "tumblr" to BrandIcon(R.drawable.brand_tumblr, 0xFF36465D),
        "tuta" to BrandIcon(R.drawable.brand_tuta, 0xFF850122),
        "twitch" to BrandIcon(R.drawable.brand_twitch, 0xFF9146FF),
        "twitter" to BrandIcon(R.drawable.brand_twitter, 0xFF1DA1F2),
        "typescript" to BrandIcon(R.drawable.brand_typescript, 0xFF3178C6),
        "uber" to BrandIcon(R.drawable.brand_uber, 0xFF000000),
        "ubiquiti" to BrandIcon(R.drawable.brand_ubiquiti, 0xFF0559C9),
        "ubisoft" to BrandIcon(R.drawable.brand_ubisoft, 0xFF000000),
        "ubuntu" to BrandIcon(R.drawable.brand_ubuntu, 0xFFE95420),
        "underarmour" to BrandIcon(R.drawable.brand_underarmour, 0xFF1D1D1D),
        "uniqlo" to BrandIcon(R.drawable.brand_uniqlo, 0xFFFF0000),
        "unity" to BrandIcon(R.drawable.brand_unity, 0xFFFFFFFF),
        "unraid" to BrandIcon(R.drawable.brand_unraid, 0xFFF15A2C),
        "unrealengine" to BrandIcon(R.drawable.brand_unrealengine, 0xFF0E1128),
        "v2ex" to BrandIcon(R.drawable.brand_v2ex, 0xFF1F1F1F),
        "valve" to BrandIcon(R.drawable.brand_valve, 0xFFF74843),
    )

    private fun chunk8(): Map<String, BrandIcon> = mapOf(
        "venmo" to BrandIcon(R.drawable.brand_venmo, 0xFF008CFF),
        "vercel" to BrandIcon(R.drawable.brand_vercel, 0xFF000000),
        "viber" to BrandIcon(R.drawable.brand_viber, 0xFF7360F2),
        "vim" to BrandIcon(R.drawable.brand_vim, 0xFF019733),
        "vimeo" to BrandIcon(R.drawable.brand_vimeo, 0xFF1AB7EA),
        "virtualbox" to BrandIcon(R.drawable.brand_virtualbox, 0xFF2F61B4),
        "visa" to BrandIcon(R.drawable.brand_visa, 0xFF1A1F71),
        "vivaldi" to BrandIcon(R.drawable.brand_vivaldi, 0xFFEF3939),
        "vivo" to BrandIcon(R.drawable.brand_vivo, 0xFF415FFF),
        "vmware" to BrandIcon(R.drawable.brand_vmware, 0xFF607078),
        "vuedotjs" to BrandIcon(R.drawable.brand_vuedotjs, 0xFF4FC08D),
        "vultr" to BrandIcon(R.drawable.brand_vultr, 0xFF007BFC),
        "webex" to BrandIcon(R.drawable.brand_webex, 0xFF000000),
        "webflow" to BrandIcon(R.drawable.brand_webflow, 0xFF146EF5),
        "webstorm" to BrandIcon(R.drawable.brand_webstorm, 0xFF000000),
        "wechat" to BrandIcon(R.drawable.brand_wechat, 0xFF07C160),
        "weibo" to BrandIcon(R.drawable.brand_weibo, 0xFFDF2029),
        "whatsapp" to BrandIcon(R.drawable.brand_whatsapp, 0xFF25D366),
        "wikipedia" to BrandIcon(R.drawable.brand_wikipedia, 0xFF000000),
        "windows" to BrandIcon(R.drawable.brand_windows, 0xFF0078D4),
        "windsurf" to BrandIcon(R.drawable.brand_windsurf, 0xFF0B100F),
        "wireguard" to BrandIcon(R.drawable.brand_wireguard, 0xFF88171A),
        "wise" to BrandIcon(R.drawable.brand_wise, 0xFF9FE870),
        "wix" to BrandIcon(R.drawable.brand_wix, 0xFF0C6EFC),
        "woocommerce" to BrandIcon(R.drawable.brand_woocommerce, 0xFF96588A),
        "wordpress" to BrandIcon(R.drawable.brand_wordpress, 0xFF21759B),
        "x" to BrandIcon(R.drawable.brand_x, 0xFF000000),
        "xbox" to BrandIcon(R.drawable.brand_xbox, 0xFF107C10),
        "xcode" to BrandIcon(R.drawable.brand_xcode, 0xFF147EFB),
        "xero" to BrandIcon(R.drawable.brand_xero, 0xFF13B5EA),
        "xiaohongshu" to BrandIcon(R.drawable.brand_xiaohongshu, 0xFFFF2442),
        "xiaomi" to BrandIcon(R.drawable.brand_xiaomi, 0xFFFF6900),
        "yahoo" to BrandIcon(R.drawable.brand_yahoo, 0xFF6001D2),
        "yandex" to BrandIcon(R.drawable.brand_yandex, 0xFFFC3F1D),
        "yarn" to BrandIcon(R.drawable.brand_yarn, 0xFF2C8EBB),
        "youtube" to BrandIcon(R.drawable.brand_youtube, 0xFFFF0000),
        "zara" to BrandIcon(R.drawable.brand_zara, 0xFF000000),
        "zhihu" to BrandIcon(R.drawable.brand_zhihu, 0xFF0084FF),
        "zoho" to BrandIcon(R.drawable.brand_zoho, 0xFFE42527),
        "zoom" to BrandIcon(R.drawable.brand_zoom, 0xFF0B5CFF),
    )
}
