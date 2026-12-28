#!/usr/bin/env bash
# 将仓库 Docs/wiki/ 下的分篇 Markdown 同步到 GitHub Wiki 仓库。
# 用法：bash scripts/sync-wiki.sh
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SRC_DIR="$REPO_ROOT/Docs/wiki"
WIKI_URL="git@github.com:Chaniug/Vaultix.wiki.git"

if [ ! -d "$SRC_DIR" ]; then
  echo "未找到源目录：$SRC_DIR" >&2
  exit 1
fi

TMP_DIR="$(mktemp -d)"
trap 'rm -rf "$TMP_DIR"' EXIT

echo ">>> 克隆 Wiki 仓库：$WIKI_URL"
if ! git clone "$WIKI_URL" "$TMP_DIR/wiki"; then
  cat >&2 <<'EOF'

[!] Wiki 仓库尚未初始化（GitHub 只有在网页端保存过第一页后才会创建 .wiki.git）。
    请先打开：https://github.com/Chaniug/Vaultix/wiki/_new
    保持标题 Home，直接点一次「Save page」保存首页，然后重新运行本脚本。
EOF
  exit 2
fi

WIKI_DIR="$TMP_DIR/wiki"
BRANCH="$(git -C "$WIKI_DIR" symbolic-ref --short -q HEAD || echo master)"

echo ">>> 复制页面（排除 README.md）"
for f in "$SRC_DIR"/*.md; do
  base="$(basename "$f")"
  if [ "$base" = "README.md" ]; then
    continue
  fi
  cp "$f" "$WIKI_DIR/$base"
done

cd "$WIKI_DIR"
git add -A
if git diff --cached --quiet; then
  echo ">>> Wiki 内容与 Docs/wiki 完全一致，无需推送。"
  exit 0
fi

git -c user.name="Chaniug" -c user.email="Chaniug@users.noreply.github.com" \
  commit -m "docs(wiki): sync from Docs/wiki in Vaultix main repo"
git push origin "$BRANCH"
echo ">>> Wiki 同步完成：$WIKI_URL ($BRANCH)"
