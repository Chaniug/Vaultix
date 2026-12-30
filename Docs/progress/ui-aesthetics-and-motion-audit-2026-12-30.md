# UI 高级感、按钮层级与动效深度排查（2026-12-30）

> 背景：用户拍板「当年受代码脑库（参考项目 Bastion）影响，架构与动效设计受旧限制；现在有更先进的架构与编译工具，老旧的东西需要更新」，不再把旧移植规格当不可碰的红线。
> 方法：源码静态统计 + 精确行号核实 + Material 3 Expressive（2026）与 Apple HIG 对照。方案 B（设置网格与 D1 拆卡）已另行完成并装机。
> 配套厂商「无缝过渡动画」专项见姊妹篇 `sharedview-kit-integration-eval-2026-12-30.md`。

---

## 一、先交代边界：哪些是「当年踩坑教训」，哪些是「照搬规格的时代局限」

> 本章回答什么问题：既然可以推翻老旧东西，哪些坑是曾经真机翻过车、翻案时绝不能重踩的？

- **Bastion 移植规格残留的规模**：源码注释与规格里引用 `Bastion` 的有 **151 个 `.kt` 文件、405 处**。
  典型例子就是刚修掉的 `SettingsRow`：Bastion 原本是「每行一张 20dp 圆角独立卡」，行内规格是 `20dp 内边距 + 28dp 图标槽 + 18dp 间距 + minHeight 72dp`；Vaultix 后来改成「一组一张卡（外边距 16dp）」却原封照搬了行内参数，造成「文字左缘 82dp、组标题在 16dp」错位。这类**照搬规格**现在可以大胆改成 M3 原生几何。
- **当年禁横向位移/共享元素的真因（血泪数据，不是审美洁癖）**：
  - `.ai/conventions/8.8`（#87）与 `SettingsTransitions.kt` 演进表记载：2026 年 9~12 月试了三版横向转场——
    - v1 位移 1/16 屏：真机单帧 **50~74ms（布局耗时 39.6ms）**，被报卡顿；
    - v2 让位 60ms 不对称：旧页先消失新页才到，被报「和常见项目不对」；
    - v3 Material 官方 `slideIntoContainer`（300/200ms、1/4 屏位移）：你真机反馈「**闪一下然后往右边滑，浅色下尤其难受**」。
  - `VaultListScreen.kt:215-216` 同样记载：禁跨 NavHost 共享元素是因为当年 alpha 版 `SharedTransitionLayout` + **`SizeTransform`（动画时改布局测量尺寸）** 翻过车。
- **结论（这次升级的核心原则）**：**不再走「整屏两页硬纸板错位横滑」和「SizeTransform 改测量尺寸」这两条老路**；改用现代 Android（Compose `graphicsLayer` 纯变换不触发重新测量 + `MotionScheme` 弹簧令牌 + 容器变换）实现高级感。当年 v1 在旧 Compose、无 Baseline Profile 环境下的掉帧，放到今天已有 R8 + Baseline Profile + GPU 层纯 transform 的条件下不能直接等同看待，但仍需真机逐帧验证后再铺开。

---

## 二、视觉与按钮层级：4 处「工程师表单味」的来源（都有源码铁证）

> 本章回答什么问题：为什么功能很全，但界面看起来还是「不够高级、像工程师写的表单」？

### V1（最直观）条目列表是「一屏 200 个带边框线框盒子」—— `EntryCard.kt`

- **证据**：`ui/common/EntryCard.kt:124-148` 给**每一条密码**套独立 `Card`：
  - 圆角 `VaultixCorner.Panel`（16dp）；
  - `elevation = CardDefaults.cardElevation()`（默认带阴影）；
  - `containerColor = surfaceContainerLow`（KDoc 自己写明**与页面底色的对比度只有 `1.049`**，「卡片边界几乎全靠描边」）；
  - `border = BorderStroke(1.dp, outlineVariant)`（1dp 实线灰边框）。
