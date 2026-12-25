package io.vaultix.model

import kotlinx.serialization.Serializable

/**
 * 统一领域模型：VaultItem（依据 Docs/02 统一领域模型）。
 * 同时承载 Bitwarden 与 KDBX 两种库格式的抽象，字段映射由各数据源 Mapper 完成。
 *
 * ⚠️ 明文承载：仅存在于已解锁的内存中，禁止落盘、禁止进日志（Docs/09）。
 * [password] 于 2026-09-08 补入（M1 UI 新建条目需要）；[uris]/[totp]/[fido2Credentials]
 * 于本轮补入（对齐 Bitwarden 登录条目字段，修复「验证码/通行密钥读不到」）；
 * [customFields] 于本轮补入（修复「密码条里的自定义条目不显示」）。
 * 补字段必须同步补 Mapper（CipherMapper 与未来的 KDBX Mapper），见 MEMORY「保真度三级」约定。
 */
@Serializable
data class VaultItem(
    val id: String,
    val title: String,
    val username: String = "",
    val password: String = "",
    val notes: String = "",
    val type: VaultItemType = VaultItemType.Login,
    /** 登录条目的匹配网址（Bitwarden login.uris，可多值）。 */
    val uris: List<VaultUri> = emptyList(),
    /**
     * TOTP 密钥原文（解密后的明文串）。可能是 `otpauth://totp/...?secret=...`，
     * 也可能是裸 base32 密钥——由 [io.vaultix.common.OtpUriParser] 判别。
     * 空表示无 TOTP（Bitwarden login.totp 缺失/解密失败）。
     */
    val totp: String? = null,
    /** 通行密钥（WebAuthn 凭证），只读——由服务器/浏览器管理，客户端不创建。 */
    val fido2Credentials: List<VaultFido2Credential> = emptyList(),
    /**
     * 银行卡字段（type=Card）。非卡类条目恒为 null。
     * 字段对齐 Bitwarden card 载荷；只读展示（M2 编辑暂不支持）。
     */
    val card: VaultCard? = null,
    /**
     * SSH 密钥字段（type=SshKey）。非 SSH 条目恒为 null。
     * 字段对齐 Bitwarden sshKey 载荷；私钥/公钥/指纹只读展示。
     */
    val sshKey: VaultSshKey? = null,
    /**
     * 身份信息字段（type=Identity）。非身份条目恒为 null。
     * 字段对齐 Bitwarden identity 载荷（18 字段全量）；只读展示（M1 编辑暂不支持）。
     *
     * ⚠️ 补字段必须同步补 Mapper（CipherMapper.mapIdentity / mapIdentityRequest）
     * 与 ItemDetailScreen.IdentitySection，见 MEMORY「保真度三级」约定——否则身份条目
     * 在 Vaultix 里会默默丢字段（这正是 Bastion 兼容性差的根因之一）。
     */
    val identity: VaultIdentity? = null,
    /**
     * 自定义字段（Bitwarden cipher.fields，可多值，顺序即服务端顺序）。
     * 类型对齐 Bitwarden：Text / Hidden / Boolean / Linked（见 [CustomFieldType]）。
     * 只读展示（M1 编辑暂不支持；写回时由 CipherMapper 直接复用服务端原密文，不丢字段）。
     */
    val customFields: List<VaultCustomField> = emptyList(),
    /**
     * 条目标签（KDBX `<Entry><Tags>` 原生字段；Bitwarden 暂无原生标签 ⇒ 恒为空）。
     *
     * ## 2026-12-23 引入（为未来 Bitwarden 官方 tags 预留统一字段）
     *
     * - 规范形态：经 [ItemTags.normalize] 规范化的结果（trim、去空、去重、字典序排序，
     *   大小写敏感，与 KeePassXC 的 `Entry::setTags` 口径一致）；
     * - KDBX 读写走 kotpass 的 [app.keemobile.kotpass.models.Entry.tags]（`<Tags>` 元素），
     *   与 [favorite] 的 `VPX_FAVORITE` 工具字段**互不相干**；
     * - ⚠️ 不得用自定义字段 / 备注伪造 Bitwarden 标签；官方发布原生 tags 后再由
     *   `CipherMapper` 接入本字段，届时模型与 UI 均无需改动。
     */
    val tags: List<String> = emptyList(),
    /**
     * 所属文件夹（Bitwarden cipher.folderId）。null = 未归类（「无文件夹」）。
     *
     * ⚠️ 2026-09-08 补入：此前领域模型缺此字段，导致**拉取时文件夹信息直接丢弃**、
     * 新建条目也永远落在根目录（上传不带 folderId）。
     */
    val folderId: String? = null,
    /** 是否收藏（Bitwarden cipher.favorite）。 */
    val favorite: Boolean = false,
    /**
     * 主密码二次验证（Bitwarden cipher.reprompt）：
     * [VaultReprompt.Password] 时查看/自动填充前需再验一次主密码。
     */
    val reprompt: VaultReprompt = VaultReprompt.None,
    /**
     * 安全笔记载荷（type=SecureNote）。非安全笔记条目恒为 null。
     * Bitwarden 目前只有通用子类型（0），建模为其载体以便未来扩展。
     */
    val secureNote: VaultSecureNote? = null,
    /**
     * **条目创建时间**（epoch 毫秒；null = 该来源没提供）。
     *
     * ## 为什么是 epoch 毫秒、而不是各库的原始形态
     *
     * 两个库的时间**天然不同源**：
     *
     * | 库 | 原始形态 | 位置 |
     * |---|---|---|
     * | Bitwarden | **ISO-8601 明文串**（`"2026-09-30T12:34:56.789Z"`） | `CipherDto.creationDate` / `revisionDate` |
     * | KDBX | `java.time.Instant`（KDBX 4.x 的 `<Times>`） | `Entry.times.creationTime` / `lastModificationTime` |
     *
     * 领域模型里如果各存各的原始形态，UI 就得**同时会解析两套**，而少写一个分支的症状是
     * 「某个库的时间永远显示不出来」—— 那正是这类字段最常见的坏法。
     * ⇒ 出口统一成 epoch 毫秒（唯一、可比较、可排序、`java.time` 可格式化），
     *   解析失败一律 `null`（**不假装知道**：见下面 [updatedAt] 的说明）。
     *
     * ⚠️ 这是**展示与排序**用的字段，**不参与**任何写回/冲突判定：
     *   Bitwarden 的冲突检测走 `CipherMapper` 里那份 `stored.revisionDate` 原串，
     *   KDBX 的条件写走 `KdbxFileSource.stat().versionToken`。别把它们混起来用。
     */
    val createdAt: Long? = null,
    /**
     * **最近修改时间**（epoch 毫秒；null = 该来源没提供，**或这份数据来自旧版本**）。
     *
     * ⚠️ null 的两种来源必须区分清楚，否则会写出「显示 1970 年」这种假信息：
     * - 来源真的没给（如某些自建 Vaultwarden 不返回 `revisionDate`）；
     * - 或这份 `VaultItem` 来自**旧缓存**、旧测试夹具（本来就没有这个字段）。
     * ⇒ UI 遇到 null 是**不显示这一行**，而不是兜一个默认时间。
     */
    val updatedAt: Long? = null,
    /**
     * **密码历史**（Bitwarden `cipher.passwordHistory`，最新的在前由服务端决定，这里不排序）。
     *
     * ## 为什么必须承载（2026-10-21）
     *
     * `CipherDto.passwordHistory` 早就声明了，`CipherRequest.toStoredCipherDto` 也一直
     * 费力地把它"顺延"回本地行 —— 但领域模型里没有这个字段 ⇒ **界面上永远看不到**，
     * 用户改错密码时**没有退路**。Bitwarden 官方与 KeePassXC 都有，这是密码管理器的
     * 基本兜底能力，不是锦上添花。
     *
     * ## 为什么是"[明文密码 + 时间]"而不是加密串
     *
     * 领域模型是**解密后**的统一视图（同一份数据在 KDBX 里本来就没有"历史密文"这个概念）。
     * 把 EncString 泄漏到这一层，会让每个消费点都得自己再解一遍 —— 正是
     * `uris`/`totp` 已经踩过的老路。解密统一收在 `CipherMapper`（见那边的说明）。
     *
     * ⚠️ 这是**只读**字段：写回时不由它产生任何请求体字段。服务端的历史由服务端在
     * "密码真的变了"时自己追加，客户端回传历史反而会污染（详见 `CipherRequest` 那段注释）。
     */
    val passwordHistory: List<VaultPasswordHistoryEntry> = emptyList(),
    /**
     * **条目附件**（只读）。
     *
     * 两种库共用这一个字段、但**取得字节的方式不同**：
     * - Bitwarden：这里只有元信息，字节要联网下载并解密（见 `AttachmentRepository`）；
     * - KDBX：附件就在库文件里，字节可以从已解锁的会话直接取。
     * ⇒ 所以本模型**只承载"[有哪几个附件] + [怎么取]"**，绝不承载字节本体：
     *   把文件塞进 `VaultItem` 会让"列表里 50 条"变成"50 份文件常驻内存"。
     */
    val attachments: List<VaultAttachment> = emptyList(),
    /**
     * 所属组织 id（Bitwarden 共享库条目）。null = 个人条目；KDBX 恒 null。
     *
     * ⚠️ **只存 id，不存组织名**：名字在 `VaultOrganization` 里，由组织密钥解出。
     * 每条都带一份名字会在服务端改名后不同步，而且列表 50 条就有 50 份重复字符串。
     */
    val organizationId: String? = null,
    /** 所属集合 id 列表（组织条目才有；个人条目 / KDBX 恒为空）。 */
    val collectionIds: List<String> = emptyList(),
    /**
     * KDBX **自定义图标**的标识（不是字节）。
     *
     * 取值来自 `Entry.customIconUuid`（KDBX 4 的 `<CustomIconUUID>`）；null = 该条目没有自定义图标。
     * Bitwarden 条目恒为 null —— 它的图标来自站点 favicon，不走这条。
     *
     * ⚠️ 与 [attachments] 同一条纪律：**只存"是哪一个"，不存字节**。
     *   字节在库文件里（`meta.customIcons`），按 id 从已解锁会话取（见 `Kdbx.customIconPng`）。
     *   把 PNG 塞进本模型会让"同一个图标被 20 个条目共用"变成 20 份内存副本，
     *   而且 `ByteArray` 会让本 data class 失去 Compose 稳定性（整列表多一次重组）。
     */
    val customIconId: String? = null,
)

