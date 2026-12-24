# Pocket Mouse 开发交付包

版本：1.0.0  
日期：2026-12-23  
状态：M0 实机验证通过；M1～M3 代码与单元测试完成（待统一实机验证）

## 项目简介
Pocket Mouse 是一款免费、无广告的 Android 原生工具，通过 Android `BluetoothHidDevice` 将手机模拟为标准蓝牙鼠标。首发目标接收端为 Windows 10/11，电脑端不安装配套程序、不使用云服务、不需要账号。

## 已冻结产品决策
- 首发平台：Android；最低技术基线 API 28（Android 9），但不承诺所有 API 28+ 设备都支持 HID Device。
- 技术：Kotlin、Jetpack Compose、Android Bluetooth Classic HID Device。
- 首次连接：App 请求必要权限，调用系统可发现性确认界面；用户在 Windows 蓝牙设置中添加手机并完成系统配对。不是 App 自绘配对窗口。
- 操作布局：竖屏优先。
- 拖拽：长按拖拽 + 锁定拖拽两种方式。
- 商业模式：永久免费、无广告、无订阅、无账号、无遥测 SDK。
- 首发验收：至少在开发基准机和 Windows 10/11 完成真实设备端到端测试。

## 阶段进度
| 阶段 | 状态 | 标注 |
|---|---|---|
| M0 HID 技术验证 | ✅ 已完成 | 2026-12-23 OPPO PEGM00（Android 13）+ Windows 11 实机通过 HID-001～009；见 `docs/10_M0_DEVICE_VERIFICATION_REPORT.md` |
| M1 输入协议与触控板 | ✅ 代码完成（待实机手势验证） | 2026-12-24 完成 `input/` 手势/运动/滚动/拖拽状态机与触控板验证区，59 个单元测试通过；待真机跑 IN-001～IN-014 |
| M2 连接管理与兼容性 | ✅ 代码完成（待实机连接用例验证） | 2026-12-24 完成 `CompatibilityChecker`、诊断快照、错误码文案与可观察状态机，69 个单元测试通过；待真机跑 CON-001～CON-012 |
| M3 UI 与本地设置 | ✅ 代码完成（待实机 UI/交互验证） | 2026-12-24 完成底部三页导航、鼠标/设备/设置页、首次连接引导、DataStore 设置与上次设备接入、屏幕常亮与无障碍标签，79 个单元测试通过；待真机验证全部 UI 与手势/连接用例 |
| M4 测试与发布 | ⏳ 待统一实机验证 | Debug/Release APK 构建、79 个单元测试、Debug/Release Lint 均通过（0 问题）；已复核并修正 registerApp 假失败、双击忽略单击开关、后台释放与失败状态文案；待按「实机测试最后统一再做」执行 IN/CON 用例与稳定性矩阵，签名密钥与测试机矩阵待用户提供 |

### M1 切片标注
- ✅ `HidReportBuilder` / `MouseReportSender` / 位移拆包 / 按键状态管理（M0 已完成）
- ✅ `CursorMotionEngine`：灵敏度、加速度曲线、小数余数累积
- ✅ `ScrollController`：双指垂直滚动 → Wheel 计数
- ✅ `GestureDetector`：点击、双击、长按拖拽候选、双指滚动、冲突优先级
- ✅ `DragController`：长按拖拽、锁定拖拽、强制释放
- ✅ `PocketMouseInputController`：实现 `docs/03` 接口并输出 `MouseCommand`
- ✅ 触控板验证区接入 `M0Screen`，支持锁定拖拽视觉提示与触觉反馈
- ⏳ 真机手势用例 IN-001～IN-014、滚轮方向确认与灵敏度标定

### M2 切片标注
- ✅ `BluetoothPlatform` / `CompatibilityChecker`：API、蓝牙硬件、权限、蓝牙开关、HID Profile Proxy 运行时探测
- ✅ `DiagnosticSnapshot` 与本地诊断展示（默认不含地址明文）
- ✅ 错误码到用户提示映射（docs/03 §6、docs/06 §6）
- ✅ HID 状态机、Bond 监听、前台自动恢复注册、断连释放与重连（M0 已实机验证）
- ⏳ 真机连接/权限/兼容性用例 CON-001～CON-012

