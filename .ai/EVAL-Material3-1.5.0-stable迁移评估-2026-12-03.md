# Material 3 1.5.0-alpha16 → stable 迁移评估（2026-12-03）

> 用户提问：「项目目前是 Material3，主流有更好看更新的 UI 吧，有什么升级方案？」→ 选「先评估版本迁移」。
>
> 本文**只评估、不改代码、不升依赖、不碰 `rele`**。证据全部来自两个 sources jar 的源码 diff、
> 两个 POM 的依赖声明、项目内 Grep 实测与官方/从业者文章；不凭注释转述下结论。
> 上位纪律：[`conventions/8.8-M3Expressive-采纳范围与顺序.md`](./conventions/8.8-M3Expressive-采纳范围与顺序.md)。

---

## §0 一句话结论

**能升，但不是"改个版本号"，是一次有明确清单的中等工程量迁移。**
真正会炸的调用点只有 **7 处**（无参 `menuAnchor()`），"70 处编译失败"是 alpha27 当时的历史实测，
对 stable 已不适用；**真正的高风险不在源码，而在依赖解析**——跨 minor 的 foundation 是 #239 真机闪退的同一颗雷。

建议：**升级单独立项，排在 8.8 的 P1-2 / P1-3（ButtonGroup / tonal elevation）之后**；
后者现在就能做、零依赖风险，不必等这次迁移。

---

## §1 版本事实（实测，不是推测）

| 项 | 当前 | stable 1.5.0 | 来源 |
|---|---|---|---|
| material3 | `1.5.0-alpha16` | `1.5.0`（2026-11-18 转正） | `libs.versions.toml:56` / 官方博客 |
| 声明 foundation/ui/animation-core | `1.11.0-beta02` | **`1.12.0`** | 两个 `-android.pom` 逐行对比 |
| composeBom | `2026.06.01`（→ foundation 1.11.4） | 需升到映射 1.12.x 的 BOM | `libs.versions.toml:53/30` |
| markdown-renderer | **0.45.0**（当前实际） | 0.46.0 才把 foundation 顶到 1.12.1 | `gradlew :app:dependencies` 实测 / `libs.versions.toml:161` |

> ⚠️ 项目注释写「markdown-renderer **0.46.0** 带进来 foundation 1.12.1」——那是 11-03 事故时的版本；
> **当前已回退到 0.45.0**，这正是现在能稳在 BOM 2026.06.01 的根因。评估必须基于 0.45.0。

---

## §2 源码 diff：删除的 43 个顶层声明

脚本提取两版 `commonMain` 全部顶层 `fun/val/class/object` 声明做集合差：

- alpha16 **378** 个声明，stable **370** 个；
- alpha16 有、stable 无 = **43 个**；stable 新增 = 35 个。

删除的 43 个按性质分三类，**项目全部未命中**（逐个 Grep 验证）：

| 类别 | 代表 | 项目命中 |
|---|---|---|
| alpha 期实验性 Override API | `LocalBasicAlertDialogOverride`、`DefaultNavigationBarOverride`、`*OverrideScope` 共 ~20 个、`ExitAlwaysFloatingToolbarScrollBehavior` | 0 |
| 组件改名 | `TonalToggleButton` → `FilledTonalToggleButton`、`rememberWithGapSearchBarState` → `rememberSearchBarWithGapState` | 0 |
| 其它实验声明 | `ModalWideNavigationRailDefaults`、`MultiAspectCarouselScope`、`shouldUsePrecisionPointerComponentSizing` | 0 |

---

## §3 真正会炸的 7 处：无参 `menuAnchor()`

**这是本次评估最硬的发现。**

- alpha16 的 `ExposedDropdownMenuBoxScope` 里有一个无参重载：
  ```kotlin
  @Deprecated(level = DeprecationLevel.WARNING,
      message = "Use overload that takes ExposedDropdownMenuAnchorType and enabled parameters",
      replaceWith = ReplaceWith("menuAnchor(type, enabled)"))
  fun Modifier.menuAnchor(): Modifier = menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
  ```
- stable **删除了这个无参重载**，只剩带参版本：
  ```kotlin
  abstract fun Modifier.menuAnchor(
      type: ExposedDropdownMenuAnchorType,
      enabled: Boolean = true,
  ): Modifier
  ```
- 项目里 **7 处全部是无参写法**，升级后必编译失败：

| 文件 | 行号 |
|---|---|
| `passkey/PasskeyCreateActivity.kt` | 639、680 |
| `ui/common/ItemFormDialog.kt` | 972、1547、1638 |
| `ui/totp/TotpCodesScreen.kt` | 1974、2008 |

修法机械且安全：按 TextField 是否可编辑补 `PrimaryEditable` / `PrimaryNotEditable`
（alpha16 的无参版本内部固定用 `PrimaryNotEditable`；但项目这几处多数是可输入的下拉框，
需逐处判读，**不能无脑全填 `PrimaryNotEditable`**——填错会让点击不展开菜单）。

---

## §4 不会炸的几处（澄清"70 处"传言）

| API | 传言 | 源码实证 | 项目情况 |
|---|---|---|---|
| `Slider(value, onValueChange, valueRange)` | 文章称"唯一 source-breaking change" | stable 保留该重载，仅标 `@Deprecated(message=…, replaceWith=…)` **未写 level ⇒ WARNING**，不是 HIDDEN | `PasswordGeneratorDialog.kt:92` 1 处，**能编译**，只会多一条弃用警告 |
| `ExposedDropdownMenu(...)` | 注释称"引用失效" | 两版签名一致（`expanded` / `onDismissRequest` / `modifier` / `matchAnchorWidth` …） | 7 处，**能编译** |
| `LocalMotionScheme` | 文章称已 deprecated | 本项目未使用 | 0 处 |
| `RangeSliderState.activeRangeStart/End` | 改名 `startValue/endValue` | 属实 | 项目未用 RangeSlider |

