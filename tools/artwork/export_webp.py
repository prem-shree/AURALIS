# Auralis - companion app for AirPods on Android
# SPDX-License-Identifier: GPL-3.0-only
"""Scales the renders to the size the app needs and stores them with transparency."""
import glob
import os
import sys

from PIL import Image, ImageChops, ImageFilter

source, target = sys.argv[1:3]


def load(name):
    path = os.path.join(source, f"{name}.png")
    return Image.open(path).convert("RGBA") if os.path.exists(path) else None


def save(image, resource, height, quality=90):
    image = image.resize((round(image.width * height / image.height), height), Image.LANCZOS)
    image.save(os.path.join(target, f"{resource}.webp"), quality=quality, alpha_quality=95, method=6)


for name, resource in {"left": "bud_left", "right": "bud_right"}.items():
    if (image := load(name)) is not None:
        save(image, resource, 900)

frames = sorted(glob.glob(os.path.join(source, "lid_*.png")))
for index, path in enumerate(frames):
    # Only the first and the last frame stand still long enough to be looked at.
    is_resting = index in (0, len(frames) - 1)
    name = os.path.splitext(os.path.basename(path))[0]
    save(load(name), name, 720 if is_resting else 576, 90 if is_resting else 82)

for side in ("left", "right"):
    if (image := load(f"layer_{side}")) is not None:
        save(image, f"layer_{side}", 720)

wall = load("layer_front")
if wall is not None and frames:
    # Taken from the open case itself, so that no seam shows where the wall ends. Its own render
    # only says which part of the picture is wall.
    open_case = load(os.path.splitext(os.path.basename(frames[-1]))[0])
    mask = wall.getchannel("A").filter(ImageFilter.MinFilter(3)).filter(ImageFilter.GaussianBlur(0.8))
    open_case.putalpha(ImageChops.multiply(open_case.getchannel("A"), mask))
    save(open_case, "layer_front", 720)
