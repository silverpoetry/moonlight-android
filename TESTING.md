# 测试与发布前验证

本文件定义当前分支的验证层级和证据要求。构建成功只说明产物能够生成；串流、输入、
窗口、剪贴板、文件和麦克风仍需要在对应设备与主机组合上验证。

## 日常构建

日常开发和安装使用普通 non-root Release：

```powershell
.\gradlew.bat nonRootRelease
```

提交前运行单变体质量门禁：

```powershell
.\gradlew.bat verifyNonRootRelease --no-daemon
```

该门禁覆盖 core 模块测试、non-root Release 单元测试、Release Lint、架构和安全策略、
依赖与原生依赖校验、资源收缩、R8 处理以及四个原生 ABI 的 Release 构建。门禁不跳过
Lint，也不把 Debug 产物当作 Release 证据。

`verifyNonRootReleaseIdentityProvider` 读取实际 R8 映射，检查 Bouncy Castle 通过名称加载的
X.509 证书工厂是否保留。使用已有证书的设备覆盖安装时会跳过首次签发流程。发布前还应在
独立测试设备的新用户环境中安装同一份 Release APK，首次启动后手动添加测试主机，确认
无需重启即可看到在线状态。重新打开应用后应能继续刷新该主机。保留日常设备的配对数据。

完整本地矩阵：

```powershell
.\gradlew.bat verifyLocal --no-daemon
```

完整矩阵包含 root/non-root 的 JVM 测试、各变体 Lint、两种 Release 产物、原生构建、
安全与依赖检查以及 SBOM。Lint 没有项目级基线；只有有明确原因的单点例外，并且例外
必须紧邻代码说明。社区翻译尚未完成，因此 `MissingTranslation` 是唯一保留的项目级
禁用检查。

## 设备验证

连接一台设备并设置 `ANDROID_SERIAL`：

```powershell
$env:ANDROID_SERIAL = "device-address:5555"
.\gradlew.bat verifyConnected --no-daemon
```

该命令先执行本地门禁，再运行 root 和 non-root Debug instrumentation。没有可用设备或
任一测试失败时，命令失败。开发过程中可以直接运行单个 instrumentation 类，但这类
定向运行不能替代完整的 `verifyConnected`。

Release 覆盖安装还需要记录：设备序列号、旧版本包名、安装前后版本、应用数据是否保留、
首次启动是否成功以及 AndroidRuntime 是否出现异常。涉及包名迁移时，必须单独验证导出
配置、安装新包、导入配置和重新配对的路径。

## 功能验收矩阵

按变更范围执行相应项目，并在提交或发布证据中注明设备、Android 版本、主机端版本和
结果。未执行的项目写明“未验证”，不使用“应该可以”代替结果。

| 范围 | 重点场景 |
| --- | --- |
| 主机 | mDNS 发现、手动/远程地址、配对、证书固定、断线重连、应用列表和应用启动 |
| 串流 | 首次连接、停止/恢复、Surface/解码器、横竖屏、自由窗口、分屏、画中画、HDR、后台恢复 |
| 输入 | 鼠标、绝对定位、触控板、多指、双指右键、三指键盘、长按/重按、本地光标、虚拟控件和手柄 |
| 传输 | 文本、PNG、文件、目录、Unicode、空文件、冲突、取消、重试、双向和大目录按需传输 |
| 麦克风 | 单声道/双声道、协商格式、启停、静音、重连、长时间采集和回调过载 |
| 界面 | 手机/平板、横竖屏、分屏/自由窗口、深浅色、动态取色、设置滚动位置、返回菜单编辑和启动页 |
| 安全 | Release manifest、自动备份排除、SAF URI、证书/私钥保护、日志脱敏、依赖许可证和 SBOM |

### 配置 ZIP v2

每次修改备份与恢复、设置 schema、主机数据库或客户端身份时，至少执行以下矩阵：

1. 使用系统“另存为”界面导出 ZIP，确认可以修改文件名和保存位置，取消操作不会留下临时文件。
2. 检查 ZIP manifest 的格式版本、组件清单、文件大小和 SHA-256；损坏摘要、未知路径、
   超限文件和不匹配的证书/私钥必须在写入前拒绝。
