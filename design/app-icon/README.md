# H3 创作图标

用户选定 3 号「三帧玻璃」，从 App 0.133 起使用。深青色背景上的三张半透明画面对应图片、视频与动作迁移。

## 选定方案与 Android 资源

- `03-three-frames.svg` / `03-three-frames.png`：原始可编辑设计与 1024 × 1024 预览。
- `03-foreground.svg`：适配后的透明前景，保留玻璃材质与阴影。
- `03-monochrome.svg`：系统单色图层，使用透明度表现叠层，取景框为镂空。
- `03-launcher-preview.png`：圆角、圆形和示例主题配色的合成预览；不是手机截图。
- 自适应图标使用满版背景与独立前景，由桌面决定外部形状；前景位于 108dp 图层中央，留出裁切与动画空间。
- `ic_about_logo.png`：从同一单色源裁去桌面留白的关于页标志，由页面动态流光上色；不含图标底板。
- App 资源位于 `../../h3-studio-android/app/src/main/res/` 的 drawable、drawable-nodpi、mipmap 和 mipmap-anydpi-v26 目录。传统 PNG 同步更新。

`export-android.cjs` 从原始 SVG 导出前景、单色图和传统 PNG：

```powershell
node design/app-icon/export-android.cjs <sharp 模块路径>
```

## 保留的设计备选

- `01-h3.svg` / `01-h3.png`：蓝色 H3 字标。
- `02-folded-frame.svg` / `02-folded-frame.png`：蓝色画框与薄荷绿折角。
- `icon-options.png`：选择前的三款对比与桌面缩小预览。

图形直接用矢量路径绘制，未使用外部图标包。
