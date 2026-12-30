# NoRecord

Kotlin / Compose Material 3 LSPosed 模块。包名 `net.forgetwolf.norecord`，Android 14+，需要支持 libxposed API 102 的框架。

## 当前功能

- **恢复录屏范围选择**：系统授权框提供单应用／整个屏幕选择，保留用户授权，全局生效，无开关。
- **禁止屏幕捕获**：按应用阻止 MediaProjection 授权请求、获取投影实例、创建投影虚拟显示，以及无障碍截图。
- **亮度跟随系统**：按应用取消窗口亮度覆盖。

本版不包含解除 FLAG_SECURE、允许安全图层捕获、隐藏应用画面、屏蔽捕获检测或厂商私有捕获适配。

## 使用

1. 安装 APK，在 LSPosed 中启用模块。
2. 勾选推荐的 **系统界面（com.android.systemui）** 并重启设备。本版不需要系统框架作用域。
3. 另外勾选需要配置的应用，强制停止并重新打开目标应用。
4. 打开 NoRecord，点击应用展开两个开关；列表仅显示当前用户下可查询的已选作用域应用。

RemotePreferences 同步规则，目标进程监听更新。移出作用域后返回模块刷新并重启目标进程。已有录屏不会自动停止，需先结束；亮度规则在下一次窗口添加／更新时生效。

## 边界和验证状态

- 尚未完成真机验证。连接状态与作用域状态不代表 Hook 已验证生效。
- 捕获限制仅覆盖上述 Java API，不是完整安全沙箱；直接 Binder、Root、shell／Shizuku 代理不在保证范围内。
- 不限制应用保存自身 View、图片，也不拦截 WRITE_SETTINGS 修改全局亮度。
- ROM 差异可能导致部分 Hook 不可用，查看 LSPosed 的 NoRecord 日志。

## 构建

使用 GitHub Actions 的 Build 工作流执行单元测试、Android Lint 并生成 Debug APK。成功后下载 `NoRecord-debug` 构建产物。不要求本地构建。

工具链：JDK 17、Android SDK 37（platforms;android-37.0）、Gradle Wrapper。CI 使用调试签名，不保证不同构建的签名一致；正式发行另行配置固定签名。

## 文档

- [验证清单](docs/VALIDATION.md)
- [历史捕获方案](docs/SCREEN_CAPTURE_PLAN.md)：旧目标与未来研究方向，不代表当前功能。

界面只参考 MiquidAss、LyraFX 的交互形式，未复制其实现。未复制 DisableFlagSecure 或 HideScreen 的源代码；无 miuix、YukiHookAPI 或 native 运行时依赖。
