#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""顶栏契约门禁（2026-12-03，A 档：把 640 行注释里的隐式契约变成机器可校验）。

约定真源：`.ai/conventions/8.8-M3Expressive-采纳范围与顺序.md` §4 P2 与 §6。
坑的真源：`.ai/issues/06-界面与交互-part1.md` #57 / #62 / #67 / #76 / #87。
本门禁只实现**机器可校验的最小集**，不复制约定正文（同一判据存两份必漂移，#160/#291 同源）。

## 为什么需要

手写顶栏 `VaultixExpressiveTopBar` 是 11 个文件引用的共享组件，其行为契约
（浮在内容之上、让位只走 contentPadding、8 个不可动 metrics）**编译器与 detekt 都查不出**：
#62（筛选条随列表滚走）与 #67（让位写外层 padding ⇒ 三症状一根因）是同一类问题的两次复发。
把契约从注释搬进门禁，是为了让"改错一处"在 CI 就红，而不是等用户报 bug。

## 六条判据

1. **metrics 锚点**：`TopBarMetrics` object 存在，且 8 个不可动值齐全
   （156dp / 72dp / 48dp / 26f / 16f / 20f / 0.72f / 14f）。
   值被改 ⇒ 红；改名/删 object ⇒ 红。
2. **顶栏页让位**：每个调用 `VaultixExpressiveTopBar(` 的页面都必须同时调
   `rememberImmersiveBarPadding`（7 页）。漏调 ⇒ 红（防 #67 复发）。
3. **让位在内容里**：顶栏页里 `barPadding` 至少有一处出现在
   `contentPadding` 或 `height(barPadding)` / `height(topPadding)`（可滚动 Spacer）
   的合法形态里；只有裸 `padding(top = barPadding)` 而无合法形态 ⇒ 红（#67 / #76）。
4. **浮层契约**：`ItemsScreen`（唯一有"点库名展开筛选"的页）必须保留
   `matchParentSize` 遮罩锚点（#62：面板外点击收起）；删掉 ⇒ 红。
5. **布局预算算式**：`TitleBlockBudgetDp` 必须等于按字号重算的
   `主标题×1.2 + 2 + 副标题×1.2 + 16`，且 ≤ `BarExpanded`。改字号却不同步预算、
   或预算超栏高 ⇒ 红（防「第一条被顶栏压住」悄悄回归）。
6. **标题无障碍状态**：可点标题必须写 `stateDescription` 并复用
   `items_group_expanded` / `items_group_collapsed`（不新增字符串）；删掉 ⇒ 红。

「找不到被检查的文件 / 锚点」一律报红 —— 静默放过等于门禁失效（#218.7 同训）。
"""
import os
import re
import sys
import tempfile

TOPBAR_FILE = "app/src/main/java/io/vaultix/vaultix/ui/common/ExpressiveTopBar.kt"
ITEMS_FILE = "app/src/main/java/io/vaultix/vaultix/ui/items/ItemsScreen.kt"
UI_ROOT = "app/src/main/java/io/vaultix/vaultix/ui"

# 8 个不可动值（改一个就是改版式，必须回到 8.8 §4 P2 重新拍板）
METRICS = {
    "ActionReserve": "156.dp",
    "BarExpanded": "72.dp",
    "BarCollapsed": "48.dp",
    "TitleExpandedSp": "26f",
    "TitleCollapsedSp": "16f",
    "TitleTwoLineSp": "20f",
    "TitleMinScale": "0.72f",
    "TitleSubtitleSp": "14f",
}


def strip_comments(src: str) -> str:
    """剥 // 行注释与 /* */ 块注释，避免 KDoc 里的示例/旧值造成假红假绿（#296/#297 同款坑）。"""
    src = re.sub(r"/\*.*?\*/", "", src, flags=re.S)
    src = re.sub(r"//[^\n]*", "", src)
    return src


def read(path: str) -> str:
    with open(path, encoding="utf-8") as fh:
        return fh.read()


