package io.vaultix.vaultix.ui

import kotlinx.serialization.Serializable

/**
 * 类型安全导航路由（Docs/08 §1；navigation-compose 2.10 类型安全 API）。
 *
 * M1 最小闭环只用到 4 条：库列表 ↔ 添加库 / 解锁 / 条目列表。
 */
@Serializable
data object VaultListRoute

/**
 * **主界面**（解锁后的落点，Tab 容器：密码 / 验证码 / 卡包 / 设置 + 中央「+」）。
 *
 * ⚠️ **不带 `vaultId`**：对齐 Bastion「解锁即进主界面」——库是**筛选状态**
 * （[io.vaultix.vaultix.session.ActiveVaultStore]），不是导航参数
 * （依据 Docs/progress/main-shell-migration.md 方案 A4；Bastion `ui/main/`
 * 目录 grep `vaultId` 零命中已实证）。
 *
 * 二级页（[ItemRoute] / [TrashRoute] / [PasskeysRoute] / [AutofillSettingsRoute]）
 * 仍按原样 push，其中条目类页面继续携带 `vaultId`（条目属于具体库）。
 */
@Serializable
data object MainShellRoute

/**
 * 启动占位路由（无内容，仅居中 loading）。
 *
 * 作为 [io.vaultix.vaultix.ui.VaultixApp] 的 `startDestination`：库列表首帧到达前
 * 不定论，由 [io.vaultix.vaultix.ui.rootnav.RootNavState] 决定真正的落点
 * （首次使用 / 解锁 / 主功能图）。
 *
 * ⚠️ 不要删：它替 `NavHost` 承担了"首帧状态未知"的语义。若把 `startDestination`
 * 直接写成某个业务路由，首帧就必须猜状态，猜错会被固化到整个进程生命周期。
 */
@Serializable
data object SplashRoute

/**
 * **首次启动引导**（`Docs/08` §2 的 S2，3 页）。2026-10-24 新增。
 *
 * 落点由 [io.vaultix.vaultix.ui.rootnav.RootNavViewModel] 旁边的判断决定，
 * 条件是 **「一个库都没有」且「没看过引导」**（`OnboardingPreferences.onboardingSeen`）：
 *
 * | 无库 | 看过 | 落点 |
 * |---|---|---|
 * | ✅ | ❌ | **本路由**（引导 3 页） |
 * | ✅ | ✅ | [VaultListRoute]（品牌空态，老用户删光库的场景） |
 * | ❌ | — | 与本路由无关 |
 *
 * ⚠️ 引导页**不是**根状态的第四个分支：`RootNavState.Onboarding` 的语义是
 * "没有库可解锁"，而"要不要先看引导"是一个**偏好**，不是会话状态。
 * 混进 `RootNavState` 会让那个 sealed 类同时表达"数据事实"与"UI 记录"两件事，
 * 而它的判定链已经被 `Splash → VaultLocked → UnlockedGraph → Onboarding` 的顺序绑死了。
 */
@Serializable
data object OnboardingRoute

@Serializable
data object AddVaultRoute

/**
 * 添加本地 KDBX（KeePass）库：SAF 选文件 → 主密码（+ 可选 keyfile）→ 解锁入库。
 *
 * 从**外部**（文件管理器 / 其它 App 的「用…打开」）直接打开一个 `.kdbx`（2026-11-02 新增）。
 *
 * ## 为什么需要它
 *
 * 在这之前 Vaultix **只承认自己在应用内选中的文件**：用户在「文件」里点开一个
 * `xxx.kdbx`、或在别的 App 里选「用 Vaultix 打开」，系统找不到任何能处理它的 Activity，
 * 要么报「没有可打开此文件的应用」，要么路由到别的密码管理器 —— 而用户手里装的
 * 就是这个 App。功能看起来"没做"，实际是**没挂入口**。
 *
 * ## 它**不等于**「直接解锁」
 *
 * 外部 URI 不等于"已经授权"：可能是 `content://`（系统给了临时读权限，**不是持久**的），
 * 也可能是 `file://`（Android 7+ 直接抛 `FileUriExposedException`）。
 * ⇒ 这里**不跳过任何一步校验**，只做一件事：把 URI 预填进添加页，
 * 让用户确认并输主密码（**持久读授权也在那时才申请** —— 临时授权活不过进程重启，
 * 见 `AddKdbxScreen` 的说明）。
 *
 * ⚠️ 它**不**自动判断"这个文件已经在库里，直接去解锁页"：`vaults.id` 是当初
 * `takePersistableUriPermission` 拿到的那个 URI 字符串，与外部 intent 交付的
 * 字符串**常常不是同一个**（`Uri.toString()` 的编码差异、provider 换了一次 grants）。
 * 拿字符串相等去猜"是不是同一个库"，猜错的后果是把用户带到一个**解不开的库**上。
 * 走添加页就没有猜错这回事：`addKdbxVault` 本来就按"已有同 id"处理重复添加。
 */
