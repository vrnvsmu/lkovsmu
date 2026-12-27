import json

with open("1lko.vrngmu.ru.har", "r", encoding="utf-8") as f:
    har = json.load(f)

entries = har["log"]["entries"]

print(f"Total HAR Entries: {len(entries)}")

# Find group grid entries and teacher grid entries
group_entries = []
teacher_entries = []

for idx, entry in enumerate(entries):
    url = entry["request"]["url"]
    if "schedule-group-grid" in url:
        group_entries.append((idx + 1, entry))
    elif "schedule-teacher-grid" in url:
        teacher_entries.append((idx + 1, entry))

print(f"Group grid entries count: {len(group_entries)}")
print(f"Teacher grid entries count: {len(teacher_entries)}")

# Function to inspect an entry
def print_entry_details(num, entry):
    req = entry["request"]
    resp = entry["response"]
    print(f"\n================ ENTRY {num}: {req['url']} ================")
    print("Method:", req["method"], "Status:", resp["status"])
    print("Headers:")
    for h in req["headers"]:
        if h["name"].lower() in ["x-csrf-token", "x-livewire", "content-type", "referer", "cookie", "user-agent"]:
            # truncate cookie for privacy/brevity
            val = h["value"]
            if h["name"].lower() == "cookie":
                val = val[:60] + "..."
            print(f"  {h['name']}: {val}")
            
    req_body = req.get("postData", {}).get("text", "")
    resp_body = resp.get("content", {}).get("text", "")
    
    if req_body:
        try:
            req_json = json.loads(req_body)
            print("\nRequest JSON Fingerprint:")
            print(" ", json.dumps(req_json.get("fingerprint"), ensure_ascii=False))
            print("Request JSON Updates:")
            print(" ", json.dumps(req_json.get("updates"), ensure_ascii=False))
            server_memo = req_json.get("serverMemo", {})
            print("Request serverMemo Keys:", list(server_memo.keys()))
            if "checksum" in server_memo:
                print("Request serverMemo checksum:", server_memo["checksum"])
            if "data" in server_memo:
                print("Request serverMemo.data Keys:", list(server_memo["data"].keys()))
        except Exception as e:
            print("Req parse error:", e)
            
    if resp_body:
        try:
            resp_json = json.loads(resp_body)
            print("\nResponse Keys:", list(resp_json.keys()))
            server_memo = resp_json.get("serverMemo", {})
            print("Response serverMemo Keys:", list(server_memo.keys()))
            if "checksum" in server_memo:
                print("Response serverMemo checksum:", server_memo["checksum"])
            if "data" in server_memo:
                print("Response serverMemo.data Keys:", list(server_memo["data"].keys()))
                if "events" in server_memo["data"]:
                    events = server_memo["data"]["events"]
                    print("Response events type:", type(events))
                    if isinstance(events, dict):
                        print("Response events days:", list(events.keys()))
            if "effects" in resp_json:
                print("Response effects keys:", list(resp_json["effects"].keys()))
        except Exception as e:
            print("Resp parse error:", e)

print("\n--- SAMPLE GROUP ENTRY (Entry 4: set group) ---")
for num, entry in group_entries:
    req_body = entry["request"].get("postData", {}).get("text", "")
    if "method\":\"set\"" in req_body or "method\": \"set\"" in req_body:
        print_entry_details(num, entry)
        break

print("\n--- SAMPLE GROUP ENTRY (Entry 7: addWeek) ---")
for num, entry in group_entries:
    req_body = entry["request"].get("postData", {}).get("text", "")
    if "addWeek" in req_body:
        print_entry_details(num, entry)
        break

print("\n--- SAMPLE TEACHER ENTRY (Entry 11: search teacher) ---")
for num, entry in teacher_entries:
    req_body = entry["request"].get("postData", {}).get("text", "")
    if "search" in req_body:
        print_entry_details(num, entry)
        break

print("\n--- SAMPLE TEACHER ENTRY (Entry 12: set teacher) ---")
for num, entry in teacher_entries:
    req_body = entry["request"].get("postData", {}).get("text", "")
    if "method\":\"set\"" in req_body or "method\": \"set\"" in req_body:
        print_entry_details(num, entry)
        break

print("\n--- SAMPLE TEACHER ENTRY (Entry 13: minusWeek teacher) ---")
for num, entry in teacher_entries:
    req_body = entry["request"].get("postData", {}).get("text", "")
    if "minusWeek" in req_body:
        print_entry_details(num, entry)
        break