- **为什么显廉价**：列表里 200 条密码 = **200 张浅灰底、灰描边、微阴影的独立小方框**，条与条之间还要留空隙。浅色模式下满屏灰线，看起来像**一列等待填写的表单输入框**，而不是一个整体列表。
- **行业标准对照**：
  - **iOS「密码」（Passwords）与通讯录**：采用 **Inset Grouped 圆角分组容器**——一组一张大圆角浅色底板（无底纹描边或极淡分隔线），组内行间用 0.33pt 缩进细线分隔，行与行之间**没有独立外框、没有阴影**。视觉重心落在品牌 favicon、名称字重与留白上。
  - **Bitwarden 现行 Compose 列表**：同样去掉了每行 1dp 描边盒子，改走干净行 + 分组底/轻 tonal 面。
  - Vaultix 自己在设置页（`SettingsGroupCard`）已经做对了「一组一张卡」，唯独占比最高的**密码列表 `ItemRow` 没跟上这套语言**，设置页和条目列表看起来像两个 App。

### V2（弹窗观感硬伤）主次按钮倒挂：`DialogCloseButton` 用 `OutlinedButton`，主按钮却也是描边

- **证据**：
  - `ui/common/DialogShell.kt:253-256`：`DialogCloseButton` 画的是 **`OutlinedButton`（带描边轮廓框）**；
  - `ui/common/DialogActionButtons.kt:127-143`：`DialogOutlinedActionButton`（很多 `confirmButton` 主确认槽在用的封装）也是 `OutlinedButton`；
  - 例：`SettingsScreen.kt:483-512` 更新弹窗里，`confirmButton`（前往下载）用 `DialogOutlinedActionButton`，`dismissButton` 里的「核对校验和」也用 `DialogOutlinedActionButton`，「关闭」用 `DialogCloseButton`（也是描边）——**三个按钮长得一模一样重**。
- **历史根因（为什么不能一刀切）**：全仓精确统计实心 `Button` 仅 **8 处**，`TextButton` 87、`OutlinedButton` 20、`Dialog` 系列封装很多。`DialogStyleRulesTest.kt:49-80` 专门钉住了「即选即存、只有一个退出按钮的单选对话框（主题/剪贴板/自动锁定），退出按钮必须有边框（#282）」——当年的痛点是**孤零零一颗无框文字按钮像普通标签、不像按钮**。
- **现代升级解（兼顾 #282 痛点与 M3 层级）**：
  - **只有一颗退出按钮的单选对话框**：从 `OutlinedButton` 升级为 **`FilledTonalButton`（淡色实心胶囊，`DialogTonalActionButton` 新封装）**——既给足「这是一颗按钮」的实体感，又去掉线框老气，同步让测试判据接受新封装；
  - **普通双动作弹窗**：新增主按钮封装 **`DialogPrimaryButton`（实心 `Button` 或 `FilledTonalButton`）** 放在 `confirmButton`；`DialogCloseButton`（非 #282 三兄弟的普通关闭场景）改回 `TextButton` 无框次要动作。主次立刻一眼分清（M3 与 iOS 共同铁律：一个容器最多一个高强调主按钮）。

### V3（弹窗形态老化）43 个 `AlertDialog` vs 8 个 `ModalBottomSheet`

- **数据**：UI 源码里 `AlertDialog(` **43 处**，`ModalBottomSheet(` **8 处**，`DropdownMenu(` 11 处。
- **问题**：M3 与 iOS HIG 都把「选择列表、查看一段内容、更多操作」优先放在**底部模态弹层（Bottom Sheet）**：大圆角顶部把手（drag handle）、单手拇指可达、背景上下文半可见、可下拉手势关闭。把「切换选项列表」「查看日志/说明」塞进居中 `AlertDialog`，内容窄、圆角小、挡正中间，且有「取消/确定」心理负担。你们自己的 `VaultSwitchSheet`（原地切库底部抽屉）就是全 App 手感最现代的一块，其它选择类弹窗还没跟上。

### V4（组卡折叠形态）堆叠纸壳装饰与按压反馈偏小

- **证据**：`ItemsScreen.kt:3385-3440` 折叠组卡上面垫两层偏移 `4.dp` 高的矩形「纸壳层」（`STACK_LAYER_HEIGHT = 4.dp`、圆角还不对称 `topStart = xs, topEnd = md`），按压仅 `scale = 0.985f`（几乎看不出在动，却配了 `tween(120)`）。
- **对照**：iOS 分组堆叠是「同圆角、随高度自然露出的下层卡片边」，错位 4dp 加不对称圆角在浅色下更像渲染残影；按压反馈 0.985 太弱（行业标准按压微缩 0.96~0.97 + 弹簧回弹才有「材质弹性」）。

