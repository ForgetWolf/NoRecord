> 2026-12-31 首版变更：NoRecord 已移除全局解除安全窗口捕获限制，仅保留恢复录屏选择、按应用禁止主动捕获和窗口亮度规则。下文为历史讨论和旧实现记录；当前功能以 README 为准。

# 截图与录屏限制：实现思路

记录日期：2026-12-24。

本文整理已讨论的目标、当前实现和后续研究方向。这里只记录方案，不代表新增功能已经实现或通过真机验证；不进行本地构建。

## 1. 已确定的产品行为

项目使用单 `app` 模块、Kotlin、Compose Material 3，不引入 miuix。

模块在 LSPosed 启用、相应作用域生效后，以下两项全局执行，不提供开关：

1. 解除普通应用窗口的截图、录屏限制，后续补充安全图层相关路径。
2. 恢复系统录屏授权界面的“单应用／整个屏幕”选择，保留用户授权流程。

以下两项在界面中按应用提供独立开关，仅显示 LSPosed 当前已选中的、当前用户下可查询的应用：

- **禁止屏幕捕获**：限制该应用主动录制或截取其他应用／显示屏。
- **亮度跟随系统**：取消该应用的窗口亮度覆盖。

“允许别人捕获应用 A”和“禁止应用 A 主动捕获屏幕”是不同方向的规则，不冲突。亮度功能继续独立维护，本文主要讨论捕获路径。

## 2. 当前代码实际做了什么

入口：`app/src/main/java/com/forgetwolf/screenchoice/hook/ModuleEntry.kt`。

| 位置 | 当前 Hook | 行为 |
| --- | --- | --- |
| system_server | `WindowState.isSecureLocked()` | 返回 `false` |
| system_server | `Session.addToDisplay*()`、`Session.relayout()` 中携带窗口参数的重载 | 复制参数并清除 `FLAG_SECURE` |
| system_server | `WindowSurfaceController.setSecure()` | 将末尾布尔参数改为 `false` |
| SystemUI | `MediaProjectionConfig.getRegionToCapture()` | 返回平台用户选择配置的值 |
| SystemUI，新接口存在时 | `MediaProjectionConfig.getProjectionSources()` | 将默认仅显示屏来源替换为用户选择来源，其他配置保持原值 |
| 已选应用进程 | `MediaProjectionManager.createScreenCaptureIntent()` | 禁止捕获时返回进入取消结果页面的 Intent |
| 已选应用进程 | `MediaProjectionManager.getMediaProjection()` | 禁止捕获时返回 `null` |
| 已选应用进程 | `MediaProjection.createVirtualDisplay()` | 禁止捕获时返回 `null` |
| 已选应用进程 | `AccessibilityService.takeScreenshot()`、`takeScreenshotOfWindow()` | 禁止捕获时执行失败回调 |
| 已选应用进程 | `WindowManagerGlobal.addView()`、`updateViewLayout()` | 启用亮度规则时取消窗口亮度覆盖 |

当前不包含：抓屏参数适配、安全虚拟显示输出适配、官方截屏／录屏检测屏蔽、厂商截图组件适配和调用方反优化。

这些是按方法名称、参数类型查找的候选 Hook，不代表已确认覆盖所有系统版本。当前没有完成成功构建及真机功能验证。

## 3. 为什么只处理窗口标志不够

需要分别考虑以下机制：

1. **窗口策略**：WMS 根据 `FLAG_SECURE` 等状态判断窗口是否允许捕获。
2. **图层安全属性**：应用可以为独立 Surface 设置安全属性，例如 `SurfaceView.setSecure(true)`；父窗口允许捕获不代表子图层一定允许。
3. **实际捕获或显示输出**：截图的显示屏／图层捕获参数，与录屏虚拟显示的输出属性属于不同路径。
4. **应用检测后的行为**：应用收到截屏／录屏检测通知后，可能主动隐藏或替换界面。解除安全标志不会阻止它执行这些逻辑。

安全 Surface 机制早于 Android 12，不能把问题完全归因于 Android 12 的新限制。DRM protected buffer 也不等同于普通 secure layer，本项目不承诺捕获 DRM 保护内容。

## 4. 全局捕获部分的后续设计

### 4.1 先确定统一策略，再组合 Hook

有两类不同思路：

