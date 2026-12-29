# Auralis - companion app for AirPods on Android
# SPDX-License-Identifier: GPL-3.0-only
"""Models and renders the earbuds and the case shown in the app.

The shapes are modelled from scratch as smooth unions of simple solids, roughly after the published
outer dimensions. No Apple artwork, CAD data or photographs are involved.

    pip install bpy numpy scikit-image pillow
    python render_hardware.py OUTPUT_DIR [--draft] [--only left,right,case,case_open]
    python render_hardware.py OUTPUT_DIR [--draft] --only layers
    python export_webp.py OUTPUT_DIR ../../designsystem/src/main/res/drawable-nodpi
"""
import argparse
import math
import os

import bpy
import numpy as np
from skimage.measure import marching_cubes

# Solids are signed distance fields in millimetres: negative inside, positive outside.


def grid(low, high, step):
    axes = [np.arange(l, h, step, dtype=np.float32) for l, h in zip(low, high)]
    return np.meshgrid(*axes, indexing="ij")


def smooth_min(a, b, k):
    h = np.maximum(k - np.abs(a - b), 0) / k
    return np.minimum(a, b) - h * h * k / 4


def smooth_max(a, b, k):
    return -smooth_min(-a, -b, k)


def rotation(axis):
    """Matrix whose first row is the normalised [axis]."""
    x = np.array(axis, dtype=np.float64)
    x /= np.linalg.norm(x)
    y = np.cross([0, 0, 1.0], x)
    y /= np.linalg.norm(y)
    return np.stack([x, y, np.cross(x, y)])


def local(p, centre, axis):
    m = rotation(axis)
    q = [p[i] - centre[i] for i in range(3)]
    return [m[r, 0] * q[0] + m[r, 1] * q[1] + m[r, 2] * q[2] for r in range(3)]


def ellipsoid(p, centre, radii, axis=(1, 0, 0)):
    q = local(p, centre, axis)
    k0 = np.sqrt(sum((q[i] / radii[i]) ** 2 for i in range(3)))
    k1 = np.sqrt(sum((q[i] / radii[i] ** 2) ** 2 for i in range(3)))
    return k0 * (k0 - 1) / np.maximum(k1, 1e-4)


def stem(p, top, bottom, rx, ry, taper):
    """Upright capsule with an elliptical, slightly tapering cross-section."""
    t = np.clip((top[2] - p[2]) / (top[2] - bottom[2]), 0, 1)
    cx = top[0] + (bottom[0] - top[0]) * t
    cy = top[1] + (bottom[1] - top[1]) * t
    scale = 1 - taper * t
    x, y = (p[0] - cx) / (rx * scale), (p[1] - cy) / (ry * scale)
    radial = (np.sqrt(x * x + y * y) - 1) * min(rx, ry) * scale
    return smooth_max(radial, np.maximum(bottom[2] - p[2], p[2] - top[2]), 1.6)


NOZZLE_AXIS = (0.86, -0.46, -0.22)
NOZZLE_TIP = (10.6, -5.4, 5.0)
VENT_AXIS = (-0.55, -0.72, 0.42)
STEM_TOP = (-3.4, 0.6, 9.0)
STEM_BOTTOM = (-5.0, 0.2, -14.6)


def bud_field(p):
    """Left bud. Its speaker points to the right, towards the head; the right bud is the mirror image."""
    head = ellipsoid(p, (0.2, 0, 8.2), (8.5, 7.9, 8.0), (1, -0.35, -0.1))
    nozzle = ellipsoid(p, (5.6, -2.9, 6.4), (7.2, 5.7, 6.2), NOZZLE_AXIS)
    body = smooth_min(head, nozzle, 4.5)
    body = smooth_min(body, stem(p, STEM_TOP, STEM_BOTTOM, 3.15, 3.5, 0.04), 4.2)

    # Seat of the speaker grille: a flat cut across the tip with a fine groove around the mesh.
    q = local(p, NOZZLE_TIP, NOZZLE_AXIS)
    body = smooth_max(body, q[0] - 0.35, 1.6)
    rim = np.sqrt((q[1] / 3.75) ** 2 + (q[2] / 4.55) ** 2) - 1
    groove = np.maximum(np.abs(rim) * 4.0 - 0.17, np.abs(q[0] - 0.35) - 0.45)
    body = smooth_max(body, -groove, 0.25)

    # Shallow recess where the stem is pressed.
    recess = ellipsoid(p, (-4.65, -4.75, -4.4), (1.65, 1.75, 6.0), (1, 0, 0.0))
    return smooth_max(body, -recess, 0.7)


