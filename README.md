# Pocket Mouse 开发交付包

版本：1.0.0  
日期：2026-12-23  
状态：M0 实机验证通过；M1 输入核心代码与单元测试完成（待实机手势用例验证）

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
| M2 连接管理与兼容性 | ⏳ 未开始 | — |
| M3 UI 与本地设置 | ⏳ 未开始 | — |
| M4 测试与发布 | ⏳ 未开始 | — |

### M1 切片标注
- ✅ `HidReportBuilder` / `MouseReportSender` / 位移拆包 / 按键状态管理（M0 已完成）
- ✅ `CursorMotionEngine`：灵敏度、加速度曲线、小数余数累积
- ✅ `ScrollController`：双指垂直滚动 → Wheel 计数
- ✅ `GestureDetector`：点击、双击、长按拖拽候选、双指滚动、冲突优先级
- ✅ `DragController`：长按拖拽、锁定拖拽、强制释放
- ✅ `PocketMouseInputController`：实现 `docs/03` 接口并输出 `MouseCommand`
- ✅ 触控板验证区接入 `M0Screen`，支持锁定拖拽视觉提示与触觉反馈
- ⏳ 真机手势用例 IN-001～IN-014、滚轮方向确认与灵敏度标定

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
