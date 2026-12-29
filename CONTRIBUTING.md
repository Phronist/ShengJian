# 参与开发

提交问题时请说明 Android 版本、设备、横竖屏、主题、系统字号、复现步骤和期望结果。音频问题请补充格式、采样率、声道数和片段长度。请勿公开私人录音、签名文件、账号凭据或包含私人文件路径的日志。尽量用合成测试音复现。

## 从源码验证

按 [README](README.md) 配置工具链后，在仓库根目录运行以下命令。

```sh
./gradlew :app:testDebugUnitTest :app:lintRelease
python3 tools/check_audio.py
./gradlew -PscreenTests :app:testDebugUnitTest
```

- 普通单元测试覆盖剪辑边界、采样率转换、缓存、混音与工程模型。音频脚本使用 FFmpeg 和 ffprobe 独立解码测试结果。
- 加上 `-PscreenTests` 会引入 Robolectric 和原生图形测试，首次运行需要下载运行时。截图与布局测量输出到 `app/build/screens/`。
- 修改界面时，检查浅色和深色、单轨和多轨、横屏和竖屏、320 dp 窄屏与大字号。按下、拖出取消和松开应有不同反馈。确认文字没有被图标、刻度或选中底遮挡。
- 修改音频处理时，检查分割前后的采样一致性、淡化锚点、静音与独奏、撤销和重做。压缩音频要分别核对有效声音和解码后的总帧数。

## 设备验证

仅在专用测试设备或空白模拟器上运行以下命令。测试会创建含合成音的工程，需要 Android SDK Platform Tools。

```sh
./gradlew :app:installDebug :app:installDebugAndroidTest
adb shell am instrument -w cn.qinjian.test/cn.qinjian.SmokeRunner
```

检查结果是否包含 `PASS`。系统文件选择器、听感、触感、蓝牙延迟和长时间播放还需真机确认。

提交修改时说明实际测试范围和仍未验证的部分。涉及 UI 时附简短的前后对比，涉及音频处理时尽量添加回归测试。

## 横屏与按压反馈回归

- 用左右两侧的挖孔分别测试顶部、中段和底部遮挡。核对未受影响的区域是否仍能使用原有宽度。再试仅提供单侧安全距离、手势导航和三键导航的情况。
- 检查时间线缩放、时间定位和片段拖动的坐标是否一致。窄屏下让顶部命令换行，确认每轨的静音和独奏完整可见。
- 分别截取未选、选中、按住和松手后的画面。对比按钮从左右两侧按住时的反馈，再从父容器的直边和圆角测量内外间距。测试方法见 [SurfaceTest.kt](app/src/screenTest/java/cn/qinjian/SurfaceTest.kt)。
- 横屏时沿返回、导出按钮的中心向下检查，阴影应自然过渡到时间尺。竖屏分别模拟手势提示条隐藏、显示、三键导航和无导航栏，核对工具栏底边、按钮中心与系统区域的相对位置。
