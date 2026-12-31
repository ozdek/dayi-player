"""Writes the AI assistant's list of settings (SettingsCatalogue.kt) from the Settings pages (ui/settings/*Page.kt, *Pages.kt).

Every Settings row with a fixed tag and an English label goes in, with its section, heading and caption, so the
assistant can say where a setting is and open it. A switch or a choice whose button only changes one AppSettings field
can also be changed by the assistant; the rest are "open only". Run it again after adding or moving Settings rows
(SettingsCatalogueTest fails until then):  python tools/ai/settings_catalogue.py
"""
import glob
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
PAGES = os.path.join(ROOT, "app/src/main/java/app/dayiplayer/ui/settings/*Page*.kt")
SETTINGS = os.path.join(ROOT, "app/src/main/java/app/dayiplayer/data/Settings.kt")
OUT = os.path.join(ROOT, "app/src/main/java/app/dayiplayer/data/ai/SettingsCatalogue.kt")

# The composable of each page and its name, in the order the list is written.
SECTIONS = {
    "ProfilesSection": "Profiles", "AiSection": "Connected services and AI", "ApiKeysSection": "Connected services and AI",
    "GeneralSection": "Language and start-up", "RemoteSection": "Remote and touch", "GuideSourcesPage": "TV guide", "GuideRefreshRow": "TV guide", "SportsLeaguesPage": "Sports", "SportsTeamsPage": "Sports", "RadioSceneryPage": "Radio", "SceneryLinks": "Radio", "RecordingSection": "Catch-up and recordings",
    "ParentalSection": "Parental control", "PlaylistsSection": "Playlists", "ChannelsPage": "Channels, logos and numbers", "GroupsPage": "Groups and channel list",
    "GuideSection": "TV guide", "SportsSection": "Sports",
    "PlayerPage": "Picture", "AudioPage": "Audio and subtitles", "SubtitlesPage": "Audio and subtitles", "ArchivePage": "Catch-up and recordings", "FilmsPage": "Films and series",
    "AdvancedPage": "Troubleshooting and connection",
    "ThemePage": "Theme and background", "BackgroundPage": "Theme and background", "ChannelListPage": "Groups and channel list",
    "LogosPage": "Channels, logos and numbers", "InfoBarPage": "On-screen info", "MenusPage": "Menus and search",
    "SearchPage": "Menus and search", "RadioPage": "Radio", "AboutSection": "About and help", "BackupRows": "Sync and backup", "CloudBackupRows": "Sync and backup",
    "SyncSection": "Sync and backup",
}
# The assistant explains these and opens them, but never changes them (PIN, profiles, keys, its own settings).
PROTECTED = {"Parental control", "Profiles", "Connected services and AI", "Sync and backup"}
# Its own settings on other pages (AI subtitles are the viewer's own switch), by the start of their tag.
PROTECTED_ROWS = ("setting_ai_",)


# Rows that open a picker instead of changing on OK: how the assistant changes them.
PICKERS = {
    "setting_theme": "Change.Choice(choices(AppTheme.entries), { it.theme.name }, { s, v -> s.withTheme(AppTheme.valueOf(v)) })",
    "setting_background": "Change.Choice(choices(BackgroundKind.entries), { it.backgroundKind.name }, { s, v -> s.copy(backgroundKind = BackgroundKind.valueOf(v)) })",
}


def balanced(s, i, open_ch, close_ch):
    """Index just past the bracket closing the one at s[i], skipping string literals."""
    depth, j, n = 0, i, len(s)
    while j < n:
        c = s[j]
        if c == '"':
            if s.startswith('"""', j):
                j = s.index('"""', j + 3) + 3
                continue
            j += 1
            while s[j] != '"':
                j += 2 if s[j] == "\\" else 1
        elif c == open_ch:
            depth += 1
        elif c == close_ch:
            depth -= 1
            if depth == 0:
                return j + 1
        j += 1
    raise ValueError("unbalanced at %d" % i)