⇒ **"70 处编译失败"不能作为本次迁移的工程量**：那是 alpha27 当时把 Override API 大规模移除时的实测，
stable 的最终形态已把它们从源码里删掉，而本项目从未用过那些 API。

---

## §5 真正的风险：依赖解析（#239 同款雷）

这是比源码更值得警惕的一层：

1. stable 的 POM 声明 foundation / ui / animation-core **1.12.0**；
   BOM 2026.06.01 约束的是 **1.11.4** —— **跨 minor**。
2. #239 的闪退链正是这个形状：运行期 foundation 把 `CustomStyle.applyStyle` 定为抽象方法，
   而 material3 字节码编译于没有该类的 1.11.0-beta02 ⇒ `AbstractMethodError`，
   **一进含 `OutlinedTextField` 的页面即崩**（真机 荣耀 BKQ-AN00 / SDK 37）。
3. 当前之所以没崩，是因为 **material3 和 foundation 同处 1.11 系**（alpha16 编译于 1.11.0-beta02，运行 1.11.4）。
   升 stable 会主动跨到 1.12 —— **`CustomStyle.applyStyle` 恰好在 1.12 成为抽象方法，stable 字节码正是基于它编译**，
   所以"material3 stable + foundation 1.12.x"反而是**对齐**的组合；真正的风险是：
   - 若 BOM 不同步升、或 BOM 约束被传递依赖顶到不匹配的 1.12.x 小版本 ⇒ 重演偏差；
   - markdown-renderer 若从 0.45.0 升到 0.46.0 ⇒ 会把 foundation 顶到 1.12.1，
     与所选 BOM 再次形成"两个推手"。

**判据（沿用 #239）**：`AbstractMethodError` / `NoSuchMethodError` / `NoClassDefFoundError`
= 版本错配，直接 `dependencyInsight --dependency <组:工件>`，看 `Selection reasons` 是否 `By conflict resolution`。
**bom 是约束不是命令，依赖对齐是"解析结果"的属性，不是"声明"的属性。**

---

## §6 工程量与风险分级

| 项 | 工作量 | 风险 | 说明 |
|---|---|---|---|
| 7 处 `menuAnchor()` 补参数 | 小（1 文件内 3 处、另 2 文件各 2 处） | **中**：填错 anchor type → 下拉点击不展开，属交互回归 | 必须逐处判读可编辑性 |
| BOM + material3 同步升 | 小（2 行） | **高**：跨 minor + 传递依赖顶版本 | 需 `dependencyInsight` 实测解析结果 |
| `Slider` 弃用警告 | 小（1 处可选改 stateful） | 低 | 不改也能编译 |
| `@OptIn` 清理（51 处 / 31 文件） | 中 | 低 | 转 stable 的 opt-in 是残留警告，不是错误；可后续分批清 |
| 官方 AppBar DSL 替换（8.8 P2） | 大 | **最高** | 与本迁移**解耦**，不要捆绑；#62/#76/#87 全是这一带的回归坑 |
| 真机验收 | 中 | — | 按 8.13 §5.3 慢速设备清单，重点验下拉框 / 含 `OutlinedTextField` 页面 |

**合计**：核心迁移是「7 处签名 + 2 行依赖 + 一次依赖解析核验」，属**中等工程量**；
真正成本在验证（CI 编译 + 真机），不在改代码。

---

## §7 建议（按用户可选项对齐）

1. **先做 8.8 的 P1-2 / P1-3**（ButtonGroup、tonal elevation）——零依赖升级风险，收益明确，先落地。
2. **本迁移单独立项**，施工顺序固定：
   ① 升 BOM 到映射 foundation 1.12.x 的版本 + material3 1.5.0（**两行同改**）；
   ② `dependencyInsight` 核验 foundation 解析结果，确认无 `By conflict resolution` 顶版本；
   ③ 修 7 处 `menuAnchor()`；④ 交 CI 编译 + 单测；⑤ 真机按 §6 清单验收。
3. **不要捆绑** AppBar DSL 替换（8.8 P2）与 Liquid Glass —— 前者是产品行为回归高风险，后者与项目纪律冲突。
4. **不升 markdown-renderer 到 0.46.0**，除非同时确认 foundation 解析仍对齐。

---

## §8 索引

| 相关 | 用途 |
|---|---|
| `conventions/8.8-M3Expressive-采纳范围与顺序.md` | 上位纪律：借理性的一半、不借情绪的一半；P1-2/P1-3/P2 状态 |
| `conventions/8.13-UI-Moments-借鉴清单.md` | §5.3 慢速设备真机验收清单 |
| `libs.versions.toml:16-56` | 硬绑定注释与 #239 闪退根因全文 |
| `SESSION-2026-11-03.md` | #239 真机闪退的实测与回退过程 |
| 官方 | https://m3.material.io/blog/compose-material-3-is-stable |
| 从业者（Slider / opt-in 细节，非权威） | https://www.setproduct.com/blog/material-3-expressive-guide |

> **状态**：2026-12-03 评估完成，未改代码 / 未升依赖 / 未推 `main`。用户拍板后再施工。
