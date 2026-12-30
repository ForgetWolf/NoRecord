# NoRecord 首版验证清单

以下项目待验证，记录 Android、ROM、LSPosed 版本及模块日志。不进行本地构建，构建与静态检查由 GitHub Actions 执行。

1. 仅启用系统界面作用域并重启。测试应用使用 createConfigForDefaultDisplay 时仍可选择单应用／全屏；拒绝正常取消；单应用会话不捕获其他应用。
2. FLAG_SECURE 窗口保持系统原有保护，本版没有解除安全窗口或安全图层限制的 Hook。
3. 添加／移除目标应用作用域，返回模块后列表同步刷新；模块自身和系统界面不在应用规则列表。
4. 开启捕获限制后，createScreenCaptureIntent 返回取消结果；getMediaProjection、createVirtualDisplay 被拦截；关闭后新请求恢复。已有会话先停止。
5. 无障碍 takeScreenshot／takeScreenshotOfWindow 在规则开启时回调失败，关闭后恢复。
6. 亮度规则测试首次窗口、窗口更新、Dialog、旋转，其他应用不受影响；关闭后应用再次提交亮度设置恢复原行为。
7. 目标进程重启后规则仍生效；框架断开时不显示过期列表或同步成功。
8. 检查深浅色、大字体、长包名、空列表、搜索和横屏。

不保证直接 Binder、Root、shell 路径；不限制应用保存自身图像或修改全局亮度。不含厂商私有适配和捕获检测屏蔽。
