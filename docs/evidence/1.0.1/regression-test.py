"""ApiBalance 1.0.1 本地 mock 回归脚本。

前提：已安装 app/build/outputs/apk/debug/app-debug.apk，已执行
`adb reverse tcp:8787 tcp:8787`，并让 ADB 位于 PATH（或设置 ADB 环境变量）。
脚本会临时启动 127.0.0.1:8787 的 mock 服务，并清除 debug 应用数据。
"""

import json
import os
import re
import subprocess
import shutil
import threading
import time
import xml.etree.ElementTree as ET
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

ADB = os.environ.get("ADB") or shutil.which("adb") or "adb"
SERIAL = os.environ.get("ANDROID_SERIAL", "127.0.0.1:16384")
PKG = "com.apibalance.app.debug"
ACTIVITY = PKG + "/com.apibalance.app.MainActivity"
STATE = {"mode": "status_401"}
REQUESTS = []


def balance(total="88.88", granted="8.88", topped="80.00", currency="CNY", available=True):
    return {
        "is_available": available,
        "balance_infos": [{
            "currency": currency,
            "total_balance": total,
            "granted_balance": granted,
            "topped_up_balance": topped,
        }],
    }


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, *args):
        pass

    def do_GET(self):
        mode = STATE["mode"]
        REQUESTS.append(mode)
        status = 200
        if mode == "status_401":
            status, obj = 401, {"error": {"message": "Authentication Fails"}}
        elif mode == "ok_cny":
            obj = balance()
        elif mode == "ok_boundary":
            obj = balance("123456789012345678901234.123456789012", "0", "0")
        elif mode == "ok_32_entries":
            obj = {"is_available": True, "balance_infos": [
                {"currency": "USD", "total_balance": "1.00", "granted_balance": "0.00", "topped_up_balance": "1.00"}
                for _ in range(32)
            ]}
        elif mode == "exp_intmax":
            obj = balance("1e2147483647")
        elif mode == "exp_big":
            obj = balance("1e1000000")
        elif mode == "currency_long":
            obj = balance(currency="A" * 100000)
        elif mode == "currency_symbol":
            obj = balance(currency="CN¥")
        elif mode == "too_many":
            obj = {"is_available": True, "balance_infos": [balance("1.00")["balance_infos"][0] for _ in range(33)]}
        elif mode == "negative":
            obj = balance("-1.00", "-0.50", "-0.50")
        elif mode == "huge_digits":
            obj = balance("1" + "0" * 100000)
        elif mode == "frac13":
            obj = balance("1.1234567890123")
        elif mode == "digits25":
            obj = balance("1" * 25)
        else:
            status, obj = 500, {"error": "unknown mode"}
        body = json.dumps(obj, ensure_ascii=False).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Connection", "close")
        self.end_headers()
        self.wfile.write(body)


def adb(*args, timeout=30, text=True):
    p = subprocess.run([ADB, "-s", SERIAL, *args], capture_output=True, timeout=timeout)
    if text:
        return p.stdout.decode("utf-8", "replace"), p.stderr.decode("utf-8", "replace"), p.returncode
    return p.stdout, p.stderr, p.returncode


def shell(cmd, timeout=30):
    return adb("shell", cmd, timeout=timeout)


def ui(retries=5):
    last = ""
    for _ in range(retries):
        out, err, rc = shell("uiautomator dump /sdcard/fix_ui.xml")
        last = out + err
        if "dumped" in out.lower():
            xml, err2, rc2 = adb("exec-out", "cat", "/sdcard/fix_ui.xml")
            return ET.fromstring(xml)
        time.sleep(0.4)
    raise RuntimeError("ui dump failed: " + last)


def node(root, rid=None, text=None):
    for n in root.iter("node"):
        if rid and (n.get("resource-id") or "").endswith("/" + rid):
            return n
        if text is not None and n.get("text") == text:
            return n
    return None


def center(n):
    m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", n.get("bounds"))
    x1, y1, x2, y2 = map(int, m.groups())
    return (x1 + x2) // 2, (y1 + y2) // 2


def tap_rid(rid):
    root = ui()
    n = node(root, rid=rid)
    if n is None:
        raise RuntimeError("missing " + rid)
    x, y = center(n)
    shell(f"input tap {x} {y}")


def state():
    root = ui()
    out = {}
    for name in ("tvStatus", "tvAmount", "tvDetail", "tvUpdated", "btnRefresh", "btnSave", "btnClear", "etKey"):
        n = node(root, rid=name)
        out[name] = None if n is None else {"text": n.get("text"), "enabled": n.get("enabled")}
    return out


def show(label):
    s = state()
    txt = {k: (v["text"] if v else None) for k, v in s.items()}
    print(f"[{label}] {json.dumps(txt, ensure_ascii=False)}", flush=True)
    return s


def prefs():
    out = {}
    for name in ("balance_state.xml", "secure_credentials.xml"):
        x, _, _ = shell(f"cat /data/data/{PKG}/shared_prefs/{name} 2>/dev/null")
        out[name] = x
    return out


def start():
    return shell(f"am start -W -n {ACTIVITY}")


