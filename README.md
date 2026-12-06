# H3 Studio（H3 创作工作区）

一款基于 **Jetpack Compose + Miuix（HyperOS 设计语言）** 打造的 ComfyUI Android 客户端，专注于在手机端便捷驱动电脑上的 ComfyUI 完成 **图片生成、视频生成与动作迁移（v1.6）**。

## 功能特性

- **局域网自动发现**：基于 NIO 非阻塞高并发探测，首次打开或原地址失联时自动扫描局域网中的 ComfyUI 服务，识别 ComfyUI 版本、显卡信息及 H3 配套插件状态，并以 Miuix 玻璃弹窗确认切换。
- **三大内置创作模式**：
  - **图片**：参考图、提示词优化、画幅比例、LoRA 与高级采样设置。
  - **视频**：图片 / 视频 / 音频多模态参考、新片段生成、接续上一段、一采草稿与成片管理、长视频拼接与视频裁切。
  - **动作迁移（v1.6）**：一采用原视频迁移动作、二采用角色参考图和独立细节描述精修，支持保留源视频音轨、一采草稿归档与单独补二采。
- **实时生成预览与作品管理**：支持 ComfyUI WebSocket 图片帧及 KJ 节点视频预览；独立项目片段浏览、多选批量删除与本机隐藏恢复。
- **电脑素材库直连**：手机直接浏览、搜索并导入电脑本地图片 / 视频 / 音频素材，支持按素材库分类管理。
- **Miuix 与液态玻璃外观**：支持跟随系统 / 浅色 / 深色模式与莫奈取色；底栏与创作模式栏可独立切换 Miuix 玻璃、iOS 液态玻璃或传统实底，背景模糊支持高斯、渐进淡出与关闭。

## 目录结构

- `h3-studio-android/`：Android 客户端源码、内置工作流模板、Gradle Wrapper 与详细文档（[Android 说明](h3-studio-android/README.md)、[界面设计约定](h3-studio-android/DESIGN.md)）。
- `distribution/ComfyUI-H3-Phone-Files/`：配套电脑端 ComfyUI 插件（提供本地文件浏览、Toolbox 桥接、草稿归档和单作品删除接口，见 [配套插件说明](distribution/README.md)）。
- `design/app-icon/`：应用图标设计源文件（「三帧玻璃」自适应图标与单色主题）。
- `build.ps1`：Windows PowerShell 一键构建脚本。

## 快速开始（用户安装指南）

### 1. 手机端
- 系统要求：**Android 13（API 33）及以上**（Android 14+ 支持预测性返回手势，Android 17+ 首次连接需允许局域网权限）。
- 从 [Releases](../../releases) 下载最新的 `H3创作-release.apk` 并安装。

### 2. 电脑端 ComfyUI 环境

本应用内置三套 MiniMax H3 / PH3 工作流，电脑端需安装以下组件：

1. **ComfyUI 本体**：启动时需开启局域网监听并由防火墙放行端口（默认 `8188`）：
   ```bash
   python main.py --listen 0.0.0.0 --port 8188
   ```
2. **本仓库配套插件**（当前磁盘浏览接口基于 Windows）：
   - 将 `distribution/ComfyUI-H3-Phone-Files/` 复制到 `<ComfyUI>/custom_nodes/ComfyUI-H3-Phone-Files/`。
3. **上游核心自定义节点**（放入 `<ComfyUI>/custom_nodes/` 后重启 ComfyUI）：
   - `ComfyUI-ximiao-H3-Toolbox`（素材库、项目片段与 `AmiaomiaoH3_*` 核心节点）
   - `PH3` / `MiniMax H3` 系列推理与放大节点
   - `rgthree-comfy`（`Power Lora Loader`、`Seed`）
   - `ComfyUI-KJNodes`（实时视频预览与基础工具节点）
   - `ComfyUI-Easy-Use`（流程控制与显存清理节点）
4. **模型文件**：
   - 将内置工作流（`h3-studio-android/app/src/main/assets/workflows.json` 与 `motion-v1.6.json`）所需的 UNet、CLIP、VAE、Latent Upscaler 等模型放入 ComfyUI 对应模型目录。缺少节点或模型时，App 提交任务后会直接展示 ComfyUI 返回的缺失项。

### 3. 连接使用
1. 确保手机与电脑处于同一局域网（同一 Wi-Fi 或热点）。
2. 打开 **H3 创作**，等待约 1 秒自动搜出局域网内的 ComfyUI 电脑，点选即可连接（也可在「设置 → 连接电脑」手动输入 `http://<电脑IP>:8188`）。

## 从源码构建

需要 **JDK 21** 与 **Android SDK**（配置环境变量 `JAVA_HOME` 和 `ANDROID_HOME`）：

```powershell
# Windows PowerShell
.\build.ps1 -Task assembleRelease
```

或进入 `h3-studio-android/` 直接使用 Gradle Wrapper：

```bash
cd h3-studio-android
./gradlew assembleRelease
```

> 提示：公开发布请配置自己的签名密钥（Release 默认配置为本地调试签名以方便个人开发测试）。

## 致谢与参考

本项目使用了以下优秀开源库，并在界面与交互设计上参考了多个 HyperOS / Miuix 生态项目：

- [Miuix](https://github.com/compose-miuix-ui/miuix) (Apache-2.0)
- [AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass) (Apache-2.0)
- [KernelSU](https://github.com/tiann/KernelSU) (GPL-3.0)
- [XMillet](https://github.com/univers629/XMillet) (GPL-3.0)
- [InstallerX-Revived](https://github.com/wxxsfxyzm/InstallerX-Revived) (GPL-3.0)
- [HyperCeiler](https://github.com/ReChronoRain/HyperCeiler) (AGPL-3.0)

## 开源协议

本项目基于 **GNU General Public License v3.0 (GPL-3.0)** 开源，详见 [LICENSE](LICENSE)。