def rounded_slab(p, half_width, half_depth, half_height, corner, edge):
    """Pebble: a rounded rectangle seen from the front, softly rounded towards front and back."""
    qx, qz = np.abs(p[0]) - (half_width - corner), np.abs(p[2]) - (half_height - corner)
    flat = np.sqrt(np.maximum(qx, 0) ** 2 + np.maximum(qz, 0) ** 2) + np.minimum(np.maximum(qx, qz), 0) - corner
    a, b = flat + edge, np.abs(p[1]) - (half_depth - edge)
    return np.sqrt(np.maximum(a, 0) ** 2 + np.maximum(b, 0) ** 2) + np.minimum(np.maximum(a, b), 0) - edge


CASE = dict(half_width=25.0, half_depth=10.6, half_height=23.1, corner=19.5, edge=9.6)
SEAM = 7.2


def case_field(p):
    body = rounded_slab(p, **CASE)
    seam = np.maximum(np.abs(p[2] - SEAM) - 0.16, -(body + 0.9))
    return smooth_max(body, -seam, 0.3)


def case_bottom_field(p):
    body = smooth_max(rounded_slab(p, **CASE), p[2] - (SEAM - 0.1), 0.9)
    inner = {**CASE, "half_width": 23.3, "half_depth": 8.9, "edge": 8.2}
    tray = np.maximum(rounded_slab(p, **inner), -(p[2] - (SEAM - 1.6)))
    body = smooth_max(body, -tray, 0.5)
    for side in (-1, 1):
        well = np.sqrt((p[0] - side * 10.6) ** 2 + (p[1] + 0.2) ** 2) - 7.2
        body = smooth_max(body, -np.maximum(well, -(p[2] - (SEAM - 13))), 1.2)
    return body


def case_lid_field(p):
    outer = smooth_max(rounded_slab(p, **CASE), (SEAM + 0.1) - p[2], 0.9)
    inner = {"half_width": 23.2, "half_depth": 8.8, "half_height": 21.3, "corner": 17.8, "edge": 8.0}
    return smooth_max(outer, -rounded_slab(p, **inner), 0.6)


def mesh_from(name, field, low, high, step, mirror=False):
    p = grid(low, high, step)
    vertices, faces, _, _ = marching_cubes(field(p), 0.0, spacing=(step,) * 3)
    vertices += np.array(low)
    if mirror:
        vertices[:, 0] *= -1
        faces = faces[:, ::-1]
    mesh = bpy.data.meshes.new(name)
    mesh.from_pydata(vertices.tolist(), [], faces[:, ::-1].tolist())
    mesh.polygons.foreach_set("use_smooth", [True] * len(mesh.polygons))
    mesh.update()
    item = bpy.data.objects.new(name, mesh)
    bpy.context.collection.objects.link(item)
    smooth = item.modifiers.new("smooth", "SMOOTH")
    smooth.factor, smooth.iterations = 0.5, 6
    return item