/**
 * 组织（Bitwarden 共享库的顶层分组）——**只读展示**用。
 *
 * Vaultix 不提供组织的创建/成员/权限管理（那是管理端的事），这里只负责
 * "让用户知道这条共享条目属于哪"以及"按组织筛条目"。
 */
data class VaultOrganization(
    val id: String,
    /** 解密后的组织名；解不出来时为占位文案（**不丢这条组织**）。 */
    val name: String,
)

/** 集合（组织内的二级分组）；[organizationId] 用于按组织建树。 */
data class VaultCollection(
    val id: String,
    val organizationId: String,
    val name: String,
)

/**
 * 一条密码历史（Bitwarden `cipher.passwordHistory[i]`；KDBX 无对应概念，恒为空）。
 *
 * [lastUsedAt] 是 epoch 毫秒，规则与 [VaultItem.createdAt] 完全一致（解析失败 → null，
 * UI **不显示**这一行，而不是兜一个 1970）。
 */
@Serializable
data class VaultPasswordHistoryEntry(
    /** 旧密码明文。 */
    val password: String,
    /** 该密码停用的时间（epoch 毫秒；null = 服务端没给或解析失败）。 */
    val lastUsedAt: Long? = null,
)

/**
 * 条目附件**元信息**（不含字节）。
 *
 * ## 为什么 `id` 就是一切
 *
 * - Bitwarden：`id` 是服务端附件 id，下载路径 `/ciphers/{cipherId}/attachment/{id}`；
 * - KDBX：`id` 是库内二进制的 **hash（十六进制）** —— KDBX 4 起附件按内容哈希去重，
 *   同一个 hash 挂在多个条目上只存一份。
 *
 * ⇒ 两边的 `id` 语义不同，但**都足以唯一定位字节**，所以这里统一成"不透明 id"。
 *   调用方不要对它做任何格式假设（不要 `UUID.fromString`，KDBX 的是哈希）。
 */