- 从内容端清除窗口／图层的安全属性。
- 保留图层原本属性，在有相应能力的系统捕获、显示输出路径中允许处理安全内容，同时处理上层拒绝判断。

当前代码偏向第一类。参考项目包含第二类思路，并在部分 Surface 创建调用中保留真实安全状态。

后续应结合 AOSP 和目标固件确认采用哪种策略，以及是否需要明确区分路径。不要把两套机制无条件叠加，也不要将更多 Hook 数量视为覆盖完整的证据。

### 4.2 截图入口与参数

候选调查位置：

- 对应系统版本的 `SurfaceControl`、`ScreenCapture`、`ScreenCaptureInternal`。
- 显示屏捕获与图层捕获，包括 `nativeCaptureDisplay`、`nativeCaptureLayers` 对应的 Java 入口。
- 捕获参数里的安全内容策略；不同版本可能使用不同类名、字段类型和语义。

实现前要确认：

- 真正调用发生在 system_server、SystemUI，还是厂商截图进程。
- 目标字段究竟是布尔开关还是策略枚举，不直接照抄数值。
- 调用方是否具备所需捕获权限。SurfaceFlinger 仍有独立权限检查，仅修改捕获参数可能让请求失败。
- 参数修改是否会影响系统内部快照等其他用途，需要限制到已确认的调用路径。

单次截图入口不能自动覆盖 MediaProjection 的持续录屏路径。LSPosed 只在某一进程 Hook Java 方法，也不会自动拦截其他进程或原生代码发起的调用。

### 4.3 虚拟显示与持续录屏

候选调查位置：

- 对应版本的显示创建接口：`SurfaceControl` 或 `DisplayControl` 中的 `createDisplay`／`createVirtualDisplay`。
- `VirtualDisplayAdapter.createVirtualDisplayLocked()` 等内部创建路径。

需要将系统输出、用户已授权的 MediaProjection、其他应用创建的虚拟显示分开分析。`secure` 显示属性不是通用的“解除黑屏”开关，不能给所有虚拟显示无条件修改参数，也不能由此扩大录屏授权范围。

scrcpy 的服务端通常使用 shell 进程，不能因为 system_server 存在相同方法就宣称已覆盖 scrcpy。

### 4.4 恢复用户选择权

保留当前方向：仅恢复授权界面的选择能力。

- 检查 SystemUI 实际消费的是捕获区域配置还是来源位掩码。
- 仅将强制全屏请求恢复成用户可选择的配置，特殊内容共享请求需要单独确认。
- 用户选定单应用后，会话仍只能捕获选定应用；不要修改 task／display 绑定来扩大范围。
- 用户拒绝授权时必须正常取消。
- 录屏应用可能通过尺寸、画面变化等推测范围，不能承诺它完全察觉不到配置被覆盖。

## 5. 截屏／录屏检测机制

这是计划研究的新增能力，尚未实现。它的作用是阻止官方检测通知传给应用，与解除图层保护分别设计。

候选系统入口：

| 能力 | 候选入口 | 需要检查的语义 |
| --- | --- | --- |
| Android 14 起的官方截屏检测 | `ActivityTaskManagerService.registerScreenCaptureObserver()` | 注册、注销、Activity 生命周期 |
| Android 15 起的官方录屏检测 | `WindowManagerService.registerScreenRecordingCallback()` | 注册返回的当前状态、后续回调、注销配对 |

只阻止录屏的后续回调不够，还要处理首次注册返回的状态。若规则在运行中改变，还需要决定如何处理已经注册的监听器。

官方截屏回调是截图发生后的通知，不是撤销已生成截图的接口。屏蔽官方机制也不代表屏蔽媒体库观察、厂商私有机制等其他检测方式。

是否将“屏蔽官方检测”纳入默认全局行为，后续实现前明确；不要把它隐藏在“禁止应用主动捕获”的开关语义中。

## 6. 按应用禁止主动捕获

继续保留现有按应用规则，与全局允许捕获分别处理。

- 当前拦截常见 Java MediaProjection 和无障碍截图 API。
- 已获得的 MediaProjection 对象创建新虚拟显示也应被限制。
- 已运行的捕获会话不会因为当前开关自动停止；首版要求用户先结束，后续再评估主动终止机制。
- 不阻止应用绘制、复制或保存自己的 View、Window、图片。
- 规则通过框架 RemotePreferences 同步，目标进程保留配置监听器；移出作用域后需要刷新并重启相关进程。
- 若以后在系统侧执行按应用策略，应结合 Binder 调用 UID、用户及包归属确认身份，不能只信任调用参数中的包名。

