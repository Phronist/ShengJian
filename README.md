<p align="center">
  <img src="app/src/main/res/mipmap-xxxhdpi/shengjian_package.png" width="88" alt="声剪图标">
</p>

<h1 align="center">声剪 · ShengJian</h1>

<p align="center">在 Android 上离线修剪录音、拼接片段、混合多条音轨。</p>
<p align="center">Android 10+　·　Kotlin　·　Jetpack Compose　·　2.0.8</p>

<p align="center">
  <img src="docs/screens/single.png" width="30%" alt="单轨修剪和波形导航">
  <img src="docs/screens/dark-timeline.png" width="30%" alt="深色模式下的多轨时间线">
  <img src="docs/screens/export.png" width="30%" alt="导出格式与采样率设置">
</p>

[使用说明](使用说明.md) · [更新记录](CHANGELOG.md) · [音频处理与工程结构](docs/architecture.md) · [参与开发](CONTRIBUTING.md) · [第三方许可](THIRD_PARTY_NOTICES.md)

## 下载安装

打开本仓库的 **Releases**，点击版本说明顶部的 **下载声剪 2.0.8 安卓安装包（APK）**。下方 **Assets** 中的压缩包用于下载源码。支持 Android 10 及以上版本。可用同页的 `SHA256SUMS.txt` 核对文件。

已有声剪工程时，请直接覆盖安装。若系统提示签名冲突或要求卸载，请取消操作，先备份原始录音并导出需要的成品。卸载会删除设备上的工程。

## 从一段录音开始

点「导入音频」即可创建工程。拖动波形两端修剪，顶部显示当前边界和保留时长。长按片段可以移动，双指缩放可以查看细节。后续导入的每份音频会增加一条音轨，默认首尾相接。

- **精确剪辑**　分割、裁剪、复制、吸附、毫秒定位，支持撤销与重做。
- **接缝试听**　设置淡入、淡出或交叉淡化，围绕接缝循环试听。
- **多轨混音**　调整片段音量，逐轨静音或独奏。导出前检查混音峰值。
- **本地保存**　工程和素材副本保存在设备上，无需账号。应用不申请网络、麦克风或全盘存储权限。

| 导出格式 | 编码 | 适合场景 |
| --- | --- | --- |
| WAV | 24 位 PCM | 留存和需要精确对齐的二次剪辑 |
| MP3 | 320 kbps | 日常分享 |
| M4A | AAC-LC，目标 256 kbps | 兼顾体积和音质，取决于系统编码器 |

可选 44.1 kHz 或 48 kHz 立体声。压缩音频可能存在编码延迟或尾部填充。导入支持单声道和双声道，压缩格式取决于设备解码器。每分钟 48 kHz 音频的内部副本约需 23 MB。

## 横屏剪辑

旋转手机可以横向查看波形。左侧挖孔靠近音轨控制区时，高度足够的窗口会将静音和独奏竖排，给波形留出更多空间。横屏编辑时，从屏幕边缘滑入即可显示系统栏。

<p align="center">
  <img src="docs/screens/landscape.png" width="94%" alt="深色横屏编辑器，第一轨静音，第二轨独奏，底部并排显示播放和剪辑工具">
</p>

## 本地构建

准备 JDK 17、Android SDK Platform 35、Build Tools 35.0.0。在 Android Studio 打开仓库根目录，或配置 `ANDROID_HOME` 后运行以下命令。首次构建需要联网下载 Gradle 和依赖。

```sh
./gradlew :app:assembleDebug
```

Windows 使用 `gradlew.bat`。生成的调试包位于 `app/build/outputs/apk/debug/app-debug.apk`。执行 `./gradlew :app:assembleRelease` 可构建未签名发布包。仓库不包含发布私钥。

> **保护已有工程**　应用 ID 为 `cn.qinjian`。若手机上的版本使用不同签名，请在模拟器或另一台设备试用。卸载或清除数据会丢失本机工程。导出的混音文件不能恢复分轨和剪辑历史。

## 验证

```sh
./gradlew :app:testDebugUnitTest
python3 tools/check_audio.py
```

第二步需要 FFmpeg 和 ffprobe，检查上一步生成的合成测试音。更多界面、手势和设备测试见[参与开发](CONTRIBUTING.md)。本页截图来自测试工程。

## 许可

除另有说明的第三方材料外，声剪的原创代码和随附资源按 [GNU 通用公共许可证第 3 版](LICENSE)（`GPL-3.0-only`）授权。你可以使用、修改和商业分发。分发修改版时，请标明改动和日期，保留许可与版权声明，并按 GPL 第 3 版提供对应源码。

第三方组件保留各自的[版权与许可](THIRD_PARTY_NOTICES.md)。项目名称、图标和修改版的标识说明见[品牌使用声明](BRAND.md)。
