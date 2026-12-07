"""Read real development API counts without exposing access credentials."""
import json
import os
from pathlib import Path
from urllib.request import Request, urlopen

root = Path(__file__).resolve().parent.parent
values = dict(line.split("=", 1) for line in (root / ".env").read_text().splitlines() if "=" in line and not line.startswith("#"))
values.update({k: v for k, v in os.environ.items() if k.startswith("STUDIO_")})
base = "http://127.0.0.1:" + values["STUDIO_SERVER_PORT"]

def get(path):
    request = Request(base + "/v1" + path, headers={"Authorization": "Bearer " + values["STUDIO_ACCESS_TOKEN"]})
    with urlopen(request, timeout=5) as response:
        return json.load(response)

leads, events, session = get("/leads"), get("/integration/events"), get("/session")
assert isinstance(leads.get("items"), list)
assert isinstance(events.get("items"), list)
print(json.dumps({
    "leadCount": leads.get("total"),
    "dueCount": leads.get("dueCount"),
    "eventCountInFirstPage": len(events["items"]),
    "aiConfigured": session.get("aiConfigured"),
    "imageConfigured": session.get("imageConfigured"),
    "speechConfigured": session.get("speechConfigured"),
}, ensure_ascii=False))
