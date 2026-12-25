/*
 * Vaultix — app
 * Copyright (C) 2026 Vaultix contributors
 *
 * Vaultix is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.vaultix.vaultix

/**
 * 「开发版」判据（2026-12-24 夜）。
 *
 * CI 的 dev/preview 包（tag `preview`）改为 **release 优化档**（R8 + 资源收缩，约 8MB，
 * 原 debug 包 42MB），而「开发者行 / 预览版渠道标识 / 日志门面」原先按 `BuildConfig.DEBUG` 判。
 * 用 [BuildConfig.PREVIEW_BUILD]（CI 传 `-PvaultixPreview=true` 时置 true）把这三处补回来。
 *
 * ⚠️ 两者都是编译期常量 ⇒ release 正式包里 [isDevBuild] 常量折叠为 false，
 *     `if (isDevBuild) { DeveloperRows(...) }` 整段被 R8 裁掉（与改动前一致）。
 */
internal val isDevBuild: Boolean = BuildConfig.DEBUG || BuildConfig.PREVIEW_BUILD
