import json

with open("1lko.vrngmu.ru.har", "r", encoding="utf-8") as f:
    har = json.load(f)

entries = har["log"]["entries"]
print(f"Total entries: {len(entries)}")

livewire_entries = []
for entry in entries:
    url = entry["request"]["url"]
    if "livewire/message" in url:
        livewire_entries.append(entry)

print(f"Livewire entries: {len(livewire_entries)}")

for i, entry in enumerate(livewire_entries):
    url = entry["request"]["url"]
    method = entry["request"]["method"]
    status = entry["response"]["status"]
    print(f"\n--- Entry {i+1} ---")
    print(f"URL: {url}")
    print(f"Method: {method}")
    print(f"Status: {status}")
    
    # Request post data
    post_data_text = entry["request"].get("postData", {}).get("text", "")
    if post_data_text:
        try:
            post_data = json.loads(post_data_text)
            print("Request Updates:")
            for upd in post_data.get("updates", []):
                print(f"  Type: {upd.get('type')}, Payload: {upd.get('payload')}")
            
            fingerprint = post_data.get("fingerprint", {})
            print(f"  Fingerprint Name: {fingerprint.get('name')}")
            
            server_memo = post_data.get("serverMemo", {})
            print(f"  ServerMemo Keys: {list(server_memo.keys())}")
            if "data" in server_memo:
                data_keys = list(server_memo["data"].keys())
                print(f"  ServerMemo Data Keys: {data_keys}")
                # Print specific values like group/week/teacher
                for k in ["group", "week", "year", "month", "search", "teacher", "teacher_id"]:
                    if k in server_memo["data"]:
                        print(f"    {k}: {server_memo['data'][k]}")
        except Exception as e:
            print(f"  Failed to parse request JSON: {e}")
            print(f"  Raw Request: {post_data_text[:300]}")
            
    # Response data
    response_text = entry["response"].get("content", {}).get("text", "")
    if response_text:
        try:
            resp_json = json.loads(response_text)
            print("Response State:")
            server_memo = resp_json.get("serverMemo", {})
            if server_memo:
                print(f"  ServerMemo Keys: {list(server_memo.keys())}")
                if "data" in server_memo:
                    data_keys = list(server_memo["data"].keys())
                    print(f"  ServerMemo Data Keys: {data_keys}")
                    for k in ["group", "week", "year", "month", "search", "teacher", "teacher_id"]:
                        if k in server_memo["data"]:
                            print(f"    {k}: {server_memo['data'][k]}")
                    if "events" in server_memo["data"]:
                        events = server_memo["data"]["events"]
                        print(f"    events type: {type(events)}")
                        if isinstance(events, dict):
                            print(f"    events keys (days): {list(events.keys())}")
                            # show a sample lesson
                            for day, vals in events.items():
                                if vals:
                                    print(f"    Sample event from {day}: {str(vals)[:200]}")
                                    break
            effects = resp_json.get("effects", {})
            if effects:
                print(f"  Effects Keys: {list(effects.keys())}")
        except Exception as e:
            print(f"  Failed to parse response JSON: {e}")
            print(f"  Raw Response: {response_text[:300]}")