def split_args(inner):
    """Top-level comma split of a call's arguments."""
    args, depth, start, j = [], 0, 0, 0
    while j < len(inner):
        c = inner[j]
        if c == '"':
            j += 1
            while inner[j] != '"':
                j += 2 if inner[j] == "\\" else 1
        elif c in "([{":
            depth += 1
        elif c in ")]}":
            depth -= 1
        elif c == "," and depth == 0:
            args.append(inner[start:j].strip())
            start = j + 1
        j += 1
    if inner[start:].strip():
        args.append(inner[start:].strip())
    return args


def literal(arg):
    m = re.match(r'^tf?\(\s*"((?:[^"\\]|\\.)*)"', arg)
    return m.group(1).replace('\\"', '"').replace("\\\\", "\\") if m else None


def named(args, name):
    for a in args:
        m = re.match(r"^%s\s*=\s*(.*)$" % name, a, re.S)
        if m:
            return m.group(1).strip()
    return None


UPDATE = r"(?:update|scope\.launch\s*\{\s*graph\.settings\.update|graph\.settings\.update)\s*\{\s*it\.copy\((\w+)\s*=\s*(.+?)\)\s*\}\s*\}?"


def setter(body):
    """(field, values) when the button only changes one AppSettings field; values None for a switch."""
    body = body.strip()
    if body.startswith("{") and body.endswith("}"):
        body = body[1:-1].strip()
    # A switch inside a group of settings: it.copy(group = it.group.copy(field = !it.group.field)).
    nested = re.fullmatch(r"(?:update|scope\.launch\s*\{\s*graph\.settings\.update)\s*\{\s*it\.copy\((\w+) = it\.\1\.copy\((\w+) = !it\.\1\.\2\)\)\s*\}\s*\}?", body)
    if nested:
        return "%s.%s" % nested.groups(), ("nested", nested.groups())
    m = re.fullmatch(UPDATE, body, re.S)
    if not m:
        return None
    field, expr = m.group(1), m.group(2).strip()
    if expr == "!it.%s" % field:
        return field, None
    m2 = re.fullmatch(r"listOf\((.*)\)\.after\(it\.%s\)" % field, expr, re.S)
    if m2:
        values = [v.strip() for v in m2.group(1).split(",")]
        if all(re.fullmatch(r"-?[\d_]+[Lf]?|-?[\d_]*\.\d+f?", v) for v in values):
            return field, ("numbers", values)
        return None
    m3 = re.fullmatch(r"(?:[\w.]+\.)?(\w+)\.entries\.after\(it\.%s\)" % field, expr)
    if m3:
        return field, ("enum", m3.group(1))
    return None


def kotlin_string(s):
    return '"' + s.replace("\\", "\\\\").replace('"', '\\"').replace("$", "\\$") + '"' if s is not None else "null"


