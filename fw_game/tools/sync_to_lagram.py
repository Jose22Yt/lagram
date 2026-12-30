#!/usr/bin/env python3
"""
Copies the clean Fire & Water web client (fw_game/client/) into LaGram's
Android assets folder (TMessagesProj/src/main/assets/fw_game/).
Zero external build tools required.
"""

import shutil
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "client"
DST = ROOT.parent / "TMessagesProj" / "src" / "main" / "assets" / "fw_game"

INCLUDE = ["index.html", "styles.css", "src", "data"]


def main() -> int:
    if DST.exists():
        shutil.rmtree(DST)
    DST.mkdir(parents=True, exist_ok=True)

    total_bytes = 0
    file_count = 0
    for item in INCLUDE:
        sp = SRC / item
        dp = DST / item
        if sp.is_dir():
            shutil.copytree(sp, dp)
            for f in dp.rglob("*"):
                if f.is_file():
                    total_bytes += f.stat().st_size
                    file_count += 1
        elif sp.is_file():
            shutil.copy2(sp, dp)
            total_bytes += dp.stat().st_size
            file_count += 1
        else:
            raise FileNotFoundError(f"Missing client item: {sp}")

    print(f"Synced {file_count} files ({total_bytes / 1024:.1f} KB) -> {DST}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