@Serializable
data class AddKdbxRoute(
    /**
     * 待导入的文件 URI；`null` = 正常从库列表点「添加」进来（自己选文件）。
     *
     * ⚠️ 必须是 `String` 而不是 `Uri`：`kotlinx.serialization` 不认识 `android.net.Uri`，
     * 而导航参数是序列化的。
     */
    val externalUri: String? = null,
)

/**
 * 从**网盘**添加 KDBX 库（WebDAV / OneDrive）。
 *
 * 与 [AddKdbxRoute] 分开而不是合成一条：两者要填的东西完全不同
 * （一边是 SAF 选文件，一边是服务器 + 账号 / OAuth 登录），
 * 而"选哪一个"本身就已经由 [io.vaultix.vaultix.ui.common.AddVaultTypeDialog] 问过了。
 *
 * 无参数：来源在页面内选（方案 §16.3 与 §16.4 共用一个入口）。
 */
@Serializable
data object AddCloudVaultRoute

@Serializable
data object SettingsRoute

/** 自动填充二级设置页（设置首页「自动填充」入口进入；对齐 Bastion 的嵌套结构）。 */
@Serializable
data object AutofillSettingsRoute

/**
 * 权限引导二级页（设置首页「关于 → 权限管理」进入）。
 *
 * 2026-09-18 从「点一行直接跳系统应用信息页」改成**先进这一页**：应用信息页只列出
 * 权限名与开关，不解释**为什么要**（用户对密码管理器的权限是有戒心的，不解释等于心虚）。
 * 这一页把用途摊开讲清楚，再按状态给「就地授予 / 去设置」两种出口。
 *
 * 无参数：页面内容全部来自系统实时状态（`checkSelfPermission` / `BiometricManager`），
 * 与任何库、任何条目都无关。
 */
@Serializable
data object PermissionsRoute

/**
 * 「关于」二级页（设置首页「关于 → 关于 Vaultix」进入）。
 *
 * 2026-09-28 新建：把原先散在设置首页「关于」组里的「源码与反馈」「开源许可」
 * 合并收进这一页（用户要求对齐主流开源 App 的做法），设置首页只留一个入口行。
 *
 * 无参数：内容全部是静态常量（仓库 / 反馈 / 许可地址），与库、条目、系统状态都无关。
 */
@Serializable
data object AboutAppRoute

/**
 * 「外观设计」二级页（设置首页「外观与自定义」里唯一入口，2026-12-23）。
 *
 * 主题模式 / 主题色 / 动态取色 / 纯黑背景 / 液态玻璃 / 条目显示原先平铺在设置首页，
 * 现收进这一页，偏好键与交互语义不变。
 */
@Serializable
data object AppearanceRoute

/**
 * 密码库管理二级页（设置首页「密码库管理」入口进入）。
 *
 * 合并了原先散在两处的三件事：当前密码库 / 添加密码库（原「密码库」组）与
 * 快速解锁（原「解锁与隐私」组）—— 它们都是"库怎么管"，2026-09-15 用户要求放到一起。
 *
 * 无参数：选库 / 加库 / 配解锁方式都作用于库列表本身
 * （[io.vaultix.vaultix.session.ActiveVaultStore] / `VaultRepository`），
 * 不需要预先绑定某个 vaultId。
 */
@Serializable
data object VaultManagementRoute

/**
 * 「密码安全中心」二级页（库管理页库统计卡点击入口，2026-12-24）。
 *
 * 无路由参数：作用于当前活跃库；未解锁时页内显示引导解锁空态。
 */
@Serializable
data object VaultSecurityRoute

/**
 * 「把本地 KDBX 放到网盘」引导页（从**本地 KDBX 库**的 ⋮ 菜单进入，2026-11-10）。
 *
 * ★ 为什么是一条**独立路由**而不是一个对话框：它要讲清三步 + 一句"为什么不自动搬"，
 * 对话框（M3 的 标题 + 正文 + ≤3 动作）装不下；而且它是一个**可回看**的说明页，
 * 不是"为一次决定服务"的瞬时容器。
 *
 * ⚠️ 无参数：内容是通用的（本机所有本地 KDBX 走同一套步骤）。**刻意不带 vaultId** ——
 * 带了就会有人顺手在页面里加"替你搬这个库"的按钮，而那正是本功能否定的事。
 */