class Nodes:
    """Small helper to write shader maths as expressions."""

    def __init__(self, material):
        self.tree = material.node_tree
        self.tree.nodes.clear()

    def add(self, kind, **values):
        node = self.tree.nodes.new(kind)
        for key, value in values.items():
            setattr(node, key, value)
        return node

    def link(self, source, target):
        self.tree.links.new(source, target)

    def math(self, operation, a, b=None, c=None):
        node = self.add("ShaderNodeMath", operation=operation)
        for index, value in enumerate((a, b, c)):
            if value is None:
                continue
            if isinstance(value, (int, float)):
                node.inputs[index].default_value = value
            else:
                self.link(value, node.inputs[index])
        return node.outputs[0]

    def dot(self, vector, constant):
        node = self.add("ShaderNodeVectorMath", operation="DOT_PRODUCT")
        self.link(vector, node.inputs[0])
        node.inputs[1].default_value = constant
        return node.outputs["Value"]

    def offset(self, vector, constant):
        node = self.add("ShaderNodeVectorMath", operation="SUBTRACT")
        self.link(vector, node.inputs[0])
        node.inputs[1].default_value = constant
        return node.outputs["Vector"]

    def step(self, value, edge, softness):
        """1 below [edge], 0 above."""
        node = self.add("ShaderNodeMapRange", interpolation_type="SMOOTHSTEP")
        self.link(value, node.inputs["Value"])
        node.inputs["From Min"].default_value = edge - softness
        node.inputs["From Max"].default_value = edge + softness
        node.inputs["To Min"].default_value = 1
        node.inputs["To Max"].default_value = 0
        return node.outputs["Result"]

    def principled(self, colour, roughness, metallic=0.0, coat=0.0, subsurface=0.0):
        node = self.add("ShaderNodeBsdfPrincipled")
        node.inputs["Base Color"].default_value = (*colour, 1)
        node.inputs["Roughness"].default_value = roughness
        node.inputs["Metallic"].default_value = metallic
        node.inputs["Coat Weight"].default_value = coat
        node.inputs["Coat Roughness"].default_value = 0.06
        node.inputs["Subsurface Weight"].default_value = subsurface
        node.inputs["Subsurface Radius"].default_value = (1.2, 1.1, 1.0)
        node.inputs["Subsurface Scale"].default_value = 0.6
        return node

    def mix(self, factor, below, above):
        node = self.add("ShaderNodeMixShader")
        self.link(factor, node.inputs["Fac"])
        self.link(below, node.inputs[1])
        self.link(above, node.inputs[2])
        return node.outputs[0]

    def finish(self, shader):
        self.link(shader, self.add("ShaderNodeOutputMaterial").inputs["Surface"])


WHITE = (0.80, 0.81, 0.825)


def new_material(name):
    material = bpy.data.materials.new(name)
    return material, Nodes(material)


def plastic():
    material, n = new_material("plastic")
    n.finish(n.principled(WHITE, 0.2, coat=0.6, subsurface=0.12).outputs[0])
    return material


def bud_material(mirror):
    """White plastic with speaker grille, vent, microphone and contact ring painted in by position."""
    material, n = new_material("bud")
    geometry = n.add("ShaderNodeTexCoord").outputs["Object"]
    if mirror:
        flip = n.add("ShaderNodeVectorMath", operation="MULTIPLY")
        n.link(geometry, flip.inputs[0])
        flip.inputs[1].default_value = (-1, 1, 1)
        geometry = flip.outputs["Vector"]

    def ellipse(centre, axis, ry, rz, reach):
        m = rotation(axis)
        q = n.offset(geometry, centre)
        u, v, w = (n.dot(q, tuple(m[i])) for i in range(3))
        squared = n.math("ADD", n.math("POWER", n.math("DIVIDE", v, ry), 2.0), n.math("POWER", n.math("DIVIDE", w, rz), 2.0))
        inside = n.step(n.math("SQRT", squared), 1.0, 0.015)
        return n.math("MULTIPLY", inside, n.step(n.math("MULTIPLY", u, -1.0), reach, 0.05)), v, w

    def perforated(v, w, pitch):
        """Rows of holes, every other row shifted by half a hole."""
        row = n.math("DIVIDE", w, pitch * 0.866)
        shift = n.math("MULTIPLY", n.math("MODULO", n.math("FLOOR", row), 2.0), 0.5)
        a = n.math("SUBTRACT", n.math("FRACT", n.math("ADD", n.math("DIVIDE", v, pitch), shift)), 0.5)
        b = n.math("SUBTRACT", n.math("FRACT", row), 0.5)
        distance = n.math("SQRT", n.math("ADD", n.math("MULTIPLY", a, a), n.math("MULTIPLY", b, b)))
        return n.step(distance, 0.3, 0.07)

    shader = n.principled(WHITE, 0.19, coat=0.7, subsurface=0.12).outputs[0]
    steel = n.principled((0.17, 0.175, 0.185), 0.42, metallic=0.9).outputs[0]
    hole = n.principled((0.006, 0.006, 0.007), 0.75).outputs[0]

    grille, v, w = ellipse(NOZZLE_TIP, NOZZLE_AXIS, 3.62, 4.42, 1.6)
    shader = n.mix(grille, shader, n.mix(perforated(v, w, 0.46), steel, hole))
    vent, v, w = ellipse((-4.6, -5.3, 11.0), VENT_AXIS, 1.05, 2.7, 3.0)
    shader = n.mix(vent, shader, n.mix(perforated(v, w, 0.4), steel, hole))

    height = n.dot(geometry, (0, 0, 1))
    ring = n.math("MULTIPLY", n.step(height, -13.15, 0.03), n.math("SUBTRACT", 1.0, n.step(height, -14.15, 0.03)))
    shader = n.mix(ring, shader, n.principled((0.62, 0.62, 0.64), 0.22, metallic=1.0).outputs[0])
    n.finish(shader)
    return material