### M3 切片标注
- ✅ `PocketMouseApp`：底部导航（鼠标 / 设备 / 设置）、共享状态与输入控制器、上次连接设备本地记录
- ✅ `MouseScreen` / `TouchpadArea`：主触控区、左右手独立左右键（按下/释放按真实时长）、锁定拖拽、屏幕常亮、顶栏设置快捷入口
- ✅ `DeviceScreen`：蓝牙/HID Profile/注册/连接状态、连接新电脑、重新连接、系统蓝牙设置、兼容性检测与诊断、M0 技术验证页二级入口
- ✅ `SettingsScreen`：指针速度、加速度、滚动速度、左右手模式、单击/触觉/常亮/拖拽开关（至少保留一项）、恢复默认设置
- ✅ `OnboardingScreen`：一次性六步首次连接引导；`DataStore` 设置/上次设备/引导状态接入；无障碍标签与文字+图标状态提示
- ✅ 新增 `androidx.compose.material:material-icons-core`（Apache 2.0）仅用于底部导航与设置图标
- ⏳ 真机 UI 布局、手势 IN-001～IN-014 与连接 CON-001～CON-012 统一验证

### M4 切片标注（非实机准备）
- ✅ Debug / Release APK 构建与 Lint 通过（0 问题）；79 个单元测试全部通过
- ✅ 合并清单核对：仅蓝牙 `CONNECT` / `ADVERTISE`（及 API 30 以下 legacy 权限），无网络、定位、`BLUETOOTH_SCAN` 权限，无广告/分析/崩溃统计 SDK
- ✅ 对齐 M0 实机结论：`registerApp()` 返回 false 不再判定为注册失败，统一等待 `onAppStatusChanged`；`SecurityException` 明确归为权限缺失
- ✅ 状态与行为修正：设备页/引导页区分注册失败与未注册并展示兼容性结果；关闭「触控区单击」后双击不再误发左键；退到后台时强制退出拖拽并释放按键
- ✅ 新增 `UiStateTextTest`（地址脱敏、设备名回退、状态标签与提示文案）及双击开关单测
- ⏳ 统一实机测试：IN-001～IN-014、CON-001～CON-012、滚轮方向确认与灵敏度标定、30 分钟稳定性等矩阵
- ⏳ 签名 APK/AAB 发布配置（需用户确认签名密钥与分发渠道）

## 文档索引
| 文件 | 内容 |
|---|---|
| `docs/01_PRD.md` | 产品需求、范围、用户故事、验收指标 |
| `docs/02_TECHNICAL_ARCHITECTURE.md` | 技术架构、模块边界、生命周期、权限 |
| `docs/03_API_AND_INTERFACE_DESIGN.md` | 模块接口、状态模型、事件与错误契约 |
| `docs/04_HID_REPORT_PROTOCOL.md` | HID Descriptor、报告字节、发送规则 |
| `docs/05_DATA_MODEL.md` | 本地数据结构、默认配置、持久化 |
| `docs/06_UI_INTERACTION.md` | 页面结构、手势状态机、交互细节 |
| `docs/07_DEVELOPMENT_TASKS.md` | 里程碑、任务拆分、AI 开发顺序 |
| `docs/08_TEST_PLAN.md` | 测试矩阵、用例、发布门槛 |
| `docs/09_RELEASE_AND_PRIVACY.md` | 发布、隐私、安全与开源建议 |
| `docs/10_M0_DEVICE_VERIFICATION_REPORT.md` | M0 实机验证过程、日志证据、问题修复与换机交接清单 |

## 重要技术事实与限制
1. `BluetoothHidDevice` 自 API 28 提供，但设备是否实际暴露 HID Device Profile 取决于系统/厂商实现，必须运行时验证。
2. `registerApp()` 的布尔返回值不是注册成功的最终依据；必须等待 `onAppStatusChanged()` 回调。
3. Android 文档指出 HID 应用不在前台时可能被系统自动注销。MVP 以 App 保持前台、用户主动操作为支持基线；不要承诺息屏/后台持续连接。
4. HID 注册、蓝牙 Bond（配对）、HID Profile 连接是三个不同状态，必须分别建模。
5. 本方案的 4 字节鼠标报告是无 Report ID 的基础鼠标报告：Buttons、X、Y、Wheel。Report ID 参数传 0。若未来引入 Report ID，Descriptor、`sendReport()` 参数和测试必须一起变更。
6. `sendReport()` 返回 true 只表示系统接受发送请求，不代表远端一定已经执行输入；仍需端到端验证。
7. “尽可能兼容主流 Android”是目标，不是当前已验证事实。兼容性白名单只能来自真实测试记录。

## 开发总原则
先完成 M0 HID 技术验证，再开发完整 UI。M0 不通过，不得以 mock 结果或模拟器结果宣称产品可用。
