"""TrackPro theme palettes: one source for the Kotlin palette file and shared/themes/themes.json.

Run from the repo root: python shared/themes/palettes.py check  -> contrast report
                         python shared/themes/palettes.py emit .   -> writes ThemePalettes.kt and themes.json
"""
import json, sys

ROLES = [
    # page
    "bgDeep", "bgCard", "bgElevated",
    # chrome
    "shell", "onShell", "onShellMuted",
    # actions
    "accent", "onAccent", "accentMuted",
    # text
    "textPrimary", "textMuted", "textFaint",
    # key figure
    "plate", "onPlate", "plateEdge", "signature",
    # states
    "deltaGood", "deltaBad", "danger",
    # lines and plots
    "sectorLine", "gridMinor", "gridMajor", "seriesPrimary", "seriesCompare",
    # map overlays
    "mapTrack", "mapBoundary", "mapMarkerOutline",
]

# Shared state inks, tuned per ground luminance.
DARK_STATES = dict(deltaGood="#3DDC84", deltaBad="#FFB020", danger="#FF5C5C")
LIGHT_STATES = dict(deltaGood="#1B7A3E", deltaBad="#985A00", danger="#B3141E")


def racing(vid, name_en, name_hu, light, **c):
    return dict(world="racing", id=vid, nameEn=name_en, nameHu=name_hu, light=light,
                mapStyle="positron" if light else "dark", **c)


