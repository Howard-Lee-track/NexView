# NexView Windows 和 Android 更新

安装第一版支持更新的客户端后，在 **设置 → 检查更新** 点击一次即可检查并下载新版。下载验证完成后再选择安装。Windows 会关闭远控会话并调用安装器，Android 交由系统安装器确认。

## 构建配置

正式构建使用 GitHub 仓库 `Howard-Lee-track/NexView` 与同一个 Ed25519 更新公钥。Windows 构建参数为 `--NEXVIEW_UPDATE_REPOSITORY` 和 `--NEXVIEW_UPDATE_PUBLIC_KEY`，Android Gradle 属性为 `nexviewUpdateRepository` 和 `nexviewUpdatePublicKey`。更新公钥可公开。用于签署清单的本机私钥和用于签署 APK 的 Android 密钥须分别保管。

Windows 使用项目现有的 Xmake 构建和 NSIS 打包流程。Android 使用项目的 Gradle 构建、ARM64 原生库及相同的 APK 签名证书。分别递增产品版本和 Android 构建号。

## GitHub Releases

更新客户端访问该仓库最新正式 Release 的 `nexview-update.json`，验证签名后获取对应平台的资产。发布时，标签应为 `v<版本>`，附件包含 Windows 安装程序、ARM64 APK、更新清单及校验值。先准备好完整附件，再公开发布。

发布清单工具用本机 Ed25519 密钥签收录了资产名称、版本、字节数和 SHA-256 的 JSON。用 `python scripts/nexview-release-manifest.py --public-key` 查询本机公钥。生成发布清单时，传入 `--repository`、`--release`、`--version` 和 `--android-build`。需要生成差量时，再传入 `--previous` 和 `--previous-version`。完整参数见 `--help`。

差量以旧版完整安装包为基线。Windows 保留本次安装程序，Android 使用已安装的基础 APK。客户端核对基线和补丁的哈希，并在暂存目录还原完整安装包。基线缺失、哈希不同或补丁处理失败时，下载完整包。所有安装流程都会再次校验最终安装包。

源码及底层驱动遵循随附许可证。Windows 可选虚拟显示适配器采用 Amyuni Technologies 的 USB Mobile Monitor 驱动。
