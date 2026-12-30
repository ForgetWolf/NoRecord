# NoRecord 首版验证清单

以下项目待验证，记录 Android、ROM、LSPosed 版本及模块日志。本地构建与 GitHub Actions 均运行编译、规则单元测试和 Lint；Hook 效果仍需真机验证。

1. 仅启用系统界面作用域并重启。测试应用使用 createConfigForDefaultDisplay 时仍可选择单应用／全屏；拒绝正常取消；单应用会话不捕获其他应用。
2. FLAG_SECURE 窗口保持系统原有保护，本版没有解除安全窗口或安全图层限制的 Hook。
3. 添加／移除目标应用作用域，返回模块后列表同步刷新；模块自身和系统界面不在应用规则列表。
4. 仅开启禁止屏幕投影后，createScreenCaptureIntent 返回取消结果；getMediaProjection、createVirtualDisplay 被拦截；关闭后新请求恢复。已有会话先停止。
5. 仅开启禁止主动截图后，无障碍 takeScreenshot／takeScreenshotOfWindow 回调失败，performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT) 返回 false，其他全局动作保持原行为；MediaProjection 录屏仍可用。关闭后恢复。另验证仅开启投影限制时无障碍截图可用。
6. 从旧版已开启的捕获规则升级，两个新开关都应开启，分别关闭后互不影响。
7. 亮度规则测试首次窗口、窗口更新、Dialog、旋转，其他应用不受影响；关闭后应用再次提交亮度设置恢复原行为。
8. 目标进程重启后规则仍生效；框架断开时不显示过期列表或同步成功。
9. 检查深浅色、大字体、长包名、空列表、搜索和横屏。

不保证直接 Binder、Root、shell 路径；不限制应用保存自身图像或修改全局亮度。不含厂商私有适配和捕获检测屏蔽。