# Each nation: shell = the racing colour as chrome, accent = the colour at full strength for
# what can be pressed, plate = the racing number plate. Colours follow the FIA list of
# international racing colours (body / numbers).
VARIANTS = [
    racing("it", "Italy", "Olasz", False,
           bgDeep="#170B0C", bgCard="#251214", bgElevated="#361C1F",
           shell="#8C0F17", onShell="#FFFFFF", onShellMuted="#F3C9CC",
           accent="#D3121D", onAccent="#FFFFFF", accentMuted="#B58A8D",
           textPrimary="#F7F1F1", textMuted="#D2BDBF", textFaint="#AE9497",
           plate="#F7F5EF", onPlate="#111111", plateEdge="#111111", signature="#F7F5EF",
           sectorLine="#3D2326", gridMinor="#2A1618", gridMajor="#43262A",
           seriesPrimary="#FF5A52", seriesCompare="#7CC4FF",
           mapTrack="#F7F5EF", mapBoundary="#6B3A3F", mapMarkerOutline="#170B0C", **DARK_STATES),
    racing("gb", "Britain", "Brit", False,
           bgDeep="#08130E", bgCard="#0F2219", bgElevated="#183224",
           shell="#0F4A31", onShell="#FFFFFF", onShellMuted="#C3E2D2",
           accent="#1A784C", onAccent="#FFFFFF", accentMuted="#8FB3A1",
           textPrimary="#F1F6F3", textMuted="#BCD0C5", textFaint="#93AD9F",
           plate="#F7F5EF", onPlate="#111111", plateEdge="#111111", signature="#F2C14E",
           sectorLine="#1F3A2D", gridMinor="#13271D", gridMajor="#244534",
           seriesPrimary="#F2C14E", seriesCompare="#7CC4FF",
           mapTrack="#F7F5EF", mapBoundary="#2E5A44", mapMarkerOutline="#08130E",
           deltaGood="#5BE89B", deltaBad="#FFB020", danger="#FF6B5E"),
    racing("fr", "France", "Francia", False,
           bgDeep="#070C18", bgCard="#0E182D", bgElevated="#172540",
           shell="#123B8C", onShell="#FFFFFF", onShellMuted="#C6D5F2",
           accent="#2563D9", onAccent="#FFFFFF", accentMuted="#8C9BB8",
           textPrimary="#F1F4FA", textMuted="#BDC8DE", textFaint="#95A3BF",
           plate="#F7F5EF", onPlate="#111111", plateEdge="#111111", signature="#F7F5EF",
           sectorLine="#1D2C4A", gridMinor="#121E36", gridMajor="#24365A",
           seriesPrimary="#FF6B5E", seriesCompare="#8FD3FF",
           mapTrack="#F7F5EF", mapBoundary="#33497A", mapMarkerOutline="#070C18", **DARK_STATES),
    racing("de", "Germany", "Német", True,
           bgDeep="#E7EAED", bgCard="#F7F8F9", bgElevated="#D6DBE0",
           shell="#BCC3CA", onShell="#101214", onShellMuted="#3A4148",
           accent="#B0121D", onAccent="#FFFFFF", accentMuted="#5D666F",
           textPrimary="#101214", textMuted="#454D55", textFaint="#5A636C",
           plate="#FFFFFF", onPlate="#A80F1A", plateEdge="#101214", signature="#A80F1A",
           sectorLine="#C3CAD1", gridMinor="#DCE1E6", gridMajor="#B9C1C9",
           seriesPrimary="#B0121D", seriesCompare="#1F5AA6",
           mapTrack="#101214", mapBoundary="#8C959E", mapMarkerOutline="#FFFFFF", **LIGHT_STATES),
    racing("be", "Belgium", "Belga", False,
           bgDeep="#0E0E0C", bgCard="#1A1A17", bgElevated="#282823",
           shell="#F2C300", onShell="#111111", onShellMuted="#3D3300",
           accent="#F2C300", onAccent="#111111", accentMuted="#A69C78",
           textPrimary="#F6F4EC", textMuted="#CFCBBC", textFaint="#A9A494",
           plate="#F2C300", onPlate="#111111", plateEdge="#111111", signature="#F2C300",
           sectorLine="#33322B", gridMinor="#201F1B", gridMajor="#3A3930",
           seriesPrimary="#F2C300", seriesCompare="#7CC4FF",
           mapTrack="#F2C300", mapBoundary="#5A5642", mapMarkerOutline="#0E0E0C",
           deltaGood="#3DDC84", deltaBad="#FF8A3D", danger="#FF5C5C"),
    racing("nl", "Netherlands", "Holland", False,
           bgDeep="#150C06", bgCard="#24150B", bgElevated="#351F11",
           shell="#9A3D0A", onShell="#FFFFFF", onShellMuted="#F6CFB6",
           accent="#FF6A13", onAccent="#1A0A02", accentMuted="#B39581",
           textPrimary="#FBF4EF", textMuted="#D9C4B6", textFaint="#B49C8C",
           plate="#F7F5EF", onPlate="#111111", plateEdge="#111111", signature="#F7F5EF",
           sectorLine="#3E2716", gridMinor="#2A190E", gridMajor="#47301D",
           seriesPrimary="#FF8A3D", seriesCompare="#7CC4FF",
           mapTrack="#F7F5EF", mapBoundary="#6B4630", mapMarkerOutline="#150C06", **DARK_STATES),
    racing("jp", "Japan", "Japán", True,
           bgDeep="#F2EDE0", bgCard="#FBF8F0", bgElevated="#E4DDCB",
           shell="#F2EDE0", onShell="#141210", onShellMuted="#4A4438",
           accent="#BC0F20", onAccent="#FFFFFF", accentMuted="#6A6252",
           textPrimary="#141210", textMuted="#4A4438", textFaint="#5E574A",
           plate="#FFFFFF", onPlate="#141210", plateEdge="#BC0F20", signature="#BC0F20",
           sectorLine="#D6CDB6", gridMinor="#E7E0CE", gridMajor="#CFC5AC",
           seriesPrimary="#BC0F20", seriesCompare="#1F5AA6",
           mapTrack="#141210", mapBoundary="#9C927B", mapMarkerOutline="#FBF8F0", **LIGHT_STATES),
    racing("hu", "Hungary", "Magyar", True,
           bgDeep="#F3F3EE", bgCard="#FCFCF9", bgElevated="#E2E3DB",
           shell="#1C6435", onShell="#FFFFFF", onShellMuted="#CFE6D7",
           accent="#C0141F", onAccent="#FFFFFF", accentMuted="#5D6560",
           textPrimary="#121412", textMuted="#454B47", textFaint="#5A615C",
           plate="#FFFFFF", onPlate="#111111", plateEdge="#1C6435", signature="#1C6435",
           sectorLine="#D2D5CB", gridMinor="#E4E6DE", gridMajor="#C3C8BC",
           seriesPrimary="#C0141F", seriesCompare="#1C6435",
           mapTrack="#121412", mapBoundary="#8E958C", mapMarkerOutline="#FCFCF9", **LIGHT_STATES),
]


