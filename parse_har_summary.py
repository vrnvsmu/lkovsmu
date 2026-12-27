import json

with open("1lko.vrngmu.ru.har", "r", encoding="utf-8") as f:
    har = json.load(f)

entries = har["log"]["entries"]

output = []

for i, entry in enumerate(entries):
    url = entry["request"]["url"]
    if "livewire/message" not in url:
        continue
    
    method = entry["request"]["method"]
    status = entry["response"]["status"]
    
    comp_name = url.split("/")[-1]
    
    req_body_str = entry["request"].get("postData", {}).get("text", "")
    resp_body_str = entry["response"].get("content", {}).get("text", "")
    
    req_updates = []
    req_data = {}
    resp_data = {}
    
    if req_body_str:
        try:
            req_json = json.loads(req_body_str)
            req_updates = req_json.get("updates", [])
            req_data = req_json.get("serverMemo", {}).get("data", {})
        except Exception as e:
            req_updates = [f"Error parsing req: {e}"]
            
    if resp_body_str:
        try:
            resp_json = json.loads(resp_body_str)
            resp_data = resp_json.get("serverMemo", {}).get("data", {})
        except Exception as e:
            resp_data = {"error": f"Error parsing resp: {e}"}
            
    out_lines = []
    out_lines.append(f"==================================================")
    out_lines.append(f"ENTRY {i+1}: {comp_name} ({method} {status})")
    out_lines.append(f"==================================================")
    
    out_lines.append("REQUEST UPDATES:")
    for j, upd in enumerate(req_updates):
        out_lines.append(f"  Update {j+1}: type={upd.get('type')}, name={upd.get('name')}, value={upd.get('value')}, payload={upd.get('payload')}")
        
    out_lines.append("\nREQUEST STATE (selected fields):")
    for key in ["group", "search", "week", "numWeek", "year", "month", "teacher", "teacher_id", "teacherSearchGroup", "teacherGroup"]:
        if key in req_data:
            out_lines.append(f"  {key}: {req_data[key]}")
            
    out_lines.append("\nRESPONSE STATE UPDATES (selected fields):")
    for key in ["group", "search", "week", "numWeek", "year", "month", "teacher", "teacher_id", "teacherSearchGroup", "teacherGroup"]:
        if key in resp_data:
            out_lines.append(f"  {key}: {resp_data[key]}")
            
    if "groupList" in resp_data:
        out_lines.append(f"  groupList (length): {len(resp_data['groupList'])}")
        out_lines.append(f"  groupList sample: {str(resp_data['groupList'])[:300]}")
        
    if "teachersList" in resp_data:
        out_lines.append(f"  teachersList (length): {len(resp_data['teachersList'])}")
        out_lines.append(f"  teachersList sample: {str(resp_data['teachersList'])[:300]}")
        
    if "events" in resp_data:
        events = resp_data["events"]
        out_lines.append(f"  events keys: {list(events.keys()) if isinstance(events, dict) else 'not a dict'}")
        if isinstance(events, dict):
            for day, day_evs in list(events.items())[:2]:
                out_lines.append(f"    Day: {day}")
                out_lines.append(f"      sample event: {str(day_evs)[:500]}")
                
    output.append("\n".join(out_lines))

with open("har_summary.txt", "w", encoding="utf-8") as out_f:
    out_f.write("\n\n".join(output))

print("Summary written to har_summary.txt")
