# 淋浴助手 · ShowerLite

慧生活798 的**精简无广告**第三方客户端：只保留「淋浴」和「常用设备」，不含积分任务、广告、充值入口。

> 非官方项目，仅供个人学习交流。请只使用本人有权访问的账号和设备。

## 功能

- 手机号 + 图形验证码 + 短信验证码登录（凭证用 Android Keystore 加密保存在本机）
- 首页两个页签：**淋浴**（仅淋浴设备）、**常用设备**（账号收藏的全部设备）
- 一键开始 / 停止淋浴；优先钱袋支付，失败自动切换支付宝免密
- 状态轮询，自动识别设备结束
- 添加设备（手动输入编号）、改名、置顶、删除本地快捷入口
- 钱包余额显示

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
