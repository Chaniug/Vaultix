# SESSION 2026-12-25 凌晨（二） · 顶栏纯色灰板断层 → 透明+渐变色着色；借鉴 Keepass2Android 弱生物识别提示

> 用户：「深色模式下，顶栏的颜色和内容的颜色好像差别太大了，看起来不和谐，优秀的项目是如何处理的，你去借鉴。」
> 并：「按照你的建议把上游的有意义的内容借鉴过来」。

## 1. 顶栏在深色下是「灰板」的根因与修复

根因（`ui/glass/VaultixHaze.kt` 的 `topBarHazeBackdrop`）：
- 用 `HazeBlurStyle.backgroundColor(fallbackColor)` —— 这层实色在**整个顶栏高度均匀铺满**，
  `progressive` 只控制模糊强度、**不控制这层底色**。深色（#111110）尤其是 OLED 纯黑（我们上一轮
  给它换的 #101012）下，就成了一条与下方纯黑内容硬切开的灰板（截图里的顶栏色带）。
- 参考：iOS / Material 3 的做法不是给顶栏铺实色，而是**透明底 + 随内容滚入渐显的着色**。

修（提交 `1f07c35f`）：
- `topBarHazeBackdrop` 的 `backgroundColor` 改 `Color.Transparent`；
- 新增 `HazeColorEffect.tint(brush = Brush.verticalGradient(0.92 → 0.55 → 0.0))` 走 `colorEffects`，
  着色随梯度淡出 ⇒ 顶栏下缘与内容自然衔接，无硬边色带；
- `state == null`（没挂模糊）仍退回 `fallbackColor` 实底（低版本兜底不变）。
- 上一轮给 OLED 加的 `TOP_SCRIM_OLED_BASE` 不再直接当 backgroundColor 用（透明度由渐变控）。
- ⚠️ API 提醒：`tint(brush)` 在 `HazeBlurStyleScope` 上不存在，正确入口是
  `colorEffects(listOf(HazeColorEffect.tint(brush)))`。

## 2. 借鉴上游：生物识别不可用原因细分（Keepass2Android #3388「弱生物识别硬件提示」）

此前只有一个 `deviceCanAuthenticate(): Boolean`，把「无硬件 / 未录入 / 只有弱生物识别
（Class 2 如 2D 人脸）/ 需系统安全更新 / 硬件暂时不可用」全压成一句「本设备未设置锁屏或生物识别」。
- `ui/common/BiometricPrompter.kt` 新增 `enum class BiometricUnavailableReason`
  （None / NoHardware / NotEnrolled / WeakOnly / SecurityUpdateRequired / HardwareUnavailable / Unknown）
  与 `biometricUnavailableReason(context)`：
  先探 `BIOMETRIC_STRONG or DEVICE_CREDENTIAL`（与 `deviceCanAuthenticate` 同口径），
  不成功再探 `BIOMETRIC_WEAK` ⇒ `WeakOnly`；否则按返回码映射。
- `QuickUnlockDialogs.biometricSummary` 按原因给对症文案（5 条新字符串，`quick_unlock_biometric_*`）；
  `QuickUnlockSettingsRows` 默认参数 `BiometricUnavailableReason.None`（旧调用点零改动）；
  `UnlockMethodScreen` 传入探测结果。
- 新增 `BiometricUnavailableReasonTest`（源码形状：枚举/STRONG/WEAK/返回码/分支/调用点）。

## 3. 验证

- `:app:compileFullDebugKotlin` / `:app:detekt` / `:app:testFullDebugUnitTest` 全绿；
  `:app:lintFullDebug` BUILD SUCCESSFUL；静态门禁全绿（孤儿字符串 116，未增）。
- 提交 `1f07c35f` 推 `main`；CI 结果见 §4。

## 4. CI 与 preview

- `Android CI (Debug)` run `51631288167` **success**（01:08–01:19 GMT+8）；`preview` prerelease 更新为
  `Vaultix-1f07c35.apk`（7.53 MB，target `1f07c35f`），同签名可覆盖安装。

## 5. 未做的借鉴项（记录取舍）

- Passkey 扩 ES384/ES512（Keepass2Android #3390 / Bitwarden P-384 / Keyguard）：需动
  `WebAuthn` 的密钥生成、COSE 编码、签名、验证、存储整链路，改错会让通行密钥不可用，本轮不做。
- `network_security_config` 禁明文：项目允许局域网 `http://` NAS 的 WebDAV（CloudAccountsViewModel
  有 `insecureHttp` 提示），一刀切禁明文会打断 NAS 用户 —— 不做。
- 中文按拼音首字母分组 + 快滚气泡（Keyguard #1707）：列表已按站点分组可折叠，属新功能非修复，待议。
- TOTP 倒计时通知条、备注默认遮罩（已有 `maskNotes` 偏好）、弱硬件提示（本轮已做）。
