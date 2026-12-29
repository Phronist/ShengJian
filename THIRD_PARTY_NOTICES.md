# 第三方组件与许可

下列文件和依赖保留各自的版权及许可。项目自身的许可不替代第三方条款。

| 组件 | 用途与来源 | 许可 |
| --- | --- | --- |
| [Jump3r 1.0.5](https://git.iem.at/sciss/jump3r) | LAME 的 Java 移植，MP3 编码，Gradle 坐标 `de.sciss:jump3r:1.0.5` | [LGPL 2.1 或更高版本](third-party/LGPL-2.1) |
| [AndroidX](https://developer.android.com/jetpack/androidx) | Compose、Material、Activity、Lifecycle。部分 Material 图标来自 material-icons-extended-android 1.7.8，见 [icons](app/src/main/java/icons)，保留原版权头 | [Apache 2.0](third-party/Apache-2.0) |
| [Gson](https://github.com/google/gson) | 工程索引序列化 | [Apache 2.0](third-party/Apache-2.0) |
| [Gradle Wrapper](https://github.com/gradle/gradle) | 构建脚本及 Wrapper JAR | [Apache 2.0](third-party/Apache-2.0) |

## MP3 编码器

[third-party/lame.jar](third-party/lame.jar) 是 Jump3r 1.0.5 的 Java 源码归档，保留其中的声明。应用通过 Maven Central 引用库，构建时不执行这份源码归档。

如果需要修改编码器，可以解压源码、修改并编译为本地 JAR，或使用兼容的替代版本。将 [app/build.gradle](app/build.gradle) 中的 Jump3r 依赖替换为本地构建产物，例如 `implementation files('libs/jump3r-local.jar')`，再运行 `./gradlew :app:assembleDebug`。请用单独的测试设备验证重新构建的版本。

分发应用或修改后的库时，请保留相关声明、许可及对应源码，遵守 LGPL 的修改和重新链接要求。测试工具和间接依赖的具体版本可用 `./gradlew :app:dependencies` 查看。
