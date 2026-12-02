# 校园生活 · ShowerLite

慧生活798 + 胖乖生活 的**精简无广告**第三方客户端。底部两个模块独立登录、独立运行：
- **慧生活**：淋浴/洗烘/吹风/饮水/常用设备、扫一扫
- **胖乖生活**：饮水、扫一扫、最近设备
不含积分任务、广告、充值入口。默认支付方式均为支付宝，可在各自「更多 → 支付方式」中修改。

> 非官方项目，仅供个人学习交流。请只使用本人有权访问的账号和设备。

## 免责声明

> **使用范围**：本项目仅限 **XXX**（请替换为实际使用者姓名/账号）本人学习、研究与非商业用途使用，不得对外分发、转售，或用于任何商业场景。

1. 本项目为非官方第三方实现，与慧生活798、胖乖生活（qiekj）服务提供方、学校及相关运营方**无任何关联**，未获得任何授权或背书。
2. 本项目仅供学习者交流研究使用，请仅使用本人有权访问的账号与设备，并遵守相关服务协议与当地法律法规。
3. 项目按「现状」提供，不保证功能完整、持续可用或适配服务端后续变更。服务端接口调整、风控或限流均可能导致本项目失效。
4. 使用本项目产生的账号异常、积分变动、资金损失、设备停机及其他任何后果，均由使用者**自行承担**，作者不承担任何责任。
5. 本项目不收集、上传或共享你的账号、手机号、设备编号等个人信息；登录凭证仅加密保存在你自己的设备上。
6. 请勿将本项目用于绕过官方限制、批量操作或任何违反服务条款的行为。如服务方提出异议，请立即停止使用。

## 功能

- 手机号 + 图形验证码 + 短信验证码登录（凭证用 Android Keystore 加密保存在本机）
- 首页五个页签：**淋浴 / 洗烘 / 吹风 / 饮水 / 常用设备**（全部收藏）
- 支持扫一扫添加设备（解析官方二维码，必要时经 `/qr/use` 换取设备编号）
- 一键开始 / 停止设备；洗烘/吹风等有模式的设备启动前可选模式/通道
- 默认支付宝免密支付，可在「更多 → 支付方式」切换为校园钱包；首选失败自动尝试另一种
- 状态轮询，自动识别设备结束
- 手动输入编号、改名、设置设备类型、置顶、删除本地快捷入口
- 钱包余额显示
- 崩溃自动记录：若启动异常，下次打开会显示日志弹窗，可一键复制排查（v1.0.1+）
- 外观主题：亮色 / 暗色 / 跟随系统，在「更多 → 外观主题」切换；默认柔和浅灰背景，不刺眼

## 为什么旧客户端提示「请升级最新版APP」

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

设备接口 `/dev/start`、`/dev/end`、`/ui/app/*` **不需要签名**，只需 `Authorization`。
启动参数：`/dev/start?did=<id>&upgrade=true&ptype=91&rcp=false&cnt=1&args=`，失败后 `ptype=21` 重试。

参考来源：
- [nocookies111/life-798](https://github.com/nocookies111/life-798) issue #32
- [YechoY/Ncepu-Assistant 协议文档](https://github.com/YechoY/Ncepu-Assistant/blob/main/docs/huish-login-sign.md)
- [esn-idiotzzz/WaterLite](https://github.com/esn-idiotzzz/WaterLite) 1.3.2（登录签名与支付回退）
- [NotUNperson/ilife798](https://github.com/NotUNperson/ilife798)（淋浴设备类型 dtype=6、启动流程）

## 构建

无需本机 Android 环境，推送到 GitHub 后由 Actions 自动构建：

```bash
python _local/push.py
# 等 Actions 完成后下载 app-release.apk
```

本地构建（需 JDK 17 + Android SDK 35）：

```bash
./gradlew assembleRelease
# 产物：app/build/outputs/apk/release/app-release.apk
```

## 许可

协议实现参考 GPL-3.0 项目 NcepuJw / WaterLite 与 MIT 项目 life-798 / ilife798。
