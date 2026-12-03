# 校园生活 · ShowerLite

慧生活798 + 胖乖生活 的**精简无广告**第三方客户端。底部三个入口：慧生活、胖乖生活两个模块独立登录、独立运行，另有「设置」页收纳全局功能：

| 模块 | 服务方 | 主要功能 |
| --- | --- | --- |
| **慧生活** | 慧生活798（i.ilife798.com） | 淋浴 / 洗烘 / 吹风 / 饮水 / 常用设备、扫一扫 |
| **胖乖生活** | 胖乖生活（userapi.qiekj.com） | 洗烘/饮水/淋浴/吹风、常用设备（历史）、扫一扫 |

不含积分任务、广告和充值入口。两个模块的默认支付方式均为**支付宝免密**，可在各自「更多 → 支付方式」中修改。

> 非官方项目，仅供个人学习交流。请只使用本人有权访问的账号和设备。

## 免责声明

> **使用范围**：本项目仅限个人学习、研究与非商业用途使用，不得对外分发、转售，或用于任何商业场景。

1. 本项目为非官方第三方实现，与慧生活798、胖乖生活（qiekj）服务提供方、学校及相关运营方**无任何关联**，未获得任何授权或背书。
2. 本项目仅供学习者交流研究使用，请仅使用本人有权访问的账号与设备，并遵守相关服务协议与当地法律法规。
3. 项目按「现状」提供，不保证功能完整、持续可用或适配服务端后续变更。服务端接口调整、风控或限流均可能导致本项目失效。
4. 使用本项目产生的账号异常、积分变动、资金损失、设备停机及其他任何后果，均由使用者**自行承担**，作者不承担任何责任。
5. 本项目不收集、上传或共享你的账号、手机号、设备编号等个人信息；登录凭证仅加密保存在你自己的设备上。
6. 请勿将本项目用于绕过官方限制、批量操作或任何违反服务条款的行为。如服务方提出异议，请立即停止使用。

## 功能一览

### 慧生活模块

- 手机号 + 图形验证码 + 短信验证码登录，凭证用 Android Keystore 加密保存在本机
- 首页五个页签：**淋浴 / 洗烘 / 吹风 / 饮水 / 常用设备**（后者为账号全部收藏设备）
- 按官方 `dtype` 自动分类：淋浴 6、洗烘 10、吹风 20、直饮水 8、水表 5
- **添加**入口：手动输入编号，或**扫一扫**解析官方二维码（必要时经 `/qr/use` 换取设备编号）
- 一键开始 / 停止；洗烘、吹风等带模式的设备，启动前可选模式 / 通道
- 支付方式：默认**支付宝免密**（`ptype=21`），可改为校园钱包优先（`ptype=91`）；首选失败自动尝试另一种
- 状态轮询，自动识别设备结束；钱包余额显示
- 手动输入编号添加、改名、设置设备类型、置顶、删除本地快捷入口

### 胖乖生活模块

