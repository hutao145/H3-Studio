# H3 创作配套电脑接口

Android 0.123 起使用独立的配套电脑接口。

本次基于 2026-12-03 提供的下载包，源码内容 SHA-256：`4ef0b90de60cdf2ccc2901e80baa62b9661afc82096f34e1769da13f8d533954`。其 README 仍标示测试版 0.4.0，所以适配依据源码内容与接口，不依赖展示版本号。

## 插件开发约定

- H3 创作专用的 ComfyUI 节点、HTTP 接口和兼容代码统一在仓库的 `distribution/ComfyUI-H3-Phone-Files/` 开发。改完后同步到 ComfyUI 的 `custom_nodes/ComfyUI-H3-Phone-Files/`，再重启 ComfyUI 加载 Python 改动。
- `ComfyUI-ximiao-H3-Toolbox` 作为上游依赖，保留作者原包并独立更新。作者接口变化时，在配套包中调整适配代码。
- Android 界面和 App 内置工作流模板在 `h3-studio-android/` 维护。

## 本次适配

- 手机根据服务器的 `/object_info` 选择旧节点或完整的 Motion Context V2 链路。V2 包含片段选择、两采动作上下文、二采准备后的锁帧、恢复及裁尾，API 提交和附带工作流同步更新。
- Android 0.129 起，动作迁移 v1.6 的一采草稿由配套包归档到 Toolbox 项目，保存预览视频、Latent 和二采设置。提升画质沿用草稿保存的设置，并在同一张项目卡片上保存二采成片。
- 新版素材归档后，手机使用保存接口返回的 `entries` 更新真实路径；备注、用途及选用状态保留。
- 图片／音频的单项删除继续只移除素材库引用，显式传 `delete_file=false`。删除整库遵循作者接口，并按能力说明可能清理托管文件。
- 手机的项目列表和片段读取走稳定桥接，在作者项目锁内确认项目存在，避免刷新重建已删除项目。
- 设置 → 连接电脑显示 Toolbox 适配状态。接口协议不匹配会明确提示；生成前核对当前 H3 节点及连线输入。

## 更新新包

在项目根目录运行（PowerShell 7，Python 3.10+）：

```powershell
.\distribution\Update-H3Toolbox.ps1 `
  -SourcePath 'D:\ctrl\下载\ComfyUI-ximiao-H3-Toolbox' `
  -ComfyPath 'E:\AI\ai quiye\ComfyUI-aki-v3.2\ComfyUI-aki-v3.2\ComfyUI'
```

- `-CheckOnly` 只做源码预检，不导入插件、不修改安装目录，也不运行工作流。检查关键函数调用签名、HTTP 路由、手机使用的节点和依赖清单。
- 如 Python 不在 PATH，用 `-Python '完整路径\python.exe'`。
- ComfyUI 地址不是本机 8188 时用 `-ServerUrl`；自定义输出目录用 `-OutputPath`，以备份正确的素材库索引。
- 部署前要求队列空闲。正在使用其他端口、别的进程或另一个输出目录时，应提供正确参数；最稳妥是在停止 ComfyUI 后运行脚本。
- 预检通过后暂存新包，备份旧的两个插件以及 H3 输出目录下的 JSON 索引，再整体换入新包，避免残留作者已删除的源文件。替换失败会恢复旧插件。
- 备份位于 `ComfyUI/h3-phone-backups/<时间>/`，在 `custom_nodes` 外，不会被当成第二份插件加载。备份含代码与索引，不复制大型视频／模型，也不移动媒体原文件。
- **部署后重启 ComfyUI**，再在手机「设置 → 连接电脑」重新检测。脚本不会自动中断生成或重启服务。
- 下载包保留原样；既有 Phone Files `phone` 网页目录会保留。仅用 Android 的新安装不需要旧网页资源。

源码预检能发现已声明接口的变化，无法保证作者未来任意内部行为变化都自动兼容。预检报错时不应绕过，而应针对报错适配手机或桥接，再更新 `toolbox-contract.json`。普通保持接口不变的更新不需要重新打补丁；节点输入发生变化时，手机也会在提交前说明具体节点和输入。

## 回退

关闭 ComfyUI 后，用备份中的 `ComfyUI-ximiao-H3-Toolbox` 与 `ComfyUI-H3-Phone-Files` 恢复对应目录，再启动。不要直接把备份放入 `custom_nodes` 并保留两份启用的 Toolbox。

`output-indexes` 是更新前的索引快照；只有确认需要回到更新前状态时才恢复。恢复索引会丢弃更新后的库编辑，且不能找回已被用户删除的媒体文件。作者首次启动可能迁移参考路径，原始媒体按本次作者实现保留。

## 配套接口

- `GET /h3-phone/toolbox/capabilities`：`bridge_protocol=1`、`compatible`、`strict_clip_reads`、`reference_delete_files` 和 `issues`。
- `GET /h3-phone/toolbox/clip_projects`、`GET /h3-phone/toolbox/clips`：与原项目列表／片段列表相同参数及响应结构，只读取已存在项目。
- `GET /h3-phone/files/capabilities`：图片、音频、视频导入及 `output_delete`、`output_exists` 能力。
- `POST /h3-phone/output/delete`：仅删除 output/temp 中指定的单个媒体文件，清理匹配历史输出；队列忙时拒绝。
- `POST /h3-phone/output/exists`：按输入 `files` 返回同序 `exists`。

手动部署时，将 `ComfyUI-H3-Phone-Files` 内的 Python 源文件一起更新，再重启 ComfyUI。API 调用保留来源检查、项目锁及 revision 冲突保护。