此规则不是对恶意应用的完整安全沙箱。直接 Binder、Root、shell／Shizuku 代理等路径不在当前保证范围内。

用户授权单应用录屏，只约束该 MediaProjection 会话；其他已经独立授权的截图通道不受这个选择自动约束。

## 7. 厂商适配与作用域

基础推荐作用域为 modern API 102 的 `system` 和 `com.android.systemui`。`system` 表示 system_server，不能与普通 `android` 包混为一谈。

厂商截图／录屏可能运行在独立进程，需要按固件确认并补充推荐作用域，不能假设只注入上述两个进程即可覆盖所有 ROM。

候选调查对象：

| 系统 | 候选位置／组件 | 处理原则 |
| --- | --- | --- |
| HyperOS | `WindowManagerServiceImpl.notAllowCaptureDisplay()`、独立截图组件 | 先检查目标固件的签名、拒绝条件和调用路径 |
| One UI | `WmScreenshotController.canBeScreenshotTarget()`、截图结果安全内容标记的消费位置 | 区分允许捕获与捕获后拒绝显示／保存 |
| OPlus | 长截图、截图、录屏组件及其私有捕获参数、结果检查 | 查明实际类与方法；`hookOplus()` 等名称可能只是参考模块自己的封装函数 |

厂商兼容逻辑独立放置。类不存在时跳过，签名不匹配时记录具体失败，不根据品牌名盲目套用。

## 8. Hook 可靠性与诊断

- 根据实际类、方法签名、字段类型探测能力，不只按 SDK 整数选择固定实现。
- 对存在小版本差异的系统接口记录完整系统版本信息。
- 评估 ART 内联导致的未命中，只有确认需要的调用方才做反优化；不照搬编译器生成类的编号扫描。
- 失败时保留原系统行为，不重复执行原方法。
- 日志区分：能力不存在、安装失败、安装成功、运行中命中、实际结果验证成功。
- 日志只记录排查必要的路径和状态，不记录截图内容、授权 token 等数据。

## 9. 推荐实施顺序

1. 核对目标 Android／HyperOS 固件的真实调用链，建立系统能力表。
2. 明确全局捕获策略，重整当前窗口 Hook，避免与后续输出路径冲突。
3. 分别独立实现显示屏／图层截图适配和 MediaProjection 虚拟显示适配。
4. 实现并验证官方检测机制处理。
5. 补目标 HyperOS 截图／录屏组件，再按实际需求扩展其他厂商。
6. 回归按应用捕获限制，确保全局允许捕获不会覆盖用户主动设置的禁止规则。

验证矩阵至少包含：普通窗口、FLAG_SECURE 窗口、独立安全 SurfaceView、全屏录制、单应用录制、切换应用、拒绝授权、检测回调、厂商截图保存、规则开启／关闭及进程重启。

真机检查清单另见 [VALIDATION.md](VALIDATION.md)。当前不执行本地构建；需要构建时使用仓库中的 GitHub Actions 流程。

## 10. 参考范围与独立实现要求

已查看 Enable Screenshot／DisableFlagSecure 的说明与上游实现，用于理解覆盖范围、进程划分及适配问题。没有将其源文件引入本项目。

后续代码依据 AOSP／目标固件接口独立编写，不复制、不逐行翻译参考项目，也不直接搬用其辅助逻辑。参考项目的覆盖声明不作为本项目兼容性证明。

参考入口：

- [模块发布仓库](https://github.com/Xposed-Modules-Repo/io.github.lsposed.disableflagsecure)
- [上游项目](https://github.com/LSPosed/DisableFlagSecure)
- [Android MediaProjection](https://developer.android.com/media/grow/media-projection)
- [Android 截屏检测](https://developer.android.com/about/versions/14/features/screenshot-detection)
- [SurfaceView 安全属性](https://developer.android.com/reference/android/view/SurfaceView#setSecure(boolean))

本文是当前讨论的记录，不是对参考项目未来版本或目标 ROM 内部实现的持续核验。