@Serializable
data object KdbxCloudGuideRoute

/**
 * 「解锁方式」二级页（设置首页「解锁方式」入口进入）。
 *
 * ★ 2026-09-30 晚新建：**此前这一行导航到的是 `VaultManagementRoute`（同一页）**，
 * 因为它当时是库管理页里的一个组（§8 把「解锁方式」提到了那一页的页首）。
 * 用户真机反馈：「密码库设置和解锁方式打开好像都是同一个页面，这不对吧」——**确实不对**：
 * 两行入口指向同一处，用户无法判断该点哪个，而它们管的本是两件事：
 *
 * | 页 | 管什么 | 作用域 |
 * |---|---|---|
 * | [VaultManagementRoute] | **库**：有哪些库、浏览/默认、来源（添加/网盘账号） | 逐个库 |
 * | 本页 | **门锁**：指纹 / PIN 怎么开 | **全局**（所有库都遵从） |
 *
 * 无参数：门锁是全局的，与具体某个 vaultId 无关。
 */
@Serializable
data object UnlockMethodRoute

/** 「自动锁定」独立二级页（2026-12-28 C1 方案拍板）：替代原自动锁定弹窗。 */
@Serializable
data object AutoLockRoute

/**
 * 网盘账号二级页（从「密码库管理」进入）。
 *
 * ★ 独立成页的理由是**状态寿命**：OneDrive 登录态 / WebDAV 凭据是**长寿命**的
 * （跨进程跨页面），而「添加密码库」是导航路由、一返回 ViewModel 即销毁
 * ⇒ 把长寿命状态存在短寿命页面里，必然"返回就没了"（用户实测）。
 * 详见 `.ai/decisions/设置页信息架构-定稿.md` §11.7。
 */
@Serializable
data object CloudAccountsRoute

/**
 * 导入 / 导出二级页（设置首页「数据管理 → 导入 / 导出」进入）。
 *
 * 无参数：导出 / 导入都作用于**当前活跃库**（[io.vaultix.vaultix.session.ActiveVaultStore]），
 * 与主界面各 Tab 同源，避免多传一个可能过期的 vaultId。
 */
@Serializable
data object ImportExportRoute

/**
 * 格式转换二级页（「导入与导出」页首「格式转换」入口进入；施工单 W5）。
 *
 * 与 [ImportExportRoute] 的差异：那条管「本库 ⇄ Bitwarden 加密备份」
 * （要解锁当前库），本条管「Bitwarden 加密 JSON ⇄ .kdbx 文件」
 * （独立文件字节，不碰任何库的解锁状态 —— 服务器宕机时的自救路径）。
 *
 * 无参数：两个方向的输入都是用户在页面里现选的文件，没有需要预传的东西。
 */
@Serializable
data object ConversionRoute

@Serializable
data class UnlockRoute(val vaultId: String)

/**
 * 解锁**入口**路由。
 *
 * 由根导航 [io.vaultix.vaultix.ui.rootnav.RootNavState.VaultLocked] 直达：
 * 对齐 Bitwarden `RootNavState.VaultLocked -> VaultUnlockRoute.Standard`。
 * 与 [UnlockRoute] 的区别是它不预先绑定某个库，由 [UnlockViewModel] 自动选中
 * 第一个已锁定的库（无库时自动退回库列表）。
 *
 * [vaultId] 非空时表示**指定目标库**：根导航在「查看层锁」场景下携带该库 id，
 * 避免解锁页在「密钥仍在内存」的多库场景里选错库。空串 = 自动选。
 */
@Serializable
data class UnlockEntryRoute(val vaultId: String = "")

@Serializable
data class ItemsRoute(val vaultId: String)

@Serializable
data class TrashRoute(val vaultId: String)

/**
 * 文件夹管理（#199）：新建 / 重命名 / 删除。
 *
 * 带 `vaultId`（与 [TrashRoute] 同口径）：文件夹属于具体库，且两种库的
 * 写路径完全不同（Bitwarden 直连 API / KDBX 写回文件）。
 */
@Serializable
data class FoldersRoute(val vaultId: String)

@Serializable
data class ItemRoute(val vaultId: String, val itemId: String)

/** 验证码统一界面（从密码条目列表的入口进入）。 */
@Serializable
data class TotpCodesRoute(val vaultId: String)

/** 通行密钥列表（从验证码界面的「通行密钥」按钮进入）。 */
@Serializable
data class PasskeysRoute(val vaultId: String)