def sheet(vid, name_en, name_hu, light, **c):
    return dict(world="sheet", id=vid, nameEn=name_en, nameHu=name_hu, light=light,
                mapStyle="positron" if light else "dark", **c)


PAPER_INK = dict(textPrimary="#141414", onPlate="#141414", plateEdge="#141414", onShell="#141414",
                 accent="#141414", mapTrack="#141414", mapMarkerOutline="#FFFFFF")
VARIANTS += [
    sheet("white", "Original", "Eredeti", True,
          bgDeep="#F5F2EA", bgCard="#FBF9F3", bgElevated="#E9E4D6",
          shell="#F5F2EA", onShellMuted="#57524A",
          onAccent="#F5F2EA", accentMuted="#6A655B",
          textMuted="#57524A", textFaint="#6A655B",
          plate="#F5F2EA", signature="#C8102E",
          sectorLine="#CFC8B6", gridMinor="#E4DECF", gridMajor="#CFC8B6",
          seriesPrimary="#141414", seriesCompare="#1F4FA8", mapBoundary="#9E9785",
          **PAPER_INK, **LIGHT_STATES),
    sheet("yellow", "Yellow copy", "Sárga másolat", True,
          bgDeep="#F2E5AE", bgCard="#F8EFC8", bgElevated="#E6D592",
          shell="#F2E5AE", onShellMuted="#524A2C",
          onAccent="#F2E5AE", accentMuted="#655C38",
          textMuted="#524A2C", textFaint="#625934",
          plate="#F2E5AE", signature="#B50E28",
          sectorLine="#D4C27E", gridMinor="#E6D79C", gridMajor="#D0BD74",
          seriesPrimary="#141414", seriesCompare="#1F4FA8", mapBoundary="#9C8C4E",
          **PAPER_INK, deltaGood="#1A6E37", deltaBad="#8A4F00", danger="#A50F1A"),
    sheet("pink", "Pink copy", "Rózsaszín másolat", True,
          bgDeep="#F2DCDA", bgCard="#F8EBEA", bgElevated="#E6C5C2",
          shell="#F2DCDA", onShellMuted="#57403E",
          onAccent="#F2DCDA", accentMuted="#6A504D",
          textMuted="#57403E", textFaint="#674D4A",
          plate="#F2DCDA", signature="#A80D26",
          sectorLine="#D9B9B5", gridMinor="#E8CFCC", gridMajor="#D4AFAA",
          seriesPrimary="#141414", seriesCompare="#1F4FA8", mapBoundary="#A07E7A",
          **PAPER_INK, deltaGood="#196C36", deltaBad="#874E00", danger="#A00C18"),
    sheet("night", "Night print", "Éjszakai nyomat", False,
          bgDeep="#0F0F0D", bgCard="#181816", bgElevated="#262622",
          shell="#0F0F0D", onShell="#EFEBE1", onShellMuted="#BDB8AC",
          accent="#EFEBE1", onAccent="#0F0F0D", accentMuted="#9C978B",
          textPrimary="#EFEBE1", textMuted="#BDB8AC", textFaint="#9C978B",
          plate="#0F0F0D", onPlate="#EFEBE1", plateEdge="#EFEBE1", signature="#FF5A5F",
          sectorLine="#33322D", gridMinor="#1F1F1C", gridMajor="#3A3934",
          seriesPrimary="#EFEBE1", seriesCompare="#7CB4FF",
          mapTrack="#EFEBE1", mapBoundary="#57554D", mapMarkerOutline="#0F0F0D", **DARK_STATES),
]


def dyno(vid, name_en, name_hu, light, **c):
    return dict(world="dyno", id=vid, nameEn=name_en, nameHu=name_hu, light=light,
                mapStyle="positron" if light else "dark", **c)


