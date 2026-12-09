# WiFi 归属到「类型」筹码 · 施工工作单（2026-12-09）

> 状态：`DONE`（2026-12-09 已施工 · 方案 A「类型筹码里加 WiFi」+ 等宽 2 列排列 ·
> 连同相册扫码 / 条码条目 / WiFi 亮码一条链落地 · 待 CI + 真机验收）
> 方案图：
> - [归属方案（A/B）](../../.ai/proposals/WiFi归属登录-方案对比-2026-12-09.html) —— 已拍板 A
> - [排列方案（A1/A2/A3）](../../.ai/proposals/类型筹码排列-方案对比-2026-12-09.html) —— **待拍板**
> 本轮只写工作单，**不含代码改动**。

## 零、排列形态待拍板（2026-12-09 追加）

用户问「6 枚之后排列不好看，后续多了怎么办，要不要现在做成折叠」。
关键取证：类型筹码是**封闭集合**——`VaultItemType` 5 个固定值 + WiFi 虚拟项 = 6 枚，
不像标签可被用户持续添加 ⇒ 「为未来扩展做折叠」理由不成立；难看的根因是
`FlowRow` 里 chip 宽度随字数变化、两行参差，属**对齐问题**而非数量问题。

| 方案 | 形态 | 建议 |
|---|---|---|
| A1 推荐 | 等宽网格 2 列 × 3 行，6 枚全可见、点一下即选 | ✅ 对齐治本、WiFi 不藏、交互不变 |
| A2 | 折叠下拉「类型：登录 ▾」 | ❌ 多一步点击，WiFi 藏进二级 = 换形式的"独立" |
| A3 | 横向滚动单行 + 渐隐提示 | ❌ 发现性差，需提示"可滑动" |

**待用户确认选 A1 / A2 / A3**；下方改动清单按 A1 写，若选 A2/A3 需重写 `TypePicker` 布局段。

## 一、用户诉求（原话）

> "WiFi密码这个功能应该是新建登录里面的类型里面的一个东西，而不是独立的，它应该归属于密码条目一系列中。"
> "目前新建密码条目的二级页面里面，不是有一个类型吗，类型里面有几条，登录、身份之类的小条目，是放在这里才对。"

→ 要在**表单归属卡的类型筹码行**（登录 / 身份信息 / 安全笔记 / 银行卡 / SSH 密钥）里直接出现「WiFi 网络」一枚，
与它们并列；点它就出 WiFi 专属字段。**不是**新建面板的独立卡，也**不是**"登录→用途"二级子筹码（方案 B 已否决）。

## 二、现状取证（为什么现在"感觉独立"）

| 层 | 现状 | 判定 |
|---|---|---|
| 数据模型 | `VaultItemType.Login` + marker `vaultix_wifi_meta`（`WifiEntry`），**无第六种类型码** | ✅ 正确，不动 |
| 表单编辑 | `type` 仍是 Login，`when(fields.type)` 内按 `wifi.enabled` 切 `WifiFields` / `LoginFields` | ✅ 正确 |
| 新建面板 | `AddActionSheet.kt:285` 把 WiFi 做成通栏独立卡 `AddWifiTile`，排在 4 类型之后 | ❌ 要删 |
| 类型筹码 | `TypePicker` 收 `List<VaultItemType>`（5 枚），WiFi 不在其中 | ❌ 要加 |

- `VaultItemType`（`core/model/.../VaultItem.kt:262`）= `Login, SecureNote, Card, Identity, SshKey`，**对应 Bitwarden 5 个类型码**。
  ⇒ 绝不新增枚举值，否则同步不守恒（沿用 2026-12-09 原决策）。
- 类型来源 `selectableItemTypes()`（`ui/common/ItemTypePolicy.kt:46`）= `VaultItemType.entries.toList()`（KDBX / Bitwarden / null 全量）。
- 筹码 UI `TypePicker`（`ItemFormDialog.kt:1114`）= `FlowRow` + `FilterChip`，`selected = (type == selected)`。
- 微信入口链路：`MainShellScreen.runWifiAdd()`（:209）设 `pendingNewWifi=true` → `passwordsAddRequest++`
  → `ItemsScreen` 用 `initialNewWifi` 预置 marker（`ItemsScreen.kt:2192`）→ `WifiEntry.isWifi(initial)` 得 `wifiEnabled`。

## 三、核心机制：虚拟筹码（显示项与存储类型解耦）

`TypePicker` 的"显示项"从 `VaultItemType` 抬升为一个 UI 层 sealed 类型；存储仍只有 5 种：

```
FormTypeChoice
├─ Real(type: VaultItemType)   → 映射 5 枚真实类型筹码
└─ Wifi                        → 显示「📶 WiFi 网络」，底层 type = Login + wifiEnabled = true
```

点击映射：

| 点到 | type 结果 | wifiEnabled | 存储 |
|---|---|---|---|
| `Wifi` | `VaultItemType.Login` | `true` | 写 marker |
| `Real(Login)` | `VaultItemType.Login` | `false` | 无 marker |
| `Real(其它)` | 对应类型 | `false` | 无 marker（**切走必须清 marker**） |

