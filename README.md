# lnuElytra · 岭师选课双登录版

**上游仓库**　[mcitem/lnuElytra](https://github.com/mcitem/lnuElytra)

**上游基线**　[009bde2](https://github.com/mcitem/lnuElytra/commit/009bde2882c3eaaee9dcacab7fe3d2e72064b8a9)　·　**许可证**　[AGPL-3.0](LICENSE)

本项目是社区修改版。感谢上游作者提供正方教务客户端和选课接口。2026 年 12 月的改动加入了 Windows 和 Android 双登录界面、WebVPN 会话校验、选课前确认和模拟测试。原有校内直连功能继续保留。本项目为非官方版本。

## 直接下载 · v1.0.0

| 平台 | 运行包 | 使用方法 |
| --- | --- | --- |
| Android 8.0 及以上 | [下载安装包 APK](https://github.com/haiseacx0-sys/lnuElytra-next/releases/download/v1.0.0/lnuElytra-Android-1.0.0.apk) | 安装后打开「岭师选课」。 |
| Windows 10 / 11 x64 | [下载免安装 ZIP](https://github.com/haiseacx0-sys/lnuElytra-next/releases/download/v1.0.0/lnuElytra-next-Windows-x64.zip) | 完整解压后双击 `lnuElytra.exe`，保留同目录的其他文件。 |

[版本说明与校验值](https://github.com/haiseacx0-sys/lnuElytra-next/releases/tag/v1.0.0) · [备用下载](https://github.com/haiseacx0-sys/lnuElytra-next/tree/downloads/dist) · [Windows 使用说明](examples/windows/README.md) · [Android 使用说明](android/README.md)

## 登录与选课

| 登录方式 | 使用场景 | 操作 |
| --- | --- | --- |
| [学校 WebVPN](https://csvpn.lingnan.edu.cn/) | 家庭网络、手机热点等校外网络 | 在学校页面完成认证，进入选课 |
| [正方教务直连](http://jw.lingnan.edu.cn/) | 可信校园网 | 使用原有教务学号和密码登录 |

两种登录方式都支持查课、选择教学班和手动确认提交。切换方式会清除本次查询结果。程序不会在 WebVPN 失败后自动改用 HTTP 直连。

## 上游项目链接

[![Crates.io Version](https://img.shields.io/crates/v/lnu-elytra)](https://crates.io/crates/lnu-elytra)
[![PyPI - Version](https://img.shields.io/pypi/v/lnu_elytra)](https://pypi.org/project/lnu_elytra/)

[lnuElytra](https://github.com/mcitem/lnuElytra) 是适用于[岭南师范学院正方教务系统](http://jw.lingnan.edu.cn)的抢选课工具。

[使用文档](https://lnu-elytra.mcitem.net)

[GUI](https://github.com/mcitem/lnu_elytra)

## 本分支的客户端

Android 8.0 及以上版本可安装本分支构建的“岭师选课”。首页提供 WebVPN 登录和原有正方教务直连两个入口，校外推荐 WebVPN。[查看 Android 使用与构建说明](android/README.md)

Windows x64 用户完整解压后打开 `lnuElytra.exe`。首页左侧为 WebVPN 登录，右侧为正方学号密码登录。[查看 Windows 操作步骤](examples/windows/README.md)

在 Windows x64 安装 Rust MSVC 工具链、Visual Studio C++ 生成工具及 Windows SDK 后，可在仓库根目录运行以下 PowerShell 命令构建桌面版。脚本会从 NuGet 获取指定版本的 WebView2 SDK 并核对校验值。

```powershell
.\examples\windows\build.ps1
.\target\webvpn-win-x64\lnuElytra.exe
```

其他平台可在本仓库下运行 `cargo run -p lnu-elytra-examples --bin csvpn`。在浏览器登录学校 WebVPN 后，仅通过当前进程的 `LNU_CSVPN_TICKET` 环境变量传入本人本次会话的 `wengine_vpn_ticketcsvpn_lingnan_edu_cn` 值，用完立即清除。不要把票据写进代码、命令历史或发给他人。

Rust 和 Python 用户可参考 [login_csvpn 接口](docs/tutorial/interface.md#login_csvpn-ticket)。本次改动仅包含在此修改版中。原来的校内直连登录方式仍然可用。

## 许可证

`AGPL-3.0`

## 免责声明

本工具仅供编程技术学习研究使用，不保证可用性、成功率，一切风险与后果由使用者自行承担。