3. 分别只导入 App 设置、主机连接信息和客户端身份，确认未选择的组件保持不变。
4. 只导入主机连接信息时，主机名称、地址、端口、MAC 和固定证书恢复，当前客户端身份
   保留；刷新主机后按实际配对状态显示“需要配对”或“已配对”。
5. 导入客户端身份时，证书和私钥作为一个原子组件写入；任一文件缺失或签名匹配失败时，
   两个文件都不替换。
6. 让主机数据库合并故意失败，确认 SQLite 事务不留下半条主机记录；让设置或身份写入
   之后的后续步骤失败，确认对应的设置快照和身份文件恢复到导入前状态。
7. 在已有主机、已有配对和自定义设置的真实设备上覆盖安装，再重复一次完整导出/导入。

## Android 短断与切网验收

使用独立测试实例、临时证书和仅含 Desktop 的配置。只为 non-root debug 测试包登记测试证书。
不要向测试包导入生产主机、私钥或用户配置。实例与测试使用固定的 29089 基础端口。
`LiveRecoveryTest` 未传入测试主机公钥证书时跳过，使用 AndroidJUnitRunner 的
`recoveryHostCert` 参数传入 Base64 编码的 PEM 公钥证书。每次测试后销毁测试实例。

- 模拟器通过 `10.0.2.2` 访问测试主机。分别运行 `offlineThenOnlineResumesWithoutLeavingThePlayer`
  和 `switchToMobileThenCancelSecondOutage`。确认原 Activity、Surface 和运行中的应用仍在，
  第二次断网后按一次返回可以取消，网络恢复后不会自行启动。`fullHandoff=true` 仅用于对照原完整恢复路径。
- `roamRounds` 可设 1 至 30。`retireCellular=true` 在 Wi-Fi 成为默认后再关闭蜂窝，
  区分原流继续和旧路真正失效。`inputFixture=true` 增加独立输入回显检查。确认通道经 ADB
  reverse 转发本地 TCP 29977，测试端等待 READY，通过真实串流发送 F24，主机观察到按键后才返回 ACK。
- 在模拟器上单独运行 `wifiReturnsBeforeMobileStopsDeliveringVideo`，传入 `loopbackFixture=true`。
  使用下方转发器和按键回显，模拟器应保持蜂窝网络常开。先通过蜂窝启动，等 Wi-Fi
  成为默认网络 3.2 秒后，检查原会话画面和输入，再给端口 29976 发送 `retire`。
  该指令只丢弃此前已建立的测试 UDP 通道，后续通道仍可用。断包后必须在 4 秒内观察到
  新会话、新呈现帧和已解冻输入，且原 Activity 和 Surface 保持不变。此用例验证恢复流程，
  不衡量运营商吞吐。测试会操作模拟器无线电，不得在实体设备运行。
- 同一环境运行 `wifiReturnsWhileOnlyTheControlUplinkFails`。转发器收到 `lose-uplink`
  后只丢弃旧连接发往控制端口的数据。先检查原解码器仍持续呈现，再检查新会话、原显示表面、
  可用的输入和 F24 回显。只看到新画面不足以判定控制恢复。
- 真机复测后可使用 `adb shell dumpsys activity com.silverpoetry.moonlight/com.limelight.PcView stream-recovery`
  查看本进程最近 96 个恢复事件。串流时可指定 `com.limelight.LandscapeGameActivity`。
  时间为开机后的毫秒数。记录不落盘，进程退出后清空，不包含主机地址、输入内容或证书。
- 真机仅显式运行 `briefGapsKeepTheSamePlayerAndSession`，使用 `loopbackFixture=true`。
  夹具把独立测试主机的 HTTP、HTTPS、RTSP 和三路媒体端口映射到回环地址。TCP 29976 接收
  毫秒数并返回 OK，按约定时长双向丢弃测试流的 UDP 数据。分别测 300、1000、3000 毫秒，
  确认会话编号保持不变、Surface 未销毁、恢复后有新呈现时间戳和按键回显。该用例不切换真机无线电。
