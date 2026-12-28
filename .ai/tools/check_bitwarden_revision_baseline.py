#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""#294：Bitwarden 推送 UPDATE 成功后，本地 `revisionDate` 基线**必须**跟上服务端。

## 为什么单列一关（2026-11-16，#294）

真机症状（用户原话）：「bitwarden 自建的服务器，我修改了条目，点击了同步，
显示的是正常的，但是服务器端却没有看见改动的内容。」

整条链上**每一环单独看都合法**，所以编译 / 单测 / detekt 一个都抓不住：

```
编辑保存 → CipherMapper.toUpdateRequest()
             把本地行的 revisionDate 塞进 lastKnownRevisionDate
   ↓
flushPending → PUT /ciphers/{id}
   ↓ 服务端（Vaultwarden src/api/core/ciphers.rs）
   Ok(dt) if cipher.updated_at - dt > 1s
       => err!("The client copy of this cipher is out of date.")
   ↓ 若基线过期 ⇒ 直接拒绝
400 ⇒ 落在 DEFINITIVE_HTTP_CODES ⇒ 按「确定性失败」**弃单**
   ↓ 队列行被 remove，本地行保留
ItemRepositoryImpl.flushAfterLocalWrite → 返回 Queued
   ↓ UPDATE 不是 CREATE，不抛异常
UI 显示「已保存」 —— 改动只留在本机，服务端一无所知
```

**基线的缺口**在中间那一环：`flushPending` 此前把 `executeOperation` 的返回值
**只给 CREATE 用**（`remapCreatedLocalRow`），UPDATE 的 `CipherResponse.revisionDate`
被整个丢掉 ⇒ 本地永远停在编辑前那一刻 ⇒ 用户的**第二次**编辑必然带过期基线上门。

## 检查项

1. 从 `flushPending` 可达的主推送执行体（`flushPending` 本身或它调用的 `pushSingleOperation`）
   的直接 `OP_UPDATE` 成功分支里必须调用 `advanceLocalRevision(...)` —— 删掉它整条链立刻复活；
   且全文件所有 `advanceLocalRevision` 调用点都必须处于（直接或间接的）`OP_UPDATE` 守卫之下，
   支持 `flushPending` 因圈复杂度拆出子函数的写法（2026-12-28 起）；
2. `advanceLocalRevision` 函数体必须**同时**写两处：
   - `revisionDate`（列值）
   - `encryptedPayload`（下一次编辑真正读的那份 `CipherDto`）
   只写一处 = 看起来修了、实际没修（`updateItem` 走的是载荷里那份）；
3. `advanceLocalRevision` 必须**拒绝空串**（`isNotBlank()` 判据）
   —— 把非空基线写成空 = 不带 `lastKnownRevisionDate` = 服务端放弃并发检测 =
   多设备静默互相覆盖，比旧基线更坏；
4. 回归测试 `BitwardenSyncRevisionBaselineTest` 仍在，且主契约用例名不得改
   —— 它是本关的行为侧对偶（源码关管形状，用例管运行期）。

⚠️ 注释里提到旧写法不算违规：KDoc 正在解释「以前为什么错」。
   判据复用 [check_production_safety.sanitize]（#291 的教训：同一判据别抄第二份）。
