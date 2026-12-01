# CallBridge Android

这是售后工作台的工作手机 App。服务端接入与员工配置见 [CallBridge 联调说明](../../docs/architecture/callbridge-prototype.md)。

## macOS 命令行构建

使用 Homebrew 或系统注册的 JDK 17。Android SDK 默认读取当前用户的
`~/Library/Android/sdk`，也支持用 `ANDROID_HOME` 指定其他 SDK 目录。
SDK 需要 Android API 36.1、Build Tools 36.0.0 和用于真机的 Platform Tools。
Gradle Wrapper 固定使用 9.3.1，依赖默认缓存到 `~/.gradle`。

从本目录运行：

```sh
./build-debug.sh
```

APK 位于 `app/build/outputs/apk/debug/app-debug.apk`。
调试版使用 Android 默认的本机调试签名（通常是 `~/.android/debug.keystore`）。
已有同包名但签名不同的安装不能直接覆盖。正式发版使用现有的独立签名配置。

## 瘦身试用包

配置 `JAVA_HOME` 和 `ANDROID_HOME` 后运行 `./gradlew :app:assemblePilot`，产物在 `app/build/outputs/apk/pilot/app-pilot.apk`。试用包启用 R8 和资源裁剪，并沿用本机调试签名以兼容已安装的同签名调试版。正式发布仍使用独立发布签名。

连接已经开启并授权 USB 调试的测试手机后：

```sh
"${ANDROID_HOME:-$HOME/Library/Android/sdk}/platform-tools/adb" devices
"${ANDROID_HOME:-$HOME/Library/Android/sdk}/platform-tools/adb" install -r app/build/outputs/apk/debug/app-debug.apk
```

局域网联调时在 App 内设置 CallBridge 服务地址，如 `http://192.168.1.20:8000`。阿里云测试环境从「手机配置」复制共用 80 端口的地址，格式为 `http://工作台主机/callbridge-phone`。


试点使用指定红米工作机。安装后先确认系统「电话」能生成通话录音，再在 CallBridge 中检查电话、通话记录、通知和文件访问权限。Android SDK 36 的 Robolectric 测试运行需要 JDK 21，调试 APK 构建使用 JDK 17。

APK 由发布人员复制到服务端配置的 `CALLBRIDGE_APK_PATH`。内部发布签名凭据由维护方保管，构建和更新时通过环境变量提供。
