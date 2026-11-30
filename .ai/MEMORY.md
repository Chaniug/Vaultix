# Vaultix 项目长期笔记

> **接力顺序（2026-11-29 校正，按序读，再动手）**：
> ① **`.ai/README.md` 顶部「🕐 最新状态」**（当前版本 / 发布结论唯一真源，倒序；当前 **v0.13.13**）→
> ② 本文件（约定 / 硬约束 / 决策，**按主题查、不必通读**；导航见下方）→
> ③ `.ai/ISSUES.md`（坑：现象-根因-解法，索引即目录）→
> ④ `Docs/progress/next-steps.md`（待办唯一真源；**历史真机验收只读留痕**，见文末归档索引）→
> ⑤ `.ai/conventions/8.x`（长期约定定稿，如 [8.13 UI Moments 借鉴](./conventions/8.13-UI-Moments-借鉴清单.md)）→
> ⑥ `.ai/SESSION-YYYY-MM-DD.md`（逐轮流水，需要细节才翻）。
> ⚠️ `Docs/progress/current-status.md` **已冻结存档**（最后更新 2026-11-01），不再是进度快照；
> 旧版把它列在接力顺序里，会读到两周前的状态。
>
> 📌 **本文件导航（不必通读 66KB）**：构建 / 密钥 / 锁 → `.ai/issues/01~04-*`；
> 界面 / 动效 / 借鉴 → `.ai/conventions/8.8`、`8.13` 与 `.ai/issues/06-*`；
> 同步 / 附件 / 数据 → `.ai/issues/07-*`；发布 / 命名 → `.ai/conventions/8.12`；
> 架构 / 目录 → `.ai/conventions/8.10`。本文件正文为**历史判据累积**，不回写成"当前状态"。
>
> 本轮更新：2026-11-29（**项目文档清理**）：根 `README.md` 门禁数 25→31、补齐附件 /
> 安全剪贴板 / 反馈克制功能；`Docs/progress/next-steps.md` 当前状态推进到 v0.13.13、
> 历史真机验收标注只读留痕、`current-status.md` 归档条目收敛。状态真源仍是 `.ai/README.md`。
>
> 上一轮记录：2026-11-17（**#302 ⋮ 菜单两段主次 + 状态灯五态五色**）：
> 用户在 #301 三块卡片基础上选**方案 A**：三段等权白卡 → 身份带（`surfaceContainerHigh`
> 淡底）+ 动作区（默认白卡，内含 `HorizontalDivider`）。本轮新增三条长期判据：
> ① **"好看"的第二层是权重分配** —— #301 解决"形态与项目语言不一致"，#302 解决
> "三样东西一样响"；主次靠**底色**表达，不要靠再加一张卡，否则退回等权堆叠；
> ② **"去重"前先问被删的那份是不是唯一渲染路径** —— 原状态灯嵌在 `syncLine?.let` 里，
> 而 Bitwarden 库 `syncLine` 恒 null、只有 `syncDot`；直接删动作区状态灯会让 Bitwarden
> 完全没灯。改为 `dot` / `lineRes` 各自独立判断才既去重又不回退；
> ③ **状态数多于颜色数时，先拆语义冲突最大的两态** —— `SYNCING` 与 `UPLOADING` 同琥珀、
> `CONFLICT` 用品牌蓝（蓝=可点）都是"编译过、测试绿、语义错"。务实档五色：琥珀/蓝/橙/红/绿。
> ④ 门禁测试自己也会触发静态门禁：测试里写字面量 `Icons.Filled.Circle` 被
> `check_compile_smells.py` 当成漏 import ⇒ 用字符串拼接规避。
> 验证：12 条门禁 baseline 绿、5 项变异均为断言红（非编译）、29 项静态/文档检查通过；
> 代码 `81b1cbfd` 已推 main；`Android CI (Debug)` **44062056443 ✅**、
`AI docs consistency` **44063483786 ✅**，preview `Vaultix-81b1cbf.apk`。详见 `.ai/issues/06-界面与交互-part30.md`。
>
> 上一轮：2026-11-17（**#301.1 点 ⋮ 直接闪退**）：
> #301 改版当天用户反馈「点三个点的按钮会闪退。直接闪退的」，确认「一点就崩、菜单根本没出现」
> ⇒ 崩在 Popup 首次组合 + 测量阶段。根因：`DropdownMenuPopup` 内部是
> `Column(width(IntrinsicSize.Max))`，而我把 `MiddleEllipsizedText`（内部 `BoxWithConstraints`
> = `SubcomposeLayout`，**不支持 intrinsic 测量**）搬进了菜单 ⇒ 测量期抛 `IllegalStateException`。
> 本轮新增三条长期判据：
> ① **复用组件前先问"它内部用了什么布局原语"** —— `BoxWithConstraints` / `SubcomposeLayout` /
> `LazyXxx` 在 intrinsic 作用域里都是雷，而 `width(IntrinsicSize.Max)` 这种写法
> **在调用点完全看不见**；搬组件到新场景 ≠ 搬组件到等价场景；
> ② **"一点就崩、界面没出现" ⇒ 先怀疑组合 / 测量阶段，不是点击逻辑** —— 这条能立刻把
> 排查范围从"某个 onClick 抛了"收窄到"这个 composable 树本身不合法"；
> ③ ⚠️ **变异反证必须确认"红的是断言，不是编译"** —— 本轮**第二次**踩
> （#301 变异① 是 import 被删，本次是漏 import + 漏括号）。编译红只证明代码不完整，
> 它证明不了门禁有效。**这条已经从"检查项"升级为硬习惯。**
> 详见 `.ai/issues/06-界面与交互-part29.md` 的 `301.1` 节。
>
> 上一轮：2026-11-17（**#301 条目页 ⋮ 菜单改版**）：
> 用户「这个部分的 UI 该如何设计才好看呢？信息直观，功能完善，目前感觉这个看起来很老套的样子」
> ⇒ 把「一整块 `DropdownMenu` + 两条分隔线」换成「**三块 M3 Expressive 独立卡片**」。
> **功能一个没增、一个没删**（`ItemsMoreMenuGroupingTest` 一条用例钉死四个入口 + 两个动作）。
> 本轮新增四条长期判据：
> ① **「老套」几乎总是"结构与周边语言不一致"，不是配色** —— 本项目卡片是 16dp 圆角 + 8dp 间隙
> + 1dp `outlineVariant` 描边，菜单却还是"一整块被线切割"，改配色救不了它；
> ② **分组视觉必须同时有「间隙」与「描边」** —— 本项目的 `surfaceContainer`(#F1F0EF) 与
> `surface`(#FDFCFB) **亮度只差约 4%**，只靠间隙在浅色下等于没分（这是截图逼出来的实证，
> 不是设计偏好）；
> ③ **标准组件的"默认形态"会把你的改造悄悄改回去** —— `DropdownMenu` 自带整块底板，
> 在它里面套 `DropdownMenuGroup` 会被重新粘成一片；同理 `MenuDefaults.groupShape(i, n)` 配
> `GroupSpacing = 2.dp` 是「一整块被切开」语义，不是"独立卡片堆叠"。
> **这类冲突编译器与 detekt 都看不出，只能读框架源码**；
> ④ **变异反证必须确认"红的是断言，不是编译"** —— 本轮变异① 首轮是 `Unresolved reference`
> （import 已删），那是假阳性，补回 import 才拿到真断言红。
> 详见 `.ai/issues/06-界面与交互-part29.md`。
>
> 上一轮：2026-11-17（**#300 自动锁定审查 + 验证码 ⋮ 偏左**）：
> ① 自动锁定**逐环节对照 Bitwarden 后判定核心健全、一行没改**，只修一个确凿死分支
> —— `vaultTimeoutLabel` 的 `Custom` 分支先判小时再判天，而 1440 = 24 × 60，
> **任何整天的分钟数必然也是整小时** ⇒ `auto_lock_day_fmt` 死资源（填 1440 显示「24 小时」）。
> ② 验证码 ⋮ 偏左：反编译 `material3-android:1.5.0-alpha16` 取证 **IconButton 容器恒 48dp**，
> 2026-10-19 的注释按 36dp 推算 ⇒ 图标视觉右缘多缩 6dp；修法是**热区不动、只 offset 图标**。
> ⚠️ **长期判据**：① **"看起来有覆盖"≠"运行期可达"** —— 按大小分档的 `when` 必须
> **大单位在前**，否则整倍数关系会让后写分支变死码（1440 % 60 == 0 就是这样吃掉「天」的）；
> ② **视觉 dp 不能靠注释算术，要取证到框架实现** —— M3 IconButton 容器 48dp 是常量，
> 注释写"36dp"就是臆测，改视觉前先反编译/查源码；③ **热区与视觉必须是两个独立 modifier**
> —— `minimumInteractiveComponentSize()` 管热区、`offset` 管视觉，合成 `size(36.dp)` 就是
> 把已修好的 48dp 护墙推倒；④ **安全关键逻辑"看着像 bug"时先对照上游再动手** ——
> 本轮四处"零调用 / 只处理活动库 / 不重算会话 / 只拦某档"，全都是**有意对齐上游**，
> 已在 `04-part10` 逐条写明理由，接力者别再被诱导重改。
> 详见 `.ai/issues/04-锁与解锁-part10.md`。
>
> 上一轮：2026-11-16（**#297 同步之后日志只剩一行「revision 未变」**）：
> 用户装 `d881fb3`（已含 #296）复现，日志里**连 `flushPending` 都没有** ——
> 而 #296 之前明明有 `code=422`。于是无法区分「改动没进队列」与「进了队列被清掉」，
> 两者修法完全不同。根因：`flushPending` 队列为空时**静默 `return Result.success(Unit)`**，
> 写路径 `flushAfterLocalWrite` 成功时也**一条日志都没有**。
> ⚠️ **长期判据**：① **"成功"必须带证据** —— 任何返回成功的入口都要能在日志里回答
> 「做了什么 / 几条」，否则成功与"什么都没做"在观测上完全等价；
> ② **空集合不是"没事"，是一个关键事实**，必须显式说出来，不能靠"没有日志"表达；
> ③ 写路径与推送路径要能**串起来**（共用 tag + 都用"条数 + 类型"的语言），
> 排查时才能一眼看出改动断在哪一段；
> ④ **没有观测手段时不要继续改业务逻辑** —— 本次若再猜请求体字段就是第三轮瞎猜。
> 修法：空队列留 WARN（"队列为空 + 不会上传"）；开头报「待推送 N 条（按 op 类型）」、
> 收尾报「全部成功 / 剩 M 条留在队列」；`flushAfterLocalWrite` 成功与失败都留痕、
> 共用 `SYNC_TAG = "VaultixSync"`；摘要只聚合 op 类型，**不得带条目 id**。
> 验证：3 例行为测试（`cleanTest` 后 124 = 121+3），`check_sync_observability.py`
> + 14 条变异自测，`android-ci` 42 → 44 步。
> ⚠️ **门禁自身的坑**（本轮被自测抓出 3 个假绿）：`sanitize()` 抹掉字符串字面量 ⇒
> 文案要读原文；KDoc 里写着同样的 `return Result.success(Unit)` ⇒ 朴素 `find()`
> 会命中注释、分支体被截空；按"下一个 `fun`"截函数体会把下一段的 KDoc 算进来 ⇒
> 必须**花括号配平**。**"注释与代码用词雷同"是本仓库高频坑**（同 #295 的 `@SerialName("key")`）。
>
> **同批追加（写路径闸门卡死）**：顺着"A 判据"（队列为空）往回查，`ItemDetailViewModel.updateItem` /
> `ItemsViewModel.createItem` / `AutofillSaveViewModel.saveNew`·`updateExisting` 四个写入口都把
> `saving` 复位写成**调用之后的下一句**，而 `ItemRepositoryImpl` 用的是 `error(...)`（**抛**）
> 而不是 `Result.failure(...)`（返）—— 返回类型写着 `Result` 极易误读成"不会抛"。
> ⇒ 一次「库未解锁 / 条目不存在」就让 `saving` 永久 `true`，开头的 `if (saving) return`
> 之后**吞掉每一次保存**：界面像保存了，实际一行没落库、一条 op 没入队，点同步只能得到"无改动"。
> ⚠️ **长期判据**：① **`saving` / `deleting` 这类标记是闸门，不只是 UI 态** —— 卡住 = 入口失能，
> 复位一律进 `finally`；② **`viewModelScope.launch` 里逃逸的异常会炸 App**（监督作用域），
> 预期内的失败必须就地收口成一条用户可见的提示；③ catch 用 `Throwable` 且
> **`catch (CancellationException) { throw it }` 必须排在前面**（取消不能当失败）；
> ④ **"复位"与"闸门"是两个机制、故障表现相反，必须分别有用例** —— 只测复位，删掉闸门也是绿的。
> 详见 `.ai/issues/07-数据与同步-part7.md`。
>
> 上一轮：2026-11-16（**#296 HTTP 422 被当确定性失败弃单 ⇒ 改动静默丢失**）：
> 真机日志：`flushPending op=UPDATE ... code=422 definitive=true`，10 秒后
> `sync skipped: revision 未变`。链条：422 落进 `DEFINITIVE_HTTP_CODES` ⇒ pending op
> 被 `remove` ⇒ 下次无 op 可推 + revision 未变 ⇒ `Skipped` ⇒ 界面像同步成功。
> ⚠️ **长期判据**：① 4xx 不是同一种东西 —— 400/403/404 才是"目标不存在/不可执行"，
> 409/422 是"这次请求没被接受"，**弃单即丢用户数据**，必须留队重试；
> ② 4xx 失败日志**必须带脱敏响应体**，只记 code 等于把定位权交给猜；
> ③ 用户拿 UI 上的「修改于」当同步判据，导入用的 `vaultixLocalRevisionDate` 必须在
> 推送成功后清掉，否则给了他一个永远不变的错误信号；
> ④ 静态对照 + 本地起服务端复现只能**缩小**范围，"服务端为什么拒收"这种问题
> 最后还是要靠响应体一锤定音 —— 别在没证据时连改三版请求体。
> 修法：422 与 409 同列可重试；`safeErrorBody()` 脱敏（EncString / JWT / 长 token，
> 限长 512）并入 `flushPending` 失败日志；`advanceLocalRevision` 清
> `vaultixLocalRevisionDate`。验证：新增 3 例行为测试（`cleanTest` 后 121 = 118+3），
> `check_http422_policy.py` + 10 条变异自测，`android-ci` 40 → 42 步。
> 详见 `.ai/issues/07-数据与同步-part5.md`（#296 / #295 同篇）。
>
> 上一轮：2026-11-16（**#295 编辑已有条目用错钥匙**）：
> 真机「在已有条目里加/改一条网址，保存后本地显示，云端没有；点同步也拉不回旧版」。
> 根因是**读写钥匙不对称**：条目字段该用条目自己的密钥（`toEncryptedNetworkCipher` /
> Keyguard `buildCipherCodecPair`），`key` 本身用账号密钥包裹；Vaultix 写方向一律用
> 账号密钥、DTO 里也没 `key` ⇒ 官方客户端解不开，Vaultix 靠回退读得回来 ⇒ 本地正常。
> 长期判据：凡「读有回退链、写只有一把钥匙」都当缺陷；测试必须断言"别人能否解开"；
> 同名字段出现多次（`key` 有 5 处）时必须先按类型切段再匹配。详见 part5 #295。
>
> 上一轮：2026-11-16（**#294 Bitwarden 推送 UPDATE 成功后基线不推进**）：
> 真机「自建 Bitwarden 服务器改了条目、点同步显示正常，服务端却没有改动」。
> 链条每一环单独看都合法：`CipherMapper.toUpdateRequest()` 把本地行的 `revisionDate`
> 填进 `lastKnownRevisionDate` → Vaultwarden（`src/api/core/ciphers.rs`）判
> `cipher.updated_at - dt > 1s` **直接 err 拒绝** → 400 落在 `DEFINITIVE_HTTP_CODES`
> 被判「确定性失败」**弃单** → `flushAfterLocalWrite` 只返回 `Queued`、UPDATE 不抛异常
> ⇒ UI 显示「已保存」。**缺口**在 `flushPending` 把 UPDATE 的 `CipherResponse` 整个丢掉
> （只给 CREATE 的 remap 用）⇒ 本地基线永远停在编辑前那一刻 ⇒ **第二次编辑必被拒**。
> ⚠️ **长期判据**：① 服务端在响应里回的 `revisionDate` / `eTag` / `versionToken` 是
> **下一次的通行证**，写接口成功分支必须问「这个值我存哪了」；② 「只给 CREATE 用」
> 是一种常见的返回值浪费 —— UPDATE 响应看着只有 id + revision，但那个 revision 是基线；
> ③ **半落实的纪律比没落实更危险**：#148「基线只在真跟上远端后推进」早就写在文档里，
> 但只在 KDBX 那条链落实了，Bitwarden 侧完全没有对应实现，于是"以为覆盖了"。
> 修法：新增 `advanceLocalRevision()`，UPDATE 成功分支调用，**列 + 载荷两处都写**
> （载荷那份才是 `updateItem` 真正读的），空串**必须挡**（写成空 = 服务端放弃并发检测）。
> 首轮 3 红里 2 条是**夹具的错**（手写 payload 缺字段 / 断言"必须有 upsert"而正确行为是
> 直接 return）⇒ 又是「红了先查测试」；门禁自测第 ⑥ 条还抓到**门禁自身假绿**
> （`copy(revisionDate = fresh)` 存在但没进编码参数）。
> **✅ CI**：`96e8728d` 只推 `main`；`AI docs consistency` 43808735293 success、`Android CI (Debug)` 43808735246 success（约 3m39s，新门禁两步 ✓、detekt 12s）；preview `v0.13.4-dev-96e8728 · Preview` / `Vaultix-96e8728.apk`。
> 详见 `.ai/issues/07-数据与同步-part4.md`（#294）。
>
> 上一轮：2026-11-15（**#293 正式版 KDBX 通行密钥登录 GitHub / x.com 失败**）：
> 用户三条差分对照「电脑 KeePassXC 正常 / Vaultix 的 Bitwarden passkey 正常 /
> 只有 Vaultix 读同一 KDBX 失败」⇒ 根因收敛到 `KdbxPasskeyCodec.toCredential()` 的
> `normalizeCredentialId()`：把 KeePass 生态的 **base64url 无填充** credentialId 转成
> **标准 base64**（补 `=`、`-_`→`+/`），而 `WebAuthn.rawIdFromStored()` 决策是「原样回传
> 存储文本」（2026-09-12 真机证伪 decode→re-encode）⇒ 断言 id/rawId 成了 RP 解不出的文本。
> ⚠️ **长期判据**：「能被 RP 逐字节比对的标识」不许在中间层改文本形态；在数据源层做
> Base64 编解码前先问「这层持有的文本是不是最终要发出去的那份」。**字符串形态被改，
> 编译 / 单测 / detekt 全查不出**，只能靠跨模块行为测试 + 源码形状门禁。
> 修法只动读侧（原样保留、删转换），**不动 `WebAuthn`**、不动写方向；订正过时溯源：
> `KPEX_PASSKEY_*` 由 KeePassXC 定义、KeePassDX 遵循，无 `KPXC_*` 体系（旧注释差点
> 把排查带向错误兼容层）⇒ 外部格式归属写进文件头要留查证日期与出处。
> 新增契约测试 + `check_kdbx_passkey_id.py` + 11 组变异自测，接 `ci-debug.yml` 两步；
> 门禁判据复用 `check_production_safety.sanitize()`（不抄第二份）。
> ⚠️ 首轮 3 红全是「测试把缺陷当规格」或自造假红断言 ⇒ **红了先查测试再查代码**，
> 但别藏自己的假红（都在 part6 §293.5 留了注释）。**✅ CI 真实结论**：`e0e630aa`
> 只推 `main` 未推 `rele`；`AI docs consistency` 43676429827 success（约 10s）、
> `Android CI (Debug)` 43676429706 success（约 4m42s，两 job 全绿，新接的
> `Check KDBX passkey credentialId fidelity (#293)` / `Self-test …` 两步在 CI 均 ✓）、
> preview `v0.13.2-dev-e0e630a · Preview` 资产 `Vaultix-e0e630a.apk`（35.8 MB，
> #292 短命名约定生效）⇒ 正式 v0.13.2 不受影响。⚠️ 真机验收与是否发 0.13.3 待用户拍板。
> 详见 `.ai/issues/03-通行密钥与凭据提供商-part6.md`。
>
> 上一轮：2026-11-14（**v0.13.2 正式发布 · 紧接 #292**）：
> 用户「发一个 release 吧。已经积累了一定的内容了」⇒ 拍板 `0.13.2`（patch）+
> **明确授权快进 `rele` 发正式版**（硬约束「每次合入 `rele` 都要用户点头」已满足）。
> 本轮**纯发布 + 文档，无生产代码改动、无新增测试，签名链路完全不动**。
> ⚠️ **发版纪律（第三次执行，别再踩）**：① 发版前先 `fetch --tags`（本轮已执行，真实
> `origin/rele` tip 仍 `dd2e845b`，本地缓存未过期；曾误判落后 70 个提交）；② **必须先 bump
> `VERSION`** —— `v0.13.1` 已是 Latest 而 `VERSION` 仍写 `0.13.1`，`release.yml` 有「删同版本
> 旧 Release/tag 再重建」幂等步骤，不升版会**覆盖已发布版本**（本轮 `0.13.1 → 0.13.2`，
> `versionCode` 自动派生 `13002 > 13001`，可覆盖安装）；③ 手写发布说明
> `Docs/release-notes/v0.13.2.md`，changelog 步骤**优先读手写版**，别把文档回填 / CI 修红
> 这类内部账贴给用户。⚠️ **与前两轮不同**：#291/#292 都「只推 main 未推 rele」，本轮是
> 用户授权后**快进 rele**（`git push origin main:rele`）触发 `release.yml`。
> ⚠️ #291 改的是 release 包行为，真机验收 4 条仍挂 `- [ ]`（尤其 release 包 logcat
> 搜不到几个 tag 的 DEBUG 行），静态门禁 / main CI 全绿**不能替代真机**，装机后需复验。
> ✅ **发布结论（真实 run 结果）**：`Android Stable Release` run `43592092124`
> `completed/success`（约 7m58s）；`Vaultix v0.13.2` 已置 **Latest**，资产
> `Vaultix-v0.13.2.apk`（6,977,802 B / 6.65 MB，混淆）+ `checksums-sha256.txt`；
> APK SHA-256 `804c39ef…e5b5e853`、签名指纹 `7e6c8c07…1fd8`（与 v0.13.1 一致，
> 可覆盖安装）、attestation 1 条；手写发布说明被正确采用。tag `v0.13.2` → `933d629d`，
> `rele` 与 `main` 齐平（0/0）。⚠️ 发布前远端无 `v0.13.2` tag ⇒ 幂等清理没覆盖任何
> 已发布版本。文档回填只推 `main` 不再推 `rele`（不触发二次发版）。
> main 侧本次只触发 `AI docs consistency` 43591840939 success —— 版本 / 文档改动不在
> `ci-debug.yml` paths 内，`Android CI (Debug)` 按设计不跑，**不是假绿灯**。
> 📅 月度排查上游 = 文档约定（每月一次、只筛 major / 安全 / 互操作硬 bug、出简报不动
> 代码、到点由用户提醒），**不建定时任务 / 自动化 workflow**。
> 📌 **文档漂移判据（2026-11-14 全项目整理）**：版本号 / 门禁数量 / 真源指针这类易变事实
> 不在多份文档里各存一份，改写「以 `VERSION` / Releases / `.ai/README.md` 顶部为准」的指针；
> `Docs/00~18` 是设计期蓝图（偏差清单见 `Docs/README.md`），`current-status.md` 已冻结，
> **自称「当前」的只剩 `.ai/README.md` 顶部与 `next-steps.md` 顶部状态表两处**。
>
> 上一轮（同日 · **#292 预览包 / Release 命名精简 · 紧接 #291**）：
> 用户「`Vaultix-v0.13.1-dev-fcb77f9-preview.apk` 名字偏长…以后这种名字短一点」。
> ⚠️ **#218 身份硬约束不可突破**（同一用户 11-01 拍板「能被用户验证的才叫发布物的
> 身份」）：标题必带版本 + 短 SHA，APK 名必留 7 位 SHA —— **只删重复，不删身份**，
> 不能叫 `Vaultix-preview.apk`（多包互相覆盖、对不上构建）。
> ⇒ preview APK 缩到 `Vaultix-<7位SHA>.apk`、标题去冗余 `Vaultix ` 前缀；
> **stable 侧不动**（`Vaultix-v0.13.1.apk` 本就够短，版本号是唯一身份）。
> 新增 `check_release_naming.py` + 11 组真实 workflow 变异自测，接 `ci-debug.yml` 两步：
> ⚠️ **不能挂 `ci-docs.yml`** —— 其 paths 不含 `.github/workflows/**`，改了命名却
> 不触发门禁 = 假绿灯（#218.7 同源）。约定真源
> `.ai/conventions/8.12-发布产物命名.md`，接力 `issues/01-构建与环境-part15.md`。
> ⚠️ 本轮**只推 main 未推 rele**，签名链路完全未动。`b28d4399` 两个 run 全绿
> （`AI docs consistency` 43570409121 / `Android CI (Debug)` 43570409124，后者约 3m45s、
> 1860 例单测 0 失败、新命名门禁两步在 CI 均 ✓）；preview 已按短名出
> **`v0.13.1-dev-b28d439 · Preview`** + **`Vaultix-b28d439.apk`**（35.8 MB），
> 正文表版本 / 提交 / 构建 / 签名四项完整 ⇒ **#218 身份未退化**。
>
> 上一轮（同日）：**#291 两条安全红线修复 · 紧接 v0.13.1 发布** ——
> 用户「软件签名我一直放 GitHub Secrets，没问题；安全问题你决定如何修」⇒ 签名链路
> **完全不动**，安全侧由助手拍板：只修 S2（release 裸 `Log` 实收敛 8 处到唯一
> `VaultixLog` 出口，`vaultId` 经 `redact()` 脱敏）与 S3（生产 3 处 `!!` 改「局部快照
> + 空值有去向」，不用 `requireNotNull`），顺带收敛 `AutofillLogger` 让白名单精确到
> 单文件；新增 `check_production_safety.py` + 6 组自测并接 `ci-debug.yml` 两步。
> ⚠️ **不夹带**：S6 崩溃可取证（要「建」不是「修」，D07 脱敏边界待拍板）、CP 双能力
> 分歧（`decisions.md:66` 等真机 A/B）、厂商白名单引导、**S1 依赖解析门禁（仍是 P1
> 第一优先，不混进本提交）**。详见 `.ai/issues/01-构建与环境-part14.md`。
> ⚠️ 长期教训：**`BuildConfig.DEBUG` 由 buildType 决定、不由分支决定**，R8 只裁
> `if (BuildConfig.DEBUG) { … }` 整块，源码里一句裸 `Log.d` 在 release 照输出 ⇒
> 「main 与 rele 源码一致」**不等于**产物行为一致；生产日志必须走门面且敏感标识脱敏。
> 另一坑是「**同一判据存两份**」（Kotlin `nonUiCallSites` / Python `_ALLOW_HINTS` 各存
> 一份日志白名单），日志改 trailing lambda 后语句形状变了就误报，两处都要补（#160 同源）。
> ⚠️ **CI 首轮报红已修**：为消 `!!` 加的 `?: return` 让 `KdbxSyncOrchestrator.sync`
> 圈复杂度 15 > 14（detekt 上限），本地 37 项 Python 门禁 / typecheck 都查不出 AST
> 分支数 ⇒ 抽 `resolveSyncSource()` + 私有 sealed 结果类型压回 14，别用 `@Suppress`。
> 修红 `fcb77f9d` 后两 run 全绿、preview `v0.13.1-dev-fcb77f9` 已出；**只推 main 未推 rele**。
> ⚠️ 上一轮（同日）**v0.13.1 正式发布 + 上游改动搁置 + 月度排查约定**：
> 用户拍板「发一个 release；目前的上游改动对我意义不大，先搁置，以后每个月排查一次
> 上游的重大更新即可」。该轮纯发布 + 文档，未改生产代码。
> ⚠️ **发版纪律**：① 发版前先 `fetch --tags` —— 本地 `origin/rele` 缓存会过期，
> 曾停在 v0.12.0 发布点而误判「落后 70 个提交」，真实只落后 7 个；
> ② **必须先 bump `VERSION`** —— `v0.13.0` 已是 11-12 的 Latest 而 `VERSION` 仍写
> `0.13.0`，`release.yml` 有「删同版本旧 Release/tag 再重建」的幂等步骤，
> 不升版会**覆盖已发布版本**（本轮 0.13.0 → 0.13.1）；
> ③ 发布说明放 `Docs/release-notes/vX.Y.Z.md`，changelog 步骤**优先读手写版**，
> 别把文档回填 / CI 修红这类内部账贴给用户。
> ⚠️ **硬约束不变**：每次合入 `rele` 都要用户明确点头（`main` 与 `rele` 分开，
> 绝不擅自合）；本轮是用户授权后才快进 `rele` 触发 `release.yml`。
> 4 个 `SIGNING_*` Secrets 已配，正式包混淆 + 固定密钥签名，可与 preview 覆盖安装。
> 📅 **月度排查上游 = 文档约定，不是定时任务**：每月一次、只筛 major / 安全 /
> 互操作性硬 bug、出简报不动代码、到点由用户提醒；**不建 GitHub Actions 定时
> workflow、不建自动化任务**（避免又一套没人读的告警，同 `codeql.yml` 移除
> push 触发的判据）。真源：`bitwarden/android`（移动真源，非已归档的
> `bitwarden/mobile`）、`Kunzisoft/KeePassDX`、`PhilippC/keepass2android`。
> 2026-11 上游调研结论（A1 BE/BS `0/1`、A2 外部改动提示、NEW 崩溃可取证等）
> **用户已判定暂不采纳、全部不排期**，仅留 `next-steps.md` 的存档表。
> 上一轮：2026-11-13（**#290 点「注销」网盘账号闪退**（资源 ID 编译期内联为 0 /
> Compose 重组期崩溃）：真机日志两次 `Resources$NotFoundException: String resource
> ID #0x0`，栈在 `NoticeSnackbar` → `stringResource(0)`。11 条
> `const val SETTINGS_CLOUD_* = R.string.*` 被 Kotlin 内联成 **0**（AGP 编译期 R 类
> 是 `0x0` 占位，运行时才 `0x7f0f01xx`），`notice = 0` 直接杀进程。修法：11 条改
> 普通 `val`（`<clinit>` 读 `R$string.*` 真值）+ 两处变量式解析点过
> `safeStringRes()` 认 `Resources.ID_NULL` + 无效 id 消费与可见降级。
> ⚠️ 长期教训：**Android 编译期 R 类不是真值**，资源 id 永远不要写进
> `const val`（要运行时 `val` 或直接 `R.string.*`）；**Compose 重组期异常不经过
> `viewModelScope`**，`runCatching` / `CoroutineExceptionHandler` 全兜不住 ⇒
> 变量式 `stringResource(id)` 必须先验 `Resources.ID_NULL`；**`val` 与 `const val`
> 的差别要用 `javap -c` 看 `<clinit>` 才作数**；detekt 圈复杂度、门禁注释被另一门禁
> 误扫（`R.string.y` 示例）也是本轮实测。
> ⚠️ **订正 #289**：`probeWebDav()` 成功同样下发 0 ⇒ 两次闪退同源。#289 补的
> `launchGuarded` 仍必要（裸 launch 无全局兜底确实杀进程、重 IO 压主线程），但它兜的是
> **协程内部**异常，不是当时那次闪退的根因 —— 上一轮的完成口径再次被真机日志反转。
> 详情见 `issues/06-界面与交互-part28.md`；
> 上一轮 **#289 连上 WebDAV 后闪退、重进账号已添加**（协程异常边界 / 主线程 IO，
> 归因已收窄，见上）：「账号已添加」= **凭据已落盘** ⇒ 当时判定崩溃点在**成功之后**；
> 工程**没有全局 `CoroutineExceptionHandler`**（#98 实测），两个 ViewModel 全是裸
> `viewModelScope.launch` ⇒ 任一处抛出即**进程退出**，且凭据写入 / 自检 / 清单读取
> 全压在默认主线程。修法：共 10 个动作收口 `launchGuarded`（`runCatching` + 取消 /
> `Error` 原样重抛 + 异常转可见错误态与 `VaultixLog.e`）、重 IO 显式
> `withContext(Dispatchers.IO)`（⚠️ 不在统一入口改 dispatcher，MSAL 必须主线程）、
> 内部两处 `runCatching` 也区分取消以免误删凭据、添加页四动作同步收口。
> 详情见 `issues/06-界面与交互-part27.md`；
> 上一轮 **#288 坚果云 WebDAV 403「登录不上去」**（错误分类 / 连接自检 /
> 凭据隔离）：真机「测试连接 → 账号或密码不正确（HTTP 403）」。匿名 / 假凭据差分实测
> 12/12 全 401 ⇒ **403 是认证已通过后的服务端拒绝**，官方 FAQ 归因为微信二次验证 /
> 访问频率 / 应用密码被撤销 / 目录权限；旧实现把 401/403 合并成「密码错」，
> 用户只会无限重输。修法：`testConnection()` 主探 `PROPFIND Depth: 0`（与列目录同源、
> 405/501 才降级 HEAD、404 不再假报成功）、401/403 分流且在 **`errorMessage()` 共同出口**
> 也分流、表单补「应用密码 / 关二次验证」提示、新增 `webDavProductionClient()` 让
> **两个生产构造点**都用清掉 Bitwarden 拦截器的专用 client。
> ⚠️ 长期教训：**401 与 403 是两类用户动作，合并成一句话等于把用户锁死在错误解法上**；
> **自检与使用必须走同一个协议方法**（HEAD 探通不代表 PROPFIND 能列目录）；
> **错误分类要放在共同出口**，只在写入路径改会造出「同一状态码两套解释」；
> **上一轮静态排查的「最严重项」不一定是下一轮真机反馈的根因**（本轮已证伪 Bearer
> 覆盖是 403 的直接原因，但 P0 本身仍真实存在，顺手修掉）；
> **Kotlin 块注释可嵌套**，KDoc 里写出块注释起始符会把后面的代码整段吞进注释。
> 详情见 `issues/06-界面与交互-part26.md`；
> 上一轮 **#287 改完 KDBX 条目立刻返回等于没保存**（协程取消 / 写回持久性）：
> 用户补充「点保存后停 5 秒才生效、大部分人点完就返回」⇒ **判据第三次反转** —— 不是 #286
> 的同步闸门，而是写回协程跑在 `viewModelScope` 里被页面返回取消在 `Kdbx.verifyWrite()`
> 的 KDF 1~5 s 窗口内：`mutateLocked` 已换内存会话（本地立刻可见），脏缓存 /
> `markLocalEdited` / `enqueue` 全没跑 ⇒ #286 的双真源判据两个都干净 ⇒ 拉云端旧版覆盖。
> 修法四道防线（`serialWrite` 收口 `NonCancellable`、脏缓存提到自检前、`cacheRestore`
> 失败恢复、UI 层 `withContext(NonCancellable)`）。⚠️ 长期教训：
> **「先保证写回跑完，再谈同步闸门别覆盖」是串联不是并联** —— 上一轮的完成口径会被
> 下一轮真机反馈反转，越是「局部全绿」越要回查**调用链更早的那一段**；
> **数据落盘是原子动作，不该挂在页面生命周期上**（`deleteItem` 11-08 已中过同一坑，
> 防线要放共享咽喉而非逐个 ViewModel 打补丁）；**取消不是失败**（`CancellationException`
> 只重抛，取消态下跑回滚链会半途而废）；**`launch(NonCancellable)` 已 deprecated**，
> 统一 `launch { withContext(NonCancellable) { } }`；**`functionBody()` 要从签名起点截**
> （表达式体 `= withContext(...) { }` 的第一个 `{` 属于 lambda，从那里截会漏判）；
> **行为测试必须做反证**（撤掉 `NonCancellable` 后用例必须变红）。
> 详情见 `issues/06-界面与交互-part25.md`；
> 上一轮 **#286 OneDrive KDBX 改动被刷新覆盖**（数据完整性 / 同步状态机）：
> `hasUnsyncedLocalEdits()` 双真源唯一判据 + 下载前后两道刷新闸门 + `readRemoteCurrent`
> 回写前现查脏标记 + 冷启动 / 解锁补传，含「启动扫一次在锁态空转」的第二轮补正；
> 核心纪律 **DB 状态是展示快照、缓存脏标记才是事实**，详见 `issues/06-界面与交互-part24.md`；
> 上一轮 **#285 六组 UI / 主题 / KDBX 反馈**：网盘账号卡精修、域名分组
> 整体化、详情页长标题单行、「+」剪影卡改 M3 fixed accent roles、主题默认色与动态取色
> 修复、KDBX 顶栏统一显示 `KDBX`，六组全改生产代码。反编译取证两个主题根因：静态色板
> 一个 fixed role 都没传（关动态取色回退基线紫 / 开则壁纸色，两档跳变）+ `dynamicColor`
> 默认 `true` 绕过品牌浅色板；补齐 12 个 fixed 角色、三处默认值统一 `false`、
> `supportsDynamicColor()` 单一真源让低版本开关禁用 + 说明。**反转 #282 分组头成块**
> 与 **#282/#283 剪影卡 `xxxContainer` + alpha 分档**两套判据。
> ⚠️ 三条长期教训：**判据会随用户反馈反转，改生产代码前先确认旧门禁没钉住旧写法**、
> **色板「按规范取名」不等于颜色合规（fixed 色值也要量化验饱和度 / 对比度）**、
> **判「有没有某个参数」要走签名 helper 而不是 `functionBody()`**。
> 详情见 `issues/06-界面与交互-part23.md`；
> 上一轮 **#284 取消按钮规格统一 + KDBX 通行密钥排查**：用户指出设置页多处
> 「取消」大小 / 形态与正常按钮不一致 ⇒ 解包 material3 1.5.0-alpha16 反编译取证
> （`AlertDialogFlowRow` 就是 `FlowRow`、Dialog 全家零 `IntrinsicSize`），**推翻 #273 / #283
> 的 intrinsic 根因**：`width(IntrinsicSize.Min)` 把宽度钉死成最小固有宽度，#283 的
> `widthIn(min=MinWidth)` 只是把小方块托到 64dp，而 `DialogShell` 家族是原生 wrap-content
> ⇒ 两套规格并排。删固定宽度、只留宽度下限与显式 `contentPadding`，**反转 #283 规则 4**
> （禁止 `IntrinsicSize` / `width` / `height`），#282「取消必须有边框」不动；7 处旧注释订正。
> 另：KDBX **能**存通行密钥（codec → writer 加密字段 → mapper 读回、仓储已放行），
> 管理页结构完整，但 `toCredential()` 五项必填而 `SavePasskeyDialog` 不产出 `userHandle` /
> 允许 `userName` 留空 ⇒ **写入成功、重开库静默丢失**；修法 `WebAuthn.randomUserHandle()`
> 仅在没有真实 `user.id` 时兜底 + 补齐元数据 + 删诱导复用半成品的死代码，三层测试闭环。
> ⚠️ 两条长期教训：**观感问题也要先取证再改宽度**、**源码门禁要扫构造块而非整文件**。
> 详情见 `issues/06-界面与交互-part22.md`；
> 上一轮 **#283 深色模式光照重构 + 三组 M3 观感整改**：按用户要求先取证
> Material Dark theme / Apple Liquid Glass / 玻璃拟态三路深色规范，再把「白高光 + 黑内阴影
> + 8dp 黑外影全开满」收敛为 `glassLighting()` **一处定义的三档**（收敛**强度**不改色相，
> #281 边缘厚度与 #282 去细边线一个不动）；取消按钮补 M3 `MinWidth` 与显式 padding
> （22 个文件 60+ 调用点全走共用组件）；**反转 #282 分组计数胶囊判据**为低调纯文字。
> ⚠️ 两条长期教训：**门禁代码自己也要过门禁**（detekt 复杂度撞两次，靠拆小函数解决）、
> **常量类型变更必须全链路同步**（`RimLineColor: Color → RIM_LINE_ALPHA: Float` 曾留下
> 编译不过的半成品）。详情见 `issues/06-界面与交互-part21.md`；
> 上一轮 **#282 第五批界面 / 设置 / 条目 UI 整改**：五组反馈全改生产代码，
> **反转三处旧判据** —— ① 用户最新反馈覆盖 #266「裸云 = 地点」的**形状**判据，KDBX 云端库统一
> `CloudDone`，但本地 KDBX 不画云 / KDBX 不产出条目级同步态 / 三态枚举与读屏文案**一个不动**
> ⇒ **形状统一 ≠ 语义合并**；② 剪切板「取消」要边框，与 #275 规则 1 冲突 ⇒ **反转门禁**为
> 「单选项对话框退出按钮必须有边框」，不是偷偷改代码让旧规则继续绿（**判据不是誓言**，
> 反转要写明，别把旧结论留在 KDoc 里当现行判据）；③ #281 填充下界 `0.45→0.42` 是调参留痕，
> 边缘厚度判据（模糊 / rim / 内阴影）不动。底栏去细边线用「**中心更透、边缘更立**」：
> 删两档共有的 1dp `style.stroke` 整圈描边，边界交给 3dp 内阴影 + 镜面 rim，不回退 #281。
> 条目列表 M3 质感**只在绘制 / 布局阶段**动（分组头成块 + 计数 tonal 胶囊、副标题恒定一行且
> 类型徽标对齐详情页 `TypeBadge(NEUTRAL)`、行尾四枚点缀整组**一个**胶囊 + `hasRowTrailing()`
> 早退），零新增 State / 动画 / 层级；**标题补 `maxLines = 1` 是唯一显示行为变更**（密码页
> 原先折行、其余三页早已单行），单列第 5 条门禁钉住 —— 文档别把「本轮新增」写成「早就如此」。
> ⚠️ 两个坑：`replace_all` 删 Spacer 会连前导 `\n` 一起吞，
> 让相邻 composable 挤到同一行；`check_orphan_state.py` / `check_orphan_strings.py` 用 argparse，
> **不吃位置参数**，批量循环统一传根会 `rc=2`（是用错命令不是代码红）。
> 详见 `issues/06-界面与交互-part20.md`）；2026-11-11（**底栏材质分档 #281**：常态磨砂 + 液态玻璃质感回提；判据「玻璃感来自
> 对比不是透明度」、`DockMaterial` 两档共用采样链路、源层不再乘开关、API<31 仍降级实色，
> 玻璃单测 38 条，详见 `issues/06-界面与交互-part19.md`）；2026-11-11（**液态玻璃第六轮 #280**：修 `uGlow` 高斯量纲、表面流光 / 通透厚度搬回绘制层
> 覆盖 31+ 全档、SDF 梯度折射 + 按压透镜、真跟手与非对称时序；玻璃单测 31 条，详见
> `issues/06-界面与交互-part18.md`）；2026-11-11（**「不需要修」判定方案**：52 条分级登记 + 三问判定法 + 触发转修条件 +
> 自动门禁；订正日志门面 P0→P1、分支≠buildType；登记表见
> `Docs/progress/audit/evidence/no-fix-entries-2026-11-11.md`）；2026-11-11（**项目整体排查**：43 个坐标中 29 项已最新；`composeBom` / `material3` / `markdownRenderer` 三项禁单独升；「依赖解析结果 > 声明」实证；报告见 `Docs/progress/audit/project-audit-2026-11-11.md`）；2026-11-02（**v0.11.0 发版**：JSON→KDBX 做到逐字段无损 #219/#223/#224；发布流水线嵌套 `cd` 回归 #226 —— 报错文案与真实原因无关，查这类红要从第一条 `##[error]` 往上读）；2026-11-01（**#223 键名自造 ⇒ 与 KeePassXC 互不认：`card_*` / `identity_*` / `KP2A_URL_n` 改为照抄生态键名，旧 `VPX_*` 只读兼容**；此前 **#221 预览包 0 附件：`files:` 被粘进 `body:`，YAML 合法但键不存在**；此前 **#220 测试接缝赋值时机修复：CI 那条偶发红其实是「注入从未生效」**；此前 **JSON→KDBX 无损转换补齐 #219：卡/身份/SSH/密码历史/文件夹 读写两侧成对接上**；更早 **预览包身份 #218（含 218.4：APK v2 签名块解析器 + 自检 + 变异测试）**；更早 **两层锁 #214 = 「从不」档界面门禁 `AutoViewGate` + 新档位 `OnSystemLock`**；更早 开关双重取反 ⇒ 恒等映射 #213；命中框 52×32→52×48 #212；锁语义澄清 + 开发者「保持不锁」#210 / 通行密钥 type 串 #211；§9 顶部才是真源）。**本文件已压缩重写**：逐轮叙事折叠进
> 第 9 节「当前状态」与第 10 节「历史轮次索引」，只留「不知道就会写错、且错了不报错」的内容。
>
> ⚠️ **2026-09-26 起 §9 顶部才是"最近几轮"的唯一真源**；§10 的索引止于 2026-09-13，
> 之后不再逐条续写（避免两处漂移）。


---

## 1. 产品定位（2026-09-07 用户拍板）
- **Bitwarden 优先的客户端**，对标 **Keyguard 路线**（区别于 Monica / Bastion 的「本地优先·聚合」）
- 支持 **2 种库**：Bitwarden 云端（主）+ **KDBX 本地**（次）
- 不采纳 Bastion 的「私有本地库」—— 用开放标准 KDBX 承担本地角色，避免用户数据锁定

## 2. 架构约定
- 领域模型以 **Bitwarden `Cipher` 为规范模型（canonical）**，KDBX 为**降级映射端**
- 保真度三级：**无损 / 约定承载**（落 `Vaultix.*` 自定义字段）/ **有损**
  - 强制往返测试：`Bitwarden → VaultItem → KDBX → VaultItem → Bitwarden`
  - 有损字段必须在 `VaultCapabilities` 登记 + UI 提示，**禁止静默丢弃**
- 对齐 Bitwarden **官方客户端实际行为**（非仅文档）：KDF salt 为 UTF-8 字符串；
  `encKeyValidation` 明文为 UUID（非 `"Bitwarden"`）；Vaultwarden 忽略 `sinceRevisionDate`
- **DTO 有字段 ≠ 数据不丢**：新增/核对字段必须逐处确认 `toDomain` 读、`toRequest` 写、
  `toUpdateRequest` 写，并补单测（本项目最贵教训之一）
- **多库锁模型（2026-09-29 定稿）**：一栋房子，一扇门，N 个房间；任何「锁」只动自己那一层
  —— 门锁/房钥匙**全局**、房间/档位**每库**（D3 施工中）、多 KDBX 仍受 #60 内存约束。
  **动锁/解锁/信封相关代码前必读** [`decisions/多库锁模型-定稿.md`](./decisions/多库锁模型-定稿.md)

## 3. 里程碑
| 期 | 内容 | 状态 |
|---|---|---|
| M0 | 基础骨架 + `core:crypto` | ✅ DONE |
| M1 | **Bitwarden 同步** | ✅ 基本收官（等 824c432 三项最终确认） |
| M2 | KDBX 引擎 + 集成 | ✅ **阶段 A（只读）+ 阶段 B（写回）均已可用**：整库写回（`Kdbx.save`/`saveVia`，网盘同步真调用）+ **条目级编辑全部放开**（`KdbxItemRepository` 五动作、`ItemRepositoryImpl` 已分流；2026-10-13 通行密钥也放开）。2026-10-25 补上**写回基线**（#185）——「令牌对得上 ≠ 内容来源对得上」那条静默覆盖路径已两道防线封住；2026-10-26 把**内容指纹补成全字段**（#190）——否则那道防线在「改网址/改 TOTP/换文件夹」上恒失效。剩余：真机 W6 互操作验收 |
| M2-a | 自动填充服务（提前启动） | 🔄 主体已落地；继续按真机反馈打磨 |
| M3 | 平台集成（Autofill / 安全中心） | ⬜ autofill 已并入 M2-a；安全中心待做 |
| M4 / M5 | 发布准备 / 1.0 | ⬜ TODO |

## 4. 技术栈与硬约束
Gradle 9.8.2 / AGP 9.5.0 / Kotlin 2.4.21 / KSP 2.3.13 / Hilt 2.60.1 / compileSdk 37 / JDK 17

> ⚠️ **2026-11-11 按 `libs.versions.toml` + wrapper 订正**：旧口径
> `9.5.1 / 9.3.2 / 2.4.10 / 2.3.11` 曾长期留在本节，是整体排查报告 §1.4 版本漂移的**第 5 处**
> （在 AI 必读文档里，危害比版本目录注释更大）。
> **版本类事实只信版本目录与 wrapper，不信记忆正文**；正文只记约束与 why。

- **Hilt 与 Kotlin 强绑定**：Kotlin 2.4.x → Hilt **2.60.1**；AGP 9 要求 Hilt ≥ 2.59
- AGP 9 **禁止** apply `kotlin-android`（内置 Kotlin 冲突）
- version catalog 别名避免 `kotlin-` 前缀（撞内置 `kotlin {}` DSL）；KGP 用别名 `kgp`
- 类型安全项目访问器需 `enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")`
- 本机 SDK 在 `C:\AndroidSDK`，**无 android-36** ⇒ compileSdk **必须 ≥ 37**
- **daemon 堆各 4g**（`org.gradle.jvmargs` 与 `kotlin.daemon.jvmargs`），**禁止回退 2g**
  （含多 Compose 模块 + Bitwarden 全载荷映射，分析大型 composable 时易 OOM）
- **detekt `2.0.0-alpha.6`**（1.23.x 不可用）。⚠️ 官方兼容表写 Kotlin 2.4.10 / AGP 9.3.1 /
  Gradle 9.6.1，**已过期**：本项目 2.4.21 / 9.5.0 / 9.8.2 下 CI `detekt` 绿。
  升 Gradle 9.9.1 前先单独试 `detekt --configuration-cache`，别整条 CI 一起推
  - 阈值 = `Docs/16` 硬上限：`LongMethod ≤ 150` / `LargeClass ≤ 1200` / 参数 ≤ 8 / 单文件 ≤ 60 函数
  - **行长上限 120**，按 Kotlin `String.length`（UTF-16）算 —— CJK 按**字符**，别用字节数
  - **`ComplexCondition` 阈值 3**（比默认 4 严）
  - Compose `@Composable` PascalCase、命名参数 MagicNumber 已豁免
- **`offline` flavor 暂停参与构建**（2026-09-09 拍板）：CI 收敛为 `assembleFullDebug` /
  `lintFullDebug` / `assembleFullRelease`，本地门禁也只跑 full。flavor 定义与 `AppFlavor`
  分支代码保留在仓库，恢复点写在 workflow 注释里

## 5. 协议、代码来源与参考源
- Vaultix = **GPL-3.0**（2026-09-07 从 MIT 切换）；搬运文件**必须**带溯源声明
- **Bastion**（GPL-3.0，Copyright 2025 JoyinJoester）= 主要搬运源，双方均 GPL ⇒ 合法
- **Keyguard = "All Rights Reserved" / 仅个人使用授权** ⇒ **禁止复用代码**，仅可参考 UI 交互
- 参考源位置：
  | 项目 | 路径 | 说明 |
  |---|---|---|
  | Bastion | `reference/bastion/`（**仓内 vendored @369ed56**） | 只读参考，不参与构建/detekt |
  | Bitwarden Android | `D:\Vaultix-refs\bitwarden-android`（仓外，浅克隆） | **功能层真源** |
  | Keyguard | `D:\Vaultix-refs\keyguard-app`（仓外，浅克隆） | **仅 UI 交互参考**，含 `androidLibAutofill/` |
  | kotpass | `D:\Vaultix-refs\kotpass`（仓外，浅克隆） | KDBX 引擎上游源码；**依赖版本以 `libs.versions.toml` 为准** |
- 查参考实现**先读本地**，不必联网；刷新方式与当前 HEAD 见
  [`conventions/8.10`](conventions/8.10-架构与目录地图.md) §6.1 与 `issues/01` §42。
- **复用判断口诀**：搬「思想」和「无依赖的核」，**不搬**「缠成一团的业务实现」。
  可搬 ✅ 安全策略 / 算法 / 流程模式（空库保护、失败分类、KDF、401 刷新）；
  不可搬 ❌ 强耦合其模型与存储的巨型实现（`BitwardenSyncService.kt` 2594 行、
  `AddEditPasswordScreen` 3500 行）、UI 层（缠 SettingsManager）
- 对齐字段**优先查 Bitwarden 官方**（clients / SDK），不要只看 Bastion
- 遇协议层争议 → **先拉规范原文逐字比对**（用户原话：「应该是有标准的才对」）

## 6. 目标平台、发布与签名
- **Android 17 = API 37**：minSdk 26 / targetSdk 37 / compileSdk 37；只出 `arm64-v8a`
- **本地只小编译不出包，GitHub Actions 负责出包**：main → debug preview；
  `rele` 分支或 `v*` tag → 签名 release APK
- CI 脚本 `.github/scripts/ensure-android-sdk.sh` 必须装 `platforms;android-37`；
  runner 上目录名可能是 `android-37.0` ⇒ **校验用前缀匹配 `android-37*`**（保持 LF 换行）
- 签名：4 个 `SIGNING_*` Secret 已上传；jks 本体 `D:\vaultix-release.jks`（**项目外**）、
  alias `vaultix`；密码在 `D:\vaultix-signing-passwords.txt`（项目外）。
  ⚠️ **jks + 密码缺一即无法再发布更新**，需用户自行备份
- **jks 是 PKCS12 ⇒ 私钥密码 = store 密码**（`SIGNING_KEY_PASSWORD = STORE_PASSWORD`，不可拆开）
- GitHub Secrets **不会自动变环境变量** ⇒ workflow 必须用 step `env:` 显式注入
- **判定签名只信 CI 日志的 notice 行**：`##[notice]固定密钥解码并校验通过`（成功）/
  `##[warning]…一次性`（失败）。两个分支的 echo 都会打印，**不要信脚本回显**
- **CI 已修的 7 类坑（勿回退）**：① SDK 装 `android-37`；② 校验改前缀匹配；
  ③ 取 APK 改用 `find`（多 flavor 展开会 too many arguments）；④ workflow `paths` 必须含
  `.sh` / `.toml` / `.github/scripts/**`；⑤ 歧义任务改显式 variant（`lintFullDebug` /
  `testFullDebugUnitTest`）；⑥ lint 步骤加 `--no-configuration-cache`；
  ⑦ androidTest 补 Compose BOM。另：单测步骤必须**显式列出有真用例的模块**（如 `:core:crypto`）
- `ci-debug.yml` 的固定密钥解码**不按事件名 gating**（`event_name != 'pull_request'`），
  改按磁盘上是否有 `release.jks` 注入 —— 否则手动触发的包含一次性 debug key，
  **盖不上 preview 包**（用户只能卸载重装，数据 + Keystore 全丢，伪装成「指纹解锁被清除」）
- **CI 的 non-blocking 步骤**（`Run unit tests (non-blocking)`）失败**不会**让 run 变红，
  但会留 annotation ⇒ **沉默的债**，需定期巡检

## 7. 协作文件夹（均已入库，便于 AI 接力）

> ⚠️ **2026-09-13 起「大文件」统一改为「索引 + 分篇」**：入口保持稳定路径，正文按主题分篇、
> **按需只开一篇**（别全读 —— 全读会把真正需要的上下文挤掉）。仓库里 115 处
> 「见 `.ai/ISSUES.md` #NN」的引用仍然有效：先看索引的「编号 → 分篇」表，再跳分篇。

- `Docs/progress/`：`environment` / `current-status` / `next-steps`（**待办唯一真源**）/
  `decisions` / `main-shell-migration` / **`perf-plan.md`（性能专项）** / `audit/`
- `.ai/`：
  - `MEMORY.md` —— 本文件（接力起手式：定位/架构/约会速查索引入口）
  - **`conventions/`** —— §8「长期约定速查」的正文分篇（`8.1-自动填充` … `8.10-架构与目录地图`）
  - **`decisions/`** —— **逻辑定稿**（用户已拍板的方向，**别重新论证**）：
    `快速解锁房子化-两级钥匙层级-定稿.md`（快速解锁现行真源，2026-09-28 起修订前两篇）、
    `设置页信息架构-定稿.md`、`通行密钥UV豁免-定稿.md`
  - `ISSUES.md` —— **索引**（编号 → 分篇）
  - **`issues/`** —— 坑的正文分篇（`01-构建与环境` … `07-数据与同步`，**含推翻链，接力必读**）
  - `SESSION-*.md` —— 会话日志（逐轮流水，append-only）
  - `README.md` —— 索引
  - **`HANDOFF-*.md` —— 接力入口（新会话先读这个）**：
    `HANDOFF-2026-10-02.md`（双库审计批次 A 收口 · **剩余任务四类清单 + 三条纪律**）

---

## 8. 长期约定速查（写代码前必读）

> ⚠️ 2026-09-13 起本节的正文**按主题拆到 `conventions/` 分篇** —— **只读你这次要动的那一篇**，
> 不要全读（原本节约 250 行，全读会挤掉真正需要的上下文）。

| 分篇 | 主题 | 条目 |
|---|---|---|
| [8.1 自动填充](./conventions/8.1-自动填充.md) | 自动填充 | 16 |
| [8.2 锁与解锁](./conventions/8.2-锁与解锁.md) | 锁与解锁 | 6 |
| [8.3 M2KDBX](./conventions/8.3-M2KDBX.md) | M2KDBX | 12 |
| [8.4 UI·观感](./conventions/8.4-UI·观感.md) | UI·观感（含**三张尺寸表分工** + **中文文案哨兵** + **对话框动作槽的 intrinsic 坑 / 右侧固定宽度 = 左侧固定损失**） | 15 |
| [8.5 通行密钥](./conventions/8.5-通行密钥.md) | 通行密钥 | 12 |
| [8.6 工程质量](./conventions/8.6-工程质量.md) | 工程质量 | 12 |
| [8.7 环境](./conventions/8.7-环境.md) | 环境（含**沙箱内真编译 + 真跑单测**，`--all` 可批量巡检全仓，无 SDK 也能跑） | 10 |
| [8.8 M3Expressive](./conventions/8.8-M3Expressive-采纳范围与顺序.md) | M3E（2026）采纳范围与顺序 | — |
| [8.9 文档分篇](./conventions/8.9-文档分篇.md) | 文档分篇（防超长上下文） | 5 |
| [8.10 架构与目录地图](./conventions/8.10-架构与目录地图.md) | **东西在哪 + 该信哪份文档**（接力地图） | — |
| [8.11 七类不报错的错](./conventions/8.11-七类不报错的错.md) | **门禁全绿但内容错**的七种形态 + 各自该配的检查 | 7 |


## 9. 当前状态与下一批（接力起手式）

> ⚠️ 2026-11-01 起本节**只留指针**（8.9 §2：入口文件只留指针 + 一句话摘要）。
>
> - **当前状态 / 下一批**：`.ai/README.md` 顶部「🕐 最新状态」（**唯一真源**，倒序）；
> - **逐轮细节**：`.ai/SESSION-YYYY-MM-DD.md`（按天一篇）；
> - **判据沉淀**：[8.11 七类「不报错的错」](./conventions/8.11-七类不报错的错.md)；
> - **项目整体排查（2026-11-11）**：[`Docs/progress/audit/project-audit-2026-11-11.md`](../Docs/progress/audit/project-audit-2026-11-11.md)
>   —— 依赖矩阵 / 规范符合性 / 稳定性与性能方案；**只出报告，未改生产代码**；
> - **坚果云 WebDAV 403 登录不上去（2026-11-13）**：[`#288` 接力记录](./issues/06-界面与交互-part26.md)
>   —— 403 不是密码错（认证已过、服务端拒绝），自检改 `PROPFIND Depth: 0`、
>   401/403 分流、表单补应用密码提示、WebDAV 专用 client 隔离 Bitwarden 拦截器
> - **改完 KDBX 条目立刻返回等于没保存（2026-11-12）**：[`#287` 接力记录](./issues/06-界面与交互-part25.md)
>   —— **不是 #286 的同步闸门，是更前面的写回持久性**；`viewModelScope` 被页面返回取消
>   在 `Kdbx.verifyWrite()` 的 KDF 几秒窗口里，会话已换而脏标记没落 ⇒ 双真源两个都干净。
>   核心纪律：**先保证写回跑完，再谈同步闸门别覆盖**（串联不是并联）；
>   **落盘是原子动作，防线放在共享咽喉 `serialWrite`，别逐个 ViewModel 补**；
>   **取消不是失败**（取消态跑回滚链必半途而废）；
>   `launch(NonCancellable)` 已 deprecated ⇒ 用 `withContext(NonCancellable)`；
>   源码门禁判表达式体函数要从**签名起点**配平括号；
> - **OneDrive KDBX 改动被刷新覆盖（2026-11-12）**：[`#286` 接力记录](./issues/06-界面与交互-part24.md)
>   —— **不是 UI 观感，是数据完整性**；两个叠加根因：① 刷新闸门只读 DB 状态，
>   而自动上传把 `PENDING_UPLOAD` 洗成 `SYNCING`/`FAILED`，`impliesLocalChanges` 不认
>   ⇒ 拉远端旧字节换会话并清掉脏缓存；② `enqueue` 只在保存那一刻调用，无补传入口。
>   核心纪律：**DB 状态是展示用的瞬时快照，缓存里的 `pendingLocalEdits` 才是
>   「本地改动还在不在」的事实**（与 11-07 `hasWork`/`sync` 同一条，判据只能有一份）；
>   **「改动不丢」与「自动收敛」是两件事** —— 闸门保前者、补传管后者；
>   **局部验证全绿 ≠ 链路闭环** —— `saveVia` 要内存会话，冷启动锁态的「启动扫一次」
>   全是空转，最后靠订阅解锁事件才接上；「下载前判一次」也覆盖不了下载那 1–10 s 的窗口，
>   旧 KDoc 自称覆盖是错的，要看语句顺序而不是注释。
> - **第五批界面 / 设置 / 条目 UI 整改（2026-11-12）**：[`#282` 接力记录](./issues/06-界面与交互-part20.md)
>   —— 五组用户反馈（底栏细边线 + 通透度、云图标、剪影配色、设置三处、条目 M3 质感）
>   **全改生产代码 + 反转三处旧判据**；核心两条：**形状统一 ≠ 语义合并**（云图标改形状、
>   三态枚举与读屏文案不动）、**判据不是誓言**（用户反馈覆盖旧结论要反转门禁并写明，
>   不是偷偷改代码让旧规则继续绿，更不是把旧结论留在 KDoc 里当现行判据）；
> - **深色模式光照重构（2026-11-12）**：[`#283` 接力记录](./issues/06-界面与交互-part21.md)
>   —— 用户要求「仔细看看优秀的项目是如何处理的」⇒ 先取证 Material Dark theme /
>   Apple Liquid Glass / 玻璃拟态三路规范，再收敛「白高光 + 黑内阴影 + 8dp 黑外影全开满」；
>   **深色下 elevation 靠表面色阶、不靠自定义 drop shadow**；玻璃受光边收敛**强度**而非色相
>   （改灰会丢方向感）；同类装饰若 `Frosted` / `Liquid` 两档共用，深色问题必然同时命中两档。
>   底栏「中心更透、边缘更立」、条目列表「只在绘制 / 布局阶段动、零新增 State」；
> - **底栏材质分档（2026-11-11 中午）**：[`#281` 接力记录](./issues/06-界面与交互-part19.md)
>   —— 「不开液态玻璃时平常状态也要通透磨砂」+ 液态玻璃质感回提；**判据：玻璃感来自
>   「透出内容」与「玻璃自身」的对比，不是越透越好**（11-09 起一路调淡调没了自我）；
>   `glassSourceActive` 只看系统能力、不乘开关，否则磨砂糊到空背景；**改了生产代码**；
> - **液态玻璃第六轮（2026-11-11）**：[`#280` 接力记录](./issues/06-界面与交互-part18.md)
>   —— 「通透 / 流光 / 折射」五处没接通的判据：高斯量纲 `w²`、表面层不能只放 API 33+、
>   SDF 梯度法线、跟手与零重组兼得、**改了生产代码**；
> - **⚠️ 排查 / 整改开工前必读**：[「不需要修」登记表（52 条）](../Docs/progress/audit/evidence/no-fix-entries-2026-11-11.md)
>   与[判定方案](../Docs/progress/audit/no-fix-register-2026-11-11.md) —— 产出的待修项先与登记 ID 比对，
>   命中即引用登记，不要重写理由、更不要重新列成待办（有 `check_no_fix_register.py` 门禁）；
> - **历史轮次状态块**（2026-09 ~ 2026-11，原 §9 正文）：
>   [`archive/MEMORY-9-历史状态-2026-09至11.md`](./archive/MEMORY-9-历史状态-2026-09至11.md)
>   —— **是历史，不要当现状读。**

## 10. 历史轮次索引（细节见 `.ai/SESSION-*.md` 与 `.ai/ISSUES.md`）

> 只留「一句话结论 + 提交号」，用于快速定位；**细节不要从本节推**。

### 2026-09-07 ~ 09-08（M0 / M1 建设）
| 轮次 | 结论 | commit |
|---|---|---|
| M0 骨架 | core:crypto；行覆盖 91.4% | — |
| Bitwarden 认证 | prelogin → MasterKey → masterPasswordHash → connect/token；盐 = `email.trim().lowercase()`；Kdf 0=PBKDF2 / 1=Argon2id（缺省 64/4）；refresh 用 `Mutex` 串行化 | — |
| 同步编排 | 推送 dirty → 预检 revision → 全量拉取 → 空库保护（**服务端 0 条但本地有数据必须阻止**，防不可逆清空）→ 落库；失败五分类 | — |
| P0 最小闭环 | 库列表 → 连接 → 解锁 → 条目列表 → 新建；`VaultEntity.id = 规范化服务器 URL`（同一服务器仅支持一个账号，已记录） | — |
| 打卡 1~5 | 详情/编辑/软删除 + `VaultixClipboard` + 自动锁定 + 2FA 登录 + 本地快速解锁 | — |
| 批 1 数据安全 | DTO 全载荷 + 合并更新 + type5 建模 + 类型守恒守卫 + 全量后 prune + flush 4xx 弃单 | `b0ad421` |
| 回收站视图 | 恢复 / 永久删除（本地先行 + 队列） | `1d0f299` |
| 登录失效修复 | 预挂 Bearer + 到期前 60s 预刷新 + 刷新失败三分（400/401 失效，其余可重试）+ 解锁路径 `registerServer` | `d689a37` |
| 同步触发收敛 | 移除进页/回前台自动拉取；自动同步 = flush；拉取 = 手动 | `824c432` |
| 对齐补齐 | `folder/favorite/reprompt/secureNote` 进领域模型（**DTO 有字段 ≠ 数据不丢**这条教训的出处） | `e6b05d6` / `af41c9e` |
| 身份全字段 | `VaultIdentity` **18** 字段 + overlay 写回（**不改 overlay「可编辑」就是 UI 假象**） | — |
| linkedId | 官方是**分段编码**（登录 100 / 卡 300 / 身份 400），不是顺序编号 | — |
| 扫码 | **CameraX + ZXing**（不选 ML Kit：国内依赖 GMS 必踩坑） | — |

### 2026-09-09 ~ 09-10（M2-a 自动填充 / CP 集成）
| 轮次 | 结论 | commit |
|---|---|---|
| autofill 骨架 | `AssistStructureParser` + `BitwardenLikeAutofillMatcher` + `FillPlanner`；PSL 用完整 Mozilla 表 | `a06f037`/`f0a7cb4`/`ea78ee6`/`dffc490` |
| **CP 总根因** | manifest intent-filter action 误写 `android.credentials.CredentialProviderService`（**漏 `service.` 段**）⇒ 系统从未发现 Vaultix 是 Provider ⇒ 无启用项 / `credential_service` 恒空 / Edge 永不弹 | `f474654` |
| 认证回灌 | Activity 复用后台 task（`taskAffinity` 独立）+ `setResult` 改 `onResume` + 去 `NEW_TASK` + 去 `singleTask` | `dba5ae1`/`f474654`/`e52779e` |
| credentials 版本 | 1.3.0 → **1.6.0**（1.5.0 才引入「凭据选择二级 UI」，Chromium Android 14+ 依赖它） | — |
| 保存流程 | `onSaveRequest` + `AutofillSaveActivity` + `SaveInfo` | `a90e2d5` |
| 快捷入口 | 磁贴 / 手动填充 / 智能复制（**都不依赖无障碍**） | `00f4235` |
| 设置页状态卡 | 三态（未启用/需注意/正常）；`AutofillStatusChecker` 两步判定；**读不到按「已启用」** | `be8a5bf` |
| 只发 full | offline flavor 暂停参与构建 | `b64ccb6` |

### 2026-09-11（锁态模型重写 / CI 转绿）
| 轮次 | 结论 | commit |
|---|---|---|
| 锁态重写 | 按 Bitwarden 换 `VaultTimeout` sealed class + 定时器模型；**删掉自造的 `CredentialFlowGuard`**（`Long.MIN_VALUE` 溢出 ⇒ 自动锁定被永久抑制） | 第 32 轮 |
| CI 转绿 | detekt 门禁 + 修 3 处 `Int?` 编译错误（**被 detekt 掩盖**） | `24af692` |
| 搜索框 | 按 Bitwarden 重写（不进 LargeTopAppBar） | 第 33 轮 |

### 2026-09-12（通行密钥收官 / 观感批次 / KDBX）
| 轮次 | 结论 | commit |
|---|---|---|
| 启动死锁 | `remember { resolveStartDestination }` 固化首帧错误结论 + loading 无出口 ⇒ 永久转圈；补 `Splash`/`Onboarding` 态 | `22d7273` |
| 主界面骨架 | Bastion 式 Tab 容器 + `ActiveVaultStore.resolve()`；**多库是筛选维度而非导航层** | `7a99635` |
| passkey 二次 Base64 | `rawId`/`userHandle` 被二次解码（b64url ↔ 标准 Base64 失配） | `1d2d242` |
| clientDataJSON | **回退占位符**（推翻第三十轮，以 W3C 规范为准） | `aa5fa27` |
| rawId UUID 分支 | UUID 文本被误判成 base64 ⇒ 补 16 字节分支；**真机重登 GitHub 通过，正式结案** | `8fd64f5` |
| Fill Assist | 完整搬运（服务端规则 + 6h 缓存 + 独立开关） | `9fca5ab` |
| 误弹检测 | 完全对齐 Bitwarden（分类结果即证据） | `59b57e8` |
| Edge 账号框 P0 | 浏览器整棵 DOM 可填 + `node.text` 污染语义 ⇒ 节点准入闸 + 信号改 `formSignalOf` | `4cc4dc1` |
| 观感批次 | 卡片外框统一 / 分组 / 按住滑动删除 / 沉浸式顶栏 / 统一进度条 / 设置页对齐 | `310bb25`/`cb6cbad` |
| KDBX 引擎 | kotpass 读路径 + 映射 + 往返测试 10/10 | `879e7c1` |
| 锁/解锁 1b~4 | 查看层锁 / 退出数据库 / 解锁即回填 | `5682bc6` |
| 第 2/3/4 批 | 顶栏胶囊化 + 站点图标 + KDBX 集成 + codec | `e88bda2`/`93c814c`/`fcaf918` |

### 2026-09-13（第四十九轮 · 用户一次报 8 件事）
| 轮次 | 结论 | commit |
|---|---|---|
| P0 解锁判据 | 「**存在**锁定的库」≠「**当前**库锁定」⇒ 候选全灭 + **无限解锁环** | `bc09995` |
| 布局三症 | 让位写在外层容器 padding ⇒ 筛选条压首条 / 上下不沉浸 / 搜索黑横幅 + 返回退桌面 | `bc09995` |
| 滑删反馈 | 手势**早就接了**、只是没有可见反馈 ⇒ 用户以为没做 | `bc09995` |
| KDBX 入口 | 添加库入口挂在**不可达路由**后面 ⇒ 集成交付了却用不到 | `bc09995` |
| 观感 | 全局输入框圆角 / 类型彩色徽标 / 详情图标头部 / 验证码字体 / 填充下拉实底 | `bc09995` |
| 记忆归档 | ISSUES #66~#69 + 四份接力文件同步 | `678be0d` |

### 2026-09-13（第五十轮 · 睡前 5 bug + 1 美化）
| 轮次 | 结论 | commit |
|---|---|---|
| 切页闪 | cross-fade **进出不同步** ⇒ 中间帧双向半透明，背景漏光 25%（深色 = 闪光） | `23c3629` |
| 倒计时条 | 进度条未随滚动折叠；对齐 Bastion `lerp(44.dp, 0.dp, frac)` + `tween(200)` | `23c3629` |
| 卡片按钮 / 多选 | 主操作 = 点卡片，低频 = MoreVert 菜单，批量 = 长按选择（Bastion 规格） | `23c3629` |
| 填充下拉 | RemoteViews 有硬边界（阴影/水波纹/网络全不支持）⇒ 图标 App 侧合成 Bitmap | `23c3629` |
| 解锁慢 | `viewModelScope.launch` **默认主线程**，Keystore / 密钥派生必须显式切 IO + 预热 cipher | `23c3629` |
| 美化 | 表单分区图标化 + 条目行尾收藏星标 | `23c3629` |

### 2026-09-13（第五十一轮 · 用户复盘后 6 条反馈）
| 轮次 | 结论 | commit |
|---|---|---|
| 验证码页沉浸 | 让位又写回了**滚动容器外的 padding** ⇒ 内容永远画不到顶栏区域（**#67 同根因残留**） | `d062792` |
| 手势分层 | 长按只进选择、**红底与位移只由手指驱动**；删除底改**常驻** + alpha，去条件式增删节点 | `d062792` |
| 填充下拉 M3 | RemoteViews 只能对齐**尺寸与静态配色**；M3 `ListItem` 规格：56dp / 40dp icon container / 16dp / 16·14sp；`drawable-night/` 给深色底板 | `d062792` |
| 指纹图标 | 长文案按钮 → **64dp 大号指纹图标**（primary 色）夹在密码框与灰色解锁按钮之间 | `d062792` |
| 云同步图标 | `PendingOp` 取 `op IN ('CREATE','UPDATE')` 作判据（**判定集合必须 = 展示集合**）；Flow 自动翻转；KDBX 恒空 | `d062792` |
| 下拉空隙 | 指示器默认贴容器顶 ⇒ 与让位后的首条之间是纯背景；自定义 indicator 加 `padding(top = topInset)` | `d062792` |

> **踩坑全表**（现象 → 根因 → 解法，编号 #1~**#126**，索引见 `.ai/ISSUES.md`）：
> ⚠️ **条数别信记忆** —— 2026-09-26 体检发现**7 篇里 6 篇的计数都是错的**（见 §9 本轮第 7 条）。
> ⚠️ 其中 **#35 ↔ #43 ↔ #39 是一条「推翻链」**（passkey clientDataJSON 的错判与更正），
> 接力时必须先看懂，不要只看旧条目就动手。

> ⚠️ **本索引止于 2026-09-13（第五十一轮）** —— 之后不再逐条续写，避免与 §9 两处漂移。
> **§9 才是"当前状态 + 最近几轮"的真源**，逐日细节在 `.ai/SESSION-YYYY-MM-DD.md`。
> 2026-09-14 起的轮次请直接看 §9 顶部与对应的 SESSION 文件；最近几轮是：
> - `SESSION-2026-10-19.md` —— **UI 设计审计 §4 五个施工项 P0→P2 全部落地**
>   （Preview 基建 / 底部让位真 bug / 主 CTA 收敛 / 空态与圆角收敛），
>   388 例 0 失败；新增判据 7 条（见 §9 顶部）。
> - `SESSION-2026-10-16.md` —— **A4 安全笔记类型往返翻转 + A6 标准字段内存保护丢失 +
>   W5 JSON⇄KDBX 双向转换落地**（`3fc8649` / `d50463f` / `6ae9bcd`，
>   CI `38894211052` + `38898302875` + `38927742868`；1142 例 0 失败；
>   新增坑 #169 / #170 / #171；A5 时间戳提案查证后驳回）。
> - `SESSION-2026-10-14.md` —— **KDBX × Bitwarden 边界审计五条修完**
>   （B6 通行密钥写回 / A1 收藏 / A2 文件夹 / A3 类型裁剪+硬闸 / B5 忘记 PIN #161），
>   CI `38495406982` 实证 1096 例 0 失败；新增坑 #164–#168。
> - `SESSION-2026-10-12.md` —— **CI 单测硬门禁修复**（`f470bc4`，两处测试缺陷，
>   未动产品代码；教训：一条测试可能因前半段异常从未执行到后半段断言）。
> - `SESSION-2026-10-05.md` 至 `SESSION-2026-10-07.md` —— **JSON⇄KDBX 无损互转 W1–W4**
>   （`KdbxFieldKeys` 单一真源 / `KdbxPasskeyCodec` 10 键 / TOTP 往返钉死 /
>   `VPX_` 工具区多 URL 降级）。**W5 转换入口已于 2026-10-16 落地**（见 §9 顶部与
>   next-steps），W6 真机互操作待真机。
> - `SESSION-2026-09-26.md` —— **设置页缺陷修复（开关「不猜状态」#120、快解三态开关 #121）
>   + 两个新探针（都坏过 #124/#126）+ detekt 阈值勘误 #123 + 七篇计数校正**。
>   **下一轮起点 = 开放 KDBX 单条编辑（R-6…R-9）**，该文件 §7 是完整交接。
