#!/usr/bin/env bash
# Cross-compiles the unmodified Stockfish 11 sources in ./src for every platform
# bundled with Ultimate Chess. Requires zig (https://ziglang.org, or `pip install ziglang`).
#
#   ZIG="python3 -m ziglang" ./build.sh [output directory]
set -euo pipefail
cd "$(dirname "$0")"
ZIG="${ZIG:-zig}"
OUT="$(mkdir -p "${1:-../../core/src/main/resources/assets/ultimatechess/engine}" && cd "${1:-../../core/src/main/resources/assets/ultimatechess/engine}" && pwd)"
SRC=(benchmark bitbase bitboard endgame evaluate main material misc movegen movepick pawns
     position psqt search thread timeman tt uci ucioption syzygy/tbprobe)
COMMON=(-std=c++11 -O3 -DNDEBUG -DIS_64BIT -fno-exceptions -fno-rtti -flto=full -w -s)

build() { # <zig target> <file name> <extra flags...>
  local target="$1" name="$2"; shift 2
  local files=(); for f in "${SRC[@]}"; do files+=("src/$f.cpp"); done
  $ZIG c++ -target "$target" "${COMMON[@]}" "$@" "${files[@]}" -o "$OUT/$name" -lpthread
  echo "built $name"
}

pids=()
build x86_64-linux-musl    stockfish-linux-x64        -msse3 -mpopcnt -DUSE_POPCNT -static & pids+=($!)
build aarch64-linux-musl   stockfish-linux-arm64      -DUSE_POPCNT -static & pids+=($!)
for p in "${pids[@]}"; do wait "$p"; done
COMMON=(-std=c++11 -O3 -DNDEBUG -DIS_64BIT -fno-exceptions -fno-rtti -w -s)   # zig supports LTO for ELF only
pids=()
build x86_64-windows-gnu   stockfish-windows-x64.exe  -msse3 -mpopcnt -DUSE_POPCNT -static & pids+=($!)
build aarch64-windows-gnu  stockfish-windows-arm64.exe -DUSE_POPCNT -static & pids+=($!)
build x86_64-macos.11.0       stockfish-macos-x64        -msse3 -mpopcnt -DUSE_POPCNT & pids+=($!)
build aarch64-macos.11.0      stockfish-macos-arm64      -DUSE_POPCNT & pids+=($!)
for p in "${pids[@]}"; do wait "$p"; done
rm -f "$OUT"/*.pdb "$OUT"/*.lib
(cd "$OUT" && sha256sum stockfish-* | tee SHA256SUMS)