@Serializable
data class VaultAttachment(
    /** 不透明 id：Bitwarden 附件 id / KDBX 二进制 hash（hex）。 */
    val id: String,
    /** 文件名（解密后的明文）。 */
    val fileName: String,
    /** 字节数（**明文字节**数；未知 = 0）。 */
    val size: Long = 0,
    /** 来源，决定用哪条路去取字节。 */
    val source: VaultAttachmentSource = VaultAttachmentSource.Bitwarden,
    /**
     * 附件独立密钥的**包裹态**（Bitwarden `attachments[i].key` 的 EncString 原文；
     * null = 老附件直接用账号密钥加密）。
     *
     * 承载**密文**不是承载明文：EncString 本身就是加密结果，放进领域模型
     * 不会扩大明文暴露面；而下载/解密时没有服务端往返就拿不到它，
     * 必须随条目走。KDBX 来源恒为 null。
     */
    val wrappedKey: String? = null,
)

/** 附件的**取字节方式**（不是"是哪个库"，而是"该走哪条路"）。 */
enum class VaultAttachmentSource {
    /** 联网：先 GET 拿签名 URL，再下载，再用附件密钥解密。 */
    Bitwarden,

    /** 就在已解锁的 KDBX 会话里：按 hash 直接取明文字节。 */
    Kdbx,
}