---

## 三、动效与转场：6 处「不够丝滑高级」的物理原因

> 本章回答什么问题：为什么现在切换页面、展开收起感觉生硬或平淡？跟 M3 MotionScheme 差在哪？

1. **全 App 没有「层级深度」模型，详情页继承的是 Tab 切换参数**：
   - 根 `NavHost` 默认转场是 `tabSwitchEnter/Exit`：`tween(140ms)`、alpha **从 0.95 到 1.0**（只有 5% 透明度变化、零位移——`TabTransitions.kt:60-69`），本质是为了「切 Tab 防深色漏光」设计的**近硬切**；
   - `settingsComposable`（设置二级页）直接复用这同一套（`SettingsTransitions.kt:56-57`）；
   - 而 `ItemsRoute`（点库进列表）、`ItemRoute`（点密码进详情）、`TotpCodesRoute`、`PasskeysRoute`、`TrashRoute`、`FoldersRoute` **全都没写 `enterTransition`，全部继承默认的这套近硬切**（`VaultixApp.kt:690-739`）。
   - 后果：在 iOS / 现代 Android 里「列表 → 详情」最讲究**空间层级感**（从哪张卡展开、回到哪里去），现在点一条密码跟点底部 Tab 的动画完全一样（一闪即切），主从关系完全丢失。
2. **库卡点击要先原地演 240ms「前置小剧场」才跳页**：
   - `VaultListScreen.kt:211-212` 注释原文：「点库卡后先让这张卡播 **240ms 前置动画**（徽章放大 + 上沿色条亮满 + 其它卡退场），再由 `LaunchedEffect` 调 `onOpen` 导航」。
   - 为什么这不高级：iOS 与 Material 动效的第一定律是 **「按下即动、转场与触点同步连续」**——高级感来自元素**立刻从手指位置连续运动到目标位置**，而不是先原地播 240ms 状态变化让用户干等 0.24 秒才跳页（用户体感就是「点下去慢了半拍才进去」）。
3. **`MotionScheme` 官方弹簧令牌 0 使用，手写曲线各写各的**：
   - 已用 `javap` 核实项目当前的 `material3:1.5.0-alpha16` **自带完整 `MotionScheme` 接口**，提供 6 个标准动效令牌：
     - 空间属性（位移/尺寸/缩放）弹簧：`defaultSpatialSpec()`、`fastSpatialSpec()`、`slowSpatialSpec()`；
     - 效果属性（透明度/颜色）无过冲曲线：`defaultEffectsSpec()`、`fastEffectsSpec()`、`slowEffectsSpec()`。
   - 全仓 `MotionScheme` **使用次数为 0**；取而代之的是手写 `tween` 时长混杂（**90、120、200、220、360ms** 各写各的）和 **8 种不同阻尼比的 `spring`**（`0.45`、`0.58`、`0.72`、`0.82`、`1.0`、LowBouncy、MediumBouncy……）。
   - 物理后果：同一个 App 里，这个按钮按下去回弹很 Q（阻尼 0.45），另一个胶囊却完全不弹（阻尼 1.0），第三个还要 360ms 慢吞吞——**缺乏统一的物理质感**。Google 设计 `MotionScheme` 正是为了让「空间运动用弹簧、透明度颜色绝不用弹簧（防 alpha 过冲 >1 被截断闪白）」在所有页面一致。
4. **展开 / 收起没有高度过渡，`animateContentSize` 全仓为 0**：
   - `animateContentSize(` 在 `ui/` 下出现次数 **0**；`AnimatedVisibility(` 仅 4 处、`Crossfade(` 0 处。
   - 组展开、更多字段展开、筛选面板展开等几乎都是瞬间 `if` 切换或生硬弹出——布局在下一帧突然跳高，缺乏连续感（`SizeTransform` 当年翻车是因为它作用在 NavHost 跨页整屏切换；而在**局部小组件**上用 `animateContentSize(animationSpec = motionScheme.defaultSpatialSpec())` 是 M3 标准用法，风险小得多，单独验证即可）。
