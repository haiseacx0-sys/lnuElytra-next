# 岭师选课 · Android

本目录是 lnuElytra 的独立 Android 客户端。它使用系统 WebView 完成学校认证，使用 Java 处理选课表单。接口路径由本仓库的 Rust 客户端导出。此版本有自己的应用标识和签名，可与原版分开安装。

## 使用方法

适用于 Android 8.0 及以上，应用名为“岭师选课”。安装前请确认设备启用了 Android System WebView 或对应的系统网页组件。

1. 校外使用 **WebVPN 登录**。在 [岭南师范学院 WebVPN](https://csvpn.lingnan.edu.cn/) 选择统一认证或账号登录，完成学校要求的验证码和二次验证。
2. 看到学校门户资源列表后点 **已登录，进入选课**。若提示还需登录，请点 **打开教务**，或在门户中打开教务系统完成授权，然后再进入选课。
3. 在校内可以选择 **教务系统直连**。沿用原项目的正方登录地址，在学校网页填写教务账号和密码。该地址使用 HTTP，仅在可信校园网下使用。
4. 核对页面顶部账号尾号。输入课程号或完整教学班，点击 **查询**。例如 `(2025-2026-2)-77101504-02` 只用于说明格式。匹配多门课程时请缩小查询范围。
5. 选定教学班，核对教师、时间及班号后点 **确认提交**。每次查询至多提交一次。若结果不明确，请先回教务页面核对已选课程。
6. 通过 **教务页面** 可返回学校网站，点击 **退出** 清除应用内会话。若需要注销学校单点登录，请先在学校网页退出。

## 实现说明

- Android 包名为 `app.lnuelytra.campus`，仅声明网络权限。登录和验证码均由学校网页处理，无需复制 Cookie。应用内网页会话用于访问相应教务接口。退出时清理本地 Cookie 和网页数据。
- WebVPN 请求只发往 HTTPS 网关。直连使用原项目的 `jw.lingnan.edu.cn`，允许这一主机使用 HTTP。两个入口独立，不会因校外登录失败而自动切到直连。
- 登录校验使用原项目的 `sessionUserKey`。查询按 `src/method` 下的初始化、查课、教学班和提交接口组织参数。提交前复核账号，一次只提交所确认的班级。
- 本版提供登录、查课、手动确认选课和结果提示。请遵守学校规定，以教务系统显示的结果为准。
- 本版本不是学校官方应用。使用 AGPL-3.0 许可，见仓库根目录 LICENSE。APK 内包含 jsoup 的许可证。

## 在本地构建

在仓库根目录执行。准备 Python 3.10+、JDK 17、Android SDK Platform 35 和 Build Tools 35.0.0。设置 `ANDROID_HOME` 为本地 Android SDK 路径，将 JDK 的 bin 目录加入 PATH。

```sh
python android/build.py --test
python android/build.py
```

构建脚本从 Maven Central 下载 jsoup 和测试用的 JSON 库，检查文件摘要后使用。Android 运行时使用系统内置的 JSON。生成文件位于 `android/build/lnuElytra-Android-1.0.0.apk`。

默认在本机 `android/.signing` 创建自签名密钥，或设置 `ELYTRA_SIGNING_DIR` 使用单独的私有目录。备份并保护好该目录，避免提交到版本库。自行构建的版本使用自己的签名，不能直接覆盖签名不同的版本。

如修改了 Rust 端的路径常量，可重新导出路由。保存时请使用 UTF-8 无 BOM 格式。

```sh
cargo run --locked --quiet -p lnu-elytra-examples --bin android-routes > android/src/app/lnuelytra/campus/Routes.java
```

离线测试使用模拟响应，涵盖直连登录校验、WebVPN 单点登录与已有会话、查课、选定第二个教学班、重复提交保护、会话过期、账号变化和网络中断。未使用真实学生账号提交选课。