VARIANTS += [
    dyno("green", "Green grid", "Zöld rács", True,
         bgDeep="#F2F5F0", bgCard="#FFFFFF", bgElevated="#E3EBE5",
         shell="#123B2F", onShell="#FFFFFF", onShellMuted="#BFD8CC",
         accent="#17573F", onAccent="#FFFFFF", accentMuted="#58665F",
         textPrimary="#111412", textMuted="#46524C", textFaint="#56635C",
         plate="#FFFFFF", onPlate="#111412", plateEdge="#111412", signature="#D7263D",
         sectorLine="#D3DDD6", gridMinor="#DCE9E0", gridMajor="#A9CCB7",
         seriesPrimary="#D7263D", seriesCompare="#1E5AA8",
         mapTrack="#111412", mapBoundary="#7E9A8B", mapMarkerOutline="#FFFFFF", **LIGHT_STATES),
    dyno("blue", "Blue grid", "Kék rács", True,
         bgDeep="#F1F4F8", bgCard="#FFFFFF", bgElevated="#E2E9F2",
         shell="#14325C", onShell="#FFFFFF", onShellMuted="#C3D2E8",
         accent="#1D4E89", onAccent="#FFFFFF", accentMuted="#56627A",
         textPrimary="#10131A", textMuted="#454F61", textFaint="#556073",
         plate="#FFFFFF", onPlate="#10131A", plateEdge="#10131A", signature="#D7263D",
         sectorLine="#D2DAE6", gridMinor="#DCE5F1", gridMajor="#A6BEDD",
         seriesPrimary="#D7263D", seriesCompare="#1D4E89",
         mapTrack="#10131A", mapBoundary="#7D8DA6", mapMarkerOutline="#FFFFFF", **LIGHT_STATES),
    dyno("thermal", "Thermal paper", "Hőpapír", True,
         bgDeep="#F1F1EE", bgCard="#FAFAF8", bgElevated="#E2E2DE",
         shell="#2A2A28", onShell="#FFFFFF", onShellMuted="#C9C9C4",
         accent="#2A2A28", onAccent="#FFFFFF", accentMuted="#5E5E5A",
         textPrimary="#151514", textMuted="#4B4B48", textFaint="#5D5D59",
         plate="#FAFAF8", onPlate="#151514", plateEdge="#151514", signature="#151514",
         sectorLine="#D6D6D1", gridMinor="#E3E3DF", gridMajor="#C1C1BC",
         seriesPrimary="#151514", seriesCompare="#7A7A75",
         mapTrack="#151514", mapBoundary="#8F8F8A", mapMarkerOutline="#FAFAF8", **LIGHT_STATES),
    dyno("cell", "Night cell", "Éjszakai mérőcella", False,
         bgDeep="#0A0F0C", bgCard="#111915", bgElevated="#1A251F",
         shell="#0F261C", onShell="#E8F4EC", onShellMuted="#A3C2B0",
         accent="#3BD18A", onAccent="#03140B", accentMuted="#7E9688",
         textPrimary="#E8F4EC", textMuted="#A3BBAD", textFaint="#82998C",
         plate="#0A0F0C", onPlate="#E8F4EC", plateEdge="#3BD18A", signature="#3BD18A",
         sectorLine="#1E2E25", gridMinor="#13211A", gridMajor="#21402F",
         seriesPrimary="#FF6B6B", seriesCompare="#6FC3FF",
         mapTrack="#E8F4EC", mapBoundary="#2E5A43", mapMarkerOutline="#0A0F0C", **DARK_STATES),
]


def manual(vid, name_en, name_hu, light, **c):
    return dict(world="manual", id=vid, nameEn=name_en, nameHu=name_hu, light=light,
                mapStyle="positron" if light else "dark", **c)