def area_light(name, location, target, size, power, colour=(1, 1, 1)):
    light = bpy.data.lights.new(name, "AREA")
    light.shape = "RECTANGLE"
    light.size, light.size_y = size
    light.energy, light.color = power, colour
    item = bpy.data.objects.new(name, light)
    item.location = location
    direction = np.array(target, dtype=float) - np.array(location, dtype=float)
    item.rotation_euler = _look_along(direction)
    bpy.context.collection.objects.link(item)
    return item


def _look_along(direction):
    from mathutils import Vector
    return Vector(direction).to_track_quat("-Z", "Y").to_euler()


def studio(target, size, resolution, samples, distance=260.0, elevation=6.0):
    """Two tall softboxes for crisp vertical highlights, a top light, and a dark surround for contour."""
    scene = bpy.context.scene
    scene.render.engine = "CYCLES"
    scene.cycles.device = "CPU"
    scene.cycles.samples = samples
    scene.cycles.use_denoising = True
    scene.cycles.max_bounces = 8
    scene.render.film_transparent = True
    scene.render.resolution_x, scene.render.resolution_y = resolution
    scene.render.image_settings.file_format = "PNG"
    scene.render.image_settings.color_mode = "RGBA"
    scene.render.image_settings.color_depth = "16"
    scene.view_settings.view_transform = "Khronos PBR Neutral"

    world = bpy.data.worlds.new("surround")
    scene.world = world
    world.node_tree.nodes["Background"].inputs[0].default_value = (0.92, 0.96, 1.0, 1)
    world.node_tree.nodes["Background"].inputs[1].default_value = 0.17

    x, y, z = target
    area_light("key", (x - 120, y - 130, z + 105), target, (120, 170), 330_000)
    area_light("fill", (x + 170, y - 70, z + 15), target, (60, 200), 120_000, (1.0, 0.985, 0.965))
    area_light("top", (x + 5, y + 5, z + 170), target, (190, 120), 170_000)
    area_light("rim", (x - 70, y + 130, z + 40), target, (50, 140), 110_000, (0.95, 0.975, 1.0))
    area_light("floor", (x, y - 90, z - 130), target, (200, 90), 34_000)

    camera = bpy.data.cameras.new("camera")
    camera.type = "PERSP"
    camera.sensor_fit = "VERTICAL"
    camera.angle = 2 * math.atan(size / 2 / distance)
    camera.clip_end = 2_000
    item = bpy.data.objects.new("camera", camera)
    pitch = math.radians(elevation)
    item.location = (x, y - distance * math.cos(pitch), z + distance * math.sin(pitch))
    item.rotation_euler = _look_along(np.array(target) - np.array(item.location))
    bpy.context.collection.objects.link(item)
    scene.camera = item


def bud(name, mirror, step):
    item = mesh_from(name, bud_field, (-13, -13, -17), (15, 12, 19), step, mirror)
    item.data.materials.append(bud_material(mirror))
    return item


def render(path):
    bpy.context.scene.render.filepath = path
    bpy.ops.render.render(write_still=True)


def scene_bud(name, mirror, step):
    item = bud(name, mirror, step)
    # Turned so that stem, grille and vent are all visible.
    item.rotation_euler = (math.radians(-4), math.radians(7 if mirror else -7), math.radians(12 if mirror else -12))
    return (0, 0, 1.4), 40.0


def scene_case(step):
    item = mesh_from("case", case_field, (-27, -12.5, -25), (27, 12.5, 25), step * 1.4)
    item.data.materials.append(plastic())
    item.rotation_euler = (0, 0, math.radians(-16))
    return (0, 0, 0), 56.0


LID_FRAMES = 18
LID_ANGLE = 78