"""
import os
import re
import sys

from check_production_safety import sanitize

SERVICE = "data/bitwarden/src/main/java/io/vaultix/data/bitwarden/sync/BitwardenSyncService.kt"
BASELINE_TEST = (
    "data/bitwarden/src/test/java/io/vaultix/data/bitwarden/sync/"
    "BitwardenSyncRevisionBaselineTest.kt"
)

# 主契约用例名（源码门禁与行为测试的对偶锚点）。
CONTRACT_CASE = "UPDATE 推送成功后本地条目的 revisionDate 必须跟上服务端"

ADVANCE_FN = "advanceLocalRevision"


def _read(root: str, rel: str) -> str:
    path = os.path.join(root, *rel.split("/"))
    if not os.path.isfile(path):
        return ""
    return open(path, encoding="utf-8").read()


def _function_body(code: str, name: str) -> str:
    """截出一个方法体（到下一个同级 `fun` 或类尾为止）。

    本文件里 `advanceLocalRevision` 是 private suspend，缩进 4 空格；
    `flushPending` 是 public suspend，同样 4 空格。用宽松匹配以免被
    修饰符顺序改动（private suspend / suspend private）打成假红。
    """
    head = re.search(r"\n    (?:private |internal |public )?suspend fun " + re.escape(name) + r"\(", code)
    if not head:
        head = re.search(r"\n    fun " + re.escape(name) + r"\(", code)
    if not head:
        return ""
    nxt = re.search(r"\n    (?:private |internal |public |override )*(?:suspend )?fun ", code[head.end():])
    end = head.end() + nxt.start() if nxt else len(code)
    return code[head.start():end]


def _mask_string_literals(code: str) -> str:
    """把字符串字面量内部换成等长空格（保持索引与换行不变），避免模板 ${} 干扰花括号配对。"""
    import re as _re
    out = list(code)
    for m in _re.finditer(r'\"\"\"[\s\S]*?\"\"\"|\"(?:\\.|[^\"\\\n])*\"', code):
        for i in range(m.start(), m.end()):
            if out[i] != "\n":
                out[i] = " "
    return "".join(out)


def _all_function_bodies(code: str) -> dict:
    """提取本类中全部 4 空格缩进函数体（键为函数名）。"""
    bodies = {}
    matches = list(_re_fn.finditer(code))
    for idx, m in enumerate(matches):
        end = matches[idx + 1].start() if idx + 1 < len(matches) else len(code)
        bodies[m.group(1)] = code[m.start():end]
    return bodies


import re as _re_mod
_re_fn = _re_mod.compile(r"\n    (?:private |internal |public |override )*(?:suspend )?fun ([A-Za-z_][A-Za-z0-9_]*)\(")


def _blocks_in(body: str):
    """返回 [(header_text, open_pos, close_pos), ...]（已配对的花括号块，header 为 `{` 前同行/前条件文本）。"""
    masked = _mask_string_literals(body)
    stack = []
    out = []
    for i, ch in enumerate(masked):
        if ch == "{":
            stack.append(i)
        elif ch == "}" and stack:
            start = stack.pop()
            header_start = body.rfind("\n", 0, start)
            header = body[header_start + 1:start]
            out.append((header.strip(), start, i))
    return out


def _if_block_condition(header: str):
    """若 header 是 `if (...)`，返回圆括号内条件文本（兼容多行条件）；否则 None。"""
    h = header.strip()
    if not h.startswith("if"):
        return None
    p = h.find("(")
    q = h.rfind(")")
    if p < 0 or q <= p:
        return None
    return h[p + 1:q]


def _call_positions(body: str, fn_name: str):
    """函数体内对 `fn_name(...)` 的调用偏移（排除 `fun fn_name` 声明本身）。"""
    import re as _re
    out = []
    for m in _re.finditer(r"\b" + _re.escape(fn_name) + r"\s*\(", body):
        before = body[max(0, m.start() - 6):m.start()]
        if before.endswith("fun "):
            continue
        out.append(m.start())
    return out


def _is_directly_guarded_in_body(body: str, pos: int) -> bool:
    """只在本函数体内部找直接守卫：`if (... OP_UPDATE ...)` 或 `val cond = ... OP_UPDATE` + `if (cond)`。

    注意：向上越过无守卫的调用者继续找「更高层某个 if (OP_UPDATE)」是**不可靠**的——
    那会把别的业务分支的守卫误当成本路径的守卫（门禁自测 ⑫ 专门抓这种假绿）。
    因此守卫只允许在本函数体内判定，或下沉一层检查「直接调用者是否在本层就守住了调用点」。
    """
    for header, open_pos, close_pos in _blocks_in(body):
        if not (open_pos < pos < close_pos):
            continue
        cond = _if_block_condition(header)
        if cond is None:
            continue
        if "OP_UPDATE" in cond:
            return True
        for var in _re_mod.findall(r"[A-Za-z_][A-Za-z0-9_]*", cond):
            if _re_mod.search(r"\bval\s+" + _re_mod.escape(var) + r"\s*=.*OP_UPDATE", body[:open_pos]):
                return True
    return False


def _is_position_update_guarded(bodies: dict, fn_name: str, pos: int, allow_caller_hop: bool = True) -> bool:
    """调用点必须直接受 OP_UPDATE 守卫，或其全部直接调用点在本层就受 OP_UPDATE 守卫（最多 1 跳）。

    如果 `fn_name` 自己没守、直接调用者也都没守 ⇒ 存在无守卫到达路径，一律判 False。
    """
    body = bodies.get(fn_name, "")
    if _is_directly_guarded_in_body(body, pos):
        return True
    if not allow_caller_hop:
        return False
    callers = []
    for other_name, other_body in bodies.items():
        if other_name == fn_name:
            continue
        for cp in _call_positions(other_body, fn_name):
            callers.append((other_name, cp))
    if not callers:
        return False
    return all(
        _is_position_update_guarded(bodies, cn, cp, allow_caller_hop=False)
        for cn, cp in callers
    )


def _can_reach_fn(bodies: dict, start_fn: str, target_fn: str) -> bool:
    """从 `start_fn` 出发沿同文件函数调用图 BFS，能否到达 `target_fn`。"""
    seen = {start_fn}
    queue = [start_fn]
    while queue:
        cur = queue.pop(0)
        if cur == target_fn:
            return True
        body = bodies.get(cur, "")
        for name in bodies:
            if name not in seen and _call_positions(body, name):
                seen.add(name)
                queue.append(name)
    return False


def scan(root: str):
    """返回可直接打印的问题列表；空列表 = 通过。"""
    problems = []

    raw_service = _read(root, SERVICE)
    if not raw_service:
        return [f"找不到 {SERVICE} —— 文件被移动/改名时本关必须红，不得静默通过"]

    code = sanitize(raw_service)

    # ── 1) 成功分支必须回写基线，且全部调用点都受 OP_UPDATE 守卫 ────────
    bodies = _all_function_bodies(code)
    flush_body = bodies.get("flushPending")
    if not flush_body:
        problems.append(f"{SERVICE}: 找不到 `flushPending` 函数体（改名/重构后本关失效）")
    else:
        # 1a. 主成功处理体：flushPending 自己直接含 advanceLocalRevision 则用 flushPending，
        #     否则若它调度 pushSingleOperation 则用 pushSingleOperation（支持拆分子函数）。
        primary_name = "flushPending"
        if ADVANCE_FN not in flush_body and "pushSingleOperation" in bodies:
            primary_name = "pushSingleOperation"
        primary_body = bodies.get(primary_name, "")
        direct_update_ok = any(
            open_p < op < close_p
            for h, open_p, close_p in _blocks_in(primary_body)
            if _if_block_condition(h) is not None and "OP_UPDATE" in _if_block_condition(h)
            for op in _call_positions(primary_body, ADVANCE_FN)
        )
        if not direct_update_ok:
            problems.append(
                f"{SERVICE}: `{primary_name}` 的直接 `OP_UPDATE` 成功分支里没有调用 `{ADVANCE_FN}(...)` —— "
                "UPDATE 推送成功后必须把服务端回的新 revisionDate 写回本地（#294）"
            )
        if not _can_reach_fn(bodies, "flushPending", primary_name):
            problems.append(
                f"{SERVICE}: `flushPending` 没有调用主推送执行体 `{primary_name}` —— "
                "队列调度链断裂时 UPDATE 回写根本跑不到（#294）"
            )
        # 1c. 全文件所有 advanceLocalRevision 调用点都必须受 OP_UPDATE 守卫（直接或间接）。
        for fn_name, body in bodies.items():
            if fn_name == ADVANCE_FN:
                continue
            for op in _call_positions(body, ADVANCE_FN):
                if not _is_position_update_guarded(bodies, fn_name, op):
                    problems.append(
                        f"{SERVICE}: `{fn_name}` 中第 {body[:op].count(chr(10)) + 1} 行附近的 `{ADVANCE_FN}` "
                        f"调用未处于 `OP_UPDATE` 守卫下 —— CREATE / DELETE 成功时不该走这条回写（#294）"
                    )

    # ── 2) 回写函数本身必须两处都写 ──────────────────────────────────
    advance_body = _function_body(code, ADVANCE_FN)
    if not advance_body:
        problems.append(
            f"{SERVICE}: 找不到 `{ADVANCE_FN}` —— 没有它，基线就没人推进（#294）"
        )
    else:
        has_column = re.search(r"revisionDate\s*=\s*fresh", advance_body)
        has_payload = re.search(r"encryptedPayload\s*=", advance_body)
        if not has_column:
            problems.append(
                f"{SERVICE}: `{ADVANCE_FN}` 没有写 `revisionDate = fresh` —— 列值没推进（#294）"
            )
        if not has_payload:
            problems.append(
                f"{SERVICE}: `{ADVANCE_FN}` 没有重建 `encryptedPayload` —— "
                "下一次编辑读的是载荷里那份 revisionDate，只改列等于没修（#294）"
            )
        if not re.search(r"copy\s*\(\s*revisionDate\s*=\s*fresh", advance_body):
            problems.append(
                f"{SERVICE}: `{ADVANCE_FN}` 没有把载荷里 `CipherDto.revisionDate` "
                "换掉（`dto.copy(revisionDate = fresh)`）（#294）"
            )
        # ⚠️ 上面那条只看"有没有 copy(revisionDate = fresh)"，但这行**可以存在却不生效**：
        #   写成 `json.encodeToString(CipherDto.serializer(), dto)` 时，
        #   copy 表达式还躺在 `payload?.let` 之外。所以还要正向确认
        #   **编码那一行的参数里真的带着更新后的 dto**（自测 ⑥ 抓到的假绿）。
        encode_calls = re.findall(r"encodeToString\s*\(\s*CipherDto\.serializer\s*\(\s*\)\s*,\s*([^)]+)", advance_body)
        if not encode_calls:
            problems.append(
                f"{SERVICE}: `{ADVANCE_FN}` 里没有 `encodeToString(CipherDto.serializer(), ...)` "
                "—— 载荷重建不见了（#294）"
            )
        elif not any("copy" in call and "revisionDate" in call for call in encode_calls):
            problems.append(
                f"{SERVICE}: `{ADVANCE_FN}` 编码载荷时没有带上更新后的 dto"
                f"（实得 {encode_calls}）—— 载荷里的 revisionDate 仍是旧值（#294）"
            )
        # ── 3) 空串必须挡住 ─────────────────────────────────────────
        if not re.search(r"isNotBlank\s*\(\s*\)", advance_body):
            problems.append(
                f"{SERVICE}: `{ADVANCE_FN}` 没有 `isNotBlank()` 判据 —— "
                "把非空基线写成空串 = 放弃并发检测，比旧基线更坏（#294）"
            )

    # ── 4) 行为侧对偶仍在 ───────────────────────────────────────────
    raw_test = _read(root, BASELINE_TEST)
    if not raw_test:
        problems.append(
            f"找不到 {BASELINE_TEST} —— 源码关必须配一条运行期用例，"
            "否则「回写写错了」没人抓得住（#294）"
        )
    else:
        # ⚠️ 在**原始文本**里找用例名，不能用 sanitize 后的：
        #   Kotlin 的 `fun \`中文用例名\`()` 里那个名字本身是字符串字面量，
        #   sanitize 会把它抹空 ⇒ 假红（本关第一版就红在这）。
        #   这里不是在检查"有没有偷偷做编码转换"，只在确认用例还在，用原文更准。
        if CONTRACT_CASE not in raw_test:
            problems.append(
                f"{BASELINE_TEST}: 主契约用例 `{CONTRACT_CASE}` 不见了 —— "
                "改名可以，但要同步改本关的 CONTRACT_CASE（#294）"
            )

    return problems


def main() -> int:
    root = sys.argv[1] if len(sys.argv) > 1 else "."
    problems = scan(root)
    if not problems:
        print("✅ Bitwarden 推送后 revisionDate 基线契约通过（#294）")
        return 0
    print("❌ Bitwarden 推送后 revisionDate 基线契约被破坏（#294）：")
    for item in problems:
        print(f"  - {item}")
    return 1


if __name__ == "__main__":
    sys.exit(main())
