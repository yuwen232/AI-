"""Generate local runtime configuration, never sample customers or model replies."""
import os
import secrets
import sys
import uuid
from pathlib import Path

root, state = map(Path, sys.argv[1:3])
path = root / ".env"
if not path.exists():
    values = {
        "STUDIO_NAME": "我的工作室",
        "STUDIO_ID": str(uuid.uuid4()),
        "STUDIO_ACCESS_TOKEN": secrets.token_urlsafe(36),
        "STUDIO_DATABASE_URL": "jdbc:postgresql://127.0.0.1:5433/studio_crm",
        "STUDIO_DATABASE_USERNAME": "studio_admin",
        "STUDIO_DATABASE_PASSWORD": secrets.token_urlsafe(32),
        "STUDIO_SERVER_PORT": "4319",
        "DEEPSEEK_API_KEY": "",
        "DEEPSEEK_BASE_URL": "https://api.deepseek.com",
        "DEEPSEEK_MODEL": "deepseek-flash",
    }
    fd = os.open(path, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
    with os.fdopen(fd, "w") as f:
        f.write("".join(f"{k}={v}\n" for k, v in values.items()))
else:
    values = dict(line.split("=", 1) for line in path.read_text().splitlines() if "=" in line and not line.startswith("#"))
    os.chmod(path, 0o600)
speech_defaults = {
    "SILICONFLOW_API_KEY": "",
    "SILICONFLOW_BASE_URL": "https://api.siliconflow.cn/v1",
    "SILICONFLOW_ASR_MODEL": "FunAudioLLM/SenseVoiceSmall",
}
missing = {k: v for k, v in speech_defaults.items() if k not in values}
if missing:
    with path.open("a") as f:
        f.write("\n" + "".join(f"{k}={v}\n" for k, v in missing.items()))
    values.update(missing)
password_file = state / "run" / "db-password"
password_file.parent.mkdir(parents=True, exist_ok=True)
fd = os.open(password_file, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
with os.fdopen(fd, "w") as f:
    f.write(values["STUDIO_DATABASE_PASSWORD"] + "\n")
