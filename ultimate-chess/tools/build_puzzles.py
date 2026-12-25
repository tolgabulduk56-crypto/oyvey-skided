#!/usr/bin/env python3
"""Selects a balanced puzzle set from the Lichess puzzle database (https://database.lichess.org, CC0 1.0).

    python3 tools/build_puzzles.py <directory with CSV files> [puzzles per 100-point rating band]

Every CSV needs the standard header (PuzzleId,FEN,Moves,Rating,RatingDeviation,Popularity,NbPlays,Themes,...).
Output columns: id <tab> fen <tab> moves (uci, first one is the opponent's) <tab> rating <tab> themes
"""
import collections
import csv
import pathlib
import random
import sys

source = pathlib.Path(sys.argv[1])
per_band = int(sys.argv[2]) if len(sys.argv) > 2 else 500
target = pathlib.Path(__file__).parent.parent / "core/src/main/resources/assets/ultimatechess/data/puzzles.tsv"
DROP = {"master", "masterVsMaster", "superGM", "crushing", "advantage", "equality", "short", "long", "veryLong", "oneMove", "mate"}

bands = collections.defaultdict(list)
for path in sorted(source.rglob("*.csv")):
    with path.open(newline="", encoding="utf-8") as fh:
        for row in csv.DictReader(fh):
            if int(row["Popularity"]) >= 85 and int(row["RatingDeviation"]) <= 95 and int(row["NbPlays"]) >= 300:
                bands[int(row["Rating"]) // 100].append(row)

rng = random.Random(64)
chosen = []
for band, rows in sorted(bands.items()):
    # Round-robin over themes so that rare motifs are represented as well as forks and pins.
    by_theme = collections.defaultdict(list)
    rng.shuffle(rows)
    for row in rows:
        for theme in row["Themes"].split():
            if theme not in DROP:
                by_theme[theme].append(row)
    taken = set()
    themes = sorted(by_theme)
    while len(taken) < min(per_band, len(rows)) and themes:
        for theme in list(themes):
            pool = by_theme[theme]
            while pool and pool[-1]["PuzzleId"] in taken:
                pool.pop()
            if not pool:
                themes.remove(theme)
                continue
            row = pool.pop()
            taken.add(row["PuzzleId"])
            chosen.append(row)
            if len(taken) >= per_band:
                break

chosen.sort(key=lambda r: (int(r["Rating"]), r["PuzzleId"]))
with target.open("w", encoding="utf-8", newline="\n") as out:
    for r in chosen:
        themes = " ".join(t for t in r["Themes"].split() if t not in DROP)
        out.write("\t".join((r["PuzzleId"], r["FEN"], r["Moves"], r["Rating"], themes)) + "\n")
print(len(chosen), "puzzles,", target.stat().st_size, "bytes")
