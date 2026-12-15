# VibeCoding Remote（Windows + Android）

**把 Android 手机变成电脑的蓝牙语音遥控器**——专为 Vibe Coding / 远程口述输入打造。  
按住手机屏幕即可把声音直传电脑输入法（默认配合微信输入法语音转写），同时提供方向轮盘、回车、删除与长按选字，让你离开键盘也能顺畅给 AI 写提示词、改字、发指令。

传输采用**经典蓝牙 RFCOMM/SPP**，**不依赖同一局域网 / Wi-Fi**，手机和电脑只要蓝牙配对即可使用。

<p align="center">
  <table>
    <tr>
      <td align="center">
        <img src="dist/v5-light-actual.png" alt="浅色主题（暖白 × 翡翠绿）" width="280" />
        <br />
        <sub><b>浅色主题</b> · 暖白 × 翡翠绿</sub>
      </td>
      <td align="center">
        <img src="dist/v5-dark-actual.png" alt="深色主题（石墨 × 电光青柠）" width="280" />
        <br />
        <sub><b>深色主题</b> · 石墨 × 电光青柠</sub>
      </td>
    </tr>
  </table>
</p>

---

## 核心特性

- **按住说话，松开上屏**：按下语音圆钮先触发电脑语音快捷键（默认 `Ctrl+Win`，适配微信输入法，可在 App 内自定义），随后以极低延迟流式传输 16 kHz PCM 音频到电脑虚拟麦克风，松开立即释放快捷键并提交文字。
- **不依赖 Wi-Fi**：基于经典蓝牙 SPP 串口直连，公司内网隔离、没连同一热点或外出办公也能用。
- **安全接管麦克风**：平时保持 Windows 原实体麦克风不变；仅在手机开启“接管电脑麦克风”时临时切换到 `CABLE Output`，关闭开关、切后台或蓝牙断线后自动恢复原麦克风。
- **实体遥控器手感的方向轮盘**：
  - 上 / 下 / 左 / 右：轻点移动光标，按住连续移动，松手即停。
  - 中心上半圆（回车）：轻点回车；**长按切换“选字模式”**，配合方向键选中文字。
  - 中心下半圆（删除）：轻点退格，按住连续删除，选中文字后一键删掉。
  - 防误触保护：手指从一个按键滑到另一个按键会自动取消连发。
- **v5 浅色 / 深色双主题**：默认跟随系统深浅色，也可在右上角设置中手动切换（不中断蓝牙连接）。
- **低延迟优化**：实测手机触摸到电脑触发快捷键中位数约 **19 ms**，复用录音器后首帧音频到达约 **70–105 ms**（详见 [分段延迟实测](pc/benchmark/README.md)）。

## 工作原理

```text
Android 麦克风 ──蓝牙串口 (SPP)──> Windows 接收程序 ──播放──> CABLE Input
Android 快捷键 ──蓝牙串口 (SPP)──> Windows 接收程序 ──SendInput──> 电脑当前输入框
                                                      CABLE Output ──> 微信输入法麦克风
```

## 环境准备

