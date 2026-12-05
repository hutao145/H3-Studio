# H3 创作工作区

Miuix 风格的 ComfyUI Android 客户端，当前版本 `0.136`。可在「设置 → 外观个性化」切换深浅色，并分别设置底栏与创作模式栏的玻璃风格。iOS 底栏镜片同时采样页面材质与主题色的图标和文字，滑过图标或文字边缘时，只有盖住的笔画部分着色并弯曲。

- `h3-studio-android/`：App 源码、内置工作流、Gradle Wrapper 和开发说明。
- `build.ps1`：本机构建入口，调用 Android 项目的 `dev.ps1 build`。
- `references/`：本机开源参考仓库，不纳入当前 Git 仓库。

安装、连接和构建说明见 [Android 项目说明](h3-studio-android/README.md)，界面约定见 [DESIGN.md](h3-studio-android/DESIGN.md)。

动作迁移 v1.6、生成预览、一采草稿补二采和本机部署记录见 [2026-12-03 交接](README-交接-2026-12-03.md)。

## 本地版本管理

仓库根目录是 `E:\AI\ai projects\comfyui miuix`。最初以 `0.11` 建立基线，不包含更早版本的历史。当前 App 存档点为 `v0.136`：保留关于页的「三帧玻璃」标志，统一设置图标，普通视频与动作迁移按实际宽高比选择画幅。`v0.132` 保留为前一次完整基线，包含 Android App、配套电脑插件、工作流与文档。尚未配置远程仓库，不会自动上传代码。

在根目录使用：

```powershell
git status
git diff
git log --oneline --decorate -10
git show v0.136 --stat
```

一次明确的小更新形成一次提交；APK 展示版本按 `0.11 → 0.12 → …` 递增，重复编译不涨版本。修改完成后先检查差异，再选择文件提交，不把缓存或临时产物强制加入 Git。

APK、调试截图、构建日志、Gradle/Kotlin 缓存、Python 字节码缓存、本机 SDK 配置、签名密钥和参考仓库已忽略。忽略不会删除本机文件。Gradle Wrapper 的 JAR 是构建必需文件，正常纳入版本管理。

本地 Git 不是异地备份。要同步到 GitHub/Gitee，需要另行指定仓库地址和可见性。

## 范围与恢复

此仓库管理 Android 工作区，以及 `distribution` 中的配套电脑插件源码与补丁。ComfyUI 安装目录、模型和素材库仍在仓库外；恢复 App 提交不会恢复外部文件或已删除的素材。电脑插件更新说明见 `distribution/README.md`。

换电脑后需重新配置 Android SDK/JDK 21。当前开发脚本使用 `D:\ctrl\Android\jdk-21`，`gradle.properties` 使用本机 `D:\ctrl\Android` SDK 路径，`local.properties` 不跟踪；签名密钥也需要另行安全备份，才能保持同签名覆盖安装。

## 开源参考

下列为建立基线时本机参考仓库的来源与提交号。仅供查阅设计与实现，不是 App 构建依赖；已有目录及其 Git 历史保持原样。

| 目录 | 来源 | 提交 |
|---|---|---|
| `references/miuix` | https://github.com/compose-miuix-ui/miuix.git | `593e74a4aecad2ab64754a2be5507d7f0426b193` |
| `references/KernelSU` | https://github.com/tiann/KernelSU.git | `6e2a78db1368620e0e8baddd5c954b4b784d6ac8` |
| `references/InstallerX-Revived` | https://github.com/wxxsfxyzm/InstallerX-Revived.git | `caccb787c1a4189da3f917eb990fb949305e3899` |
| `references/HyperCeiler` | https://github.com/ReChronoRain/HyperCeiler.git | `b7db6fdb5350edde49353e28c8cf6049034e3cc1` |
| `references/AndroidLiquidGlass` | https://github.com/Kyant0/AndroidLiquidGlass.git | `eb4a0ea2e17542ea28c2e71088f7dd9acf77aad5` |
| `references/XMillet` | https://github.com/univers629/XMillet | 后续用户提供的源码快照，无 `.git`；参考分组设置与二级导航 |

## 更新 Toolbox

H3 创作专用的 ComfyUI 节点和接口统一在自己的 `ComfyUI-H3-Phone-Files` 配套包里维护。源码、部署路径和上游更新方式见 [插件开发约定](distribution/README.md#插件开发约定)。