VARIANTS += [
    manual("orange", "Orange cover", "Narancs borító", True,
           bgDeep="#F2EEE3", bgCard="#F9F7F0", bgElevated="#E5DFCF",
           shell="#E0501F", onShell="#141414", onShellMuted="#2A1106",
           accent="#141414", onAccent="#F9F7F0", accentMuted="#5F594C",
           textPrimary="#141414", textMuted="#4F4A3F", textFaint="#5F594C",
           plate="#F9F7F0", onPlate="#141414", plateEdge="#141414", signature="#E0501F",
           sectorLine="#141414", gridMinor="#E3DDCD", gridMajor="#C9C1AC",
           seriesPrimary="#C8401A", seriesCompare="#1F4F8A",
           mapTrack="#141414", mapBoundary="#958C77", mapMarkerOutline="#F9F7F0", **LIGHT_STATES),
    manual("blue", "Blue cover", "Kék borító", True,
           bgDeep="#EEF0F1", bgCard="#F8F9FA", bgElevated="#DDE2E6",
           shell="#1F4F8A", onShell="#FFFFFF", onShellMuted="#C9D8EC",
           accent="#141414", onAccent="#F8F9FA", accentMuted="#59606A",
           textPrimary="#141414", textMuted="#4A5058", textFaint="#5A6169",
           plate="#F8F9FA", onPlate="#141414", plateEdge="#141414", signature="#1F4F8A",
           sectorLine="#141414", gridMinor="#DEE3E7", gridMajor="#BFC8D0",
           seriesPrimary="#1F4F8A", seriesCompare="#C8401A",
           mapTrack="#141414", mapBoundary="#8B949D", mapMarkerOutline="#F8F9FA", **LIGHT_STATES),
    manual("workshop", "Workshop", "Sötét műhely", False,
           bgDeep="#15161A", bgCard="#1D1F24", bgElevated="#2A2D33",
           shell="#E0501F", onShell="#141414", onShellMuted="#2A1106",
           accent="#F2EEE3", onAccent="#141414", accentMuted="#9B9890",
           textPrimary="#F2EEE3", textMuted="#C3BFB4", textFaint="#A29E94",
           plate="#1D1F24", onPlate="#F2EEE3", plateEdge="#F2EEE3", signature="#FF7A45",
           sectorLine="#F2EEE3", gridMinor="#24262C", gridMajor="#3C3F47",
           seriesPrimary="#FF7A45", seriesCompare="#7CB4FF",
           mapTrack="#F2EEE3", mapBoundary="#555963", mapMarkerOutline="#15161A", **DARK_STATES),
]


def usual(vid, name_en, name_hu, accent, on_accent, **c):
    base = dict(world="usual", id=vid, nameEn=name_en, nameHu=name_hu, light=False, mapStyle="dark",
                bgDeep="#0F1115", bgCard="#1A1D23", bgElevated="#252932",
                shell="#0F1115", onShell="#F4F5F7", onShellMuted="#B4B8C0",
                accent=accent, onAccent=on_accent, accentMuted="#8A8F98",
                textPrimary="#F4F5F7", textMuted="#B4B8C0", textFaint="#959AA4",
                plate="#1A1D23", onPlate="#F4F5F7", plateEdge="#252932", signature=accent,
                sectorLine="#2A2E36", gridMinor="#20242B", gridMajor="#2F343D",
                seriesPrimary=accent, seriesCompare="#5AB8FF" if vid != "blue" else "#FF9F43",
                mapTrack="#F4F5F7", mapBoundary="#3A3F4A", mapMarkerOutline="#0F1115",
                deltaGood="#3DDC84", deltaBad="#FFB020", danger="#FF4D4F")
    base.update(c)
    return base


VARIANTS += [
    usual("orange", "Orange", "Narancs", "#FF6B1A", "#1F0E04"),
    usual("blue", "Blue", "Kék", "#4C8DFF", "#06142E"),
    usual("purple", "Purple", "Lila", "#A274FF", "#150A2E"),
    usual("teal", "Teal", "Türkiz", "#1FC8B4", "#03201C"),
]

WORLDS = [
    ("racing", "Racing colours", "Versenyszínek"),
    ("sheet", "Timing sheet", "Időmérő lap"),
    ("dyno", "Dyno sheet", "Fékpadlap"),
    ("manual", "Workshop manual", "Szerelési kézikönyv"),
    ("usual", "The usual", "A megszokott"),
]


def lum(hexc):
    h = hexc.lstrip('#')
    r, g, b = (int(h[i:i + 2], 16) / 255 for i in (0, 2, 4))
    f = lambda c: c / 12.92 if c <= 0.03928 else ((c + 0.055) / 1.055) ** 2.4
    return 0.2126 * f(r) + 0.7152 * f(g) + 0.0722 * f(b)


def cr(a, b):
    la, lb = lum(a), lum(b)
    hi, lo = max(la, lb), min(la, lb)
    return (hi + 0.05) / (lo + 0.05)


