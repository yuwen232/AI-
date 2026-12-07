"""Connect the dedicated emulator to local configuration without printing credentials."""
import os
import re
import subprocess
import time
import xml.etree.ElementTree as ET
from pathlib import Path

root = Path(__file__).resolve().parent.parent
sdk = Path(os.environ.get("ANDROID_HOME", str(Path.home() / "Library/Android/sdk")))
adb = str(sdk / "platform-tools/adb")
config = dict(line.split("=", 1) for line in (root / ".env").read_text().splitlines() if "=" in line and not line.startswith("#"))
config.update({k: v for k, v in os.environ.items() if k.startswith("STUDIO_")})
token = config["STUDIO_ACCESS_TOKEN"]
assert re.fullmatch(r"[A-Za-z0-9_-]{32,}", token), "此快捷脚本只接受本地生成的访问令牌；其他格式请在设备中手动输入"


def run(*args):
    return subprocess.run([adb, "-s", "emulator-5554", *args], check=True, capture_output=True, timeout=15).stdout


def hierarchy():
    run("shell", "uiautomator", "dump", "/sdcard/crm-connection.xml")
    return ET.fromstring(run("exec-out", "cat", "/sdcard/crm-connection.xml"))


def tap_description(value):
    for node in hierarchy().iter("node"):
        if node.get("content-desc") == value:
            points = [int(n) for n in re.findall(r"\d+", node.get("bounds", ""))]
            assert len(points) == 4
            run("shell", "input", "tap", str((points[0] + points[2]) // 2), str((points[1] + points[3]) // 2))
            return
    raise RuntimeError("设备上未找到：" + value)


# Start from a clean app installed by the build/verification workflow.
run("shell", "am", "start", "-n", "com.shengyidazi.crm/.MainActivity")
tap_description("访问令牌")
run("shell", "input", "text", token)
run("shell", "input", "keyevent", "4")
tap_description("验证并连接")
deadline = time.monotonic() + 15
while time.monotonic() < deadline:
    ui = hierarchy()
    if any(node.get("text") == "当前筛选 0 位 · 到期 0 位" for node in ui.iter("node")):
        break
    time.sleep(0.5)
else:
    raise SystemExit("连接尚未成功，请检查后端或在设备中手动连接。")

screenshots = root / "docs/screenshots"
screenshots.mkdir(parents=True, exist_ok=True)
(screenshots / "leads-empty.png").write_bytes(run("exec-out", "screencap", "-p"))
tap_description("跟进")
ui = hierarchy()
assert any(node.get("text") == "下一句话，更有分寸。" for node in ui.iter("node")), "跟进页未打开"
(screenshots / "follow-empty.png").write_bytes(run("exec-out", "screencap", "-p"))
tap_description("线索")
run("shell", "rm", "-f", "/sdcard/crm-connection.xml")
print("模拟器已连接本地工作室，空库页面截图已保存；未写入客户或跟进数据。")