def main():
    src = "\n".join(open(f, encoding="utf-8").read() for f in sorted(glob.glob(PAGES)))
    settings_src = open(SETTINGS, encoding="utf-8").read()
    # Which section each composable belongs to: sections by name, helpers by the section that calls them.
    funcs = [(m.start(), m.group(1)) for m in re.finditer(r"\n(?:private|internal) fun (\w+)\(", src)]
    owner = dict((name, SECTIONS[name]) for _, name in funcs if name in SECTIONS)
    for _ in range(3):
        for k, (start, name) in enumerate(funcs):
            end = funcs[k + 1][0] if k + 1 < len(funcs) else len(src)
            if name in owner:
                for _, helper in funcs:
                    if helper not in owner and re.search(r"\b%s\(" % helper, src[start:end]):
                        owner[helper] = owner[name]

    def where(i):
        name = None
        for start, n in funcs:
            if start < i:
                name = n
        return owner.get(name)

    def heading(i):
        hs = [m for m in re.finditer(r'Heading\(t\("((?:[^"\\]|\\.)*)"\)', src[:i])]
        # A heading counts only inside the same composable.
        fstart = max([s for s, _ in funcs if s < i] or [0])
        hs = [h for h in hs if h.start() > fstart]
        return hs[-1].group(1) if hs else None

    entries, seen = [], set()
    for m in re.finditer(r"\b(ToggleRow|ValueRow|NavRow)\(", src):
        kind, open_i = m.group(1), m.end() - 1
        if src[m.start() - 4:m.start()] == "fun ":
            continue
        close = balanced(src, open_i, "(", ")")
        args = split_args(src[open_i + 1:close - 1])
        label = literal(args[0]) if args else None
        if kind == "ValueRow":
            tag = args[2] if len(args) > 2 and not args[2].startswith(("caption", "swatch")) else named(args, "tag")
            rest = src[close:].lstrip()
            body = src[close:].lstrip()[:balanced(rest, 0, "{", "}")] if rest.startswith("{") else named(args, "onClick")
        elif kind == "ToggleRow":
            tag = named(args, "tag")
            body = args[2] if len(args) > 2 and not args[2].startswith(("modifier", "tag", "caption")) else named(args, "onToggle")
        else:
            tag = named(args, "tag")
            body = None
        if not tag or not re.fullmatch(r'"[\w]+"', tag) or not label:
            continue
        tag = tag.strip('"')
        section = where(m.start())
        if not section or tag in seen:
            continue
        seen.add(tag)
        caption = named(args, "caption")
        caption = literal(caption) if caption else None
        locked = section in PROTECTED or tag.startswith(PROTECTED_ROWS)
        change = PICKERS.get(tag) or setter(body) if body and kind != "NavRow" and not locked else None
        entries.append((tag, label, section, heading(m.start()), caption, kind, change))
        if "--missed" in sys.argv and change is None and kind != "NavRow" and not locked:
            print("MISSED", tag, "::", " ".join((body or "").split())[:170])

    order = list(SECTIONS.values())
    entries.sort(key=lambda e: order.index(e[2]))

    enums = set(re.findall(r"enum class (\w+)", settings_src))
    lines = []
    for tag, label, section, head, caption, kind, change in entries:
        head_s = kotlin_string(head)
        base = "%s, %s, %s, %s, %s" % (kotlin_string(tag), kotlin_string(label), kotlin_string(section), head_s, kotlin_string(caption))
        if change is None:
            lines.append("    SettingInfo(%s)," % base)
            continue
        if isinstance(change, str):
            lines.append("    SettingInfo(%s, %s)," % (base, change))
            continue
        field, values = change
        if values is not None and values[0] == "nested":
            group, name = values[1]
            how = "Change.Switch({ it.%s }, { s, v -> s.copy(%s = s.%s.copy(%s = v)) })" % (field, group, group, name)
        elif values is None:
            how = "Change.Switch({ it.%s }, { s, v -> s.copy(%s = v) })" % (field, field)
        elif values[0] == "enum":
            name = values[1]
            if name not in enums:
                lines.append("    SettingInfo(%s)," % base)
                continue
            how = "Change.Choice(choices(%s.entries), { it.%s.name }, { s, v -> s.copy(%s = %s.valueOf(v)) })" % (name, field, field, name)
        else:
            nums = values[1]
            conv = "toLong()" if nums[0].endswith("L") else "toFloat()" if ("." in nums[0] or nums[0].endswith("f")) else "toInt()"
            shown = [n.rstrip("Lf").replace("_", "") for n in nums]
            how = "Change.Choice(listOf(%s).map { it to it }, { it.%s.toString() }, { s, v -> s.copy(%s = v.%s) })" % (
                ", ".join('"%s"' % n for n in shown), field, field, conv)
        lines.append("    SettingInfo(%s, %s)," % (base, how))

    out = (
        "// Written by tools/ai/settings_catalogue.py from the Settings pages: run it again after changing Settings rows.\n"
        "package app.dayiplayer.data.ai\n\n"
        "import app.dayiplayer.data.*\n\n"
        "/** Every Settings row the assistant knows: %d rows, %d of them it can change. */\n"
        "internal val SETTINGS_CATALOGUE: List<SettingInfo> = listOf(\n%s\n)\n"
    ) % (len(entries), sum(1 for e in entries if e[6]), "\n".join(lines))
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, "w", encoding="utf-8", newline="\n") as f:
        f.write(out)
    print("rows", len(entries), "changeable", sum(1 for e in entries if e[6]))


if __name__ == "__main__":
    sys.exit(main())
