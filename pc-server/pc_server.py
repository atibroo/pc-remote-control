#!/usr/bin/env python3
"""
PC Remote Control Server
Receives commands from the Android PC Remote APK over local Wi-Fi (TCP + UDP discovery)
and streams the live PC screen over TCP (JPEG frames).
Supports Windows, macOS, and Linux.
"""

import argparse
import io
import json
import platform
import socket
import struct
import subprocess
import sys
import threading
import time

try:
    import pyautogui
except ImportError:
    print("خطأ: مكتبة pyautogui غير مثبتة. قم بتثبيتها عبر:")
    print("  pip install -r requirements.txt")
    sys.exit(1)

try:
    import pyperclip
    HAS_PYPERCLIP = True
except ImportError:
    HAS_PYPERCLIP = False

try:
    import mss
    HAS_MSS = True
except ImportError:
    HAS_MSS = False

try:
    from PIL import Image, ImageGrab
    HAS_PIL = True
except ImportError:
    HAS_PIL = False

pyautogui.FAILSAFE = False
pyautogui.PAUSE = 0


def get_local_ip() -> str:
    s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    try:
        s.connect(("8.8.8.8", 80))
        return s.getsockname()[0]
    except Exception:
        return "127.0.0.1"
    finally:
        s.close()


def map_key(key: str) -> str:
    k = key.lower().strip()
    system = platform.system()
    if k == "win":
        return "command" if system == "Darwin" else "winleft"
    if k == "plus":
        return "equal"
    if k == "minus":
        return "-"
    return k


def handle_power(action: str) -> None:
    system = platform.system()
    if system == "Windows":
        if action == "lock":
            subprocess.Popen(["rundll32.exe", "user32.dll,LockWorkStation"])
        elif action == "sleep":
            subprocess.Popen(["rundll32.exe", "powrprof.dll,SetSuspendState", "0,1,0"])
        elif action == "restart":
            subprocess.Popen(["shutdown", "/r", "/t", "2"])
        elif action == "shutdown":
            subprocess.Popen(["shutdown", "/s", "/t", "2"])
    elif system == "Darwin":
        if action == "lock":
            subprocess.Popen(["pmset", "displaysleepnow"])
        elif action == "sleep":
            subprocess.Popen(["pmset", "sleepnow"])
        elif action == "restart":
            subprocess.Popen(["osascript", "-e", 'tell app "System Events" to restart'])
        elif action == "shutdown":
            subprocess.Popen(["osascript", "-e", 'tell app "System Events" to shut down'])
    else:  # Linux
        if action == "lock":
            subprocess.Popen(["loginctl", "lock-session"])
        elif action == "sleep":
            subprocess.Popen(["systemctl", "suspend"])
        elif action == "restart":
            subprocess.Popen(["systemctl", "reboot"])
        elif action == "shutdown":
            subprocess.Popen(["systemctl", "poweroff"])


def handle_media(action: str) -> None:
    mapping = {
        "play_pause": "playpause",
        "next": "nexttrack",
        "prev": "prevtrack",
        "vol_up": "volumeup",
        "vol_down": "volumedown",
        "mute": "volumemute",
    }
    key = mapping.get(action)
    if key:
        pyautogui.press(key)


def handle_text(text: str) -> None:
    if not text:
        return
    if text.isascii():
        pyautogui.write(text, interval=0.01)
    elif HAS_PYPERCLIP:
        pyperclip.copy(text)
        mod = "command" if platform.system() == "Darwin" else "ctrl"
        pyautogui.hotkey(mod, "v")
    else:
        print("[تحذير] لتمرير نصوص عربية/غير إنجليزية قم بتثبيت pyperclip: pip install pyperclip")


