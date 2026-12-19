# EVAL · Rattle / AnTT 对 Vaultix 的可用性评估（2026-12-19）

> 用户问：「GitHub 上有一个 rattle 项目，是 Anthropic 开源的编程语言，对 **Vaultix** 有没有帮助、能不能借鉴」。
> 结论：**现阶段对 Vaultix 的生产代码没有直接可用的东西，不建议接入；可借鉴的是它的「契约 + 门禁」思路（Vaultix 已部分在做）和它对 AI 写代码时代的定位判断。**
> 资料：[`anthropics/rattle`](https://github.com/anthropics/rattle) README（官方，2026-12-19 拉取）+ 媒体报道。

## 1 它是什么（官方 README 要点）

| 项 | 内容 |
|---|---|
| 定位 | **研究预览**（README 首行：`Research preview. Not maintained and not accepting contributions.`），Apache-2.0 |
| 语言 | 类 Rust 的**依赖类型**语言，语法 / MIR / 借用检查（Polonius 路线）/ 标准库都沿袭 Rust |
| 目标 | 「端到端形式化验证」：从源码一路证明到 **x86 Linux 可执行文件**的每个字节；默认内存安全，可扩展到功能正确性证明 |
| 三件套 | `rattle/`（语言 + 编译器 + 标准库）、`antt/`（依赖类型证明助手 AnTT）、`x86-model/`（x86 处理器 + Linux 的形式化模型，Lean + AnTT） |
| 写法 | 函数上用 `requires` / `ensures` 写**契约**，编译器把契约转成 MIR 上的证明义务；证明通过后编译器可省掉运行时检查（如 `Vec::at` 免边界检查） |
| 性能目标 | Debug 构建比 Rust 快 10 倍；增量编译 < 100ms；自举 O3 后端对标 LLVM O3 |
| 演示 | 经形式化验证的 zlib（比 libdeflate 快约 1.5 倍，含 AVX-512 内联汇编）、光线追踪器、小型编译器；AnTT 迁移并检查了 Mathlib 23 万+ 定理 |
| 平台 | **只支持 x86-64 Linux（无 glibc）**，Bazel 单体仓式构建，无包注册表、无正式发布 |
| 现状警告 | README：**未经安全审计**、「AnTT 和 Rattle 均有已知漏洞且可能更多」、「不要用于生产」；表面语言尚无定义语义（前端是信任的）；`x86-model` 与真实 CPU / Linux 的一致性是**测试过**而非证明过；不验证未带证明的程序；且「未维护、不接受贡献」 |
| 开放问题 | 效果系统、常量时间 / 侧信道证明、FFI 契约（C 调用按公理处理）、**在现有 Rust / JVM / .NET 生态里渐进采用**、多目标平台——都还在开放问题里 |

## 2 为什么对 Vaultix 现在「用不上」

1. **目标平台完全不同**：Vaultix 是 Android（**Kotlin + Compose + JVM**，单个 APK）。Rattle 只产出 **x86-64 Linux 原生二进制**，没有 Android / ART / JVM 目标，也没法在 APK 里跑。README 把「JVM 等生态的渐进采用」明确列为**开放问题**，不是现有能力。
2. **形态不兼容**：即使未来支持，也要求被验证的核心是「Rattle 重写的库」+ Bazel + AnTT 证明；Vaultix 的密码学 / KDBX / 同步引擎是 Kotlin/JVM 代码，要改写得整块重写，收益远小于代价。
3. **核心价值点不覆盖 Vaultix 的威胁面**：Vaultix 是本地密码管理器，主要风险是**实现 bug（密码学参数、填充、KDBX 兼容、同步冲突、自动填充泄漏、UI 误用）与 Android 平台层**，不是内存越界。Rattle 最强的是「内存安全 + 功能正确性到机器码」，而 README 自己列出**常量时间 / 侧信道证明是开放问题**——这恰恰是密码管理器更关心的那类性质。
4. **成熟度**：研究预览、未审计、未维护、已知漏洞、表面语言无语义定义。把它放进一个要发正式版的 App 的依赖链，风险远大于收益。

## 3 值得借鉴的（不引入代码）

| 它的做法 | Vaultix 的对应 / 可借鉴点 |
|---|---|
| **契约驱动**（`requires` / `ensures` 写在函数上，机器检查） | Vaultix 已有的 `.ai/conventions/` + 33 个 `check_*.py` + detekt + 单测，本质就是「可执行的约束」。可借鉴的是**把关键安全不变量的契约写得更显式**，例如：`SaveTargets` 的「至少保留一个目标 / 去重 / 未解锁不可选」、`PasskeyLoginMatch` 的「0 条或多条一律不写」、KDBX 的「写入后读回逐字一致」——这些目前散在 KDoc + 测试里，可整理成一份「**不变量清单**」挂到对应门禁。 |
| **验证范围下推到产物** | Vaultix 已有产物侧门禁（APK 命名、签名指纹、checksums、R8 报告），方向一致；不用改。 |
| **「为 AI 写代码设计」的定位** | 本仓库本身就是 AI 主导提交（`.ai` 接力文档、SESSION、定稿），与 Rattle「模型写绝大部分代码时，正确性靠机器检查」的判断一致；可继续强化「每条规则都有门禁脚本兜底」而非只靠文档。 |
| **依赖其 `skills/` 的 Agent Skills 写法** | Rattle 仓库里自带两份 Agent Skills 说明怎么用 AI 操作它；可参考其 **skill 写法格式**（不是内容），用于整理 Vaultix 自己的 `.ai` 工具说明。低优先级。 |

## 4 建议

- **不做**：不引入 Rattle / AnTT / x86-model，不改构建，不在 Vaultix 里引用。
- **可做（低优先级，本轮不做）**：从 `SaveTargets`、`PasskeyLoginMatch`、KDBX 写回、自填充候选过滤这几处已有关键不变量里，抽一份 `.ai/conventions/` 下的「**安全不变量清单**」，逐条标出「哪条门禁 / 哪个测试守着」，便于后续 AI 接力时不退化。
- **保持关注**：等 Rattle 出现「JVM / 其他生态渐进采用」或「常量时间 / 侧信道证明」的能力成熟，再评估是否用于密码学核心的小块（如 KDBX 外层加密参数组装）。
