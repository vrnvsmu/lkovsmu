import json

with open("1lko.vrngmu.ru.har", "r", encoding="utf-8") as f:
    har = json.load(f)

for i, entry in enumerate(har["log"]["entries"]):
    req = entry["request"]
    print(f"[{i+1}] {req['method']} {req['url']} -> Status: {entry['response']['status']}")