def process_command(cmd: dict) -> None:
    ctype = cmd.get("type")
    if ctype == "mouse_move":
        dx = int(cmd.get("dx", 0))
        dy = int(cmd.get("dy", 0))
        pyautogui.moveRel(dx, dy)
    elif ctype == "mouse_move_abs":
        x = int(cmd.get("x", 0))
        y = int(cmd.get("y", 0))
        pyautogui.moveTo(x, y)
    elif ctype == "mouse_click":
        button = cmd.get("button", "left")
        double = bool(cmd.get("double", False))
        if double:
            pyautogui.doubleClick(button=button)
        else:
            pyautogui.click(button=button)
    elif ctype == "mouse_click_at":
        x = int(cmd.get("x", 0))
        y = int(cmd.get("y", 0))
        button = cmd.get("button", "left")
        double = bool(cmd.get("double", False))
        if double:
            pyautogui.doubleClick(x=x, y=y, button=button)
        else:
            pyautogui.click(x=x, y=y, button=button)
    elif ctype == "mouse_scroll":
        dy = int(cmd.get("dy", 0))
        pyautogui.scroll(dy * 40)
    elif ctype == "text":
        handle_text(cmd.get("text", ""))
    elif ctype == "key":
        key = map_key(cmd.get("key", ""))
        if key:
            pyautogui.press(key)
    elif ctype == "shortcut":
        keys = [map_key(k) for k in cmd.get("keys", []) if k]
        if keys:
            pyautogui.hotkey(*keys)
    elif ctype == "media":
        handle_media(cmd.get("action", ""))
    elif ctype == "power":
        handle_power(cmd.get("action", ""))


def handle_client(conn: socket.socket, addr: tuple, pin: str) -> None:
    conn.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
    authenticated = False
    buffer = ""
    try:
        while True:
            data = conn.recv(4096)
            if not data:
                break
            buffer += data.decode("utf-8", errors="ignore")
            while "\n" in buffer:
                line, buffer = buffer.split("\n", 1)
                line = line.strip()
                if not line:
                    continue
                try:
                    msg = json.loads(line)
                except json.JSONDecodeError:
                    continue

                if not authenticated:
                    if msg.get("type") == "auth" and str(msg.get("pin", "")) == pin:
                        authenticated = True
                        sw, sh = pyautogui.size()
                        resp = json.dumps({
                            "status": "ok",
                            "hostname": socket.gethostname(),
                            "screen_w": sw,
                            "screen_h": sh,
                        }) + "\n"
                        conn.sendall(resp.encode("utf-8"))
                        print(f"[+] تم الاتصال من {addr[0]}")
                    else:
                        resp = json.dumps({"status": "error", "message": "رمز PIN غير صحيح"}) + "\n"
                        conn.sendall(resp.encode("utf-8"))
                        return
                else:
                    process_command(msg)
    except Exception as exc:
        print(f"[!] خطأ مع {addr[0]}: {exc}")
    finally:
        conn.close()
        if authenticated:
            print(f"[-] تم قطع الاتصال من {addr[0]}")


