#!/usr/bin/env python3
"""Makes app/src/main/assets/headphones.tsv from OPRA's list of headphone presets.

    gh api repos/opra-project/OPRA/contents/dist/database_v1.jsonl?ref=COMMIT \
        -H 'Accept: application/vnd.github.raw' > database_v1.jsonl
    python3 tools/headphones.py database_v1.jsonl COMMIT DATE

COMMIT is the last one of dist/database_v1.jsonl in https://github.com/opra-project/OPRA, and DATE its day.
After an update, change both in NOTICES too.
"""
import json
import pathlib
import re
import sys

OUT = pathlib.Path(__file__).parent.parent / "app/src/main/assets/headphones.tsv"
HEAD = """\
# Headphone presets from OPRA, https://github.com/opra-project/OPRA
# Commit {commit} of {date}. The author of each preset is in its line.
# License: Creative Commons Attribution-ShareAlike 4.0, https://creativecommons.org/licenses/by-sa/4.0/
# Changed for Glaida by tools/headphones.py: another format, without preamps, pictures, links, repeated presets
# and presets that use other kinds of filters. This file has the same license.
"""
TYPES = {"peak_dip": "P", "low_shelf": "L", "high_shelf": "H"}


def full_name(vendor, product):
    """Some products already start with the name of their maker."""
    return product if re.match(re.escape(vendor) + r"\b", product, re.I) else f"{vendor} {product}"


def details(text):
    """"Target_Harman_IEM" becomes "Harman IEM target"."""
    text = re.sub(r"^Target_(\w+)", lambda m: m[1].replace("_", " ") + " target", text.strip())
    return re.sub(r"^HRTF_\w+", lambda m: m[0].replace("_", " "), text)


def band(b):
    return f"{TYPES[b['type']]}{b['frequency']:g},{b['gain_db']:g},{b['q']:g}"


def place(line):
    """oratory1990's own presets first, then those made from their measurements."""
    author, text, _ = line.split("\t")
    return author != "oratory1990", "oratory1990" not in text, author != "AutoEQ", text.lower(), line


def main(source, commit, date):
    rows = [json.loads(line) for line in open(source, encoding="utf-8") if line.strip()]
    vendors = {r["id"]: r["data"]["name"].strip() for r in rows if r["type"] == "vendor"}
    products = {r["id"]: full_name(vendors[r["data"]["vendor_id"]], r["data"]["name"].strip()) for r in rows if r["type"] == "product"}
    models, skipped = {}, 0
    for eq in (r["data"] for r in rows if r["type"] == "eq"):
        bands = eq["parameters"]["bands"]
        if eq["type"] != "parametric_eq" or not bands or any(b["type"] not in TYPES for b in bands):
            skipped += 1
            continue
        fields = [eq["author"].strip(), details(eq["details"]), " ".join(map(band, bands))]
        assert not any("\t" in f or "\n" in f for f in fields), fields
        # A set, because a few presets are in the list twice.
        models.setdefault(products[eq["product_id"]], set()).add("\t".join(fields))
    with open(OUT, "w", encoding="utf-8", newline="\n") as out:
        out.write(HEAD.format(commit=commit, date=date))
        for name in sorted(models, key=lambda n: (n.lower(), n)):
            out.write(f">{name}\n")
            out.writelines(line + "\n" for line in sorted(models[name], key=place))
    print(f"{len(models)} headphones, {sum(map(len, models.values()))} presets, {skipped} skipped")


if __name__ == "__main__":
    main(*sys.argv[1:])
