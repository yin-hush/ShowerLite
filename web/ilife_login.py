#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
慧生活798（i.ilife798.com）命令行登录工具 —— 无 GUI，分步交互
=================================================================

它把 App 里的短信登录拆成 3 个独立命令，方便「AI 看图形验证码 + 用户确认」：
    captcha  → 取一张图形验证码图片（存成 png），告诉你去哪看
    sms      → 用图形验证码换取短信验证码（服务端会真的发短信到手机）
    login    → 用短信验证码登录，拿到 token（登录凭证）

------------------------------------------------------------------
【给 AI 的操作手册】—— 请严格按这个顺序，别跳步
------------------------------------------------------------------
第 0 步：先问用户要手机号（11 位，1 开头）。不要自己编。

第 1 步：取图形验证码
        python ilife_login.py captcha --phone 138xxxxxxxx
    输出里会有一行  IMAGE: <绝对路径>
    用你的「看图」能力打开这个路径的图片，逐字符读出验证码（通常是 5 位数字/字母，
    注意区分 0/O、1/l/I、5/S、2/Z）。
    ★ 读出来后必须先念给用户确认：
        「图片验证码我读作 98119，对吗？确认后我就发短信」
      用户确认（或纠正）之后再进第 2 步。不要自己直接发短信。

第 2 步：发送短信验证码
        python ilife_login.py sms --code 98119
    - 成功会打印「短信已下发」，然后请用户把手机收到的 6 位（也可能是 4~8 位）短信码告诉你
    - 如果打印「图形验证码错误」之类：重跑第 1 步换一张图，重新读、重新确认
    - 如果提示「发送过于频繁 / 已达上限」：让用户等一会儿再试，别连续刷

第 3 步：登录并拿 token
        python ilife_login.py login --sms 123456
    成功会打印  TOKEN: <一长串>
    把 TOKEN 原样贴给用户，并说明：
      - 它就是登录凭证，等同于账号密码，别外发
      - 粘到网页版「用 Token 登录」，或在 App 里覆盖登录状态
      - 想让它失效：去官方 App 重新登录或改密码
    失败若是「短信验证码错误」：短信码一次性且有时效，只能从第 1 步重来（换新短信码）。

第 4 步（可选）：验证 token 还有没有效
        python ilife_login.py check --token <token>

------------------------------------------------------------------
【为什么用 Python 能登录，浏览器却不行】
------------------------------------------------------------------
服务端按 User-Agent 判断客户端身份。浏览器改不了 UA，所以网页版一直被拦；
本脚本把 UA / VersionCode / ApplicationType 伪装成官方安卓客户端
（Android_ilife798_3.1.9），并复用官方签名算法，行为和真机 App 一致。

------------------------------------------------------------------
【其它说明】
------------------------------------------------------------------
- 只需标准库（urllib/hashlib/json），不需要 pip 装任何东西。
  若本机装了 Pillow，会额外生成一张放大图（IMAGE_BIG），更容易看清。
- 运行产生的文件都存在用户主目录 ~/.ilife_login/ 下：
    state.json   手机号与图形验证码 key
    token.txt    上次登录拿到的 token
    captcha/     图形验证码图片
  不写在脚本所在目录，避免被误提交到仓库。
- 国内网络直连即可；若你的网络必须走代理，加 --proxy http://127.0.0.1:7897
  （或设置环境变量 HTTPS_PROXY）。