CHECKS = [
    # (fg, bg, min, why)
    ("textPrimary", "bgDeep", 7.0, "body text"), ("textPrimary", "bgCard", 7.0, "body text on card"),
    ("textMuted", "bgDeep", 4.5, "secondary text"), ("textMuted", "bgCard", 4.5, "secondary on card"),
    ("textFaint", "bgDeep", 4.5, "metadata"), ("textFaint", "bgCard", 4.5, "metadata on card"),
    ("textPrimary", "bgElevated", 4.5, "text on raised"),
    ("onAccent", "accent", 4.5, "button label"), ("accent", "bgDeep", 3.0, "button vs ground"),
    ("onShell", "shell", 4.5, "bar title"), ("onShellMuted", "shell", 4.5, "bar subtitle"),
    ("onPlate", "plate", 7.0, "key figure"),
    ("deltaGood", "bgCard", 4.5, "gain text"), ("deltaBad", "bgCard", 4.5, "loss text"),
    ("danger", "bgCard", 4.5, "fault text"), ("danger", "bgDeep", 4.5, "fault on ground"),
    ("seriesPrimary", "bgCard", 3.0, "trace"), ("seriesCompare", "bgCard", 3.0, "compare trace"),
    ("accentMuted", "bgCard", 3.0, "quiet icon"),
]


def check():
    bad = 0
    for v in VARIANTS:
        missing = [r for r in ROLES if r not in v]
        if missing:
            print(f"{v['world']}/{v['id']}: MISSING {missing}")
            bad += 1
            continue
        for fg, bg, mn, why in CHECKS:
            ratio = cr(v[fg], v[bg])
            if ratio < mn:
                bad += 1
                print(f"{v['world']:7}/{v['id']:9} {fg:14} on {bg:11} {ratio:5.2f} < {mn} ({why})")
    print(f"{len(VARIANTS)} variants, {bad} problems")
    return bad


def kt_color(h):
    return f"Color(0xFF{h.lstrip('#').upper()})"


def emit(root):
    import os
    lines = [
        "package com.example.trackpro.theme",
        "",
        "import androidx.compose.ui.graphics.Color",
        "",
        "// Generated by shared/themes/palettes.py, which also writes shared/themes/themes.json.",
        "// Edit the table there and run: python shared/themes/palettes.py emit . (from the repo root).",
        "",
        "internal val ThemePalettes: Map<ThemeId, TrackProColorScheme> = mapOf(",
    ]
    for v in VARIANTS:
        args = ",\n        ".join(f"{r} = {kt_color(v[r])}" for r in ROLES)
        lines.append(
            f"    ThemeId(ThemeWorld.{v['world'].upper()}, \"{v['id']}\") to TrackProColorScheme(\n"
            f"        {args},\n        isLight = {str(v['light']).lower()},\n"
            f"        mapStyle = MapStyle.{v['mapStyle'].upper()}\n    ),")
    lines[-1] = lines[-1].rstrip(',')
    lines.append(")")
    lines.append("")
    kt = os.path.join(root, "app/src/main/java/com/example/trackpro/theme/ThemePalettes.kt")
    open(kt, "w", encoding="utf-8", newline="\n").write("\n".join(lines))

    out = {
        "worlds": [
            {"id": w, "nameEn": en, "nameHu": hu,
             "variants": [{"id": v["id"], "nameEn": v["nameEn"], "nameHu": v["nameHu"],
                           "light": v["light"], "mapStyle": v["mapStyle"],
                           "colors": {r: v[r] for r in ROLES}}
                          for v in VARIANTS if v["world"] == w]}
            for w, en, hu in WORLDS
        ]
    }
    os.makedirs(os.path.join(root, "shared/themes"), exist_ok=True)
    js = os.path.join(root, "shared/themes/themes.json")
    open(js, "w", encoding="utf-8", newline="\n").write(json.dumps(out, ensure_ascii=False, indent=2) + "\n")
    print("wrote", kt, "and", js)


if __name__ == "__main__":
    if sys.argv[1] == "check":
        sys.exit(1 if check() else 0)
    elif sys.argv[1] == "emit":
        if check():
            sys.exit("contrast problems: fix before emitting")
        emit(sys.argv[2])
