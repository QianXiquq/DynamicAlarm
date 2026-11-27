# DynamicAlarm

DynamicAlarm 是一个开发中的 Android 智能睡眠闹钟。它通过米家的手环睡眠通知累计睡眠时长，在目标时长或最晚起床时间先到时由手机响铃。最晚起床闹钟独立排程。

## 首版计划功能

- 设置目标睡眠时长和最晚起床时间。
- 通过米家睡眠通知累计睡眠时间，达到目标时长时提前响铃。
- 在最晚起床时间独立兜底，同一次唤醒只响铃一次。
- 查看闹钟状态、取消闹钟，并在锁屏或通知栏停止响铃。
- 查看最近一次响铃时间、触发原因和当次接收的米家睡眠通知。

## 运行说明

当前 GitHub 发布包版本为 0.1.4，支持查看最近一次唤醒详情。0.1.0 的最晚起床兜底、模拟提前唤醒和锁屏停止已通过目标手机验证。新版界面和整夜睡眠通知的表现随使用观察。正式工程和下列实验 App 支持 Android 12 及以上。

### 构建正式 App

安装 JDK 17、Android SDK Platform 35 和 Build Tools 35.0.0。Gradle Wrapper 固定构建版本，首次构建会下载所需依赖。

```bash
export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/android-sdk
./gradlew :core:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

生成 `app/build/outputs/apk/debug/app-debug.apk`。`app` 使用 Kotlin，`core` 保存已经验证的 Java 计时规则。

### 构建 GitHub 发布包

沿用上面的 JDK 和 SDK 环境。把示例密钥库路径改为本机实际路径，签名时按工具提示输入密码。

```bash
export PATH="$JAVA_HOME/bin:$PATH"
./gradlew :core:test :app:testReleaseUnitTest :app:lintRelease :app:assembleRelease

build_tools="$ANDROID_HOME/build-tools/35.0.0"
release_dir="app/build/outputs/apk/release"
release_keystore="/path/to/dynamicalarm-release.p12"
release_name="DynamicAlarm-0.1.4.apk"

"$build_tools/zipalign" -P 16 -f 4 \
    "$release_dir/app-release-unsigned.apk" "$release_dir/app-release-aligned.apk"
"$build_tools/apksigner" sign --ks "$release_keystore" --ks-key-alias dynamicalarm \
    --out "$release_dir/$release_name" "$release_dir/app-release-aligned.apk"
