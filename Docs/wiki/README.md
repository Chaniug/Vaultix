# Docs/wiki —— GitHub Wiki 的受控源码

本目录保存 [GitHub Wiki](https://github.com/Chaniug/Vaultix/wiki) 的 Markdown 源码，
纳入主仓库版本控制，修改走正常 PR / commit 评审，避免网页上直接改完没有历史记录。

## 文件与 Wiki 页面的对应关系

- 除 `README.md`（本说明，不上传到 Wiki）外，本目录所有 `*.md` 原样同步到 Wiki 仓库根目录：
  - `Home.md` → `https://github.com/Chaniug/Vaultix/wiki`
  - `_Sidebar.md` / `_Footer.md` → Wiki 全局侧边栏与页脚
  - 其余英文连字符命名的页面 → `https://github.com/Chaniug/Vaultix/wiki/<去掉.md的名字>`
- 页内跳转统一使用 `https://github.com/Chaniug/Vaultix/wiki/<页面名>` 完整链接：
  既能保证在 GitHub Wiki 页面里点击正常，也能保证在仓库 `Docs/wiki/` 里预览不断链，
  同时符合 `.ai/tools/check_md_links.py` 的相对链接门禁规则（外链自动跳过）。

## 首次上线（GitHub 平台限制）

GitHub 规定：**必须先在网页上创建第一页，`Chaniug/Vaultix.wiki.git` 仓库才会被初始化**（在此之前 `git clone` / `git push` 都会报 `Repository not found`）。

1. 打开 `https://github.com/Chaniug/Vaultix/wiki/_new`，保持标题 `Home`，正文随便留一行字，点 **Save page** 保存一次。
2. 在本地仓库根目录执行同步脚本，即可把本目录全部篇章推上去覆盖：

```bash
bash scripts/sync-wiki.sh
```

## 日常更新流程

1. 修改本目录对应的 `.md` 文件并提交到 `main`（纯 `.md` 改动不会触发 Android 编译 CI）。
2. 本地执行 `bash scripts/sync-wiki.sh` 同步到 Wiki。
