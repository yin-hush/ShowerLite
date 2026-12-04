# 校园生活 · ShowerLite

慧生活798 + 胖乖生活的**精简无广告**第三方客户端。底部两个模块 + 设置，各自独立登录、独立运行。

| 模块 | 服务方 | 能做什么 |
| --- | --- | --- |
| **慧生活** | 慧生活798（i.ilife798.com） | 淋浴 / 洗烘 / 吹风 / 饮水 / 常用设备，扫码或手输编号添加 |
| **胖乖生活** | 胖乖生活（userapi.qiekj.com） | 洗烘 / 饮水 / 淋浴 / 吹风 / 常用设备，扫码添加，立即或延迟接水 |

不含广告、积分任务和充值入口。两个模块默认支付宝免密，可在各自「更多 → 支付方式」修改。

> 非官方项目，仅限个人学习研究，请只使用本人有权访问的账号与设备。

## 功能

- **慧生活**：短信登录 / 凭证登录；五个页签按官方 `dtype` 自动分类（淋浴 6、洗烘 10、吹风 20、饮水 8、水表 5）；洗烘、吹风启动前可选模式；设备状态自动轮询，在别处关闭后本页同步。
- **胖乖生活**：短信登录 / 凭证登录；五个页签 + 常用设备（最近使用）；出水口可选「立即接水 / 延迟接水」（默认 30 秒可改）；走完整下单流程（SKU → IMEI → 后付通道 → 解锁 → 轮询 → 订单）。
- **设置**：外观主题（亮色 / 暗色 / 跟随系统）、模块设置（拖动排序、是否显示）、软件日志（最近 100 条，可复制）、使用说明（在线更新）、检查更新、关于。

## 协议要点

**慧生活**：`/acc/login` 需要签名。缺 `sign` 返回「请升级最新版应用」，签名错返回「验签失败」——都是伪装文案。

```
sign = md5("authCode=" + 短信码 + "&un=" + 手机号 + AbCdEfGhIjKlMnOpQrStUvWxYz12345)
```

设备接口 `/dev/start`、`/dev/end`、`/ui/app/*` 只认 `Authorization`，不需要签名。

服务端会在短信码校验环节识别官方客户端，浏览器无法伪装 User-Agent，因此网页版慧生活不能用短信登录，需用 App 复制的 Token（业务接口只认 Token）。

**胖乖生活**：表单 POST，token 放 header，无签名。

```
common/sms/sendCode   发送验证码     goods/water/unlock      解锁出水（下单）
user/reg              登录返回 token  goods/water/sync        出水状态
user/balance          余额           order/afterPay/creating 创建后付订单
goods/latestUsed      最近设备        goods/normal/skus       查询 SKU
```

`unlock` 的 `method` 支付通道：

| method | 渠道 |
| --- | --- |
| `2` | 钱包余额 |
| `13` | 支付宝 |
| `15` | 支付宝免密小票（默认） |
| `32` | 微信 |
| `53` | 云闪付 |

未开通的渠道不会报错，而是返回 `code=0` + `data` 空串 + `data.payTypeList`（该机器真正可用的 method）。除支付宝小票外均未验证，可能无法使用。`promotionType: 8` 是积分抵扣，不是支付渠道。

## 网页版（iPhone / iPad 免安装）

访问 <https://yin-hush.github.io/ShowerLite/>，Safari「分享 → 添加到主屏幕」即可全屏运行；也可把 `web/index.html` 存进「文件」用 Safari 打开，完全离线。功能与 App 基本一致。

- 慧生活：先安卓版登录 →「更多 → 复制 Token（CK）」→ 网页版「用 Token 登录」
- 胖乖生活：网页短信登录正常，也支持 Token 登录；「更多」里可复制 Token，出水口支持「立即接水 / 延迟接水」
- 退出登录会清除本机 localStorage 里的 Token；扫码依赖摄像头权限，`file://` 下可用「手动输入编号」代替

使用说明放在仓库根目录 `notes.md`，App 与网页打开「使用说明」时在线读取，改它不需要发版。

## 命令行登录工具（无 GUI）