def scene_case_layer(step, layer):
    """Parts of the opening case, all seen by the same camera, so that the app can stack them.

    layer: a number for the case without buds at that moment of opening, "front" for the wall that
    covers the lower half of the buds, "left" or "right" for a bud on its own.
    """
    low, high = (-27, -12.5, -25), (27, 12.5, 25)
    if layer in ("left", "right"):
        mirror, side = (False, -1) if layer == "left" else (True, 1)
        item = bud(layer, mirror, step * 1.3)
        item.location = (side * 14.8, -0.4, SEAM - 2.0)
        item.rotation_euler = (0, 0, math.radians(10 * side))
    elif layer == "front":
        def front(p):
            return np.maximum(case_bottom_field(p), p[1] + 7.6)
        mesh_from("front", front, low, (27, -5, 9), step * 1.4).data.materials.append(plastic())
    else:
        bottom = mesh_from("bottom", case_bottom_field, low, (27, 12.5, 9), step * 1.4)
        lid = mesh_from("lid", case_lid_field, (-27, -12.5, 6), high, step * 1.4)
        for part in (bottom, lid):
            part.data.materials.append(plastic())
        hinge = bpy.data.objects.new("hinge", None)
        hinge.location = (0, 9.4, SEAM)
        bpy.context.collection.objects.link(hinge)
        lid.parent = hinge
        lid.location = (0, -9.4, -SEAM)
        # The spring of the real lid: slow at both ends.
        t = layer / (LID_FRAMES - 1)
        hinge.rotation_euler = (math.radians(-LID_ANGLE * t * t * (3 - 2 * t)), 0, 0)
    return (0, 2, 7.5), 80.0


def scene_case_open(step):
    parent = bpy.data.objects.new("open case", None)
    bpy.context.collection.objects.link(parent)
    bottom = mesh_from("bottom", case_bottom_field, (-27, -12.5, -25), (27, 12.5, 9), step * 1.4)
    lid = mesh_from("lid", case_lid_field, (-27, -12.5, 6), (27, 12.5, 25), step * 1.4)
    for part in (bottom, lid):
        part.data.materials.append(plastic())
        part.parent = parent
    hinge = bpy.data.objects.new("hinge", None)
    hinge.location = (0, 9.4, SEAM)
    bpy.context.collection.objects.link(hinge)
    hinge.parent = parent
    lid.parent = hinge
    lid.location = (0, -9.4, -SEAM)
    hinge.rotation_euler = (math.radians(-68), 0, 0)
    for mirror, side in ((False, -1), (True, 1)):
        item = bud(f"bud {side}", mirror, step * 1.3)
        item.location = (side * 14.8, -0.4, SEAM - 2.0)
        item.rotation_euler = (0, 0, math.radians(14 * side))
        item.parent = parent
    parent.rotation_euler = (0, 0, math.radians(-16))
    return (0, 2, 9.5), 78.0


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("output")
    parser.add_argument("--draft", action="store_true")
    parser.add_argument("--only", default="left,right,case,case_open")
    options = parser.parse_args()
    os.makedirs(options.output, exist_ok=True)
    step, samples, scale = (0.32, 24, 0.4) if options.draft else (0.13, 160, 1.0)
    builders = {
        "left": (lambda: scene_bud("left", False, step), (900, 1200)),
        "right": (lambda: scene_bud("right", True, step), (900, 1200)),
        "case": (lambda: scene_case(step), (1200, 1100)),
        "case_open": (lambda: scene_case_open(step), (1100, 1200)),
    }
    for layer in [*range(LID_FRAMES), "front", "left", "right"]:
        name = f"lid_{layer:02d}" if isinstance(layer, int) else f"layer_{layer}"
        builders[name] = (lambda layer=layer: scene_case_layer(step, layer), (660, 720))
    names = options.only.split(",")
    if names == ["layers"]:
        names = [name for name in builders if name.startswith(("lid_", "layer_"))]
        samples = min(samples, 96)
    for name in names:
        bpy.ops.wm.read_factory_settings(use_empty=True)
        build, (width, height) = builders[name]
        target, size = build()
        studio(target, size, (int(width * scale), int(height * scale)), samples, elevation=14.0 if name.startswith(("case_open", "lid_", "layer_")) else 6.0)
        render(os.path.join(options.output, f"{name}.png"))


if __name__ == "__main__":
    main()