/**
 * 主密码二次验证开关（对齐 Bitwarden cipher.reprompt 0/1）。
 *
 * 用枚举而非裸 Int：调用点不会出现 `reprompt = 1` 这类魔法数字，
 * 与服务端 int 的互转集中在 CipherMapper。
 */
@Serializable
enum class VaultReprompt {
    /** 0 不要求 */
    None,

    /** 1 每次查看 / 自动填充前都要求输入主密码 */
    Password,
}

/**
 * 安全笔记载荷（Bitwarden secureNote 段）。
 *
 * [type] 为子类型号：目前 Bitwarden 只有 0（通用笔记）。建模成 data class
 * 而非直接用 Int，是为了将来服务端新增子类型时不用改领域模型签名。
 */
@Serializable
data class VaultSecureNote(
    val type: Int = 0,
)

enum class VaultItemType { Login, SecureNote, Card, Identity, SshKey }

/** 登录条目的一个匹配网址（对齐 Bitwarden login.uris[i]）。 */
@Serializable
data class VaultUri(
    val uri: String,
    /** 匹配规则；null = 服务端未指定 / 未知值，按 Bitwarden 默认「基域匹配」。 */
    val match: UriMatch? = null,
)

/** 网址匹配规则（对齐 Bitwarden login.uris[i].match 0-4）。 */
enum class UriMatch {
    /** 0 基域匹配（默认） */
    Domain,
    /** 1 主机匹配（含子域） */
    Host,
    /** 2 前缀匹配 */
    StartsWith,
    /** 3 精确匹配 */
    Exact,
    /** 4 正则匹配 */
    RegularExpression,
    /** 5 永不匹配（排除该 URI，对齐 Bitwarden UriMatchType.Never） */
    Never,
}

/**
 * 通行密钥（WebAuthn 凭证）的领域模型（解密后明文）。
 *
 * ⚠️ 明文承载：仅存在于已解锁的内存中，禁止落盘、禁止进日志（Docs/09）。
 *
 * 存储形态（对齐 Bitwarden login.fido2Credentials）：通行密钥**永远绑定在某个
 * 登录条目（密码条目）上**，不存在独立的通行密钥条目。因此 [VaultItem.fido2Credentials]
 * 仅对 [VaultItemType.Login] 有意义。
 *
 * 字段说明：
 * - [keyType]/[keyCurve]/[keyValue]：密钥材料（ES256/P-256 等；[keyValue] 为私钥/公钥材料，
 *   真机由平台 WebAuthn 生成，Vaultix 仅在保存流程中承载用户提供的材料）；
 * - [counter]：签名计数器（防重放，默认 0）；
 * - [discoverable]：是否为可发现凭证（resident key）。
 *
 * 注：本模型同时用于「只读展示」与「保存流程」——保存流程会补全上述密钥/计数/可发现性字段，
 * 写回时由 [io.vaultix.data.bitwarden.mapper.CipherMapper] 逐字段加密（creationDate 不加密，
 * 保持 Bitwarden 期望的可解析 DateTime 形态）。
 */
