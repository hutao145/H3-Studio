# H3 创作 Android

Compose + Miuix 的 ComfyUI 手机客户端，包名 `com.h3.studio`，minSdk 33。

## 版本编号

- 展示版本从 `0.1` 开始；小更新按 `0.1 → 0.11 → 0.12 → …`，大更新才进入 `0.2`，之后小更新为 `0.21`、`0.22`。
- 一次交付定一个版本，开发中的修补与重复编译不单独涨版本。
- Android `versionCode` 是独立的递增安装编号，发布新安装包时递增，不随展示版本重置，保证覆盖安装并保留数据。

## 开发循环

所有操作走 `dev.ps1`，不要手写 gradle / adb 命令：

| 命令 | 作用 |
|---|---|
| `.\dev.ps1 run` | 编译 Release、装到手机、启动，同时复制到下载目录 |
| `.\dev.ps1 build` | 编译优化后的 Release，复制 `H3创作.apk` 和 `H3创作-release.apk` 到下载目录；有一台已授权 USB 手机时自动覆盖安装。日志在 `debug\build.log` |
| `.\dev.ps1 build debug` | 仅需要调试时构建 Debug，其他交付流程相同 |
| `.\dev.ps1 start` | 打开手机上已安装的 App，不重新编译或安装 |
| `.\dev.ps1 preview <预览名>` | 只渲染指定的 Compose 预览，例如 `AppearancePreview` |
| `.\dev.ps1 crash` | 读取手机上的崩溃堆栈 |
| `.\dev.ps1 log [行数]` | 读取本 App 日志 |
| `.\dev.ps1 shot` | 截取手机屏幕到 `debug\`，用 view_image 查看 |
| `.\dev.ps1 tap x y` / `swipe x1 y1 x2 y2` / `back` | 在手机上操作 |
| `.\dev.ps1 net IP:端口` | 从手机测试能否连到电脑 ComfyUI |
| `.\dev.ps1 pair IP:端口 配对码` / `connect IP:端口` | 无线调试配对与连接 |

- 默认由开发者写代码，用 `dev.ps1 build` 编译并交付启用 R8 和资源压缩的 Release APK，保留现有本地签名以支持覆盖安装。连接一台已授权 USB 手机时自动覆盖安装，由用户打开 App 测试。
- 用户明确要求协助定位时，只检查当次涉及的页面或控件。
- 并行开发每轮最多使用两个子代理。

涉及 ComfyUI 节点或电脑端接口时，按 [插件开发约定](../distribution/README.md#插件开发约定) 维护配套包。

## 设计

- 界面布局与动画约定见 `DESIGN.md`；修改界面时先读取，用户的审美反馈记录在该文件。
- 外观默认跟随系统。`H3Theme` 统一处理原生／莫奈配色与浅色／深色选择，玻璃与系统栏图标读取应用实际明暗。
- 当前 Miuix 的弹窗使用 NavigationEvent，Activity Compose 保持 `1.13.0` 或配套新版本；旧版 `1.10.1` 不提供返回事件宿主，会在打开弹窗时崩溃。
- Miuix Nav `0.9.5-rc03` 要求 JVM 21，构建统一使用 `D:\ctrl\Android\jdk-21`。长表单二级页走 `LocalNavigator` / `SecondaryPage`，不要再塞回 `Sheets`。
- 参考源码在 `..\references\`：Miuix 示例、KernelSU（底栏与液态玻璃）、InstallerX（关于页）、HyperCeiler（glow.glsl 引导页）、XMillet（分组设置与二级导航）。
- 界面文字只留名称、单位和状态。
