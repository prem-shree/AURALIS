# Auralis - companion app for AirPods on Android
# SPDX-License-Identifier: GPL-3.0-only
"""Scales the renders to the size the app needs and stores them with transparency."""
import os
import sys

from PIL import Image

HEIGHT = 900
NAMES = {"left": "bud_left", "right": "bud_right", "case": "case_closed", "case_open": "case_open"}

source, target = sys.argv[1:3]
for name, resource in NAMES.items():
    path = os.path.join(source, f"{name}.png")
    if not os.path.exists(path):
        print("skipped", name)
        continue
    image = Image.open(path).convert("RGBA")
    image = image.resize((round(image.width * HEIGHT / image.height), HEIGHT), Image.LANCZOS)
    image.save(os.path.join(target, f"{resource}.webp"), quality=90, alpha_quality=95, method=6)
