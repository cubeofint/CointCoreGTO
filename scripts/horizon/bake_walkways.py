"""Bake Horizon's YZX station grids. Run python scripts/horizon/bake_walkways.py <grid directory>."""
from collections import deque
from pathlib import Path
import sys

import numpy as np


def main(directory):
    shell = np.load(directory / "shell.npy", mmap_mode="r")
    x, z = np.meshgrid(np.arange(-250, 251), np.arange(-250, 251))
    # The first slice is at Y=69. Feet at Y=112, head at Y=113.
    deck = (shell[42] != 0) & (shell[43] == 0) & (shell[44] == 0)
    # Reserve the whole construction site, the gate and the automatic boarding pads.
    deck &= ~((abs(x) <= 24) & (abs(z) <= 24))
    deck &= ~((x >= 164) & (x <= 188) & (abs(z) <= 17))
    deck &= (abs(x) - 24)**2 + (z - 116)**2 > 16

    reachable = np.zeros_like(deck)
    queue = deque([(0, 136)])
    while queue:
        i, j = queue.popleft()
        if abs(i) > 250 or abs(j) > 250:
            continue
        if not deck[j+250, i+250] or reachable[j+250, i+250]:
            continue
        reachable[j+250, i+250] = True
        queue.extend(((i-1, j), (i+1, j), (i, j-1), (i, j+1)))

    for name in ("core.npy", "exhibit.npy"):
        grid = np.load(directory / name, mmap_mode="r")
        if np.any(reachable & ((grid[42] == 0) | (grid[43] != 0) | (grid[44] != 0))):
            raise ValueError(f"{name} has a different deck layout")
    if not reachable.any():
        raise ValueError("No accessible arrival hall")
    out = Path(__file__).resolve().parents[2] / "src/main/resources/assets/cointcoregto/horizon/orbit_deck.nav"
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_bytes(np.packbits(reachable, bitorder="little").tobytes())
    print(f"{reachable.sum()} reachable deck blocks, {out.stat().st_size} bytes")


if __name__ == "__main__":
    main(Path(sys.argv[1]))
