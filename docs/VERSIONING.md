# 版本与发布管理

[返回首页](../README_ZH.md) · [自行构建](BUILD.md)

## 查看已安装版本

桌面端打开 **菜单 → 关于**，移动端打开 **设置 → 关于**。反馈问题时同时提供控制端和被控端的版本。

## 源码版本管理

在仓库根目录使用 `python3 scripts/version.py` 查看、修改和检查版本，需要 Python 3.9 或更新版本，无需安装第三方依赖。

- **活跃发布端**：`desktop`（Windows/macOS/Linux）与 `android` 既可以独立递增（`set/bump desktop`、`set/bump android`），也可以通过 `client`（别名 `mobile` / `nexview`）同步双端版本号。
- **未启用目标**：`ios`、`harmony` 与工具包 `cli`、`mcp`、`pi` 仍受脚本托管；对 `client` 传入 `--all-clients` 时会一并同步 `ios` 与 `harmony`。
- 脚本只修改源码配置，不会创建 Git 标签、提交代码、构建或发布安装包。

## 查看和检查

```sh
python3 scripts/version.py show
python3 scripts/version.py show client
python3 scripts/version.py show desktop --field version
python3 scripts/version.py show android --field build
python3 scripts/version.py check
python3 scripts/version.py check --synced
```

- `check` 默认分别校验各组件版本格式、Windows 资源段范围（`0–65535`）、Windows 5 份清单文件与 `options.lua` / 工作区 `scripts/nexview-windows-version.txt` 的一致性、Android 单调递增构建号（`>= 17`），以及 `cli` / `mcp` / `NATIVE_VERSION` 的一致性；**允许 `desktop` 与 `android` 在单端发布时版本号不同**。
- 传入 `--synced`（或 `check client`）时，额外要求 `desktop` 与 `android` 版本号完全一致；传入 `--all-clients` 时同步校验 `ios` 与 `harmony`。

## 可管理的组件

| 组件参数 | 版本来源及同步范围 |
| --- | --- |
| `client` | 默认同步 `desktop` 与 `android`（别名 `mobile` / `nexview`），分别保留 `android` 构建号；加上 `--all-clients` 时一并同步 `ios`、`harmony` |
| `desktop` | 仅更新桌面端版本，写入 `apps/desktop/xmake/options.lua` 的 `NEXVIEW_VERSION` 默认值、5 份 `apps/desktop/resources/windows/nexview*.manifest`，并自动同步工作区 `../scripts/nexview-windows-version.txt` |
| `android` | 仅更新 Android 端，写入 `apps/android/gradle.properties` 的 `nexviewVersionName` 与 `nexviewVersionCode`（`--build` 和 `bump android build` 只更新 `nexviewVersionCode`，最低 `17`） |
| `ios` | `apps/ios/NexViewMobile.xcodeproj/project.pbxproj` 的 `MARKETING_VERSION` 与 `CURRENT_PROJECT_VERSION` |
| `harmony` | `apps/harmony/AppScope/app.json5` 的 `versionName` 与 `versionCode` |
| `cli` / `mcp` | 同步 `apps/cli/package.json`、`apps/cli/xmake.lua`、`apps/mcp/package.json`、`package-lock.json`、`integrations/deepseek-harness/package.json` 及 `apps/mcp/src/native.ts` 的 `NATIVE_VERSION` |
| `pi` | `apps/cli/plugins/pi/package.json` 的扩展版本 |

## 设置与递增版本

```sh
# 同步双端版本（例如 1.0.3 -> 1.0.4，Android 构建号自动加一，也可显式指定）
python3 scripts/version.py bump client patch
python3 scripts/version.py set client 1.0.4 --android-build 19

# 仅更新 Windows 桌面端版本
python3 scripts/version.py bump desktop patch
python3 scripts/version.py set desktop 1.0.4

# 仅更新 Android 端版本或构建号
python3 scripts/version.py bump android patch
python3 scripts/version.py bump android build
python3 scripts/version.py set android 1.0.4 --build 19

# 预览差异而不写入文件
python3 scripts/version.py bump client patch --dry-run
```

客户端版本各段限制在 `0–65535`，以适配 Windows PE 与 SxS 清单资源。Android 应用版本发生变化且未显式指定 `--build` / `--android-build` 时，`nexviewVersionCode` 自动加一；显式构建号不得降低，也不得低于 `17`。

## 与桌面构建脚本配合

工作区根目录的 `scripts/编译NexView桌面版.ps1` 会优先调用 `scripts/version.py show desktop --field version` 获取当前桌面端版本号（不可用时回退读取 `scripts/nexview-windows-version.txt`），并将其作为 `--NEXVIEW_VERSION=<版本>` 传入 `xmake`。发布桌面版时，请同步在 `apps/desktop/resources/release-notes.json` 中填写对应版本的变更说明。
