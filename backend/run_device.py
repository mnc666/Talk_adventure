"""Run the debug build on one authorized USB device without writing model credentials."""
import argparse
import getpass
from http.client import HTTPConnection, HTTPException
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import time

import server


ROOT = Path(__file__).resolve().parents[1]
APK = ROOT / "englishwei/build/outputs/apk/debug/englishwei-debug.apk"
PORT = "tcp:8787"
PACKAGE = "com.englishwei.app"


def find_adb():
    found = shutil.which("adb")
    if found:
        return found
    sdk = os.getenv("ANDROID_HOME") or os.getenv("ANDROID_SDK_ROOT")
    local = ROOT / "local.properties"
    if not sdk and local.exists():
        match = re.search(r"^sdk\.dir=(.+)$", local.read_text(encoding="utf-8"), re.MULTILINE)
        if match:
            sdk = match[1].strip().replace("\\:", ":").replace("\\\\", "\\")
    if sdk:
        candidate = Path(sdk) / "platform-tools" / ("adb.exe" if os.name == "nt" else "adb")
        if candidate.is_file():
            return str(candidate)
    raise RuntimeError("没有找到 adb，请设置 ANDROID_HOME 或 local.properties 中的 sdk.dir。")


def command(*args, timeout=30):
    env = {k: v for k, v in os.environ.items()
           if k not in ("VISION_API_KEY", "ARK_API_KEY") and not k.startswith("XFYUN_")}
    return subprocess.run(args, capture_output=True, text=True, errors="replace", check=True,
                          env=env, timeout=timeout).stdout


def configure(use_xfyun):
    if not use_xfyun:
        return
    if not sys.stdin.isatty():
        raise RuntimeError("请使用交互式终端输入讯飞凭据。")
    for key in ("APP_ID", "API_KEY", "API_SECRET"):
        value = getpass.getpass("讯飞 " + key + "（隐藏输入）> ").strip()
        if not value:
            raise RuntimeError("讯飞凭据未填写完整。")
        os.environ["XFYUN_" + key] = value


def has_tunnel(device):
    routes = command(*device, "reverse", "--list", timeout=5)
    return any(line.split()[-2:] == [PORT, PORT] for line in routes.splitlines())


def _probe(path):
    """Only query local configuration. No redirects, credentials or model calls."""
    connection = HTTPConnection("127.0.0.1", 8787, timeout=2)
    try:
        connection.request("GET", path)
        response = connection.getresponse()
        if response.status == 200:
            data = json.loads(response.read(1024))
            if isinstance(data, dict):
                return data
    except (OSError, HTTPException, ValueError):
        pass
    finally:
        connection.close()
    return None


def gateway_status():
    flag = (_probe("/health") or {}).get("configured")
    return flag if type(flag) is bool else None


def speech_status():
    data = _probe("/health/speech") or {}
    return {k: data.get(k) is True for k in ("ISE", "ASR", "ITS")}


def show_speech(flags):
    print("讯飞凭据", "、".join(label + ("已填" if flags[k] else "未填") for k, label in
                          [("ISE", "评测"), ("ASR", "转写"), ("ITS", "翻译")]), "（未验证权限）")


def serve_attached(http, device):
    """Stop the local model session when the phone loses its USB tunnel."""
    http.timeout = 0.5
    next_check = time.monotonic() + 5
    while True:
        http.handle_request()
        if time.monotonic() < next_check:
            continue
        try:
            if not has_tunnel(device):
                break
        except (subprocess.SubprocessError, OSError):
            break
        next_check = time.monotonic() + 5
    print("USB 转发已断开，本机服务已停止。", flush=True)


def run():
    parser = argparse.ArgumentParser()
    parser.add_argument("--check", action="store_true", help="只检查环境，不安装应用或请求模型")
    parser.add_argument("--attach", action="store_true", help="连接 Android Studio 已安装的应用，不重装、不重启")
    parser.add_argument("--xfyun", action="store_true", help="在终端中临时配置讯飞服务")
    parser.add_argument("--serial", help="指定 adb 设备序列号")
    args = parser.parse_args()
    print("新版识图在手机上直连豆包。请在应用首页配置，识图无需电脑服务和 USB 转发。")
    print("调试包", "已就绪" if APK.is_file() else "未构建")
    adb = find_adb()
    device_list = command(adb, "devices")
    online = [line.split()[0] for line in device_list.splitlines() if line.endswith("\tdevice")]
    print("已授权设备数量", len(online))
    if args.check:
        state = gateway_status()
        print("可选的电脑语音服务", "未连接" if state is None else "运行中")
        if state is not None:
            show_speech(speech_status())
        serial = args.serial or (online[0] if len(online) == 1 else None)
        if serial and serial in online:
            connected = has_tunnel([adb, "-s", serial])
            print("USB 转发 8787", "已连接" if connected else "未连接")
            if state is None and not connected:
                print(r"若要联调讯飞语音，请在项目根目录执行 .\Run-EnglishWei.cmd --attach --xfyun")
        return
    if not args.attach and not APK.is_file():
        raise RuntimeError("请在工程根目录运行 gradlew.bat :englishwei:assembleDebug。")
    if args.serial and args.serial not in online:
        raise RuntimeError("指定设备未连接或未授权。")
    if not args.serial and len(online) != 1:
        raise RuntimeError("请连接一台手机，启用 USB 调试并授权。多台设备可加 --serial 指定。")
    device = [adb, "-s", args.serial or online[0]]
    existing_tunnel = False
    if args.attach:
        if "package:" not in command(*device, "shell", "pm", "path", PACKAGE):
            raise RuntimeError("手机上没有新版拾语味，请先在 Android Studio 运行 englishwei。")
        existing_tunnel = has_tunnel(device)
        state = gateway_status()
        if state is not None:
            speech = speech_status()
            if args.xfyun and not speech["ISE"]:
                raise RuntimeError("原服务未配置讯飞评测。请在原窗口按 Ctrl+C 停止后重新执行 --attach --xfyun。")
            if not existing_tunnel:
                command(*device, "reverse", "--no-rebind", PORT, PORT)
            print("已连接现有服务和 USB 转发。")
            show_speech(speech)
            return
    configure(args.xfyun)
    with server.create_server() as http:
        if not args.attach:
            print("安装新版应用，保留旧版和已有数据…")
            command(*device, "install", "-r", str(APK), timeout=120)
        if not existing_tunnel:
            command(*device, "reverse", "--no-rebind", PORT, PORT)
        try:
            if not args.attach:
                command(*device, "shell", "am", "start", "-n", PACKAGE + "/.MainActivity")
            print("语音调试服务已启动。联调语音时请保持 USB 连接。按 Ctrl+C 停止服务。", flush=True)
            show_speech(server.xfyun.health())
            if args.attach:
                serve_attached(http, device)
            else:
                http.serve_forever()
        finally:
            try:
                if not existing_tunnel and has_tunnel(device):
                    command(*device, "reverse", "--remove", PORT, timeout=5)
            except (subprocess.SubprocessError, OSError):
                pass  # Unplugging the phone also removes its reverse mappings.


if __name__ == "__main__":
    try:
        run()
    except KeyboardInterrupt:
        print("\n已退出。")
    except subprocess.CalledProcessError as exc:
        print(exc.stderr or exc.stdout or "ADB 操作失败。", file=sys.stderr)
        sys.exit(1)
    except (RuntimeError, OSError, subprocess.TimeoutExpired) as exc:
        print(exc, file=sys.stderr)
        sys.exit(1)