def check(root: str):
    errors = []
    topbar = os.path.join(root, TOPBAR_FILE)
    items = os.path.join(root, ITEMS_FILE)
    for p in (topbar, items):
        if not os.path.isfile(p):
            errors.append(f"找不到被检查文件：{p}")
    if errors:
        return errors

    topbar_src = read(topbar)
    topbar_code = strip_comments(topbar_src)

    # 判据 1：TopBarMetrics object + 8 个值
    if not re.search(r"object\s+TopBarMetrics\b", topbar_code):
        errors.append("ExpressiveTopBar.kt 缺 `object TopBarMetrics`（metrics 无锚点）")
    else:
        # 只在 TopBarMetrics object 体内找值，避免正文里的同值造成假绿
        m = re.search(r"object\s+TopBarMetrics\s*\{(.*?)\n\}", topbar_code, re.S)
        body = m.group(1) if m else ""
        for name, val in METRICS.items():
            if not re.search(rf"\b{re.escape(name)}\s*(:\s*[\w<>., ]+)?\s*=\s*{re.escape(val)}\b", body):
                errors.append(f"TopBarMetrics 缺/改了 `{name} = {val}`")

    # 判据 5：展开态标题块预算算式 —— 把 KDoc 里的算式变成机器可校验
    bm = re.search(r"object\s+TopBarMetrics\s*\{(.*?)\n\}", topbar_code, re.S)
    metrics_body = bm.group(1) if bm else ""
    budget_m = re.search(r"\bTitleBlockBudgetDp\s*=\s*(\d+)\b", metrics_body)
    if not budget_m:
        errors.append("TopBarMetrics 缺 TitleBlockBudgetDp（标题块预算无锚点）")
    else:
        declared_budget = int(budget_m.group(1))

        def metric_num(name):
            mm = re.search(rf"\b{name}\s*=\s*([\d.]+)f?\b", metrics_body)
            return float(mm.group(1)) if mm else None

        title_sp = metric_num("TitleExpandedSp")
        subtitle_sp = metric_num("TitleSubtitleSp")
        line_height_ratio = 1.2      # LINE_HEIGHT_RATIO（源码 324 行）
        title_gap_dp = 2.0           # TITLE_SUBTITLE_SPACING = UiSize.HairGap
        vertical_padding_dp = 16.0   # 上下内边距各 8dp
        if title_sp is None or subtitle_sp is None:
            errors.append("预算算式取不到 TitleExpandedSp / TitleSubtitleSp")
        else:
            recomputed = round(
                title_sp * line_height_ratio + title_gap_dp
                + subtitle_sp * line_height_ratio + vertical_padding_dp
            )
            if recomputed != declared_budget:
                errors.append(
                    f"标题块预算不符：字号重算={recomputed}dp，声明={declared_budget}dp"
                    "（改字号须同步预算）"
                )
            bar_m = re.search(r"\bBarExpanded\s*=\s*([\d.]+)\.dp\b", metrics_body)
            bar_expanded = float(bar_m.group(1)) if bar_m else None
            if bar_expanded is None:
                errors.append("预算校验取不到 BarExpanded")
            elif declared_budget > bar_expanded:
                errors.append(
                    f"标题块预算 {declared_budget}dp 超出栏高 {bar_expanded:.0f}dp"
                    "（会压住第一条内容）"
                )

    # 判据 6：可点标题的无障碍状态语义（读屏拿不到箭头方向）
    if not re.search(r"\bstateDescription\s*=", topbar_code):
        errors.append("可点标题缺 stateDescription（读屏拿不到展开/收起态）")
    elif not (
        re.search(r"R\.string\.items_group_expanded\b", topbar_code)
        and re.search(r"R\.string\.items_group_collapsed\b", topbar_code)
    ):
        errors.append("标题 stateDescription 未复用 items_group_expanded / items_group_collapsed")

    # 判据 2+3：遍历所有用顶栏的页面
    pages = []
    ui_abs = os.path.join(root, UI_ROOT)
    for dirpath, _, files in os.walk(ui_abs):
        for f in files:
            if not f.endswith(".kt"):
                continue
            p = os.path.join(dirpath, f)
            code = strip_comments(read(p))
            if "VaultixExpressiveTopBar(" in code:
                pages.append((p, code))
    if len(pages) < 7:
        errors.append(f"顶栏调用页只找到 {len(pages)} 个（期望 ≥7），扫描范围或代码有变")

    for p, code in pages:
        # 统一为正斜杠：Windows 上 os.path.relpath 返回反斜杠，会导致 rel != TOPBAR_FILE
        # 把定义文件自身误判成「页面」，把 TopBarState.barPadding 字段当成页面让位报错。
        rel = os.path.relpath(p, root).replace(os.sep, "/")
        # 判据 2：必须**调用**让位工厂（定义文件自身除外）。
        # 2026-12-03 起统一为 `TopBarState.rememberFor(...)`；兼容旧写法
        # `rememberImmersiveBarPadding(...)` 以防漏改页仍被保护。
        # ⚠️ 不能只搜裸字符串 —— import 行里也有这些名字，删掉真调用后仍会假绿
        #    （2026-12-03 真实变异反证抓到）。先剥 import 行，再匹配调用形态。
        code_no_import = "\n".join(
            ln for ln in code.split("\n") if not ln.strip().startswith("import ")
        )
        has_factory = bool(re.search(r"TopBarState\s*\.\s*rememberFor\s*\(", code_no_import))
        has_legacy = "rememberImmersiveBarPadding(" in code_no_import
        if rel != TOPBAR_FILE and not (has_factory or has_legacy):
            errors.append(f"{rel}: 用了顶栏却没调 TopBarState.rememberFor（#67）")
        # 判据 3：barPadding / topPadding 必须有合法让位形态。
        # 定义文件自身也要排除：TopBarState 的字段名 barPadding 不是「页面让位」。
        if rel != TOPBAR_FILE and ("barPadding" in code or "topPadding" in code):
            legal = (
                "contentPadding" in code
                or re.search(r"height\(\s*(barPadding|topPadding)\s*\)", code)
                or "itemsTopInset" in code  # ItemsScreen 的让位总入口
            )
            if not legal:
                errors.append(f"{rel}: barPadding/topPadding 无合法让位形态（#67/#76）")

    # 判据 4：ItemsScreen 的浮层遮罩
    items_code = strip_comments(read(items))
    if "matchParentSize" not in items_code:
        errors.append("ItemsScreen 缺 matchParentSize 遮罩（#62：点面板外收起）")

    return errors