"$build_tools/apksigner" verify --print-certs "$release_dir/$release_name"
"$build_tools/zipalign" -c -P 16 4 "$release_dir/$release_name"
(cd "$release_dir" && shasum -a 256 "$release_name" > "$release_name.sha256")
```

GitHub Releases 附上签名 APK 和 SHA-256 校验文件。后续发布时提高 `versionCode`，更新文件名中的版本，并沿用同一应用 ID 和签名密钥。将密钥库和密码备份到安全的位置，存放在 Git 仓库之外。 [Android APK 签名工具](https://developer.android.com/tools/apksigner) · [GitHub Releases 说明](https://docs.github.com/en/repositories/releasing-projects-on-github/managing-releases-in-a-repository)

当前版本的应用 ID 为 `local.dynamicalarm`。从同包名的调试版换到正式版时，需要先卸载调试版，再重新设置每周计划和授权。之后使用同一把正式密钥签名的新版可覆盖升级。首次安装时请按下方步骤配置米家联动。小米手环 10 Pro 和 REDMI K80 至尊版是当前验证设备。

### 首版使用步骤

1. 打开 DynamicAlarm，在「权限与米家联动」点「闹钟和提醒」前往系统设置。返回后可查看更新的权限状态。从「编辑每周计划」点每天卡片里的「目标睡眠时长」或「最晚起床时间」修改，对应下次启用的那一天会高亮显示。首页的两个时间设置行也可编辑这一天。
2. 点「启用闹钟」安排一次唤醒。手机按本地起床日期选计划。今天的最晚时间还没到时选今天，已到点时选明天。若想把每周计划的修改应用到已启用的闹钟，点「重新设定闹钟」。首次升级时，各天沿用上一次已保存的设定。
3. 使用提前唤醒时，在米家保留「睡着」「醒来」两条规则，并分别发送「监测到入睡」「监测到醒来」。在 DynamicAlarm 开启通知访问。计时使用通知的系统发布时间，睡眠事件保存在本机。
4. 允许 DynamicAlarm 发通知及使用全屏通知。在目标 HyperOS 设备上，前往该 App 的应用信息，允许「后台弹出界面」和「锁屏显示」。全屏响铃页显示触发时间，底部可直接点「停止响铃」。也可从通知栏或 App 内停止。单次铃声持续至用户停止或到达 5 分钟。
5. 响铃后，在首页点「最近一次唤醒」查看触发原因、当次设定和收到的米家通知。事件按通知发布时间排列。记录只保留在本机，第一次升级后会从下一次成功响铃开始记录。
6. 如果手机重启，在最晚起床时间前打开 DynamicAlarm，以恢复尚未到点的排程。

### 累计睡眠规则测试

用 JDK 17 在项目根目录运行以下命令。用例以受控时间验证累计睡眠、最晚起床时间、重复与乱序事件，以及同一次唤醒只触发一次。

```bash
PROBE_JDK=/path/to/jdk-17 bash experiments/sleep-rule/test.sh
```

### 起床闹钟测试

使用 JDK 17、Android SDK Platform 35 和 Build Tools 35.0.0。在项目根目录执行以下命令，路径替换为实际安装位置。

```bash
PROBE_JDK=/path/to/jdk-17 PROBE_SDK=/path/to/android-sdk bash experiments/alarm-probe/build.sh
```

构建时运行单次闹钟的回调判定用例，生成 `experiments/alarm-probe/build/alarm-probe.apk`。App 到点播放系统默认闹钟铃声，测试响铃最长 60 秒。

1. 安装后打开「起床闹钟测试」，点「打开闹钟权限设置」，开启系统的「闹钟和提醒」访问。要验证锁屏响铃页，还需要允许此 App 显示通知，并确认首页显示「全屏通知已开启」。如显示未开启，点「打开全屏通知设置」授权。在实测的 HyperOS 手机上，还需在该 App 的「应用信息 → 其他权限」中允许「后台弹出界面」和「锁屏显示」。
2. 点「设为 1 分钟后」，记下显示的设定时间。回到桌面，按电源键锁屏。到点若显示独立响铃页，在保持锁屏的情况下点「停止响铃」。还可在 App 点「取消或停止响铃」，或在响铃通知里点「停止」。App 显示系统触发时间，也可用 ADB 检查 `AlarmClockProbe` 日志。
3. 验证改时和取消。先设为 1 分钟后，再改为 2 分钟后，核对只按新时间响铃。另设一次并取消，核对原时间能保持安静。

### 米家通知测试

使用相同的 JDK 和 Android SDK 环境，在项目根目录执行以下命令。

```bash
PROBE_JDK=/path/to/jdk-17 PROBE_SDK=/path/to/android-sdk bash experiments/notification-probe/build.sh
```

脚本运行通知文本过滤测试，生成 `experiments/notification-probe/build/notification-probe.apk`。系统「通知访问」在手机设置中授权。测试 App 只识别米家（`com.xiaomi.smarthome`）的「监测到入睡」「监测到醒来」两条约定消息。每次清空后，分别保留两种消息的首次和最近一次接收时间、系统发布时间及接收时的屏幕和锁屏界面状态。可通过 ADB 查看 `MiHomeNoticeProbe` 标记的连接及回调诊断，日志只记录匹配结果、时间和屏幕状态等信息。

1. 安装后打开「米家通知测试」，点「打开通知访问设置」，授权后返回 App。确认显示「监听已连接」，然后点「清空测试记录」。
2. 在米家新建一个几分钟后触发的临时定时规则，执行动作选「发送通知」，把消息填为「监测到入睡」。保存后按电源键锁屏，等设定时间过后至少一分钟再解锁。
3. 解锁后打开测试 App，对照「系统发布」与接收时间，以及当时的屏幕和锁屏界面状态。有多条同类消息时，可以用「刷新」查看本轮的首次和最近一次记录。如果没有记录，查看米家的场景日志和系统通知栏，确认这条临时规则是否执行且通知是否实际发出。
4. 测完后删除临时定时规则，在系统里关闭「米家通知测试」的通知访问，并按需清空测试记录。
