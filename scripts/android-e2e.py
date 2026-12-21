"""Fresh-install emulator E2E. Deliberately does not exercise external map or search services."""
import pathlib
import re
import subprocess
import time
import xml.etree.ElementTree as ET

PACKAGE = "com.shomer.maps"
ACTIVITY = PACKAGE + "/app.vela.MainActivity"
DUMP = "/sdcard/vela-e2e.xml"
OUT = pathlib.Path("smoke-out")


def adb(*args, check=True):
    return subprocess.run(
        ["adb", *args], check=check, timeout=45,
        stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True,
    ).stdout


def wait_for(label, fn, seconds=45):
    until = time.monotonic() + seconds
    while time.monotonic() < until:
        result = fn()
        if result:
            return result
        time.sleep(0.8)
    raise RuntimeError(f"Timed out waiting for {label}")


def nodes():
    adb("shell", "rm", "-f", DUMP)
    adb("shell", "uiautomator", "dump", DUMP, check=False)
    xml = adb("exec-out", "cat", DUMP, check=False)
    try:
        result = ET.fromstring(xml)
    except ET.ParseError:
        return []
    (OUT / "last-window.xml").write_text(xml, encoding="utf-8")
    return list(result.iter("node"))


def find(label, current):
    for node in current:
        values = (node.get("text", ""), node.get("content-desc", ""))
        if not any(v == label or v.startswith(label + ", ") or v.startswith(label + "\n")
                   for v in values):
            continue
        if node.get("package") != PACKAGE:
            continue
        bounds = [int(v) for v in re.findall(r"\d+", node.get("bounds", ""))]
        if len(bounds) == 4 and bounds[0] < bounds[2] and bounds[1] < bounds[3]:
            return bounds
    return None


def tap(label, scrolls=0):
    for attempt in range(scrolls + 1):
        if attempt == 0:
            for _ in range(5):
                box = find(label, nodes())
                if box:
                    break
                time.sleep(0.7)
        else:
            adb("shell", "input", "swipe", "540", "1460", "540", "650", "425")
            time.sleep(0.65)
            box = find(label, nodes())
            if not box:
                # The settings list did not move for a touch swipe on CI; step down it with the D-pad.
                for _ in range(3):
                    adb("shell", "input", "keyevent", "KEYCODE_DPAD_DOWN")
                    time.sleep(0.2)
                time.sleep(0.5)
                box = find(label, nodes())
        if box:
            left, top, right, bottom = box
            adb("shell", "input", "tap", str((left + right) // 2), str((top + bottom) // 2))
            print(f"Tapped {label}", flush=True)
            return
    shown = [(n.get("text") or n.get("content-desc") or "")[:50] for n in nodes()]
    print("screen labels:", [t for t in shown if t], flush=True)
    print("resumed:", [l.strip() for l in adb("shell", "dumpsys", "activity", "activities").splitlines()
                       if "ResumedActivity" in l][:1], flush=True)
    raise RuntimeError(f"Expected selectable app UI label: {label}")


def launch():
    result = adb("shell", "am", "start", "-W", "-n", ACTIVITY)
    if not re.search(r"(?m)^Status:\s+ok\s*$", result):
        raise RuntimeError(f"Vela launch failed: {result}")


def offline():
    return re.search(r"(?mi)^\s*Active default network:\s*none\s*$",
                     adb("shell", "dumpsys", "connectivity"))


def google_free_saved():
    xml = adb("shell", "run-as", PACKAGE, "cat", "shared_prefs/vela_settings.xml", check=False)
    try:
        root = ET.fromstring(xml)
    except ET.ParseError:
        return False
    item = root.find("./boolean[@name='google_free']")
    return item is not None and item.get("value") == "true"


def check_privacy_screen():
    tap("Settings")
    tap("Privacy", scrolls=8)
    # Conditional content: this control exists only when Google-free mode is active.
    wait_for("the Google-free privacy controls",
             lambda: find("Open shared Google Maps links", nodes()))
    wait_for("persisted Google-free preference", google_free_saved)


def main():
    OUT.mkdir(exist_ok=True)
    variants = list(pathlib.Path("app/build/outputs/apk/debug").glob("*x86_64*.apk"))
    if len(variants) != 1:
        raise RuntimeError(f"Expected exactly one x86_64 debug APK; found {variants}")
    installed = adb("install", str(variants[0]))
    if "Success" not in installed:
        raise RuntimeError(f"APK install failed: {installed}")
    adb("shell", "wm", "size", "1080x1920")
    adb("shell", "wm", "density", "420")
    adb("shell", "input", "keyevent", "KEYCODE_WAKEUP")
    adb("shell", "wm", "dismiss-keyguard")
    # Use the isolated emulator with no data or Wi-Fi route; fail before app launch otherwise.
    adb("shell", "svc", "data", "disable")
    adb("shell", "svc", "wifi", "disable")
    wait_for("no default network on the emulator", offline, seconds=30)
    # API 28 stock emulator: avoid a keyguard/permission-dialog race in its system UI.
    # No physical location or GPS fix is supplied.
    for permission in ("ACCESS_COARSE_LOCATION", "ACCESS_FINE_LOCATION"):
        adb("shell", "pm", "grant", PACKAGE, f"android.permission.{permission}")
    adb("logcat", "-c")
    launch()
    tap("Get started", scrolls=3)
    tap("No Google", scrolls=3)
    tap("Continue", scrolls=6)
    tap("Use system voice")
    check_privacy_screen()

    adb("shell", "am", "force-stop", PACKAGE)
    launch()
    check_privacy_screen()
    if not offline():
        raise RuntimeError("Default network reappeared during the offline test")
    crashes = adb("logcat", "-b", "crash", "-d")
    if re.search(r"Process:\s+" + re.escape(PACKAGE) + r"(?:[^a-zA-Z0-9_.]|$)", crashes):
        raise RuntimeError(f"Vela crashed during the flow:\n{crashes}")
    print("PASS: clean install, No Google onboarding, Privacy screen and persisted choice after restart.")


if __name__ == "__main__":
    try:
        main()
    except Exception:
        OUT.mkdir(exist_ok=True)
        try:
            (OUT / "logcat.txt").write_text(adb("logcat", "-d", check=False), encoding="utf-8")
        except (OSError, subprocess.TimeoutExpired):
            pass
        raise
