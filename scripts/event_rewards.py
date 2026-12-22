"""Export the 鱼来 and Lavender 2026 reward rosters for Innova."""
import argparse
import csv
import gzip
import hashlib
import re
from collections import defaultdict
import sqlite3
import uuid
from datetime import datetime
from pathlib import Path

START = int(datetime.fromisoformat("2026-11-13T20:00:00+08:00").timestamp() * 1000)
THRESHOLD = 2 * 3600 * 1000


def offline_id(name):
    digest = hashlib.md5(("OfflinePlayer:" + name).encode(), usedforsecurity=False).digest()
    return str(uuid.UUID(bytes=digest, version=3))


def eligible(db):
    rows = db.execute("""
        SELECT u.uuid, u.name, SUM(s.session_end - MAX(s.session_start, ?)) AS online_ms
        FROM plan_sessions s JOIN plan_users u ON s.user_id = u.id
        WHERE s.server_id = 1 AND s.session_end > ? AND s.session_end > s.session_start
        GROUP BY u.uuid, u.name HAVING online_ms > ?
        ORDER BY u.name COLLATE NOCASE
    """, (START, START, THRESHOLD))
    seen = set()
    for uid, name, duration in rows:
        # Innova uses the exact-case Bukkit offline UUID. Never fall back to a name.
        if offline_id(name) != uid or name.lower() in seen:
            raise ValueError(f"Check player identity before awarding {name}")
        seen.add(name.lower())
        yield uid, name, duration


def lavender(logs):
    # Log timestamps are local server time (UTC+8). Match completed joins only.
    ids = {}
    joined = defaultdict(list)
    for archive in ("2026-12-18-10", "2026-12-19-1", "2026-12-19-2"):
        with gzip.open(logs / (archive + ".log.gz"), "rt", encoding="utf-8") as fp:
            for line in fp:
                auth = re.match(r"^\[\d\d:\d\d:\d\d\] \[User Authenticator #\d+/INFO\]: UUID of player (\w+) is ([0-9a-f-]+)$", line)
                if auth:
                    ids[auth[1]] = auth[2]
                login = re.match(r"^\[(\d\d:\d\d:\d\d)\] \[Server thread/INFO\]: (\w+)\[.*?\] logged in with entity id \d+ at ", line)
                if not login:
                    continue
                at = archive[:10] + " " + login[1]
                if "2026-12-18 20:00:00" <= at <= "2026-12-19 23:00:00":
                    name = login[2]
                    if ids.get(name) != offline_id(name):
                        raise ValueError(f"Check Lavender identity for {name}")
                    joined[name].append(at)
    if not joined:
        raise ValueError("No Lavender joins found")
    return {ids[n]: (n, times) for n, times in sorted(joined.items())}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("database", type=Path)
    parser.add_argument("logs", type=Path)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    with sqlite3.connect(args.database.resolve().as_uri() + "?mode=ro&immutable=1", uri=True) as db:
        players = list(eligible(db))
    if not players:
        raise ValueError("No eligible players")
    adventure = lavender(args.logs)
    koi = {uid: (name, ms) for uid, name, ms in players}
    args.output.mkdir(parents=True, exist_ok=True)
    for key, roster in (("koikoi", koi), ("lavender", adventure)):
        (args.output / (key + "-2026.txt")).write_text("".join(uid + "\n" for uid in roster), encoding="utf-8")
    with (args.output / "event-rewards.csv").open("w", encoding="utf-8-sig", newline="") as fp:
        writer = csv.writer(fp)
        writer.writerow(["UUID", "玩家名", "鱼来在线毫秒", "鱼来在线时长", "鱼来称号", "鱼来幸运星", "速通时段首次进入 Lavender（北京时间）", "时段内进入次数", "参与冒险速通活动幸运星", "应发幸运星总计"])
        for uid in sorted(koi.keys() | adventure.keys()):
            name, ms = koi.get(uid, ("", 0))
            other, times = adventure.get(uid, ("", []))
            hours = f"{ms//3600000}:{ms//60000%60:02}:{ms//1000%60:02}" if ms else ""
            writer.writerow([uid, name or other, ms or "", hours, "是" if ms else "", 8 if ms else 0,
                             times[0] if times else "", len(times), 8 if times else 0,
                             8 * ((uid in koi) + (uid in adventure))])
    print(f"Koikoi {len(koi)}, Lavender {len(adventure)}, both {len(koi.keys() & adventure.keys())}, "
          f"unique {len(koi.keys() | adventure.keys())}, stars {8 * (len(koi) + len(adventure))}")
