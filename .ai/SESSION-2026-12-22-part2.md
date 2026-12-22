# SESSION 2026-12-22（part2）—— 加号面板分层重组 + 身份表单高频优先 + 顶栏/页面按钮液态玻璃化

> **一句话**：用户拍板三项 UI 改造 —— ①「+」面板走**方案 C 分层重组**（保留彩色液态玻璃）；
> ② 新建身份信息表单走**方案 B 高频优先 + 更多**；③ 搜索 / 旁白小按钮、验证码 / 卡包 / 通行密钥
> 三页的顶栏按钮与 FAB 全部做出**液态玻璃**效果。三项均已落地、detekt + 907 单测 + 静态门禁全绿。

## §0 基线

- 起点 = GitHub `main` `4c36671a`（v0.14.1 + 快捷筛选补齐 WiFi/条码）。只推 `main`，未推 `rele`。

## §1 三项改动

### ① 加号面板分层重组（方案 C）

用户此前反馈「图1 点加号的类型与图2 新建表单的类型重复、图1 是不是该加内容/改布局」，
给出 A/B/C/D 四方案后用户选 **C 分层重组，且不要丢彩色液态玻璃**。

| 层 | 改前 | 改后 |
|---|---|---|
| 主卡 | Tab 默认动作直达 | 不变（高频路径 1 步直达） |
| 其他类型 | 2 列 × 大剪影卡（4 张，无 WiFi/条码） | **3 列 × 紧凑图标行**（4 真实 + WiFi + 条码 = 6 枚，2 行）；玻璃档仍走 `GlassCard` 彩色玻璃 + 每类专属色相（新增 WiFi 天青 / 条码丁香紫），非玻璃档用 `ItemTypeColors` 语义色 |
| 工具 | 生成器伪装成一张类型卡 | 独立「工具」区 + `SectionCaption` 小标题 |

- 数据链路：`onPickType` 从 `VaultItemType` 扩成 `FormTypeChoice`，贯穿
  `MainShellScreen` → `ItemsScreen` → `CreateItemDialog` → `ItemFormDialog` 四层。
  `pendingNewType` 用 `FormTypeChoiceSaver` 跨配置保存；`blankItemFor(choice)` 给 WiFi / 条码
  预置 marker（`WifiEntry.withMeta` / `BarcodeEntry.withMeta`），表单从 marker 自动进入对应模式。
- 视觉去重关键：加号是小图标 + 单行文字，表单类型表是带规则说明的大剪影卡 + 选中态，两者拉开。
- `AddActionSheetStyleTest` 规则 1 的断言随设计更新：类型卡前景由 `onContainer` 改为 `content`
  （`ItemTypeColors` 口径），fixed 角色仍由 `glyphPalette` 供主卡 / 生成器和剪影使用。

### ② 身份表单高频优先 + 更多（方案 B）

- 用户反馈「新建身份信息要填的太多、界面太长」。`IdentityFields` 默认只铺 6 个高频字段
  （称谓 / 名 / 姓 / 公司 / 邮箱 / 电话），其余 12 项收进「更多身份字段（已填 N 项）」折叠区，
  展开态 `rememberSaveable`，展开后仍按原 4 组小标题铺开。
- **字段清单 / 顺序 / 索引 / 写路径一概不动**（#284 教训）：高频集合用 res id 定义，
  `identityIndicesOf` / `identityIndicesExcept` 靠 `indexOf` 跟随顺序；`countFilledIdentity` 只数非空。
- `LabeledFields` 的 `range` 参数由 `IntRange` 放宽为 `Iterable<Int>`（CardFields 调用兼容）。

### ③ 顶栏 / 页面按钮液态玻璃化

- 新建 `ui/glass/GlassIconButton.kt`：`GlassIconButton`（图标按钮）+ `GlassIconButton`（自定义内容，
  供 ⋮ 的同步角标 `BadgedBox`）+ `GlassFab`（56dp FAB）。档位自决读 `LocalLiquidGlassEnabled`，
  关闭时回退裸 `IconButton` / `FloatingActionButton`，非玻璃档观感不变。
- **`source = null`**：顶栏按钮位于宿主录源的源子树内，采样自己会递归 / 错位；走底栏 `AddButton`
  玻璃珠同款装饰性玻璃（半透明填充 + 上沿高光 + 镜面 rim + 阴影，零真模糊）。
- 尺寸不变量：顶栏 48dp / FAB 56dp，玻璃只画内部、不参与测量，开关切换不跳宽。
- 接线：
  - 密码页 `ItemsTopBar` 搜索 + 显示选项 + ⋮（含同步角标）；
  - 验证码页 `TotpOverlayTopBar` 返回 / 搜索 / 导入 + FAB；
  - 卡包页顶栏搜索 + 视图切换 `CardWalletViewToggle` + FAB；
  - 通行密钥页 `PasskeysOverlayTopBar` 返回 / 搜索 + FAB。

## §2 验证

- 本地 `./gradlew detekt :app:testFullDebugUnitTest --no-configuration-cache --no-daemon` **BUILD SUCCESSFUL**：
  **907 tests / 0 failures / 0 errors**（新增 `GlassIconButtonRulesTest` 5、`IdentityFormPriorityTest` 5、
  `FormTypeChoiceTest` 补 5 至 12、`AddActionSheetChoicesTest` 4）。
- 静态门禁全绿：`check_ui_hardcoded_text.py` / `check_production_safety.py` / `check_md_links.py` /
  `check_issues_index.py` / `check_orphan_state.py`。`check_orphan_strings.py --gate` 的 2 条零引用
  字符串为 `4c36671a` 自带、未入基线且未接入 CI，与本次无关（本次新增字符串均已被代码引用）。
- 提交：`5f02d042` 代码、`fa272332` 文档回填、`f5afe45f` 补齐密码页顶栏返回按钮玻璃化（与验证码/通行密钥一致）。
- CI（GitHub API `conclusion` 实证）：
  - 代码 / 文档 `fa272332` → `Android CI (Debug)` run `50977860760` **success**（两个 job 均 success）、
    `AI docs consistency` run `50977860811` **success**；
  - 最终 `f5afe45f`（返回按钮补齐）→ `Android CI (Debug)` run `50978492947` **success**
    （Lint/test/debug build + Sandbox unit tests 两 job 均 success）。

## §3 备注

- 只推 `main`，不推 `rele`（不触发发版）。
- 三页在 `MainShellScreen` 的 Provider 作用域内；单独托管（无 Provider）时默认 false 回退裸按钮，安全降级。