- **电脑端**：Windows 10 / 11（支持经典蓝牙 SPP）、Python 3.10+
- **手机端**：Android 8.0+
- **[VB-CABLE](https://vb-audio.com/Cable/)**：虚拟音频驱动。电脑接收程序播放到 `CABLE Input`，输入法从 `CABLE Output` 录音（安装后建议按驱动说明重启 Windows，并确保默认扬声器未被改掉）。
- **[AudioDeviceCmdlets](https://github.com/frgnca/AudioDeviceCmdlets)**：用于自动切换/恢复 Windows 默认录音设备。在 PowerShell 运行：
  ```powershell
  Install-Module AudioDeviceCmdlets -Scope CurrentUser
  ```

## 快速开始

### 1. 安装手机 App

- 直接下载 [Releases](https://github.com/calmandchange/vibecoding-remote/releases) 或仓库内的 [PhoneVoiceRemote-debug.apk](dist/PhoneVoiceRemote-debug.apk) 安装到 Android 手机。
- 如需自行编译，需要 JDK 17+ 与 Android SDK 35（仓库已附带 Gradle 8.9 Wrapper）：
  ```powershell
  .\android\build-apk.ps1 -SdkPath <你的 Android SDK 路径>
  ```
- 打开 App，授予**麦克风**和**附近设备（蓝牙）**权限。App 不扫描周边设备，也无需定位权限。

### 2. 蓝牙配对并添加传出 COM 口

1. 在 Windows **设置 → 蓝牙和其他设备** 中与手机完成蓝牙配对。
2. 在手机上保持 VibeCoding App 打开。
3. 在 Windows 同一页打开 **更多蓝牙设置 → COM 端口 → 添加**，选择 **传出（PC 发起连接）**，浏览选择你的手机，服务选 `PhoneVoiceRemote` 或 `Serial Port` 后确定。

### 3. 启动电脑接收程序

在项目根目录创建虚拟环境并启动：

```powershell
python -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r pc\requirements.txt

# 可选：确认能看到 CABLE Input 和蓝牙 COM 端口
.\.venv\Scripts\python.exe pc\main.py --list-devices
.\.venv\Scripts\python.exe pc\main.py --list-ports

# 启动接收程序（自动搜索蓝牙 COM 端口并断线重连）
.\.venv\Scripts\python.exe pc\main.py --port auto --hotkey Ctrl+Win
```

如需后台常驻与断线守护：
- `.\pc\start_receiver.ps1 -InstallStartup`：后台启动并配置登录自启，日志位于 `pc/logs/`。
- `.\pc\install_watchdog.ps1`：注册每分钟健康检查计划任务（`PhoneVoiceRemote-Receiver-Health`），进程异常退出时自动拉起。

### 4. 开始使用

1. 连接成功后，手机状态栏变为绿色 **「已连接」**。
2. 点击手机右上角齿轮，开启 **「接管电脑麦克风」**（也可在此修改快捷键组合与主题）。
3. 将电脑光标放进任意输入框（如 IDE、终端、聊天窗口），**按住手机中央的「按住说话」**，说完松手即可自动上屏。
4. 可运行 `.\.venv\Scripts\python.exe pc\check_cable.py` 验证 VB-CABLE 音频回环是否正常。

## 可选：极速本地识别模式（实验性）

仓库内置了基于 `sherpa-onnx` 的电脑本地流式识别试验模式，跳过微信输入法和 VB-CABLE，松手后直接输入识别文本（实测中文约 0.15–0.19 秒出结果，但对中英混杂技术词识别率不如微信输入法，仅供技术试验）：

```powershell
python -m venv .venv-asr
.\.venv-asr\Scripts\python.exe -m pip install -r pc\requirements-local.txt
New-Item -ItemType Directory -Force pc\models | Out-Null
curl.exe -L 'https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-streaming-zipformer-zh-int8-2025-06-30.tar.bz2' -o pc\models\model.tar.bz2
tar -xf pc\models\model.tar.bz2 -C pc\models
.\pc\start_receiver.ps1 -Mode local
```

切回微信输入法模式运行 `.\pc\start_receiver.ps1 -Mode wechat`。调试时也支持 `--dry-run`（仅解析蓝牙帧，不播放音频或注入按键）和 `--output <设备名>`。

## 设计说明与已知限制

- **音频格式**：手机采集 16 kHz / 16-bit / 单声道 PCM（首帧 5 ms，后续每 20 ms 一帧，约 32 KB/s），电脑端扩展为 48 kHz 双声道播放到 VB-CABLE。
- **经典蓝牙 SPP**：需要双方支持经典蓝牙串口（不支持纯 BLE 设备）。与蓝牙耳机 HFP 不同，因此需要通过 VB-CABLE 桥接为系统录音设备。
- **权限隔离**：按键通过 Windows `SendInput` 注入，无法向以管理员权限运行的窗口输入（除非接收程序同样以管理员权限运行）。
- **前台保活**：手机端使用屏幕常亮保持连接，暂未做后台录音服务；蓝牙断线超过 10 秒电脑端会自动释放并重连。

## 开发与测试

```powershell
# 运行 PC 端单元测试
python -m unittest discover -s pc -p 'test_*.py' -v
```

- v5 可编辑界面设计稿位于 [design/v5/remote-v5.html](design/v5/remote-v5.html)（含浅色 [remote-v5-light.png](design/v5/remote-v5-light.png) 与深色 [remote-v5-dark.png](design/v5/remote-v5-dark.png) 渲染图）。
- 分段延迟评测脚本与数据位于 [pc/benchmark/README.md](pc/benchmark/README.md)。

## 参考与致谢

- [Telepad](https://github.com/omsingh02/telepad)：Android 蓝牙遥控键盘思路参考
- [AndroidMic](https://github.com/FEGO2006/tools-AndroidMic) / [MicYou](https://github.com/LanRhyme/MicYou)：手机麦克风转电脑虚拟音频方案参考
- [Android Bluetooth RFCOMM](https://developer.android.com/develop/connectivity/bluetooth/connect-bluetooth-devices)、[Windows Bluetooth Driver Stack](https://learn.microsoft.com/en-us/windows-hardware/drivers/bluetooth/bluetooth-driver-stack)、[Windows SendInput](https://learn.microsoft.com/en-us/windows/win32/api/winuser/nf-winuser-sendinput)
