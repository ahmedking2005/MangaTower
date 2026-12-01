#!/usr/bin/env python3
"""Generate app/src/main/assets/extensions/catalog.json from research/v2-ext/index.json.

Bundle set = the 41 packages fixed by the v2.0.0 Stage-1 integration task
(30 WORKS + 9 CHALLENGE + 2 DEVICE-VERDICT from smoke/SMOKE-RESULTS.md).
Only language=="ar" sources are kept per package. Run from anywhere:
    python3 research/v2-ext/gen_catalog.py
"""
import glob
import json
import os
import sys

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
INDEX = os.path.join(ROOT, "research", "v2-ext", "index.json")
APKS_DIR = os.path.join(ROOT, "research", "v2-ext", "apks")
ASSETS_DIR = os.path.join(ROOT, "app", "src", "main", "assets", "extensions")
OUT = os.path.join(ASSETS_DIR, "catalog.json")
PREFIX = "eu.kanade.tachiyomi.extension."

WORKS = """all.fastestmanga all.mangaclub all.mangamulti all.namicomi all.yskcomics
ar.ariatoon ar.azora ar.comicsgate ar.comicverse ar.despairmanga ar.hizomanga
ar.kawiimanga ar.lavascans ar.lonertranslations ar.manga3asq ar.mangaailand
ar.mangaorigin ar.mangastarz ar.mangaswat ar.mangatales ar.mangatik ar.mangatime
ar.nijitranslations ar.oduto ar.onma ar.reuomanga ar.rocksmanga ar.teamx
ar.xsanomanga ar.yokai""".split()

CHALLENGE = """ar.alkhariqun ar.anyonemanga ar.areamanga ar.detectiveconanar
ar.hijala ar.mangadar ar.mangatek ar.stellarsaber ar.mangalink""".split()

DEVICE = {"ar.dilar": False, "ar.mangalek": True}  # needsCaptcha per task

NEEDS_CAPTCHA = {p: True for p in CHALLENGE}
NEEDS_CAPTCHA.update(DEVICE)
BUNDLE = WORKS + CHALLENGE + list(DEVICE)


def main() -> int:
    with open(INDEX, encoding="utf-8") as f:
        index = json.load(f)
    entries = {e["packageName"]: e for e in index["extensionList"]["extensions"]}
    os.makedirs(ASSETS_DIR, exist_ok=True)

    catalog = []
    for short in BUNDLE:
        pkg = PREFIX + short
        entry = entries.get(pkg)
        if entry is None:
            print(f"MISSING from index: {pkg}", file=sys.stderr)
            return 1
        apks = sorted(glob.glob(os.path.join(APKS_DIR, f"tachiyomi-{short}-v*.apk")))
        if len(apks) != 1:
            print(f"APK glob for {short}: {apks}", file=sys.stderr)
            return 1
        asset_file = os.path.basename(apks[0])
        # Copy the APK into the app assets (idempotent).
        dest = os.path.join(ASSETS_DIR, asset_file)
        if not os.path.exists(dest) or os.path.getsize(dest) != os.path.getsize(apks[0]):
            with open(apks[0], "rb") as src, open(dest, "wb") as dst:
                dst.write(src.read())
        sources = [
            {"id": s["id"], "name": s["name"], "language": s["language"], "homeUrl": s["homeUrl"]}
            for s in entry["sources"]
            if s["language"] == "ar"
        ]
        if not sources:
            print(f"NO ar sources: {pkg}", file=sys.stderr)
            return 1
        catalog.append({
            "packageName": pkg,
            "versionCode": int(entry["versionCode"]),
            "versionName": entry["versionName"],
            "assetFile": asset_file,
            "needsCaptcha": bool(NEEDS_CAPTCHA.get(short, False)),
            "sources": sources,
        })

    with open(OUT, "w", encoding="utf-8") as f:
        json.dump(catalog, f, ensure_ascii=False, indent=1)
    total = sum(os.path.getsize(os.path.join(ASSETS_DIR, c["assetFile"])) for c in catalog)
    print(f"catalog: {len(catalog)} packages, {sum(len(c['sources']) for c in catalog)} ar sources, "
          f"total asset bytes {total}")
    for c in catalog:
        assert os.path.exists(os.path.join(ASSETS_DIR, c["assetFile"])), c["assetFile"]
    print("all assetFiles verified present in", ASSETS_DIR)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
