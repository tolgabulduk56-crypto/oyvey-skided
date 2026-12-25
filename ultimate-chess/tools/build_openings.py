#!/usr/bin/env python3
"""Builds core/src/main/resources/assets/ultimatechess/data/openings.tsv.

Source: https://github.com/lichess-org/chess-openings (CC0 1.0). Usage:
    python3 tools/build_openings.py <path to a clone of chess-openings>
The output has one line per named variation: ECO <tab> name <tab> moves in SAN without numbers.
"""
import pathlib
import re
import sys

source = pathlib.Path(sys.argv[1])
target = pathlib.Path(__file__).parent.parent / "core/src/main/resources/assets/ultimatechess/data/openings.tsv"
target.parent.mkdir(parents=True, exist_ok=True)
rows = []
for name in "abcde":
    for line in (source / f"{name}.tsv").read_text(encoding="utf-8").splitlines()[1:]:
        eco, title, pgn = line.split("\t")
        rows.append((eco, title, re.sub(r"\d+\.+\s*", "", pgn).strip()))
target.write_text("".join("\t".join(r) + "\n" for r in rows), encoding="utf-8")
print(len(rows), "variations,", target.stat().st_size, "bytes")