/**
 * 通行密钥**密钥算法名**的唯一来源（#194，2026-10-26）。
 *
 * ## 为什么需要它
 *
 * 这个字符串在三个地方被写入，而它们此前**各写各的**：
 *
 * | 写入点 | 原值 |
 * |---|---|
 * | `PasskeyCreateActivity`（本应用注册的新通行密钥） | `"ECDSA"` |
 * | `KdbxPasskeyCodec.fromCredential`（从 KDBX 的 `KPEX_PASSKEY_*` 读回） | `"ES256"` |
 * | `CipherMapper`（Bitwarden 写回，缺失时的默认值） | `"ECDSA"` |
 *
 * 于是同一种密钥（ES256 / P-256）在库里有两个名字：用户新建的通行密钥显示 "ECDSA"，
 * 从 KeePassDX 导入的显示 "ES256"，而它们**是同一把曲线上的同一类密钥**。
 * 更实际的问题是：任何按算法名做判断的地方（例如将来支持 Ed25519 通行密钥时
 * "这把是不是 ES256"）都会在其中一半数据上判错，**而且不会报错**。
 *
 * ## 该选哪一个
 *
 * **`ES256`**。理由是它更精确：
 * - `ES256` 是 WebAuthn / COSE 里那个具体算法的名字（ECDSA + P-256 + SHA-256）；
 * - `ECDSA` 只是一个**算法族**（还可以是 ES384/ES512、或别的曲线）——
 *   用一个族名去标注一把具体的密钥，信息量本来就少一层；
 * - 本项目实际也只支持这一把（`P-256` + SHA-256），写成 `ES256` 与能力相符。
 *
 * 反方向的兼容：Bitwarden 服务端对该字段**不做枚举校验**（它是加密的自定义字段，
 * 服务端看不到明文），所以存 `ES256` 不会被拒；官方客户端写的是 `ECDSA`，
 * 但双方都只是"原样存取"，读回来照常显示。⇒ 不需要为兼容而保留旧值。
 *
 * ⚠️ **不要在这里加"两种都认"的归一化**：那会让"到底该写哪个"这个问题永远悬着，
 * 新一代数据继续分裂。要改就一次改一处 —— 就是这里。
 */
object PasskeyKeyAlgorithm {
    /** ECDSA + P-256 + SHA-256（WebAuthn 覆盖率最高的算法）。 */
    const val ES256: String = "ES256"

    /**
     * ECDSA + P-384 + SHA-384（2026-12-25 扩曲线，对齐 KeePassDX 4.6.3 #2850 / Bitwarden P-384）。
     *
     * 仅在 RP 的 `pubKeyCredParams` 明确声明支持 ES384 且（按 WebAuthn 协商）优先于 ES256 时才发。
     */
    const val ES384: String = "ES384"

    /** ECDSA + P-521 + SHA-512（同上；同样只在 RP 明确声明时才会选）。 */
    const val ES512: String = "ES512"

    /** 默认算法（ES256：WebAuthn 覆盖率最高，绝大多数 RP 首选）。 */
    const val DEFAULT: String = ES256
}

@Serializable
data class VaultFido2Credential(
    val credentialId: String = "",
    val rpId: String = "",
    val rpName: String = "",
    val userName: String = "",
    val userDisplayName: String = "",
    val userHandle: String? = null,
    val keyAlgorithm: String? = null,
    val creationDate: String? = null,
    /** 密钥类型（Bitwarden: "public-key"）。 */
    val keyType: String? = null,
    /** 曲线（Bitwarden: "P-256"）。 */
    val keyCurve: String? = null,
    /** 密钥材料（私钥/公钥 PEM 或原始字节，保存流程承载）。 */
    val keyValue: String? = null,
    /** 签名计数器（默认 0）。 */
    val counter: Long = 0,
    /** 是否为可发现凭证（默认 true）。 */
    val discoverable: Boolean = true,
)

/** 银行卡条目字段（Bitwarden card 载荷，解密后明文；只读展示）。 */
@Serializable
data class VaultCard(
    /** 持卡人姓名（cardholderName）。 */
    val cardholderName: String = "",
    /** 发卡行/品牌（brand），如 Visa / Mastercard。 */
    val brand: String = "",
    /** 卡号（number，密文解密后）。 */
    val number: String = "",
    /** 有效期月份（expMonth，1-12）。 */
    val expMonth: String = "",
    /** 有效期年份（expYear，2 或 4 位）。 */
    val expYear: String = "",
    /** 安全码（code，即 CVV/CVC）。 */
    val code: String = "",
)

/** SSH 密钥条目字段（Bitwarden sshKey 载荷，解密后明文；只读展示）。 */
@Serializable
data class VaultSshKey(
    /** 私钥（privateKey，PEM 文本）。 */
    val privateKey: String = "",
    /** 公钥（publicKey，如 ssh-ed25519 AAAA...）。 */
    val publicKey: String = "",
    /** 指纹（keyFingerprint）。 */
    val keyFingerprint: String = "",
)

