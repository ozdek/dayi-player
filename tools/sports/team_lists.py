#!/usr/bin/env python3
"""Refreshes the team lists that ship inside the app, so a team can be found when ESPN can't be reached.

The Release workflow runs this before it builds the APK; run it by hand to renew the committed copy:

    python3 tools/sports/team_lists.py

One line per team: league, ESPN id (EuroLeague: its own club code), name, then its other names, tab-separated. The names are read as
EspnJson.teams reads them (the EuroLeague, which ESPN hasn't, comes from its own API). A league whose answer fails, or has far fewer teams than before, keeps the list it had.
"""
import json
import re
import urllib.request
from concurrent.futures import ThreadPoolExecutor
from datetime import date
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
LEAGUES = ROOT / "core/src/main/kotlin/app/dayiplayer/core/sports/Leagues.kt"
OUT = ROOT / "core/src/main/resources/app/dayiplayer/core/sports/teams.tsv"
BASE = "https://site.api.espn.com/apis/site/v2/sports"
EUROLEAGUE = "https://api-live.euroleague.net/v2/competitions/E/seasons"
NAMES = ("displayName", "shortDisplayName", "name", "location", "nickname", "abbreviation")
# A list this much shorter than the last one is taken for a cut-off answer.
KEEP = 0.7


def leagues():
    """(id, query) of every league in Leagues.kt that can have a team list."""
    text = LEAGUES.read_text(encoding="utf-8")
    ids = re.findall(r'"((?:soccer|football|basketball|hockey|baseball|rugby|rugby-league|volleyball|lacrosse|australian-football)/[\w.-]+)"', text)
    queries = dict(re.findall(r'"([\w-]+/[\w.-]+)",[^\n]*(?:\n[^\n]*?)??query = "([^"]*)"', text))
    return [(i, queries.get(i, "")) for i in dict.fromkeys(ids)]


def clean(value):
    return " ".join(str(value).split())


def parse(answer):
    teams = {}
    for sport in answer["sports"]:
        for league in sport["leagues"]:
            for entry in league["teams"]:
                team = entry["team"]
                names = {k: clean(v) for k, v in team.items() if k in NAMES and v is not None and clean(v)}
                name = names.get("displayName") or names.get("name")
                ident = clean(team.get("id") or "")
                if name and ident:
                    teams[ident] = [ident, name] + list(dict.fromkeys(v for v in names.values() if v != name))
    return sorted(teams.values(), key=lambda t: (t[1], t[0]))


def parse_euroleague(answer):
    """The EuroLeague's own clubs, read as EuroLeague.kt names them: the short name first."""
    teams = []
    for club in answer["data"]:
        names = [clean(club[k]) for k in ("abbreviatedName", "name", "editorialName") if club.get(k) and club[k] != "Real"]
        ident = clean(club.get("code") or "")
        if names and ident:
            teams.append([ident] + list(dict.fromkeys(names)))
    return sorted(teams, key=lambda t: (t[1], t[0]))


def fetch(league):
    ident, query = league
    url, read = f"{BASE}/{ident}/teams?limit=1000{query}", parse
    if ident == "basketball/euroleague":
        today = date.today()
        season = today.year if today.month >= 7 else today.year - 1
        url, read = f"{EUROLEAGUE}/E{season}/clubs", parse_euroleague
    request = urllib.request.Request(url, headers={"User-Agent": "team-lists"})
    for attempt in range(3):
        try:
            with urllib.request.urlopen(request, timeout=20) as response:
                return ident, read(json.load(response))
        except Exception as e:  # anything wrong keeps the old list
            error = e
    print(f"{ident}: {error}")
    return ident, None


def old_lists():
    lists = {}
    if OUT.exists():
        for line in OUT.read_text(encoding="utf-8").splitlines():
            league, *team = line.split("\t")
            lists.setdefault(league, []).append(team)
    return lists


def main():
    old = old_lists()
    with ThreadPoolExecutor(8) as pool:
        fetched = dict(pool.map(fetch, leagues()))
    lines, kept = [], []
    for league, teams in fetched.items():
        before = old.get(league, [])
        if before and len(teams or []) < KEEP * len(before):
            kept.append(league)
            teams = before
        lines += ["\t".join([league] + team) for team in teams or []]
    if kept:
        print(f"::warning::Team lists not refreshed, the old ones stay: {', '.join(kept)}")
    OUT.parent.mkdir(parents=True, exist_ok=True)
    new = OUT.with_suffix(".new")
    new.write_text("".join(line + "\n" for line in lines), encoding="utf-8")
    new.replace(OUT)
    print(f"{len(lines)} teams in {len({line.split(chr(9))[0] for line in lines})} leagues")


if __name__ == "__main__":
    main()
