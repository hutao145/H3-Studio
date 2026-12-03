# H3 创作配套电脑接口

用于 Android 0.121 的电脑端联动。修改 Python 文件后需要重启 ComfyUI。

- `ComfyUI-H3-Phone-Files/__init__.py`：复制到 ComfyUI 的同名 `custom_nodes` 插件中，替换该文件。保留已有 `phone` 静态目录。全新安装仅使用 Android 时不需要旧网页资源。
- `toolbox-existing-projects.patch`：应用到 `ComfyUI-ximiao-H3-Toolbox` 根目录，使用 `git apply`。为片段列表加入 `strict=1`，并使项目枚举不创建缺失目录，避免删除项目后被刷新请求重建。

Phone Files 新增：

- `POST /h3-phone/output/delete`：传入 `filename`、`subfolder`、`type`，仅删除 output/temp 范围内单个媒体文件，并清理匹配的历史输出。队列忙时返回 409。
- `POST /h3-phone/output/exists`：传入 `files` 数组，返回同序 `exists` 布尔数组，供作品列表过滤已缺失文件。
- `GET /h3-phone/files/capabilities`：声明 `output_delete`、`output_exists`。

图片和音频素材删除复用 Toolbox 带 revision 的参考库保存接口；视频、片段、项目删除复用 Toolbox 原接口及锁定保护。没有执行任何真实素材删除来验证功能。