闭合点：

1. **选中态**：高亮判据 = `when { wifiEnabled && type==Login -> Wifi; else -> Real(type) }`。
   ⚠️ `Real(Login)` 与 `Wifi` 底层同为 Login，**必须靠 `wifiEnabled` 区分**，否则两枚同时亮 / 都不亮。
2. **编辑反推**：已有 WiFi 条目由 `WifiEntry.isWifi(initial)` → `wifiEnabled=true` → 高亮 `Wifi` 筹码（现成，复用）。
3. **放开类型锁**：现 `ItemFormDialog.kt:420` `typeEditable = typeEditable && !wifi.enabled` 把 WiFi 模式下类型选择**锁死**；
   方案 A 必须放开——否则用户点 WiFi 后困在 WiFi，无法切回登录或别的类型。
4. **marker 残留守卫**：切到 `Real(其它)` 时 `wifiEnabled=false`，`buildSnapshot` 的 `wifiMeta.takeIf { wifiEnabled }`（:222）自然不写 marker；
   `customFields` 已在 :182 过滤 marker。**要确认这条链在切类型后仍成立**（判脏基线 `baseline` 用首帧快照）。
5. **字段区**：`when(fields.type)` 的 Login 分支保持 `if (wifi.enabled) WifiFields else LoginFields`（:429-455），**不动**。

## 四、改动清单（按文件）

### `app/.../ui/common/ItemFormDialog.kt`（主战场）
- 新增 UI 层 sealed `FormTypeChoice`（`Real` / `Wifi`）+ 显示文案映射（`Wifi` → `R.string.dock_add_wifi` 或新增 `item_type_wifi`）。
- `TypePicker` 参数由 `List<VaultItemType>` / `VaultItemType` 改为 `List<FormTypeChoice>` / `FormTypeChoice`，
  `onSelect` 抬升为 `(FormTypeChoice) -> Unit`；`FilterChip.selected` 用 `== choice`（sealed 相等即可）。
- `ItemFormDialog` 顶层持有 `type` / `wifiEnabled` 两状态；构造筹码列表 = `selectableTypes.map { Real(it) } + Wifi`（WiFi 追加在末尾）。
  按需决定插在 Login 之后还是末尾——图里画的是 Login 之后，二选一写进判据。
- `onTypeChange` 回调：接 `FormTypeChoice`，拆成 `type` + `wifiEnabled` 两处 `mutableStateOf` 赋值（切非 WiFi 时清 marker）。
- 放开 `:420` 的 `typeEditable && !wifi.enabled` 锁。
- `selectableTypes` 入参仍保留（库类型过滤）；`fallbackFormType` 逻辑不动。

### `app/.../ui/shell/AddActionSheet.kt`
- 删 `AddWifiTile` 函数（:475）、调用点（:285）、`onPickWifi` 参数（:221）与 KDoc（:212）。
- 删 `Icons.Filled.Wifi` import（若别处不再用）。

### `app/.../ui/shell/MainShellScreen.kt`
- 删 `runWifiAdd()`（:209）、`onPickWifi = { runWifiAdd() }`（:363）、`pendingNewWifi` 状态与传递链
  （逐一搜 `pendingNewWifi` / `initialNewWifi` 的消费点，按"转发不要 mock 掉"原则清理）。

### `app/.../ui/items/ItemsScreen.kt`
- 清理 `initialNewWifi` 预置 marker 的逻辑（:2192）——WiFi 入口已收敛到表单类型筹码，无需外部预置。
  ⚠️ 本文件贴 `LongMethod ≤150`，**不要加行**；只删不增。

### `app/src/main/res/values/strings.xml`
- 新增 `item_type_wifi`（"WiFi 网络"）或复用 `dock_add_wifi`（:1890）；复用则要保证详情徽标也统一。
- 新增/复用类型说明文案（可选）。

### 测试与门禁
- 新增 `FormTypeChoiceTest`（或同款）：验证 6 枚筹码的选中态互斥（`Real(Login)` 与 `Wifi` 不同时亮）、
  `Wifi → type=Login + wifiEnabled=true`、切 `Real(其它)` → `wifiEnabled=false` 且 marker 不残留。
- 静态门禁 `check_*.py` 一条：钉住"类型筹码行含 WiFi 一枚 + marker 不新增 VaultItemType 枚举"。
  变异自测：删 WiFi 筹码 / 加真实枚举值 / 切类型不清 marker 三例必须红。
- detekt：`LongMethod ≤150`（ItemsScreen 只删不增）、圈复杂度上限 14（`ItemFormBody` 的 `when` 分支数不增）。

## 五、判据（验收）