def main():
    server = ThreadingHTTPServer(("127.0.0.1", 8787), Handler)
    threading.Thread(target=server.serve_forever, daemon=True).start()
    try:
        shell(f"am force-stop {PKG}")
        shell(f"pm clear {PKG}")
        main_pid = None
        STATE["mode"] = "status_401"
        start()
        time.sleep(1.0)
        show("fresh")

        # enter fake key and save (401)
        tap_rid("etKey")
        time.sleep(0.3)
        shell("input text sk-test-valid-123456")
        time.sleep(0.3)
        tap_rid("btnSave")
        time.sleep(1.2)
        s401 = show("saved-with-401")
        main_pid = shell(f"pidof {PKG}")[0].strip()
        assert main_pid and "invalid" not in s401["tvDetail"]["text"]
        assert "API 密钥无效" in s401["tvDetail"]["text"]

        # normal success
        STATE["mode"] = "ok_cny"
        tap_rid("btnRefresh")
        time.sleep(1.2)
        s_ok = show("ok-after-fix")
        assert s_ok["tvStatus"]["text"] == "可调用"
        assert s_ok["tvAmount"]["text"] == "¥ 88.88"
        assert s_ok["tvDetail"]["text"] == "充值 ¥ 80.00   ·   赠送 ¥ 8.88"

        p = prefs()
        print("PREF_AFTER_SUCCESS:", {k: len(v) for k, v in p.items()},
              "balance_has_plain_amount=", "88.88" in p["balance_state.xml"],
              "balance_has_plain_json=", "balance_infos" in p["balance_state.xml"],
              "secret_has_plain_key=", "sk-test-valid-123456" in p["secure_credentials.xml"],
              "cache_has_salt=", "cache_salt" in p["balance_state.xml"], flush=True)
        assert "88.88" not in p["balance_state.xml"]
        assert "balance_infos" not in p["balance_state.xml"]
        assert "sk-test-valid-123456" not in p["secure_credentials.xml"]
        assert "cache_salt" in p["balance_state.xml"]
        good_cache = p["balance_state.xml"]

        # failed refresh must mark the cached result as stale
        STATE["mode"] = "status_401"
        tap_rid("btnRefresh")
        time.sleep(1.2)
        s_stale = show("401-after-success")
        assert s_stale["tvStatus"]["text"] == "上次结果"
        assert s_stale["tvAmount"]["text"] == "¥ 88.88"
        assert "已保留上次查询结果" in s_stale["tvDetail"]["text"]

        attacks = ["exp_intmax", "exp_big", "currency_long", "currency_symbol",
                   "too_many", "negative", "huge_digits", "frac13", "digits25"]
        for mode in attacks:
            STATE["mode"] = mode
            t0 = time.time()
            tap_rid("btnRefresh")
            time.sleep(1.1)
            s = show("attack-" + mode)
            elapsed = time.time() - t0
            pid = shell(f"pidof {PKG}")[0].strip()
            assert pid and pid == main_pid, (mode, "process died")
            assert s["tvDetail"]["text"].startswith("服务返回的数据无法识别"), (mode, s["tvDetail"]["text"])
            assert s["btnRefresh"]["enabled"] == "true", (mode, "button still disabled")
            assert s["tvAmount"]["text"] == "¥ 88.88", (mode, s["tvAmount"]["text"])
            print(f"  {mode}: alive=True elapsed_for_tap_plus_dump={elapsed:.1f}s", flush=True)

        # valid boundary values still render
        for mode, expected in [("ok_boundary", "¥ 123456789012345678901234.12"), ("ok_32_entries", "$ 1.00")]:
            STATE["mode"] = mode
            tap_rid("btnRefresh")
            time.sleep(1.4)
            s = show(mode)
            assert s["tvStatus"]["text"] == "可调用"
            assert s["tvAmount"]["text"] == expected, (mode, s["tvAmount"]["text"])
            assert shell(f"pidof {PKG}")[0].strip() == main_pid

        # back to the stable successful result
        STATE["mode"] = "ok_cny"
        tap_rid("btnRefresh")
        time.sleep(1.2)
        s_back = show("recovered-after-attacks")
        assert s_back["tvStatus"]["text"] == "可调用"

        # cold start restores encrypted cache; then the automatic 401 refresh marks it stale
        STATE["mode"] = "status_401"
        shell(f"am force-stop {PKG}")
        start()
        time.sleep(1.5)
        s_restart = show("cold-start-with-encrypted-cache")
        assert s_restart["tvAmount"]["text"] == "¥ 88.88"
        assert s_restart["tvStatus"]["text"] == "上次结果"
        assert s_restart["tvDetail"]["text"].startswith("API 密钥无效")

        # final prefs check after restart
        p2 = prefs()
        print("PREF_AFTER_RESTART:", {k: len(v) for k, v in p2.items()},
              "balance_has_plain_amount=", "88.88" in p2["balance_state.xml"],
              "balance_has_plain_json=", "balance_infos" in p2["balance_state.xml"], flush=True)
        assert "88.88" not in p2["balance_state.xml"]
        assert "balance_infos" not in p2["balance_state.xml"]
        print("RESULT: ALL REGRESSION ASSERTIONS PASSED", flush=True)
    finally:
        server.shutdown()


if __name__ == "__main__":
    main()