def selftest():
    """变异反证：base 必须绿；每处契约被破坏都必须红。"""
    base = (
        "object TopBarMetrics {\n"
        "    val barPadding = 72.dp\n"
        "    const val ActionReserve = 156.dp\n"
        "    const val BarExpanded = 72.dp\n"
        "    const val BarCollapsed = 48.dp\n"
        "    const val TitleExpandedSp = 26f\n"
        "    const val TitleCollapsedSp = 16f\n"
        "    const val TitleTwoLineSp = 20f\n"
        "    const val TitleMinScale = 0.72f\n"
        "    const val TitleSubtitleSp = 14f\n"
        "    const val TitleBlockBudgetDp = 66\n"
        "}\n"
        "@Composable\nfun TitleSemantics(expanded: Boolean) {\n"
        "    stateDescription = stringResource(\n"
        "        if (expanded) R.string.items_group_expanded else R.string.items_group_collapsed\n"
        "    )\n"
        "}\n"
    )
    page = (
        "@Composable\nfun Screen() {\n"
        "    val (collapse, barPadding) = TopBarState.rememberFor(listState)\n"
        "    LazyColumn(contentPadding = PaddingValues(top = barPadding)) { }\n"
        "    VaultixExpressiveTopBar(collapseFraction = collapse) \n}\n"
    )
    items = "@Composable\nfun Panel() { Box(Modifier.matchParentSize()) }\n"
    mutations = [
        ("删掉 TopBarMetrics object", "topbar", base, "val x = 1\n"),
        ("改掉 ActionReserve 值", "topbar", base, base.replace("156.dp", "144.dp")),
        ("删掉 TitleMinScale", "topbar", base, base.replace("    const val TitleMinScale = 0.72f\n", "")),
        ("删掉 TitleBlockBudgetDp 预算锚点", "topbar", base,
         base.replace("    const val TitleBlockBudgetDp = 66\n", "")),
        ("改字号但没同步预算", "topbar", base,
         base.replace("const val TitleExpandedSp = 26f", "const val TitleExpandedSp = 30f")),
        ("预算超出栏高", "topbar", base,
         base.replace("TitleBlockBudgetDp = 66", "TitleBlockBudgetDp = 80")),
        ("删掉标题 stateDescription", "topbar", base,
         base.replace(
             "    stateDescription = stringResource(\n"
             "        if (expanded) R.string.items_group_expanded else R.string.items_group_collapsed\n"
             "    )\n",
             "    contentDescription = \"title\"\n",
         )),
        ("标题状态不用现成文案", "topbar", base,
         base.replace("R.string.items_group_expanded", "R.string.custom_expanded")
             .replace("R.string.items_group_collapsed", "R.string.custom_collapsed")),
        ("页面删掉 TopBarState.rememberFor", "page", page,
         "    val (collapse, barPadding) = Pair(0f, 72.dp)\n"),
        # 回归用例：import 行里仍有名字、但真调用被删 ⇒ 必须红（真实变异反证抓到）
        ("只留 import 删掉真调用（假绿回归）", "page", page,
         "import io.vaultix.vaultix.ui.common.TopBarState\n"
         + page.replace("TopBarState.rememberFor(listState)", "dummyFactory(listState)")),
        # 只构造 data class、不过工厂 ⇒ 让位链断开，必须红
        ("绕过工厂直接构造 TopBarState", "page", page,
         page.replace("TopBarState.rememberFor(listState)", "TopBarState(0f, 72.dp)")),
        ("页面让位退化成裸 padding", "page", page,
         page.replace("LazyColumn(contentPadding = PaddingValues(top = barPadding)) { }",
                      "Column(Modifier.padding(top = barPadding)) { }")),
        ("ItemsScreen 删掉遮罩", "items", items,
         "@Composable\nfun Panel() { Box(Modifier.fillMaxSize()) }\n"),
    ]
    passed = 0
    with tempfile.TemporaryDirectory() as td:
        def w(rel, s):
            p = os.path.join(td, rel)
            os.makedirs(os.path.dirname(p), exist_ok=True)
            with open(p, "w", encoding="utf-8") as fh:
                fh.write(s)
            return p

        w(TOPBAR_FILE, base)
        w(ITEMS_FILE, items)
        # 7 个页面（base 全绿需要 ≥7 个）
        for i in range(7):
            w(f"{UI_ROOT}/p{i}/Screen.kt", page)

        errs = check(td)
        if errs:
            print("[假红] 未变异 base 报错：", errs)
            return 1
        for label, target, old, new in mutations:
            if target == "topbar":
                w(TOPBAR_FILE, new)
            elif target == "items":
                w(ITEMS_FILE, new)
            else:
                w(f"{UI_ROOT}/p0/Screen.kt", new)
            errs = check(td)
            if errs:
                passed += 1
            else:
                print(f"[假绿] 变异未被抓到：{label}")
                return 1
            # 还原
            if target == "topbar":
                w(TOPBAR_FILE, base)
            elif target == "items":
                w(ITEMS_FILE, items)
            else:
                w(f"{UI_ROOT}/p0/Screen.kt", page)
    print(f"  变异自测 {passed}/{len(mutations)} 全部被抓到 ✅")
    return 0


def main():
    root = next((a for a in sys.argv[1:] if a != "--selftest"), os.getcwd())
    if "--selftest" in sys.argv:
        return selftest()
    errors = check(root)
    if errors:
        print("❌ 顶栏契约门禁失败：")
        for e in errors:
            print("  -", e)
        return 1
    print("✅ 顶栏契约完整（metrics 锚点 + 让位 + 浮层遮罩）")
    return 0


if __name__ == "__main__":
    sys.exit(main())
