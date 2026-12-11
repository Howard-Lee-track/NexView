## 中文

更新日期：2026 年 12 月 11 日

本政策适用于 NexView 安卓控制端，说明使用远程连接时哪些信息会被处理，以及你可以如何管理这些信息。

### 连接与验证

使用设备 ID 连接时，NexView 使用应用当前配置的信令服务器登记设备、查询在线状态并协助两端建立连接。服务器会接触设备 ID、验证连接所需的信息、在线状态、IP 地址和端口，并可能保留运维日志。使用 IP 直连时，应用会尝试连接你填写的地址。

远控会话在参与连接的设备间传输远端画面、声音及键鼠或触控操作。使用剪贴板或文件传输时，相关文本或文件也会在会话设备间传输。文件的选取和导出通过 Android 系统文件选择器完成。

### 保存与后台连接

连接设置、历史记录和偏好保存在本机。设备身份凭据和你选择记住的访问密码由 Android Keystore 保护。画面预览默认关闭，你可以单独开启或清除。预览仅保存在本机。

系统允许时，切换到后台可通过前台服务和连接通知保持已经开始的会话。后台暂停本地画面渲染和音频播放。你可以从连接通知返回或断开会话。

点击「检查更新」后，应用会访问 GitHub Releases 获取更新清单及安装包或补丁。该请求包含正常 HTTPS 连接所需的信息，例如 IP 地址，且不上传设备 ID、连接记录或密码。

### 查询与删除请求

你可以在「设置 → 隐私 → 隐私与授权」查看本政策或撤回联网授权。联网功能需要主动确认。撤回授权会停止联网、关闭画面预览并清除其本地缓存。你可以分别管理本地连接记录、已保存的访问密码以及已导出的文件。

信令记录和服务端日志由所配置服务器的管理者负责。查询或删除服务端数据时，请联系该服务器的管理者。本地删除和服务端删除需要分别处理。

## English

Updated: December 11, 2026

This policy describes the data that NexView for Android handles when you connect to a remote device and how you can manage that data.

### Connections and authentication

For device ID connections, NexView uses the configured signaling server to register devices, check availability and help them connect. The server handles device IDs, connection verification information, presence, IP addresses and ports. It may keep operational logs. For a direct IP connection, NexView attempts to connect to the address you enter.

Connected devices exchange remote screen content, audio, and keyboard, pointer or touch input. Clipboard and file transfer features also exchange the relevant text or files. Android's document picker handles file selection and export.

### Local storage and background sessions

NexView stores connection settings, history and preferences on the device. Android Keystore protects device credentials and any access passwords you choose to remember. You can enable or clear screen previews in settings. Previews are off by default and stay on the device.

When allowed by Android, a foreground service and notification can keep an active session connected in the background. The app pauses local video rendering and audio playback in the background. Use the notification to return to or disconnect the session.

When you check for updates, NexView contacts GitHub Releases for the update manifest and package or patch. GitHub receives normal HTTPS request information, such as your IP address. The request carries no device IDs, connection history or passwords.

### Access and deletion requests

Review this policy or withdraw network consent under Settings → Privacy → Privacy and consent. Networking requires your confirmation. Withdrawing consent stops networking, turns off previews and clears their local cache. You can manage local history, remembered passwords and exported files separately.

The operator of the configured server manages signaling records and server logs. Contact that operator to request access to or deletion of server-side records. Local and server-side deletion are separate actions.
