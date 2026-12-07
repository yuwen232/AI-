"""One real spoken WAV -> Java HTTP -> SiliconFlow. Never retry or write contacts."""
import json
import os
import uuid
import wave
from datetime import datetime, timezone
from pathlib import Path
from urllib.request import Request, urlopen
from urllib.error import HTTPError

assert os.environ["STUDIO_ID"] == "1d513625-4d92-4b6b-a756-540d0ed2655a"
base = "http://127.0.0.1:4322/v1"
headers = {"Authorization": "Bearer " + os.environ["STUDIO_ACCESS_TOKEN"]}
report = {"completed": False, "model": os.environ.get("SILICONFLOW_ASR_MODEL", "FunAudioLLM/SenseVoiceSmall")}
result = Path(os.environ["CRM_SPEECH_RESULT_FILE"])

def get(path):
    with urlopen(Request(base + path, headers=headers), timeout=5) as response:
        return json.load(response)

try:
    audio = Path(os.environ["CRM_SPEECH_WAV"])
    assert audio.stat().st_size <= 2 * 1024 * 1024, "音频超过2 MiB"
    with wave.open(str(audio), "rb") as recording:
        assert (recording.getframerate(), recording.getnchannels(), recording.getsampwidth(), recording.getcomptype()) == (16000, 1, 2, "NONE")
        assert 0 < recording.getnframes() <= 60 * 16000, "音频为空或超过60秒"
        report["durationSeconds"] = recording.getnframes() / 16000
    assert get("/session").get("speechConfigured") is True
    assert get("/leads")["total"] == 0
    assert get("/integration/events")["items"] == []
    boundary = "crm-speech-verification-" + uuid.uuid4().hex
    body = (f"--{boundary}\r\nContent-Disposition: form-data; name=\"file\"; filename=\"recording.wav\"\r\n"
            "Content-Type: audio/wav\r\n\r\n").encode() + audio.read_bytes() + f"\r\n--{boundary}--\r\n".encode()
    request = Request(base + "/media/audio/transcriptions", data=body,
                      headers={**headers, "Content-Type": "multipart/form-data; boundary=" + boundary})
    with urlopen(request, timeout=55) as response:
        value = json.load(response)
    assert isinstance(value.get("text"), str) and 0 < len(value["text"].strip()) <= 10000
    assert get("/leads")["total"] == 0 and get("/integration/events")["items"] == []
    report.update(completed=True, textLength=len(value["text"]), businessWrites=False)
    print("一次真实硅基流动转写通过，返回有效文字；未写客户或业务事件。文字准确性请在 APK 核对。")
except HTTPError as error:
    value = json.load(error)
    report["failure"] = {"httpStatus": error.code, "code": value.get("code"), "requestId": value.get("requestId")}
    print("真实硅基流动验收失败：HTTP " + str(error.code) + "，" + str(value.get("code")))
    raise SystemExit(1)
except Exception as error:
    report["failure"] = {"message": str(error)}
    print("真实硅基流动验收未完成：" + str(error))
    raise SystemExit(1)
finally:
    report["checkedAt"] = datetime.now(timezone.utc).isoformat()
    fd = os.open(result, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
    with os.fdopen(fd, "w") as stream:
        json.dump(report, stream, ensure_ascii=False, indent=2)
