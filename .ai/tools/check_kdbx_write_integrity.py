#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""A1 + B7：KDBX 写回完整性的静态门禁（2026-12-04）。

## A1 · passkey BE/BS 落库规范

KeePass 生态（KeePassXC / KeePassDX）约定 `KPEX_PASSKEY_FLAG_BE/BS` 写 `1`/`0`。
Vaultix 此前写 Kotlin 的 `true`/`false`，是非规范值（`Docs/progress/next-steps.md`
已登记的互操作硬 bug）。写侧必须产 `1/0`，读侧必须继续兼容老值。

## B7 · 重复 UUID 写回门禁

KeePassDX #2716：外部工具多次编辑 / 删历史后会造出重复 UUID 的库。
Vaultix 若照单写回，会把坏状态固化，且 `getEntry{uuid==}` 命中第一条 ⇒ 改 A 改到 B。
判据：所有写回都经统一入口 `mutateLocked`，在**会话提交之前**拦下重复 UUID。

配套变异自测：任一判据被破坏都必须红。
"""
import os
import re
import sys

CODEC = "data/kdbx/src/main/java/io/vaultix/data/kdbx/KdbxPasskeyCodec.kt"
WRITER = "data/kdbx/src/main/java/io/vaultix/data/kdbx/KdbxItemWriter.kt"
KDBX = "data/kdbx/src/main/java/io/vaultix/data/kdbx/Kdbx.kt"


def _read(root, rel):
    path = os.path.join(root, *rel.split("/"))
    if not os.path.isfile(path):
        return ""
    with open(path, encoding="utf-8") as fh:
        return fh.read()


def _fn_body(text, marker):
    """取 marker 之后第一个花括号配平的函数体；找不到返回空串。"""
    pos = text.find(marker)
    if pos < 0:
        return ""
    start = text.find("{", pos)
    if start < 0:
        return ""
    depth = 0
    for i in range(start, len(text)):
        if text[i] == "{":
            depth += 1
        elif text[i] == "}":
            depth -= 1
            if depth == 0:
                return text[start:i + 1]
    return text[start:]


def check(root):
    errors = []
    codec = _read(root, CODEC)
    writer = _read(root, WRITER)
    kdbx = _read(root, KDBX)

    # ---------------------------------------------------------- A1
    body = _fn_body(codec, "fun fromCredential")
    if not body:
        errors.append("KdbxPasskeyCodec 缺少 fromCredential：A1 无从校验")
    else:
        be = re.search(
            r'FIELD_FLAG_BE\s*\+\s*suffix\]\s*=\s*if\s*\(\s*backupEligible\s*\)\s*"1"\s*else\s*"0"',
            body,
        )
        bs = re.search(
            r'FIELD_FLAG_BS\s*\+\s*suffix\]\s*=\s*if\s*\(\s*backedUp\s*\)\s*"1"\s*else\s*"0"',
            body,
        )
        if not be:
            errors.append("A1: KPEX_PASSKEY_FLAG_BE 未写 1/0（KeePass 生态约定）")
        if not bs:
            errors.append("A1: KPEX_PASSKEY_FLAG_BS 未写 1/0（KeePass 生态约定）")
        if re.search(r"(?:backupEligible|backedUp)\.toString\(\)", body):
            errors.append("A1: 写侧仍用 Boolean.toString()（会产出 true/false 非规范值）")

    compat = _fn_body(codec, "fun parseBooleanCompat")
    if not re.search(r'"true",\s*"1",\s*"yes"', compat) or not re.search(
        r'"false",\s*"0",\s*"no"', compat
    ):
        errors.append("A1: 读侧 parseBooleanCompat 未双兼容 true/false/1/0/yes/no（老库会退化）")

    # ---------------------------------------------------------- B7
    dup_body = _fn_body(writer, "fun duplicateEntryUuids")
    if not dup_body:
        errors.append("B7: KdbxItemWriter 缺少 duplicateEntryUuids")
    else:
        if "group.entries" not in dup_body:
            errors.append("B7: duplicateEntryUuids 未遍历当前条目 group.entries")
        if "history" in dup_body:
            errors.append(
                "B7: duplicateEntryUuids 扫了 history —— 历史快照与当前条目同 UUID 是正常语义，必然误报"
            )
        if not re.search(r"seen\.add\(entry\.uuid\)", dup_body):
            errors.append("B7: duplicateEntryUuids 未用 seen 集合判重")

    mutate = _fn_body(kdbx, "fun mutateLocked")
    if not mutate:
        errors.append("B7: Kdbx 缺少 mutateLocked（统一写回入口）")
    else:
        # ⚠️ 必须剥掉注释行再定位：KDoc 里也写着「必须在 KdbxSessionStore.put 之前」，
        #    连注释一起 find 会命中那句话而假红（本项目门禁已栽过 import/注释假判）。
        code_no_comment = "\n".join(
            line for line in mutate.splitlines()
            if not line.lstrip().startswith(("//", "*", "/*"))
        )
        call_pos = code_no_comment.find("KdbxItemWriter.duplicateEntryUuids(")
        put_pos = code_no_comment.find("KdbxSessionStore.put(")
        if call_pos < 0:
            errors.append("B7: mutateLocked 未调用重复 UUID 门禁 —— 写回路径可绕过")
        elif put_pos < 0 or call_pos > put_pos:
            errors.append(
                "B7: 重复 UUID 门禁在会话提交之后才跑 —— 会留下「内存改了、文件没改」的三份真相"
            )
        if "重复的条目标识" not in mutate:
            errors.append("B7: 拒写文案未说明『重复的条目标识』—— 用户不知道该怎么办")
        if "VaultixLog.w" not in mutate:
            errors.append("B7: 拒写未留日志（处置无痕）")
    return errors


def selftest():
    import tempfile

    base = {
        CODEC: (
            "object KdbxPasskeyCodec {\n"
            "  fun fromCredential(credential: C, index: Int): Map<String, String> {\n"
            '    out[FIELD_FLAG_BE + suffix] = if (backupEligible) "1" else "0"\n'
            '    out[FIELD_FLAG_BS + suffix] = if (backedUp) "1" else "0"\n'
            "  }\n"
            "  private fun parseBooleanCompat(raw: String): Boolean? = when (raw.trim()) {\n"
            '    "true", "1", "yes" -> true\n'
            '    "false", "0", "no" -> false\n'
            "    else -> null\n"
            "  }\n"
            "}\n"
        ),
        WRITER: (
            "object KdbxItemWriter {\n"
            "  internal fun duplicateEntryUuids(database: KeePassDatabase): Set<UUID> {\n"
            "    val seen = HashSet<UUID>()\n"
            "    val duplicates = LinkedHashSet<UUID>()\n"
            "    fun collect(group: Group) {\n"
            "      group.entries.forEach { entry ->\n"
            "        if (!seen.add(entry.uuid)) duplicates += entry.uuid\n"
            "      }\n"
            "      group.groups.forEach(::collect)\n"
            "    }\n"
            "    collect(database.content.group)\n"
            "    return duplicates\n"
            "  }\n"
            "}\n"
        ),
        KDBX: (
            "object Kdbx {\n"
            "  private suspend fun mutateLocked(id: String): Result<W> {\n"
            "    // 必须在 KdbxSessionStore.put 之前拦下（注释里的名字不能参与位置判断）\n"
            "    val dup = KdbxItemWriter.duplicateEntryUuids(result.database)\n"
            "    if (dup.isNotEmpty()) {\n"
            '      VaultixLog.w(TAG) { "重复 uuid 拒绝写回" }\n'
            '      return Result.failure(KdbxFailure(KdbxOpenError.Unknown("密码库里有重复的条目标识")))\n'
            "    }\n"
            "    KdbxSessionStore.put(id, session)\n"
            "  }\n"
            "}\n"
        ),
    }
    mutations = [
        ("A1 写侧退回 true/false", CODEC,
         '    out[FIELD_FLAG_BE + suffix] = if (backupEligible) "1" else "0"\n',
         "    out[FIELD_FLAG_BE + suffix] = backupEligible.toString()\n"),
        ("A1 读侧丢掉老值兼容", CODEC,
         '    "true", "1", "yes" -> true\n', '    "1" -> true\n'),
        ("B7 删掉检测函数", WRITER,
         "  internal fun duplicateEntryUuids(database: KeePassDatabase): Set<UUID> {\n",
         "  internal fun unused(database: KeePassDatabase): Set<UUID> {\n"),
        ("B7 误扫 history", WRITER,
         "      group.groups.forEach(::collect)\n",
         "      group.entries.flatMap { it.history }.forEach { seen.add(it.uuid) }\n"
         "      group.groups.forEach(::collect)\n"),
        ("B7 统一入口漏调门禁", KDBX,
         "    val dup = KdbxItemWriter.duplicateEntryUuids(result.database)\n", ""),
        ("B7 门禁挪到会话提交之后", KDBX,
         "    val dup = KdbxItemWriter.duplicateEntryUuids(result.database)\n"
         "    if (dup.isNotEmpty()) {\n"
         '      VaultixLog.w(TAG) { "重复 uuid 拒绝写回" }\n'
         '      return Result.failure(KdbxFailure(KdbxOpenError.Unknown("密码库里有重复的条目标识")))\n'
         "    }\n"
         "    KdbxSessionStore.put(id, session)\n",
         "    KdbxSessionStore.put(id, session)\n"
         "    val dup = KdbxItemWriter.duplicateEntryUuids(result.database)\n"
         "    if (dup.isNotEmpty()) {\n"
         '      VaultixLog.w(TAG) { "重复 uuid 拒绝写回" }\n'
         '      return Result.failure(KdbxFailure(KdbxOpenError.Unknown("密码库里有重复的条目标识")))\n'
         "    }\n"),
        ("B7 拒写文案不说明原因", KDBX,
         '"密码库里有重复的条目标识"', '"保存失败，请重试"'),
    ]
    passed = 0
    with tempfile.TemporaryDirectory() as td:
        def write_all(files):
            for rel, content in files.items():
                path = os.path.join(td, *rel.split("/"))
                os.makedirs(os.path.dirname(path), exist_ok=True)
                with open(path, "w", encoding="utf-8") as fh:
                    fh.write(content)

        write_all(base)
        errs = check(td)
        if errs:
            print(f"  [假红] 未变异 base 报错：{errs}")
            return 1
        for label, rel, old, new in mutations:
            if old not in base[rel]:
                print(f"  [自测跳过] {label}：锚点不存在")
                return 1
            files = dict(base)
            files[rel] = base[rel].replace(old, new)
            write_all(files)
            errs = check(td)
            if errs:
                passed += 1
            else:
                print(f"  [假绿] 变异未被抓到：{label}")
                return 1
    print(f"  变异自测 {passed}/{len(mutations)} 全部被抓到 ✅")
    return 0


def main():
    args = [a for a in sys.argv[1:] if a != "--selftest"]
    root = args[0] if args else os.getcwd()
    if "--selftest" in sys.argv:
        return selftest()
    errors = check(root)
    if errors:
        print("❌ KDBX 写回完整性门禁失败：")
        for e in errors:
            print("  -", e)
        return 1
    print("✅ A1 passkey BE/BS 写 1/0 且读侧兼容；B7 重复 UUID 在会话提交前被拦")
    return 0


if __name__ == "__main__":
    sys.exit(main())