/**
 * 身份信息条目字段（Bitwarden identity 载荷，解密后明文；只读展示）。
 *
 * ⚠️ 明文承载：仅存在于已解锁的内存中，禁止落盘、禁止进日志（Docs/09）。
 *
 * 字段语义对齐 Bitwarden `CipherIdentityData`（官网/服务端字段集，非 Bastion 子集）：
 * 全量 **18** 字段，覆盖姓名 / 地址 / 联系方式 / 证件号。Bastion 对身份条目兼容性差
 * （仅映射了 title/name 等少量字段，其余如 passportNumber/licenseNumber/ssn 静默丢弃），
 * Vaultix 以 Bitwarden 全字段为规范（canonical），逐字段解密降级空串，绝不丢字段。
 *
 * ⚠️ 2026-09-20 更正：此前本注释写「17 字段」，与下面实际列出的 18 个字段不符。
 * 以 Bitwarden 官方 `Identity` 结构为准（Rust SDK `bitwarden_vault/cipher/identity.rs`
 * 与 Kotlin `CipherIdentityData` 均为 18 个），**是 18 不是 17**。
 *
 * 溯源：GPL-3.0，字段集参照 Bitwarden 开源 `CipherIdentityData`。
 */
@Serializable
data class VaultIdentity(
    /** 称谓（title，如 Mr/Mrs/Dr）。 */
    val title: String = "",
    /** 名（firstName）。 */
    val firstName: String = "",
    /** 中间名（middleName）。 */
    val middleName: String = "",
    /** 姓（lastName）。 */
    val lastName: String = "",
    /** 地址行 1（address1）。 */
    val address1: String = "",
    /** 地址行 2（address2）。 */
    val address2: String = "",
    /** 地址行 3（address3）。 */
    val address3: String = "",
    /** 城市（city）。 */
    val city: String = "",
    /** 省/州（state）。 */
    val state: String = "",
    /** 邮编（postalCode）。 */
    val postalCode: String = "",
    /** 国家（country）。 */
    val country: String = "",
    /** 公司（company）。 */
    val company: String = "",
    /** 邮箱（email）。 */
    val email: String = "",
    /** 电话（phone）。 */
    val phone: String = "",
    /** 身份证号（ssn）。 */
    val ssn: String = "",
    /** 用户名（username，身份下的登录名）。 */
    val username: String = "",
    /** 护照号（passportNumber）。 */
    val passportNumber: String = "",
    /** 驾照号（licenseNumber）。 */
    val licenseNumber: String = "",
)

/**
 * 自定义字段（Bitwarden cipher.fields，解密后明文；只读展示）。
 *
 * ⚠️ 明文承载：仅存在于已解锁的内存中，禁止落盘、禁止进日志（Docs/09）。
 *
 * 字段语义对齐 Bitwarden cipher.fields：
 * - [name]：字段名（解密后的明文）；
 * - [value]：字段值（解密后的明文；[CustomFieldType.Boolean] 时为 `"true"`/`"false"`，
 *   [CustomFieldType.Linked] 时为 [linkedId] 的引用，需经 [CustomFieldType] 映射展示）；
 * - [type]：字段类型，决定展示形态（隐藏/布尔/链接）；
 * - [linkedId]：仅 [CustomFieldType.Linked] 有效，指向标准字段（如用户名/密码/网址）的编号。
 *
 * 注：Bastion 的等价概念为 `data/CustomField.kt`（title/value/isProtected），
 * 但 Vaultix 以 Bitwarden 的 `type/linkedId` 四态模型为规范（canonical），与 KDBX 映射时
 * 再降级为「名称+值+是否敏感」三态。溯源：GPL-3.0，Bastion 同理。
 */
@Serializable
data class VaultCustomField(
    /** 字段名（解密后明文）。 */
    val name: String = "",
    /** 字段值（解密后明文）。 */
    val value: String = "",
    /** 字段类型，决定展示形态。默认 Text。 */
    val type: CustomFieldType = CustomFieldType.Text,
    /** 链接字段指向的标准字段编号（仅 Linked 类型有效）。 */
    val linkedId: Int? = null,
)

/** 自定义字段类型（对齐 Bitwarden cipher.fields[i].type）。 */
@Serializable
enum class CustomFieldType {
    /** 0 普通文本。 */
    Text,

    /** 1 隐藏（如密保答案/API Key），展示时默认掩码，仅可复制。 */
    Hidden,

    /** 2 布尔（解密后值为 `"true"`/`"false"`）。 */
    Boolean,

    /** 3 链接标准字段（value 为 linkedId 引用，展示为对应标准字段名）。 */
    Linked,
}