- 手机号 + 短信验证码登录，**登录态与慧生活完全独立**
- 五个页签：**洗烘 / 饮水 / 淋浴 / 吹风 / 常用设备**；设备类型自动识别，也可长按卡片手动设置
- **常用设备（历史）**：读取账号最近使用的设备（`categoryCode=5`），本地合并名称/类型/置顶，扫码添加的设备也会保留
- **扫一扫**：识别设备二维码，提取 `goodsId` / `skuId` 后添加
- 一键启动：按类型显示「开始接水 / 开始淋浴 / 开始洗烘 / 开始吹风」；启动前读取出水口（SKU）列表，多个出水口可像官方 App 一样选择
- 饮水走完整下单流程：SKU → IMEI → 积分检查 → 后付通道 → 位置风控 → 解锁出水 → 轮询状态 → 生成订单
- 长按设备卡片：改名、置顶、设置类型、删除本地入口
- 支付方式：默认**支付宝免密**（`method=15`），可在「更多 → 支付方式」自定义通道；`2` 钱包 / `13` 支付宝 / `15` 支付宝免密（小票）/ `32` 微信 / `53` 云闪付（详见[协议说明](#支付方式method对照)）；余额显示

### 设置（全局）

- 底部「设置」入口，收纳两个模块共用的功能：
  - **外观主题**：亮色 / 暗色 / 跟随系统，默认柔和浅灰背景，不刺眼
  - **检查更新**：从 GitHub Releases 检查，可浏览器下载或直接下载安装
  - **关于**：版本说明与免责声明
- 底部导航切换两个模块，各自独立登录，切换不互相顶号
- 崩溃自动记录：若启动异常，下次打开显示日志弹窗，可一键复制排查（v1.0.1+）

## 协议说明

### 慧生活：为什么旧客户端提示「请升级最新版APP」

这句是服务端**伪装文案**，真实含义是 `/acc/login` 缺少客户端签名：

| 请求 | 服务端返回 |
| --- | --- |
| 缺 `sign` | `请升级最新版应用` |
| `sign` 错误 | `验签失败` |
| `sign` 正确 | `code: 0` + token |

正确协议（2026-11 起）：

```
POST https://i.ilife798.com/api/v1/acc/login?sign=<md5>
Content-Type: application/json
ApplicationType: 1,1
VersionCode: 3.1.9
User-Agent: Android_ilife798_3.1.9
Accept-Language: zh-Hans-CN;q=1

{"un":"手机号","authCode":"短信码"}

sign = md5("authCode=" + 短信码 + "&un=" + 手机号 + SALT)
SALT = AbCdEfGhIjKlMnOpQrStUvWxYz12345
```

~~纯浏览器（网页版）另有免验签通道：不带 `sign`，body 携带 `cid` 客户端标识~~
（此通道 2026-12 起已被服务端封死，同样返回「请升级最新版应用」）。服务端会
在校验短信码环节检查官方客户端标识，浏览器无法伪造 User-Agent，因此网页版
短信登录可能返回「短信验证码错误」——此时请用安卓 App「更多 → 复制 Token（CK）」
获取凭证，在网页版「用 Token 登录」直接进入（业务接口只认 Token）。

设备接口 `/dev/start`、`/dev/end`、`/ui/app/*` **不需要签名**，只需 `Authorization`。
启动参数：`/dev/start?did=<id>&upgrade=true&ptype=21&rcp=false&cnt=1&args=`（默认支付宝），失败后可用 `ptype=91` 重试。

### 胖乖生活

全部为表单 POST，token 放 header（`token` / `Authorization`），无签名：

```
POST https://userapi.qiekj.com/<path>
Content-Type: application/x-www-form-urlencoded;charset=UTF-8
Version: 1.59.3
channel: android_app（登录）/ channel（业务）
User-Agent: okhttp/3.14.9
timestamp: <毫秒时间戳>

常用接口：
common/sms/sendCode      发送验证码
user/reg                 登录，返回 token
user/balance             余额
goods/latestUsed         最近设备（categoryCode=5）
goods/normal/skus        查询 SKU
goods/normal/details     查询设备 imei
goods/water/unlock       解锁出水（下单）
goods/water/sync         查询出水状态
order/afterPay/creating  创建后付订单
```

#### 支付方式（method）对照

`goods/water/unlock` 的 `method` 参数决定走哪个支付渠道：

| method | 渠道 | 说明 |
| --- | --- | --- |
| `2` | 钱包 | 扣账户余额（含赠送/积分抵扣后的余额） |
| `13` | 支付宝 | 需跳转支付宝完成支付 |
| `15` | 支付宝免密（小票） | **默认**，无跳转直接扣款 |
| `32` | 微信 | 需跳转微信完成支付 |
| `53` | 云闪付 | 需跳转云闪付完成支付 |

**怎么判断这台机器支持哪些**：服务端对**未开通**的渠道**不会报错**，而是返回 `code=0` + `data` 为空串，
同时在 `data.payTypeList` 里给出该机器真正开着的支付方式（形如 `[2,13,15]`）。

- `data` 是空串 → 本次没下单成功，不要当成「已出水」
- 从 `payTypeList` 里挑一个值作为 `method` 重试，列表外的渠道就是这台机器没开
- 本工具默认 `15`；若某台机器没开免密，可在「更多 → 支付方式 → 自定义通道」填入 `payTypeList` 里的值

> 出处：[233576/pangguai-ios](https://github.com/233576/pangguai-ios) README「支付串为空」一节。
> 促销项 `promotionType: 8` 是**积分抵扣**（不是支付渠道），可在「更多 → 支付方式」里关掉。

## 参考项目

**慧生活798**
- [nocookies111/life-798](https://github.com/nocookies111/life-798) — issue #32 指出「请升级」实为签名问题
- [YechoY/Ncepu-Assistant](https://github.com/YechoY/Ncepu-Assistant/blob/main/docs/huish-login-sign.md) — 登录签名协议文档
- [esn-idiotzzz/WaterLite](https://github.com/esn-idiotzzz/WaterLite) v1.3.2 — 登录签名与支付回退
- [NotUNperson/ilife798](https://github.com/NotUNperson/ilife798) — 设备类型 dtype 与启动流程
- [tunecc/drink_798](https://github.com/tunecc/drink_798) — 早期直连客户端

**胖乖生活**
- [3ryng1um/qiekj](https://github.com/3ryng1um/qiekj) — Python 版完整饮水下单流程
- [233576/pangguai-ios](https://github.com/233576/pangguai-ios) — iOS 洗衣机客户端，README「支付串为空」给出 `payTypeList` 与 method 对照
- [wzs0512/qiekj-android](https://github.com/wzs0512/qiekj-android) — Android 版接口与请求头

协议实现参考 GPL-3.0 项目 NcepuJw / WaterLite 与 MIT 项目 life-798 / ilife798。

## 网页版（iPhone / iPad 可用，无需安装）

> **慧生活模块必须先在安卓版 App 登录并复制 Token，才能进入网页版。** 原因：慧生活服务端在短信验证码校验环节会识别官方客户端，浏览器无法伪造 User-Agent，短信登录会被拦下并伪装成「短信验证码错误」；而业务接口只认 Token，所以用 App 里复制的 Token 即可正常使用。操作：安卓版登录慧生活 →「更多 → 复制 Token（CK）」→ 粘贴到网页版登录页「用 Token 登录」。

`web/index.html` 是一个**自包含单文件网页版**，无需服务器、无需开发者账号、无需侧载，功能与 App 基本一致（慧生活 + 胖乖生活双模块、登录、设备列表、出水、支付方式、隐私开关、主题、关于）。三种用法：

1. **GitHub Pages（推荐）**：访问 <https://yin-hush.github.io/ShowerLite/>，Safari 打开后「分享 → 添加到主屏幕」，即有独立图标、全屏运行。
2. **本地文件**：把 `web/index.html` 存进 iPhone「文件」App，点击用 Safari 打开，再「添加到主屏幕」。完全离线、不走网络托管。
3. **小码盒等本地网页容器**：把 `index.html` 打成 ZIP 导入，全屏运行。

限制：网页版扫码依赖浏览器摄像头权限，在 `file://` 本地文件模式下可能不可用，此时用「添加 → 手动输入编号」即可；token 存浏览器 localStorage，非系统钥匙串加密，请勿在公用设备登录。

登录说明：慧生活网页短信登录会被服务端拦截（伪装成「短信验证码错误」），请用安卓 App「更多 → 复制 Token（CK）」→ 网页版「用 Token 登录」；胖乖生活网页短信登录正常，也支持同样的 Token 登录。退出登录会清除本机 localStorage 中的 Token。

慧生活设备卡片每 3 秒轮询一次服务端状态（99=空闲，其它=使用中），按钮随状态切换「开始 / 停止」——在其它设备或官方 App 关闭后，网页会自动同步，不会残留「使用中」；「检查更新」对网页版是自动刷新到最新文件并提示安卓版最新版本号。

**使用说明在线更新**：仓库根目录的 `notes.md` 是说明文档的唯一来源，App 与网页版点击「设置 → 使用说明」时直接读取它：

```
https://raw.githubusercontent.com/yin-hush/ShowerLite/main/notes.md   （主源）
https://gcore.jsdelivr.net/gh/yin-hush/ShowerLite@main/notes.md   （备用源）
```

读取超时 3.5~4 秒，两个源都失败时显示上次保存的内容（不会空白）。改说明**只改这个 md 并推送即可，不触发任何构建、也不需要 Pages 部署**。raw 有约 5 分钟边缘缓存，网页端已加时间戳参数绕过。

> 注意必须用 `raw.githubusercontent.com`，不能用 `github.com/.../blob/...`：后者返回的是 HTML 页面（`text/html`）且没有 CORS 头，网页端 `fetch` 会被拦、App 拿到的也是网页源码。

两个服务端均支持 CORS（含 `Origin: null`），因此网页可直接请求官方 API，无需后端代理。

## 持续集成（触发规则）

两个工作流都带路径过滤，避免「只改文档却跑一遍构建」：

| 改动内容 | APK 构建（android.yml） | 网页部署（pages.yml） |
| --- | --- | --- |
| `app/`、`build.gradle` 等安卓代码 | ✅ 触发 | ❌ 不触发 |
| `web/`（`index.html`、`sw.js`、图标等） | ❌ 不触发 | ✅ 触发 |
| `README.md`、其它 `*.md` | ❌ 不触发 | ❌ 不触发 |
| `_local/` 本地脚本 | ❌ 不触发 | ❌ 不触发 |

说明文档 `notes.md` 位于仓库根目录，属于 `*.md`，**改它不会触发任何工作流**（两端直接读仓库 raw 文件）；`web/` 改动才需要部署，约 10 秒。

## 构建

无需本机 Android 环境，推送到 GitHub 后由 Actions 自动构建：

```bash
python _local/push.py "说明"
python _local/build.py <commit-sha>     # 等待构建并下载 APK 到项目根目录
python _local/release.py vX.Y.Z         # 发布到 Releases
```

本地构建（需 JDK 17 + Android SDK 35）：

```bash
./gradlew assembleRelease
# 产物：app/build/outputs/apk/release/app-release.apk
```

## 版本记录

| 版本 | 内容 |
| --- | --- |
| v1.0.0 | 慧生活淋浴 + 常用设备，修登录签名，无广告 |
| v1.0.1 | 修 Android 14+ 广播注册导致的启动闪退，加崩溃日志 |
| v1.1.0 | 加扫一扫；设备类型扩展到淋浴 / 洗烘 / 吹风 / 饮水 / 常用设备 |
| v1.2.0 | 加胖乖生活模块与底部导航；两模块默认支付方式改为支付宝且可配置；主题与界面微调 |
| v1.4.0 | 网页版上线（iPhone 免侧载）、Token 登录、米白+云雾蓝主题、多出水口、凭证登录合一版本。含 1.3.x 全部改动：胖乖页签与设备类型管理、设备列表/SKU/sync 数组解析修复、解锁成功提示、状态角标、隐私开关、检查更新代理提示、复制 Token（CK）、使用说明、验证码次数提醒、登录/退出刷新修复等 |
| v1.5.0 | 修复胖乖选完出水口后界面无响应（busy 未复位导致后续操作被静默丢弃）；胖乖出水口支持「立即接水 / 延迟接水」（分:秒可改，默认 30 秒）；设置页加「软件日志」（可开关，最近 100 条，可复制）；慧生活设备卡改为胖乖同款状态角标（● 空闲/使用中）；网页版同步修复点击无响应、状态角标样式 |
| v1.5.1 | 设置加「模块设置」：可调整慧生活/胖乖生活顺序与是否显示（网页版同步）；使用说明改为在线读取仓库 notes.md，改说明无需发版；胖乖支付可关闭积分抵扣，并说明云闪付等自定义通道；修复网页版刷新报 `reading 'phone'` |
| v1.5.2 | 模块设置改为「按住 ⠿ 拖动排序」，勾选框只保留模块名（去掉“显示”与“点击切换”）；使用说明改为直接读仓库根目录 `notes.md`（`raw.githubusercontent.com` 主源 + jsDelivr 备用），改说明不再触发构建或 Pages 部署 |
| v1.5.3 | 使用说明备用源改为 `gcore.jsdelivr.net`（`cdn.jsdelivr.net` 在部分网络被劫持为 301 跳回 raw，等于失效） |
| v1.5.4 | 修复安卓「模块设置」拖动无响应（外层滚动容器抢手势，已去掉 ScrollView 并禁止祖先截获）；胖乖支付方式文案补「小票」标注；使用说明的 method 说明精简；推送脚本支持删除远程多余文件（此前 `web/notes.md` 一直残留） |

> 每次发布新版本时，请同步更新本 README 的版本记录与功能说明。