`web/ilife_login.py` 用来在没有 App 的电脑上走完慧生活短信登录、取出 Token。刻意做成**分步命令**，方便让 AI 读图形验证码、你确认后再继续：

```bash
python ilife_login.py captcha --phone 13800000000   # 取图形验证码，输出图片路径
python ilife_login.py sms --code 98119              # 提交图形码，服务端下发短信
python ilife_login.py login --sms 123456            # 登录并打印 TOKEN
python ilife_login.py check                         # 校验 TOKEN 是否仍有效
```

原理与 App 相同：把 `User-Agent` 等请求头伪造成官方安卓客户端（`Android_ilife798_3.1.9`）并复用签名算法。浏览器改不了 UA，所以网页版只能靠 Token 登录，而脚本可以。

运行产生的状态与 Token 存在 `~/.ilife_login/`（不进项目目录、不入库）。文件头部有「给 AI 的操作手册」，也可 `python ilife_login.py guide` 打印。

在线取用（可直接喂给 AI）：<https://raw.githubusercontent.com/yin-hush/ShowerLite/main/web/ilife_login.py>

## 构建

推送到 GitHub 由 Actions 自动构建：`app/` 改动构建 APK（`android.yml`），`web/` 改动部署 Pages（`pages.yml`），纯文档改动不触发任何工作流。构建产物不入库（`ShowerLite-release.apk` 由脚本忽略），避免"下载了新 APK → 又触发一次构建"。

```bash
python _local/push.py "说明"
python _local/build.py <commit-sha>   # 等待构建
python _local/release.py vX.Y.Z       # 发布到 Releases
```

本地构建需 JDK 17 + Android SDK：`./gradlew assembleRelease`。

## 版本记录

| 版本 | 内容 |
| --- | --- |
| v1.0.0 | 慧生活淋浴 + 常用设备，修登录签名，无广告 |
| v1.2.0 | 加胖乖生活模块与底部导航，支付方式可配置 |
| v1.4.0 | 网页版上线（iPhone 免侧载）、凭证登录、米白+云雾蓝主题；含 1.3.x 全部改动：胖乖页签与设备类型管理、设备列表 / SKU / sync 数组解析修复、解锁提示、状态角标、隐私开关、复制 Token（CK）、使用说明、验证码次数提醒 |
| v1.5.0 | 修胖乖选完出水口后无响应（busy 未复位）；延迟接水；软件日志；慧生活状态角标统一 |
| v1.5.5 | 1.5.x 汇总：模块设置改为拖动排序并加「确定」生效（修拖动无响应与过灵敏）；使用说明改读仓库根目录 `notes.md`，改说明不再发版；胖乖支付方式文案精简并标注小票；推送脚本支持删除远程多余文件 |
| v1.5.6 | 使用说明：三源读取（raw / jsDelivr / gh-proxy）+ 启动静默预取 + 时间戳绕缓存，失败时明确提示并显示上次保存时间，安卓弹窗加「刷新」；**内置兜底说明改为构建/部署时从 notes.md 生成**，离线首开也是最新；网页版补齐胖乖延迟接水、慧生活/胖乖「复制凭证」；构建产物 APK 不再入库 |
| v1.5.7 | 修复「说明显示已是最新但其实是旧内容」：按正文「更新于」日期挑选最新源（jsDelivr 会长时间缓存旧版，现在排到最后且不再误判成功）；状态行显示实际说明日期；撤掉部署时把 notes.md 内联进 HTML 的做法（曾经把换行写坏导致网页白屏）；改 notes.md 不触发任何工作流 |
| v1.5.8 | 修复胖乖生活设备卡不显示状态：`goods/latestUsed` 只返回名称与编号，状态改由 `goods/water/sync` 的 `workStatus` 逐台查询（2/20=使用中，0/1/10 与空数据=空闲），20 秒节流；网页版同步补齐 |

## 免责声明

仅限个人学习、研究与非商业用途，请勿分发、转售或用于商业场景。本项目为非官方实现，与慧生活798、胖乖生活服务方及学校运营方无任何关联；使用产生的账号异常、资金损失等后果由使用者自行承担。本项目不收集上传账号信息，凭证只保存在本机；如服务方提出异议请立即停止使用。