5. **按压反馈「按了像没按」与「弹太狠」两个极端并存**：
   - 上面组卡按压 0.985 太弱；而其它地方用了 `spring(dampingRatio = 0.45f, stiffness = 620f)`（0.45 低阻尼回弹过冲明显，有 Q 弹果冻感）——用在密码安全工具上偏「玩具感」，苹果与 M3 标准按压反馈是 `scale 0.96~0.97` + 短促干净阻尼（0.75~0.85 之间或官方 `MotionScheme.fastSpatialSpec`）。
6. **非卡片类的材质与底色断层**：
   - 顶栏（`LiquidGlass` 玻璃模糊）、底栏 `VaultixBottomDock`、紫雾摘要卡（24dp 圆角带 1px 紫边）、普通组卡（16dp 圆角无描边）四套容器语言并存；在浅色下毛玻璃叠 `surfaceContainerLow` 色阶偏灰时容易显「雾蒙蒙」，层级不如 iOS「背景与卡片干净分离、毛玻璃只出现在导航栏与浮层」清晰。

---

## 四、升级路线建议（按风险递增分三包，不一次推倒重来）

> 本章回答什么问题：先动哪几处最出效果、最稳？每包怎么验？

| 包 | 包含内容 | 预期观感变化 | 风险与验证方式 |
|---|---|---|---|
| **包 E1 · 弹窗主次与动效令牌收口**（最快、1 天内） | ① 新增 `DialogPrimaryButton` / `DialogTonalActionButton` 封装；普通弹窗主确认走主按钮、`DialogCloseButton` 改 `TextButton`（#282 三兄弟单选退出改淡色填充胶囊并更新对应测试白名单）；② 新建 `VaultixMotion` 统一封装 `MotionScheme` 令牌（空间用 spatial、透明度颜色用 effects），替换散落的硬编码 `tween(90/120/200…)` 与 8 种 spring；③ 组卡按压改 0.96~0.97 + 标准弹簧，去掉堆叠纸壳的不对称小圆角 | 弹窗不再一堆线框按钮，全 App 弹性手感统一、干净不晃 | **低**（不碰路由转场与任务栈）；detekt + 全量单测（更新 #282 单测判据）+ 真机看 6 个代表弹窗 |
| **包 E2 · 密码列表「Inset Grouped」去线框化**（视觉提升最大、2 天内） | 把 `ItemRow` 从「每行独立 1dp 描边 `EntryCard`」改为「分组一张圆角底板卡 + 组内行间缩进细分割线」（与刚装好的方案 B 设置页语言完全统一），保留现有长按多选高亮（`secondaryContainer` 行底色）与左滑手势；`EntryCard` 留给真正需要独立强调的卡片场景（如库身份卡），或把 `EntryCard` 改为无描边纯 tonal 供其它页使用；局部展开加 `animateContentSize` | 200 条线框盒子变成干净通透的分组列表，直接接近 iOS「密码」与 Bitwarden 的观感 | **低-中**（动列表视觉壳，不动列表数据与手势判定）；先在 `password` Tab 单色试点截图对比 |
| **包 E3 · 卡片/详情「连续容器变换」转场升级**（高级感核心，配合姊妹篇选型） | 去掉 `VaultListScreen` 点击后原地 240ms 前置小剧场，改为按下即刻连续过渡；详情/二级页**不恢复横向 `slideIntoContainer` 横滑**，改走「容器从卡片位置展开 + 背景页微缩景深（`graphicsLayer` scale 0.94~0.96 + alpha，零横向错位拼接）」，**做成外观设置里的可选开关**；可与厂商 SharedView Kit 路线二选一或组合 | 从「点哪都像 Tab 一闪」升级为 iOS / 厂商系统级的「从哪来到哪去」空间连续感 | **中**（涉及 `ItemRoute` 转场绑定与返回栈）；必须真机用 `adb shell gfxinfo` / 录屏抽帧验帧率，绝不退回改测量尺寸的 `SizeTransform` |

**建议顺序**：**E1 + E2 先做**（纯界面壳与组件级动效，不碰导航栈，效果立刻肉眼可见且风险极低）；E3 与厂商无缝动画合并一次拍板路线后再上（见 `sharedview-kit-integration-eval-2026-12-30.md` 的三条路线）。