- [ ] 新建条目表单的类型行显示 **6 枚**筹码，含「WiFi 网络」，与登录等并列。
- [ ] 点「WiFi 网络」→ `type=Login` + WiFi 字段（网络名称从"名称"变"网络名称 (SSID)"、扫码、加密方式…）。
- [ ] 点「登录」→ 普通登录字段；点「身份信息」等 → 对应字段；**任意时刻只有一枚筹码高亮**。
- [ ] 编辑已有 WiFi 条目 → 自动高亮「WiFi 网络」筹码（marker 反推）。
- [ ] WiFi 模式下切到「身份信息」→ 保存后条目无 `vaultix_wifi_meta` marker（不残留）。
- [ ] 新建面板**不再有**独立的 WiFi 卡 / 入口。
- [ ] 数据层零改动：`VaultItemType` 仍 5 值，双库 Mapper / Bitwarden 导出 / 同步不碰。
- [ ] 门禁三关（compile → detekt → test）**分开单跑**全绿；本机不编译，push `main` 交 CI。
- [ ] 真机验收：装 preview 包实测上述 7 条用户可见行为——**静态绿灯不替代真机**。

## 六、风险与纪律

- ⚠️ **变异测试判据是"断言失败"而非"测试失败"**：门禁自测若首轮是 `Unresolved reference` 编译红，属假阳性，补齐后重跑拿真断言红。
- ⚠️ 同一文件多处 Edit 串行；改完 detekt 必须再真跑 compile。
- ⚠️ detekt 本地 CLI 不加 `--build-upon-default-config` = 0 findings 假绿。
- ⚠️ 只 push `main`，**绝不 push `rele`**（那会直接发正式版）。
- ⚠️ 代码里 `dock_add_wifi` 文案现为"WiFi 网络"，详情徽标与筹码可复用同一 resource。

## 七、实际落地记录（2026-12-09）

用户追加三项需求并要求「按推荐做完整条链 + 推 GitHub」，最终一次施工覆盖：

| 子项 | 落地文件 | 结论 |
|---|---|---|
| 虚拟筹码 | `ui/common/FormTypeChoice.kt`（新）+ 单测 | sealed `Real/Wifi/Barcode`，`selectedChoice()` 靠两枚 bool 互斥高亮，`toSelection()` 切类型清 marker |
| 类型行 7 枚等宽 | `ItemFormDialog.TypePicker` | 2 列 Row + weight(1f)，奇数补空占位；用户选 A1 不等宽 FlowRow |
| WiFi 入口收敛 | `AddActionSheet` 删 `AddWifiTile`、`MainShellScreen` 删 `runWifiAdd`、`ItemsScreen` 删 `initialWifi` 链 | 新建面板不再有独立 WiFi 卡 |
| 条码条目 | `core/model/BarcodeEntry.kt`（新）+ 单测 | SecureNote + marker，码内容走 password（遮蔽），码制走 marker |
| 相册扫码 | `ui/qr/QrScannerContent.kt` | 新增 `onResultWithFormat` 兼容回调（旧调用点零改动），QrAnalyzer 回传 ZXing 码制名 |
| WiFi 亮码 | `WifiQrParser.encode()` + 单测、`ui/qr/QrCodeImage.kt` / `CodeShareDialog.kt`（新） | 标准 `WIFI:` 串 ↔ parse 往返；FLAG_SECURE 防截图、关闭回收 bitmap |
| 条码亮码 | `QrCodeImage.encodeBarcode()` 通用 | MultiFormatWriter 按码制生成，QR / Code128 / EAN 等共用 |
| 详情页 | `ItemDetailScreen` | WiFi 区加亮码按钮；条码条目专属分区 `BarcodeSection`；两处 marker 不进自定义字段区 |

**门禁**：静态 5 项（orphan strings / import packages / production safety / ui hardcoded text / compile smells）全绿；
本机无 AGP 9.5.0 缓存无法本地编译/detekt（已知环境限制），compile/detekt/test 交 CI 分开单跑。
**CI 结论（2026-12-09）**：三轮修正后 `Android CI (Debug)` **48280251442 success**
（sandbox 单测 3m50s / lint+detekt+编译+打包 5m6s，两 job 全绿），`AI docs consistency` success；
Preview `v0.13.15-dev-a45cdff`（`Vaultix-a45cdff.apk` 37.8 MB，签名指纹 7e6c8c07… 与历史一致）。
两轮修红：① detekt 三项（LongMethod / MaxLineLength / MagicNumber）；② 编译九项
（Icons.Filled.Barcode 不存在 → QrCode2、ColumnScope 接收者缺失、remember import、Bitmap? 类型）。
**待办**：用户真机验收 7 条可见行为（静态绿灯不替代真机）。未推 rele、未发正式版。

### 补做：相册 / 文件选图（2026-12-09 18:42，commit baa10a3e）

真机反馈扫码页没有相册入口 —— 真因是方案图画了按钮但施工漏做（代码里只有相机 RequestPermission）。
补 `ui/qr/GalleryQrDecoder.kt`（RGBLuminanceSource 解图片码 + 大图降采样），
`QrScannerContent` 顶栏与无权限页加相册按钮（GetContent "image/*"），解码后复用 onResult / 码制回调。
WiFi 老条目无亮码按钮一项：用户明确"不管"，未改（按钮挂在 WiFi 分区，老条目 marker 不在所致）。