- 依据 RoamLab 日志区分新画面与按键回显。短断从设定的丢弃期结束开始计时，换网从系统确认目标默认
  网络开始计时。主动关闭旧蜂窝的对照从关闭命令返回计时。呈现采样有轮询误差。另行记录真机 SIM 卡
  双向切换时间、无法恢复和平台限制，不能直接套用模拟器数据。

### 短断测试工具

在 Windows 独立用户会话运行，仅启用测试版 Sunshine、桌面应用和临时配对。主机名设为
`Moonlight-Recovery-Test`，串流基础端口设为 29089，监听地址设为 `127.0.0.1`。
启动 non-root debug 客户端，创建独立主机时登记测试客户端的公钥证书 `files/client.crt`。
测试会自己插入并移除主机记录。每次只测试一个设备。

1. 运行 `python tools/roaming/echo.py` 等待 F24。仅观察测试时发来的 F24，不在有 F24
   快捷键绑定的桌面上运行。设置 `ANDROID_SERIAL` 并执行 `adb reverse tcp:29977 tcp:29977`。
   模拟器通过 `10.0.2.2` 访问独立主机，可跳过下面的 UDP 转发步骤。
2. 真机另开终端运行 `go run ./tools/roaming/relay.go host`。在单独的 PowerShell 窗口中为
   ARM64 测试机交叉编译，部署后把进程留在前台。执行前确认测试端口、临时文件名均未被占用。

```powershell
$env:GOOS = "android"
$env:GOARCH = "arm64"
$env:CGO_ENABLED = "0"
go build -o "$env:TEMP/roam-relay-arm64" ./tools/roaming/relay.go
adb push "$env:TEMP/roam-relay-arm64" /data/local/tmp/roam-test
adb shell chmod 700 /data/local/tmp/roam-test
foreach ($port in 29084,29089,29110,29975,29976) {
    adb reverse "tcp:$port" "tcp:$port"
}
adb shell /data/local/tmp/roam-test device
```

3. 在另一个已选定相同设备的终端运行测试。`RECOVERY_HOST_CERT` 指向独立主机的公开 PEM 证书。
   使用 AndroidJUnitRunner 传递证书，避免打印证书或写入仓库。

```powershell
$cert = [Convert]::ToBase64String([IO.File]::ReadAllBytes($env:RECOVERY_HOST_CERT))
$case = 'com.limelight.stream.launch.android.LiveRecoveryTest#briefGapsKeepTheSamePlayerAndSession'
adb shell am instrument -w -e recoveryHostCert $cert -e class $case -e loopbackFixture true -e roamRounds 30 com.silverpoetry.moonlight.debug.test/androidx.test.runner.AndroidJUnitRunner
```

4. 测试结束后终止本次启动的转发、回显和测试主机进程。使用 `adb reverse --remove tcp:端口`
   逐项释放本次建立的映射，移除设备上的临时程序。转发器仅监听回环地址，用 TCP 在 ADB 上
   传送带长度前缀的 UDP 数据报。时延包含测试转发开销，不能作为运营商网络性能指标。

## 原生协议测试

`moonlight-common-c` 是 Git 子模块，拥有独立的 CMake/CTest 套件。Android 的 `ndk-build`
只编译该库，不执行主机侧 native 测试；共享协议发生变化时，应在子模块目录运行其
CTest，并记录固定修订和结果。MinGW/UCRT 环境运行 CTest 时，需要把编译器运行库的
`bin` 目录加入 `PATH`；退出码 `0xc0000135` 表示运行库 DLL 不在 PATH，不代表断言失败。

## 发布证据

每个发布候选归档以下内容：

- Android、Moonlight Qt、Sunshine 和 common-c 的提交 ID；
- Gradle/JDK/NDK/SDK 版本和构建命令；
- APK、R8 mapping、签名证书摘要、SHA-256 和 SBOM；
- unit test、Lint、instrumentation 和功能矩阵报告；
- 设备型号、Android 版本、主机端版本、网络条件和未验证项。

Release 日志必须保持有界，不包含剪贴板正文、文件路径、证书、私钥、麦克风采样或逐
事件实时轨迹。出现被忽略的失败、无法解释的警告、脏的生成文件、缺少 mapping 或缺少
关键矩阵证据时，候选版本不应发布。