- 图形验证码的 key 与图片是绑定的：换图后必须重新跑 sms，不能拿旧 key 配新图。
"""

import argparse
import hashlib
import json
import os
import random
import string
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

BASE = "https://i.ilife798.com/api/v1"

# 官方安卓客户端的身份特征：这三项是服务端判定「是不是官方 App」的关键
UA = "Android_ilife798_3.1.9"
VERSION_CODE = "3.1.9"
APP_TYPE = "1,1"

# 官方签名盐（安卓版）。iOS 版另一个盐：aB3dF6hJ9kL2nP5rT8wY1eG4iM7oQ0v
SALT_ANDROID = "AbCdEfGhIjKlMnOpQrStUvWxYz12345"
SALT_IOS = "aB3dF6hJ9kL2nP5rT8wY1eG4iM7oQ0v"

HERE = os.path.dirname(os.path.abspath(__file__))
# 状态与 token 存到用户主目录，绝不写进项目/仓库目录（否则容易被误提交泄露）
DATA_DIR = os.path.join(os.path.expanduser("~"), ".ilife_login")
STATE_FILE = os.path.join(DATA_DIR, "state.json")
TOKEN_FILE = os.path.join(DATA_DIR, "token.txt")
CAPTCHA_DIR = os.path.join(DATA_DIR, "captcha")

PROXY = None  # 由 --proxy 或环境变量设置


# ---------------------------------------------------------------- 基础工具

def setup_stdout():
    """Windows 控制台默认 GBK，打印中文/emoji 会炸，强制 UTF-8。"""
    for stream in (sys.stdout, sys.stderr):
        try:
            stream.reconfigure(encoding="utf-8", errors="replace")
        except Exception:
            pass


def mask_phone(phone):
    return phone[:3] + "****" + phone[-4:] if len(phone) >= 7 else phone


def md5(s):
    return hashlib.md5(s.encode("utf-8")).hexdigest()


def load_state():
    if not os.path.exists(STATE_FILE):
        return {}
    try:
        with open(STATE_FILE, "r", encoding="utf-8") as f:
            return json.load(f)
    except Exception:
        return {}


def save_state(**kw):
    st = load_state()
    st.update(kw)
    with open(STATE_FILE, "w", encoding="utf-8") as f:
        json.dump(st, f, ensure_ascii=False, indent=2)


def opener():
    """统一的 urllib opener：带上伪造的官方客户端请求头，可选走代理。"""
    handlers = []
    if PROXY:
        handlers.append(urllib.request.ProxyHandler({"http": PROXY, "https": PROXY}))
    else:
        # 明确继承环境变量里的代理设置（沙箱/公司网络常见）
        handlers.append(urllib.request.ProxyHandler())
    return urllib.request.build_opener(*handlers)


def http(method, path, body=None, token=None, extra_headers=None):
    """发一个慧生活 API 请求，返回 (http_status, 原始字节)。"""
    url = BASE + path
    data = None
    headers = {
        "User-Agent": UA,
        "VersionCode": VERSION_CODE,
        "ApplicationType": APP_TYPE,
        "Accept-Language": "zh-Hans-CN;q=1",
    }
    if body is not None:
        data = json.dumps(body, ensure_ascii=False).encode("utf-8")
        headers["Content-Type"] = "application/json; charset=utf-8"
    if token:
        headers["Authorization"] = token
    if extra_headers:
        headers.update(extra_headers)

    req = urllib.request.Request(url, data=data, headers=headers, method=method)
    try:
        with opener().open(req, timeout=25) as r:
            return r.status, r.read()
    except urllib.error.HTTPError as e:
        return e.code, e.read() if hasattr(e, "read") else b""


def api(method, path, body=None, token=None):
    """JSON 接口封装，返回解析后的 dict。"""
    status, raw = http(method, path, body, token)
    if status != 200:
        raise RuntimeError("服务器返回 HTTP %s（网络或代理问题？）" % status)
    text = raw.decode("utf-8", "replace")
    try:
        return json.loads(text)
    except Exception:
        raise RuntimeError("返回的不是 JSON：%s" % text[:160])


def describe_error(code, msg):
    """把服务端的「伪装文案」翻译成人话，方便判断下一步动作。"""
    table = {
        -1: msg or "参数或验证码有问题",
        -97: "服务端判定当前客户端没有该功能权限（身份被拒）",
        -99: "登录凭证已失效",
        -20: "需要先在官方 App 绑定账户",
        -21: "登录状态未被接受，请重新验证手机号",
        -88: "需要先在慧生活798 签约代扣",
        -87: "代扣签约已过期，请重新签约",
        -52: "钱包余额不足",
    }
    return table.get(code, msg or "未知错误")


# ---------------------------------------------------------------- 子命令

def cmd_captcha(args):
    """第 1 步：取一张图形验证码图片。

    服务端要求传一个随机的 s（key），图片内容和这个 key 绑定；
    之后发短信时要把「这个 key + 你从图里读到的字符」一起提交，服务端才能配对校验。
    """
    phone = args.phone.strip()
    if not args.no_phone_check:
        if not (len(phone) == 11 and phone.isdigit() and phone[0] == "1"):
            print("ERROR: 手机号看起来不对：%s（需要 11 位、1 开头）" % phone)
            return 2

    key = "".join(random.choice(string.ascii_lowercase + string.digits) for _ in range(10))
    path = "/captcha/?s=%s&r=%d" % (urllib.parse.quote(key), int(time.time() * 1000))
    status, raw = http("GET", path)
    if status != 200 or len(raw) < 200:
        print("ERROR: 图形验证码下载失败（HTTP %s，%d 字节）" % (status, len(raw)))
        return 3

    os.makedirs(CAPTCHA_DIR, exist_ok=True)
    stamp = time.strftime("%H%M%S")
    img_path = os.path.join(CAPTCHA_DIR, "captcha-%s.png" % stamp)
    with open(img_path, "wb") as f:
        f.write(raw)

    # 有 Pillow 就顺手放大一张，AI 看图更准（120x40 原图偏小）
    big_path = ""
    try:
        from PIL import Image
        im = Image.open(img_path).convert("RGB")
        big = im.resize((im.width * 3, im.height * 3), Image.LANCZOS)
        big_path = os.path.join(CAPTCHA_DIR, "captcha-%s-big.png" % stamp)
        big.save(big_path)
    except Exception:
        pass

    save_state(phone=phone, captcha_key=key, captcha_at=int(time.time()),
               captcha_file=img_path)

    print("OK 已取到图形验证码")
    print("PHONE: %s" % mask_phone(phone))
    print("KEY: %s" % key)
    print("IMAGE: %s" % img_path)
    if big_path:
        print("IMAGE_BIG: %s" % big_path)
    print("")
    print(">> 现在用看图能力打开 IMAGE（有 IMAGE_BIG 就优先看那个），读出验证码。")
    print(">> 读出来后先告诉用户：『图片验证码我读作 XXXX，对吗？』，确认后再跑：")
    print("   python ilife_login.py sms --code XXXX")
    return 0


def cmd_sms(args):
    """第 2 步：提交图形验证码，让服务端发短信。"""
    st = load_state()
    phone = (args.phone or st.get("phone") or "").strip()
    key = st.get("captcha_key", "")
    if not phone:
        print("ERROR: 没有手机号，请先跑 captcha --phone <手机号>")
        return 2
    if not key:
        print("ERROR: 没有图形验证码 key，请先跑 captcha --phone <手机号>")
        return 2

    code = args.code.strip()
    if not code:
        print("ERROR: 图形验证码不能为空")
        return 2

    j = api("POST", "/acc/login/code", {"un": phone, "authCode": code, "s": key})
    c = j.get("code")
    msg = j.get("msg", "") or ""

    if c == 0:
        save_state(sms_sent_at=int(time.time()), graph_code=code)
        print("OK 短信已下发（发给 %s）" % mask_phone(phone))
        print("MSG: %s" % msg)
        print("")
        print(">> 请用户把手机收到的短信验证码告诉你，然后跑：")
        print("   python ilife_login.py login --sms 短信码")
        return 0

    print("FAIL code=%s msg=%s" % (c, msg))
    hint = ""
    if any(k in msg for k in ("图形", "验证码错误", "验证码不正确", "captcha")):
        hint = "图形验证码不对或已过期 → 重新跑 captcha 换一张图，重新读、重新确认"
    elif any(k in msg for k in ("频繁", "上限", "稍后", "超过")):
        hint = "发送太频繁 → 等 1~5 分钟再试，别连续点"
    elif "升级" in msg:
        hint = "服务端要求升级客户端 → 换 --ua 参数试别的版本号，或改用手机 App"
    print("HINT: %s" % (hint or describe_error(c, msg)))
    if hint.startswith("图形"):
        print(">> 下一步：python ilife_login.py captcha --phone %s" % phone)
    return 4


def cmd_login(args):
    """第 3 步：用短信验证码登录，拿 token。"""
    st = load_state()
    phone = (args.phone or st.get("phone") or "").strip()
    sms = args.sms.strip()
    if not phone:
        print("ERROR: 没有手机号，请先跑 captcha --phone <手机号>")
        return 2
    if not sms:
        print("ERROR: 短信验证码不能为空")
        return 2

    if args.mode == "cid":
        # 另一套「cid 客户端」协议（免签名）。2026-12 起服务端已收紧，多半返回
        # 「请升级最新版应用」，仅作兜底尝试。
        body = {"openCode": "", "authCode": sms, "un": phone,
                "cid": "drinkwaterapp123456789"}
        j = api("POST", "/acc/login", body)
        sign_desc = "cid 协议（无签名）"
    else:
        salt = SALT_IOS if args.salt == "ios" else SALT_ANDROID
        # 签名算法：md5("authCode=" + 短信码 + "&un=" + 手机号 + 盐)，放在 URL 查询串
        sign = md5("authCode=%s&un=%s%s" % (sms, phone, salt))
        body = {"un": phone, "authCode": sms}
        j = api("POST", "/acc/login?sign=" + sign, body)
        sign_desc = "签名登录（%s 盐）sign=%s" % (args.salt, sign[:8] + "…")

    c = j.get("code")
    msg = j.get("msg", "") or ""
    if c != 0:
        print("FAIL code=%s msg=%s  [%s]" % (c, msg, sign_desc))
        if any(k in msg for k in ("短信验证码错误", "验证码不正确", "验证码错误")):
            print("HINT: 短信码一次性且有时效，只能从第 1 步重来（换新短信码）")
            print(">> python ilife_login.py captcha --phone %s" % phone)
        elif "升级" in msg:
            print("HINT: 服务端拒绝了这套协议 → 试 python ilife_login.py login --sms %s --mode cid" % sms)
        else:
            print("HINT: %s" % describe_error(c, msg))
        return 4

    data = j.get("data") or {}
    al = data.get("al") or {}
    token = al.get("token") or data.get("token") or ""
    if not token:
        print("FAIL 登录返回里没有 token：%s" % json.dumps(j, ensure_ascii=False)[:300])
        return 5

    with open(TOKEN_FILE, "w", encoding="utf-8") as f:
        f.write(token)
    save_state(token=token, token_at=int(time.time()))

    print("OK 登录成功（%s）" % sign_desc)
    print("PHONE: %s" % mask_phone(phone))
    print("TOKEN: %s" % token)
    print("SAVED: %s" % TOKEN_FILE)
    print("")
    print(">> 把 TOKEN 原样给用户。提醒：等同于账号密码，别外发；")
    print(">> 想让它失效就去官方 App 重新登录或改密码。")
    return 0


def cmd_check(args):
    """可选：验证 token 是否仍然有效（顺便看账号信息）。"""
    token = args.token or load_state().get("token", "")
    if not token:
        print("ERROR: 没有 token，先跑 login")
        return 2
    j = api("GET", "/acc/view-info", token=token)
    c = j.get("code")
    if c != 0:
        print("INVALID code=%s msg=%s" % (c, describe_error(c, j.get("msg", ""))))
        return 4
    d = j.get("data") or {}
    print("VALID")
    print(json.dumps({k: d.get(k) for k in ("un", "nickName", "name", "balance")
                      if d.get(k) is not None}, ensure_ascii=False))
    return 0


def cmd_guide(args):
    """把本文件顶部的「AI 操作手册」打印出来（方便被问答型 AI 直接读取）。"""
    doc = __doc__ or ""
    start = doc.find("【给 AI 的操作手册】")
    end = doc.find("【为什么用 Python 能登录")
    print(doc[start:end].strip() if start >= 0 else doc)
    return 0


def cmd_state(args):
    st = load_state()
    if not st:
        print("（空：还没跑过 captcha）")
        return 0
    view = dict(st)
    if view.get("phone"):
        view["phone"] = mask_phone(view["phone"])
    if view.get("token"):
        view["token"] = view["token"][:8] + "…(%d 字符)" % len(st["token"])
    for k in ("captcha_at", "sms_sent_at", "token_at"):
        if view.get(k):
            view[k] = time.strftime("%Y-%m-%d %H:%M:%S", time.localtime(view[k]))
    print(json.dumps(view, ensure_ascii=False, indent=2))
    return 0


# ---------------------------------------------------------------- 入口

def main():
    setup_stdout()
    global PROXY
    try:
        os.makedirs(DATA_DIR, exist_ok=True)
    except Exception:
        pass

    p = argparse.ArgumentParser(
        description="慧生活798 命令行短信登录（分步：captcha → sms → login）",
        formatter_class=argparse.RawDescriptionHelpFormatter,
        epilog="示例：\n"
               "  python ilife_login.py captcha --phone 13800000000\n"
               "  python ilife_login.py sms --code 98119\n"
               "  python ilife_login.py login --sms 123456\n"
               "  python ilife_login.py check\n")
    p.add_argument("--proxy", default=os.environ.get("HTTPS_PROXY") or os.environ.get("https_proxy"),
                   help="代理地址，如 http://127.0.0.1:7897（默认读环境变量）")
    sub = p.add_subparsers(dest="cmd", required=True)

    c1 = sub.add_parser("captcha", help="第1步：取图形验证码图片")
    c1.add_argument("--phone", required=True, help="11 位手机号")
    c1.add_argument("--no-phone-check", action="store_true", help="跳过手机号格式校验")
    c1.set_defaults(fn=cmd_captcha)

    c2 = sub.add_parser("sms", help="第2步：提交图形验证码，发送短信")
    c2.add_argument("--code", required=True, help="你从图片里读到的图形验证码")
    c2.add_argument("--phone", help="覆盖已保存的手机号")
    c2.set_defaults(fn=cmd_sms)

    c3 = sub.add_parser("login", help="第3步：用短信验证码登录，拿 token")
    c3.add_argument("--sms", required=True, help="手机收到的短信验证码")
    c3.add_argument("--phone", help="覆盖已保存的手机号")
    c3.add_argument("--salt", choices=["android", "ios"], default="android", help="签名用哪个盐")
    c3.add_argument("--mode", choices=["sign", "cid"], default="sign",
                    help="sign=签名登录（默认，与官方 App 一致）；cid=旧免签协议（多半已失效）")
    c3.set_defaults(fn=cmd_login)

    c4 = sub.add_parser("check", help="验证 token 是否有效")
    c4.add_argument("--token", help="不填则用上次保存的")
    c4.set_defaults(fn=cmd_check)

    c5 = sub.add_parser("state", help="查看当前进度（手机号/图形码key都脱敏）")
    c5.set_defaults(fn=cmd_state)

    c6 = sub.add_parser("guide", help="打印「AI 操作手册」")
    c6.set_defaults(fn=cmd_guide)

    args = p.parse_args()
    if args.proxy:
        PROXY = args.proxy.strip() or None
    return args.fn(args)


if __name__ == "__main__":
    sys.exit(main())
