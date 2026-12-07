"""Check packaged files for local credentials and accidental test/debug material."""
from pathlib import Path
from zipfile import ZipFile

root = Path(__file__).resolve().parent.parent
config = dict(line.split("=", 1) for line in (root / ".env").read_text().splitlines()
              if "=" in line and not line.startswith("#"))
secrets = [config.get(key, "").encode() for key in
           ("DEEPSEEK_API_KEY", "SILICONFLOW_API_KEY", "STUDIO_ACCESS_TOKEN", "STUDIO_DATABASE_PASSWORD")]
secrets = [value for value in secrets if len(value) >= 12]
for name in ("线索与跟进-debug.apk", "线索与跟进-backend.jar"):
    with ZipFile(root / "deliverables" / name) as package:
        for entry in package.infolist():
            assert not entry.filename.endswith("/.env") and entry.filename != ".env", "发现打包配置文件"
            assert "CrmHttpIntegrationTest" not in entry.filename and "CrmFlowTest" not in entry.filename, "发现测试类"
            if entry.is_dir():
                continue
            data = package.read(entry)
            assert not any(secret in data for secret in secrets), "发现本地凭据进入交付物"
            assert b"CRM_TEST_MODEL_CAPTURE" not in data, "发现临时模型诊断代码"
    print(name + "：未发现本地凭据、测试类或临时模型诊断代码。")
