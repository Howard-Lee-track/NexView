# NexView Privacy Policy

Last updated: December 9, 2026

[中文](#中文) | [English](#english)

## 中文

更新日期：2026 年 12 月 9 日

本政策适用于 NexView 自建版桌面端、移动端及配套组件，说明使用远程连接时如何处理相关信息，以及您可以如何管理本地凭据与授权。

### 一、自建信令与连接信息

使用设备 ID 连接时，NexView 通过您配置的自建信令服务器登记设备、查询在线状态并协助两端建立连接。服务器会处理设备 ID、认证校验信息、在线状态、IP 地址和端口，并可能保留必要的运行与安全日志。使用 IP 直连时，客户端直接尝试连接您填写的地址。

### 二、远程会话内容

建立远程连接后，参与会话的设备之间会传输画面、音频、键鼠或触控操作、剪贴板文本及文件。请仅连接您拥有或已获授权访问的设备。

### 三、本地存储与隐私控制

- **本地数据**：连接设置、最近连接记录和运行日志保存在本机，不集成任何广告追踪或行为分析，也不会主动上传诊断日志。
- **凭据安全**：Android 端使用 Android Keystore 加密保存设备身份与记住的访问密码；Windows 无人值守身份保存在受保护的机器配置目录中。
- **权限控制**：移动端仅在您主动阅读并确认后才会发起网络登记；您可随时在「设置 → 隐私」中撤回授权、关闭或清除画面预览。

### 四、服务端数据管理

自建信令与中继记录由服务器部署者（您本人或相应运维方）控制与管理。本地清除历史记录不会自动删除服务端日志或设备记录，如需清理服务端记录请联系相应服务器管理者。

---

## English

Updated: December 9, 2026

This policy applies to the self-hosted NexView desktop and mobile clients and describes how connection and local data are handled.

### 1. Self-Hosted Signaling and Connections

For device ID connections, NexView communicates with your configured signaling server to register devices, query availability, and coordinate peer connections. That server handles device IDs, verification data, presence, IP addresses, ports, and operational logs. Direct IP connections connect directly to the address you specify.

### 2. Remote Session Content

During an active session, participating devices exchange screen video, audio, keyboard/pointer/touch input, clipboard text, and transferred files. Connect only to devices you own or are authorized to control.

### 3. Local Storage and Privacy Controls

- **Local data**: Settings, recent connections, and local diagnostic logs stay on your device. NexView includes no advertising, tracking, or automatic telemetry uploads.
- **Credential protection**: Android encrypts device identities and saved passwords with Android Keystore; Windows unattended credentials reside in a restricted machine profile directory.
- **Consent and previews**: Mobile clients require explicit consent before network registration. You can withdraw consent or clear local previews at any time under Settings → Privacy.

### 4. Server-Side Records

Signaling databases and server logs are controlled by the operator of your self-hosted server. Clearing local history does not delete server-side records.
