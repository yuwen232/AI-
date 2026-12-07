"""Four real model calls, through HTTP and isolated PostgreSQL. No automatic retry."""
import json
import os
import uuid
import io
from PIL import Image, ImageDraw, ImageFont
from datetime import datetime, timedelta, timezone
from pathlib import Path
from urllib.error import HTTPError
from urllib.request import Request, urlopen

base = "http://127.0.0.1:" + os.environ["STUDIO_SERVER_PORT"] + "/v1"
assert os.environ["STUDIO_ID"] == "286b4543-f481-4aa0-ace2-a8302f1538a9"
result_path = Path(os.environ["CRM_AI_RESULT_FILE"])
report = {"completed": False, "steps": [], "model": os.environ.get("DEEPSEEK_MODEL", "deepseek-flash")}


def request(path, body=None, write=False):
    headers = {"Authorization": "Bearer " + os.environ["STUDIO_ACCESS_TOKEN"]}
    if body is not None:
        headers["Content-Type"] = "application/json"
    if write:
        headers["Idempotency-Key"] = str(uuid.uuid4())
    req = Request(base + path, data=None if body is None else json.dumps(body, ensure_ascii=False).encode(), headers=headers)
    try:
        with urlopen(req, timeout=55) as response:
            return json.load(response)
    except HTTPError as error:
        content = json.load(error)
        report["failure"] = {"path": path, "httpStatus": error.code, "error": content}
        raise RuntimeError(f"{path}: HTTP {error.code}, {content.get('code', content.get('error', 'unknown'))}") from None


try:
    assert request("/session")["aiConfigured"] is True
    assert request("/leads")["total"] == 0
    now = datetime.now(timezone(timedelta(hours=8)))
    text = "客户林女士，小红书来的，想咨询婚礼摄影，可接受报价8000元。明天跟进。"
    draft = request("/leads/drafts", {"text": text, "inputType": "TEXT", "occurredAt": now.isoformat()})
    report["steps"].append({"name": "real_extraction", "passed": False, "output": draft})
    assert isinstance(draft.get("changes"), dict) and isinstance(draft.get("evidence"), list)
    edits = draft["changes"]
    assert edits["displayName"] == "林女士"
    assert edits["service"] == "WEDDING_PHOTOGRAPHY"
    assert edits["source"] == "XIAOHONGSHU"
    assert edits["budgetAmount"] == "8000"
    assert edits["nextFollowUpDate"] == (now + timedelta(days=1)).date().isoformat()
    for evidence in draft["evidence"]:
        assert evidence["quote"] in text
    assert request("/leads")["total"] == 0, "候选提取不能直接新增客户"
    report["steps"][-1]["passed"] = True

    # The test explicitly confirms the extracted fields before saving.
    values = {"displayName": "林女士", "service": "WEDDING_PHOTOGRAPHY", "status": "PENDING_DISCUSSION",
              "source": "XIAOHONGSHU", "budgetAmount": "8000", "notes": text,
              "needsFollowUp": True, "nextFollowUpDate": edits["nextFollowUpDate"]}
    lead = request("/leads", values, write=True)
    lead_id = lead["id"]
    brief = "林女士咨询婚礼摄影，可接受报价8000元，婚期和地点待确认；希望先了解摄影服务内容。"
    plan = request("/follow-up/plans", {"brief": brief, "style": "CONSULTATIVE",
                                      "leadId": lead_id, "expectedVersion": lead["version"]})
    assert plan["stale"] is False and plan["leadId"] == lead_id
    output = plan["output"]
    assert output["opening"] and output["baseApproach"] and output["extendedApproach"]
    facts = json.dumps({"brief": brief, "style": "CONSULTATIVE", "customStyle": None, "lead": lead}, ensure_ascii=False)
    assert output["evidence"] and all(quote in facts for quote in output["evidence"])
    saved = request("/follow-up/plans/" + plan["id"])
    assert saved["output"] == output
    report["steps"].append({"name": "real_plan_and_persistence", "passed": True, "output": output})

    coaching = request("/follow-up/plans/" + plan["id"] + "/coaching",
                       {"topic": "客户觉得价格高", "userText": "这是陪练：如果客户说报价有些超预算，怎样尊重地回应？"})
    assert isinstance(coaching.get("response"), str) and coaching["response"]
    assert isinstance(coaching.get("questions"), list) and isinstance(coaching.get("warnings"), list)
    report["steps"].append({"name": "real_coaching", "passed": True, "output": coaching})
    assert request("/leads/" + lead_id)["version"] == 1
    assert request("/leads/" + lead_id + "/follow-ups")["total"] == 0
    assert len(request("/integration/events")["items"]) == 1
    report["steps"].append({"name": "generation_does_not_record_actual_follow_up", "passed": True})
    assert request("/session")["imageConfigured"] is True
    image = Image.new("RGB", (1400, 600), "white")
    draw = ImageDraw.Draw(image)
    font = ImageFont.truetype("/System/Library/Fonts/Supplemental/Songti.ttc", 72)
    draw.text((65, 80), "客户林女士", font=font, fill="black")
    draw.text((65, 200), "婚礼摄影，预算8000元", font=font, fill="black")
    draw.ellipse((1050, 350, 1280, 550), fill="#677950")
    encoded = io.BytesIO()
    image.save(encoded, format="PNG")
    boundary = "studio-crm-vision-" + uuid.uuid4().hex
    multipart = (f"--{boundary}\r\nContent-Disposition: form-data; name=\"file\"; filename=\"verification.png\"\r\n"
                 "Content-Type: image/png\r\n\r\n").encode() + encoded.getvalue() + f"\r\n--{boundary}--\r\n".encode()
    req = Request(base + "/media/images/analyze", data=multipart,
                  headers={"Authorization": "Bearer " + os.environ["STUDIO_ACCESS_TOKEN"],
                           "Content-Type": "multipart/form-data; boundary=" + boundary})
    with urlopen(req, timeout=55) as response:
        vision = json.load(response)
    assert set(vision) == {"text", "observations", "warnings"}
    assert "林女士" in vision["text"] and "婚礼摄影" in vision["text"] and "8000" in vision["text"]
    assert isinstance(vision["observations"], list) and vision["observations"]
    assert request("/leads/" + lead_id)["version"] == 1
    assert request("/leads/" + lead_id + "/follow-ups")["total"] == 0
    report["steps"].append({"name": "real_png_vision_no_business_write", "passed": True, "output": vision})
    report["completed"] = True
    print("真实 DeepSeek 提取、沟通草稿、陪练及PNG视觉分析验收全部通过。")
except Exception as error:
    report.setdefault("failure", {"message": str(error)})
    print("真实模型验收未完成：" + str(error))
    raise SystemExit(1)
finally:
    report["checkedAt"] = datetime.now(timezone.utc).isoformat()
    result_path.write_text(json.dumps(report, ensure_ascii=False, indent=2))
    result_path.chmod(0o600)
