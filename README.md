# Vetra 源码说明

一个极简浏览器。打开就是中间一个搜索框，没有任何默认网址；网页数据全部留在本机。

本次改动的重点：
- 去掉了网页版，只保留安卓端与 Windows 端
- 启动不再加载任何网址，进入即空白首页
- 液态玻璃重做：不是半透明色块，而是抓取真实画面再模糊
- 加了崩溃兜底：出错自动记录并拉起界面，网页进程挂掉自动重建
- 加密加固：本地数据整块加密、代码混淆、关键常量混淆

---

## 一、目录结构

```
android/                    安卓端（原生 Java，零第三方依赖）
  AndroidManifest.xml
  src/com/vetra/browser/
    MainActivity.java       界面、网页、玻璃面板
    Glass.java              窗口截图 + 快速模糊（玻璃底层）
    Crypto.java             AES-GCM 加密、常量还原
    Store.java              书签/历史/下载的加密存储
    AdBlock.java            广告域名拦截
    VetraApp.java           全局崩溃兜底与自动拉起
  res/drawable/ic_launcher.png
  build.sh                  命令行构建脚本

windows/                    桌面端（Electron）
  app/main.js               主进程：窗口、下载、拦截、加密存储、崩溃兜底
  app/preload.js            受限桥接
  app/renderer/index.html   界面结构与样式
  app/renderer/ui.js        交互逻辑
  app/package.json
  app/icon.ico / icon.png
```

---

## 二、安卓端构建

依赖：JDK 17、Android SDK（build-tools 34.0.0、platforms/android-34）。

```bash
cd android
export ANDROID_SDK=/你的/Android/Sdk
export KS=release.jks          # 你的签名库
export KSPASS=你的库密码
bash build.sh
# 产物：build/Vetra.apk
```

签名库可自己生成：

```bash
keytool -genkeypair -v -keystore release.jks -keyalg RSA -keysize 2048 \
  -validity 10000 -alias vetra
```

脚本做四件事：aapt2 编译资源 → javac 编译 → R8 混淆压缩（`-repackageclasses`、重载聚合）→ zipalign + v1/v2/v3 签名。

主要实现点：

- **空白首页**：启动只显示品牌字和搜索框，不发起任何网络请求；网页视图在第一次搜索时才创建。
- **液态玻璃**：面板出现前，用窗口截图接口抓一张当前画面（缩小到 1/4），按滑条数值做三遍盒式模糊近似高斯，铺在面板底下，再叠一层随数值变化的深色叠加与顶部高光。所以滑条动的是真的模糊半径，背后网页文字会被磨掉。
- **防闪退**：`VetraApp` 接管未捕获异常，写日志后 0.5 秒内用闹钟把界面拉回来（20 秒内最多 3 次）；网页渲染进程被杀时 `onRenderProcessGone` 返回 true 并重建，同时恢复上次地址；全流程关键调用都做了包裹。
- **加密**：书签/历史/下载序列化后整块 AES-GCM 加密落盘，密钥优先放在系统密钥库，老系统降级为设备派生密钥；搜索接口以混淆字节存放，运行时还原；R8 全量混淆去符号；清单关闭调试与备份。

---

## 三、桌面端构建

依赖：Node.js 18+。

```bash
cd windows/app
npm i -D electron @electron/packager
npx electron .                      # 本地试跑
npx electron-packager . Vetra --platform=win32 --arch=x64 --icon=icon.ico --overwrite
```

发布版另做了两件事（可选）：
- 用 terser 压缩混淆 `main.js` / `preload.js` / `renderer/ui.js`
- 用 asar 打包成 `resources/app.asar`，运行时只认这个包

主要实现点：

- **空白首页**：`about:blank` 起步，只有品牌字、搜索框和一个极小的设置入口；不加载任何站点。
- **液态玻璃**：打开面板时先由主进程截当前窗口，把图作为面板背景，用 CSS 变量控制 `blur()` 与叠加层透明度，滑条 0–100 实时生效。
- **防闪退**：主进程接管 `uncaughtException` / `unhandledRejection`，界面进程崩溃 300ms 内自动重载，子进程异常只记录不退出；渲染层另有错误监听。
- **加密**：书签/历史/下载与偏好整体 AES-256-GCM 加密写入用户目录，主密钥单独生成、权限 0600；搜索接口以字节数组存放；打包为 asar 并关闭调试工具。

---

## 四、功能

- 地址栏输入网址或搜索词，自动判断
- 书签、历史、下载记录（各端本地）
- 无痕模式（不记历史、不留 Cookie）
- 广告域名拦截开关
- 液态玻璃强度 0–100 实时调节并记住
- 长按返回键回首页（安卓）/ 后退按钮逐级回退

## 五、已知限制

- 安卓端为命令行工具链构建、已签名，但发版时没有真机，未做装机实测。
- 桌面端逻辑在本机真实跑通过（首页、导航、玻璃面板、滑条、历史），但没有 Windows 机器做双击启动验证。
- 部分网站禁止被内嵌或需要登录态，遇到打不开可以用系统浏览器打开。
- iOS / macOS 原生包需要苹果构建环境，未提供。
