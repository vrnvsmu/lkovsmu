import json

with open("1lko.vrngmu.ru.har", "r", encoding="utf-8") as f:
    har = json.load(f)

group_event = None
teacher_event = None

for entry in har["log"]["entries"]:
    url = entry["request"]["url"]
    resp_text = entry["response"].get("content", {}).get("text", "")
    if not resp_text:
        continue
    try:
        resp_json = json.loads(resp_text)
        events = resp_json.get("serverMemo", {}).get("data", {}).get("events", {})
        if isinstance(events, dict) and len(events) > 0:
            for day, lessons in events.items():
                # lessons can be list or dict
                lesson_list = []
                if isinstance(lessons, list):
                    lesson_list = lessons
                elif isinstance(lessons, dict):
                    lesson_list = list(lessons.values())
                
                for item in lesson_list:
                    if isinstance(item, list):
                        for sub in item:
                            if isinstance(sub, dict):
                                if "schedule-group-grid" in url and group_event is None:
                                    group_event = (day, sub)
                                elif "schedule-teacher-grid" in url and teacher_event is None:
                                    teacher_event = (day, sub)
                    elif isinstance(item, dict):
                        # Some might be direct dict
                        if "schedule-group-grid" in url and group_event is None:
                            group_event = (day, item)
                        elif "schedule-teacher-grid" in url and teacher_event is None:
                            teacher_event = (day, item)
    except Exception as e:
        pass

print("--- GROUP EVENT SAMPLE ---")
if group_event:
    print(f"Day: {group_event[0]}")
    print(json.dumps(group_event[1], indent=2, ensure_ascii=False))
else:
    print("Not found")

print("\n--- TEACHER EVENT SAMPLE ---")
if teacher_event:
    print(f"Day: {teacher_event[0]}")
    print(json.dumps(teacher_event[1], indent=2, ensure_ascii=False))
else:
    print("Not found")