def handle_stream_client(conn: socket.socket, addr: tuple, pin: str) -> None:
    conn.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
    try:
        conn.settimeout(5.0)
        raw = b""
        while b"\n" not in raw:
            chunk = conn.recv(1024)
            if not chunk:
                return
            raw += chunk
        line = raw.split(b"\n", 1)[0].decode("utf-8", errors="ignore")
        msg = json.loads(line)
        if msg.get("type") != "auth" or str(msg.get("pin", "")) != pin:
            return

        quality = int(msg.get("quality", 55))
        max_width = int(msg.get("max_width", 960))
        fps = max(5, min(25, int(msg.get("fps", 15))))
        interval = 1.0 / fps
        conn.settimeout(None)

        if not HAS_PIL:
            print("[!] مكتبة Pillow غير مثبتة؛ البث المباشر للشاشة معطّل.")
            return

        print(f"[*] بدأ بث الشاشة المباشر إلى {addr[0]} ({fps} FPS)")

        if HAS_MSS:
            with mss.mss() as sct:
                monitor = sct.monitors[1]
                while True:
                    t0 = time.monotonic()
                    shot = sct.grab(monitor)
                    img = Image.frombytes("RGB", shot.size, shot.bgra, "raw", "BGRX")
                    if img.width > max_width:
                        ratio = max_width / float(img.width)
                        img = img.resize((max_width, int(img.height * ratio)), Image.BILINEAR)
                    buf = io.BytesIO()
                    img.save(buf, format="JPEG", quality=quality)
                    frame = buf.getvalue()
                    header = struct.pack(">III", len(frame), shot.width, shot.height)
                    conn.sendall(header + frame)
                    elapsed = time.monotonic() - t0
                    if elapsed < interval:
                        time.sleep(interval - elapsed)
        else:
            while True:
                t0 = time.monotonic()
                img = ImageGrab.grab().convert("RGB")
                orig_w, orig_h = img.size
                if img.width > max_width:
                    ratio = max_width / float(img.width)
                    img = img.resize((max_width, int(img.height * ratio)), Image.BILINEAR)
                buf = io.BytesIO()
                img.save(buf, format="JPEG", quality=quality)
                frame = buf.getvalue()
                header = struct.pack(">III", len(frame), orig_w, orig_h)
                conn.sendall(header + frame)
                elapsed = time.monotonic() - t0
                if elapsed < interval:
                    time.sleep(interval - elapsed)
    except Exception:
        pass
    finally:
        conn.close()
        print(f"[*] توقف بث الشاشة إلى {addr[0]}")


def stream_server_loop(stream_port: int, pin: str) -> None:
    srv = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    srv.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    srv.bind(("0.0.0.0", stream_port))
    srv.listen(3)
    while True:
        try:
            conn, addr = srv.accept()
            threading.Thread(
                target=handle_stream_client,
                args=(conn, addr, pin),
                daemon=True,
            ).start()
        except Exception:
            break


def udp_discovery_loop(tcp_port: int, discovery_port: int) -> None:
    udp = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    udp.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    udp.bind(("", discovery_port))
    while True:
        try:
            data, addr = udp.recvfrom(1024)
            if data.decode("utf-8", errors="ignore").strip() == "PC_REMOTE_DISCOVER":
                reply = json.dumps({
                    "name": socket.gethostname(),
                    "port": tcp_port,
                }).encode("utf-8")
                udp.sendto(reply, addr)
        except Exception:
            pass


def main() -> None:
    parser = argparse.ArgumentParser(description="PC Remote Control Server")
    parser.add_argument("--port", type=int, default=8765, help="TCP control port (default: 8765)")
    parser.add_argument("--discovery-port", type=int, default=8766, help="UDP discovery port (default: 8766)")
    parser.add_argument("--pin", type=str, default="1234", help="Connection PIN (default: 1234)")
    args = parser.parse_args()

    stream_port = args.port + 2

    threading.Thread(
        target=udp_discovery_loop,
        args=(args.port, args.discovery_port),
        daemon=True,
    ).start()

    threading.Thread(
        target=stream_server_loop,
        args=(stream_port, args.pin),
        daemon=True,
    ).start()

    server = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    server.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    server.bind(("0.0.0.0", args.port))
    server.listen(5)

    local_ip = get_local_ip()
    print("=" * 52)
    print("  خادم التحكم بالكمبيوتر (مع البث المباشر) يعمل الآن!")
    print(f"  عنوان IP       : {local_ip}")
    print(f"  منفذ التحكم    : {args.port}")
    print(f"  منفذ الشاشة    : {stream_port}")
    print(f"  رمز PIN        : {args.pin}")
    print("=" * 52)
    print("افتح تطبيق 'التحكم بالكمبيوتر' على هاتفك واتصل عبر نفس شبكة Wi-Fi.")

    try:
        while True:
            conn, addr = server.accept()
            threading.Thread(
                target=handle_client,
                args=(conn, addr, args.pin),
                daemon=True,
            ).start()
    except KeyboardInterrupt:
        print("\nتم إيقاف الخادم.")
    finally:
        server.close()


if __name__ == "__main__":
    main()
