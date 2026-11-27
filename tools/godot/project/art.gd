## All Lumo Sort 3D art. Each group renders a family of sprites.
extends RefCounted

const Geo = preload("res://geo.gd")

## 14 piece colours shared with the app's Palette (sRGB).
const PAL := [
	Color("f23a4a"), Color("2f8cff"), Color("ffcf2e"), Color("2ecc71"), Color("9b59ff"), Color("ff8c1a"), Color("ff6ec7"),
	Color("1ed6e0"), Color("b5e61d"), Color("9c6233"), Color("3443b8"), Color("f2f4f8"), Color("7d8799"), Color("8e1f4f"),
]

# ------------------------------------------------------------------ shaders
const CANDY_SHADER := """
shader_type spatial;
render_mode specular_schlick_ggx;
uniform vec4 base : source_color;
uniform vec4 stripe : source_color;
uniform float bands = 5.0;
varying vec3 lp;
void vertex() { lp = VERTEX; }
void fragment() {
	float a = atan(lp.z, lp.x) / 6.2831853;
	float s = fract(a * bands + lp.y * 1.3);
	float m = smoothstep(0.40, 0.46, s) - smoothstep(0.86, 0.92, s);
	ALBEDO = mix(base.rgb, stripe.rgb, m * 0.95);
	ROUGHNESS = 0.16;
	SPECULAR = 0.7;
	CLEARCOAT = 1.0;
	CLEARCOAT_ROUGHNESS = 0.06;
	RIM = 0.35; RIM_TINT = 0.5;
}
"""

const FISH_SHADER := """
shader_type spatial;
render_mode specular_schlick_ggx;
uniform vec4 base : source_color;
uniform vec4 accent : source_color;
uniform vec4 belly : source_color;
uniform int pattern = 0;
uniform float len = 1.0;
varying vec3 lp;
void vertex() { lp = VERTEX; }
float hash(vec2 p) { return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453); }
void fragment() {
	vec3 c = base.rgb;
	float x = lp.x / len;
	// lighter back, warm belly
	c = mix(c, belly.rgb, smoothstep(0.02, -0.28, lp.y) * 0.85);
	c = mix(c, c * 1.18, smoothstep(0.05, 0.3, lp.y) * 0.4);
	if (pattern == 1) { // vertical bands
		float b = abs(fract(x * 3.2 + 0.15) - 0.5);
		c = mix(c, accent.rgb, smoothstep(0.17, 0.12, b) * step(-0.42, x));
	} else if (pattern == 2) { // spots
		vec2 g = lp.xy * 9.0;
		vec2 cell = floor(g); vec2 f = fract(g) - 0.5;
		float r = hash(cell);
		c = mix(c, accent.rgb, step(0.45, r) * smoothstep(0.32, 0.26, length(f)));
	} else if (pattern == 3) { // two-tone diagonal
		c = mix(c, accent.rgb, smoothstep(0.0, 0.04, lp.y + x * 0.3 - 0.05));
	} else if (pattern == 4) { // single bold band + nose
		float b = abs(x - 0.18);
		c = mix(c, accent.rgb, smoothstep(0.11, 0.08, b));
	}
	ALBEDO = c;
	ROUGHNESS = 0.32;
	SPECULAR = 0.6;
	CLEARCOAT = 0.6;
	CLEARCOAT_ROUGHNESS = 0.15;
	RIM = 0.45; RIM_TINT = 0.25;
}
"""

const WOOD_SHADER := """
shader_type spatial;
uniform vec4 light_wood : source_color;
uniform vec4 dark_wood : source_color;
uniform float scale = 18.0;
varying vec3 wp;
void vertex() { wp = VERTEX; }
float hash(float n) { return fract(sin(n) * 43758.5453); }
void fragment() {
	float g = sin(wp.x * scale + sin(wp.y * 3.0) * 2.2 + sin(wp.z * 2.0) * 1.3);
	float fine = sin(wp.x * scale * 7.0 + wp.y * 9.0) * 0.5 + 0.5;
	float t = 0.5 + 0.35 * g + 0.15 * fine;
	ALBEDO = mix(dark_wood.rgb, light_wood.rgb, clamp(t, 0.0, 1.0));
	ROUGHNESS = 0.62;
	SPECULAR = 0.25;
}
"""

static func render_group(st, g: String) -> void:
	match g:
		"test":
			await st.render(candy(1, 0), "test", "candy", 384, 0.62)
			await st.render(fish(3, 0.0), "test", "fish", 512, 1.0, "side")
			await st.render(good(0), "test", "apple", 512, 0.62)
		"candy":
			for c in range(PAL.size()):
				for v in range(3):
					await st.render(candy(c, v), "candy", "candy_%d_%d" % [c, v], 256, 0.62)
			await st.render(candy_wrapped(), "candy", "candy_hidden", 256, 0.62)
			for cap in [4, 5, 6]:
				await st.render(pod(cap), "candy", "pod_%d" % cap, 768, 0.5 * cap * 0.5 + 0.55, "side")
		"fish":
			for sp in range(16):
				for f in range(3):
					await st.render(fish(sp, [-1.0, 0.0, 1.0][f]), "fish", "fish_%d_%d" % [sp, f], 384, 1.18, "side")
				await st.render(fish(sp, 0.0, true), "fish", "fish_%d_ghost" % sp, 384, 1.18, "side")
			await st.render(clam(38.0), "fish", "clam_open", 512, 0.95, "high")
			await st.render(clam(0.0), "fish", "clam_closed", 512, 0.95, "high")
			await st.render(bubble(), "fish", "bubble", 512, 1.02, "side")
		"goods":
			for t in range(24):
				await st.render(good(t), "goods", "good_%d" % t, 384, 0.62)
			await st.render(cubby(false), "goods", "cubby", 768, 1.0, "side")
			await st.render(cubby(true), "goods", "cubby_spare", 768, 1.0, "side")
		"nut":
			for c in range(PAL.size()):
				for f in range(6):
					await st.render(nut(PAL[c], f * 10.0, false), "nut", "nut_%d_%d" % [c, f], 256, 0.62, "high")
			for f in range(6):
				await st.render(nut(Color("4a4f63"), f * 10.0, true), "nut", "nut_hidden_%d" % f, 256, 0.62, "high")
				await st.render(nut(Color("ffc23d"), f * 10.0, false, true), "nut", "nut_gold_%d" % f, 256, 0.62, "high")
			await st.render(bolt_base(), "nut", "bolt_base", 512, 0.72, "high")
			await st.render(rod_tile(), "nut", "rod_tile", 256, 0.36, "side")
			await st.render(rod_tip(), "nut", "rod_tip", 256, 0.36, "side")
		"bird":
			for sp in range(14):
				for f in range(3):
					await st.render(bird(sp, f, false, false), "bird", "bird_%d_%d" % [sp, f], 384, 0.78)
				await st.render(bird(sp, 0, false, true), "bird", "bird_%d_sleep" % sp, 384, 0.78)
			await st.render(bird(0, 0, true, false), "bird", "bird_hidden", 384, 0.78)
		"rope":
			for c in range(PAL.size()):
				await st.render(pin(PAL[c]), "rope", "pin_%d" % c, 256, 0.62, "top")
			await st.render(screw(), "rope", "screw", 256, 0.62, "top")
			await st.render(rock(), "rope", "rock", 256, 0.62, "top")
		_:
			push_error("unknown group " + g)

# ================================================================== Candy Loop

const GUMMY_SHADER := """
shader_type spatial;
render_mode specular_schlick_ggx;
uniform vec4 base : source_color;
varying vec3 lp;
void vertex() { lp = VERTEX; }
float hash(vec3 p) { return fract(sin(dot(p, vec3(17.1, 113.5, 61.7))) * 43758.5453); }
void fragment() {
	vec3 c = base.rgb;
	// sugar flecks
	vec3 g = floor(lp * 46.0);
	float sp = step(0.93, hash(g));
	c = mix(c, vec3(1.0), sp * 0.55);
	ALBEDO = c;
	ROUGHNESS = 0.22;
	SPECULAR = 0.75;
	CLEARCOAT = 1.0;
	CLEARCOAT_ROUGHNESS = 0.05;
	RIM = 0.5; RIM_TINT = 0.7;
	SSS_STRENGTH = 0.4;
}
"""

static func candy(c: int, variant: int) -> Node3D:
	var n := Node3D.new()
	var m := Geo.shader_mat(GUMMY_SHADER, {"base": PAL[c]})
	var cube := Geo.superellipsoid(Vector3(0.95, 0.95, 0.95), 3.6, m)
	cube.rotation_degrees = [Vector3(22, 32, 8), Vector3(-18, 62, 24), Vector3(34, 128, -12)][variant]
	n.add_child(cube)
	return n

static func candy_wrapped() -> Node3D:
	var n := Node3D.new()
	var paper := Geo.mat(Color("eef0f8"), 0.25, 0.15, 0.6)
	var body := Geo.superellipsoid(Vector3(0.95, 0.72, 0.72), 2.4, paper)
	n.add_child(body)
	for s in [-1, 1]:
		var twist := Geo.cyl(0.02, 0.3, 0.36, paper, Vector3(s * 0.62, 0, 0), Vector3(0, 0, -s * 90))
		n.add_child(twist)
	n.add_child(Geo.label("?", 220, Color("7a6ea8"), Vector3(0, -0.02, 0.38)))
	n.rotation_degrees = Vector3(0, -12, 8)
	n.scale = Vector3.ONE * 0.92
	return n

# ================================================================== Bubble Reef
const FISH_BASE := ["ff7a5c", "ffd23f", "3f7bff", "7ad94a", "ff6fb5", "9b6bff", "22c7c0", "f0453f", "f4f6fa", "2b3a8f", "7ff0c8", "d3339a", "ffb31a", "59c8ff", "ffa98a", "6a3fd1"]
const FISH_ACC := ["ffd23f", "2b3a8f", "ffe066", "1f7a3a", "ffffff", "ffe066", "ffffff", "ffffff", "2a2a3a", "ffd23f", "1e8f78", "ffc2e6", "b5530a", "ffffff", "e0434f", "7ff0c8"]
const FISH_PAT := [3, 3, 2, 0, 4, 1, 2, 3, 2, 1, 4, 3, 0, 1, 4, 2]
## 0 round, 1 oval, 2 tall disc, 3 long
const FISH_SHAPE := [1, 2, 3, 0, 2, 1, 3, 1, 0, 2, 3, 0, 1, 3, 0, 2]

static func fish(sp: int, tail: float, ghost := false) -> Node3D:
	var root := Node3D.new()
	var shape: int = FISH_SHAPE[sp]
	var base := Color(FISH_BASE[sp])
	var acc := Color(FISH_ACC[sp])
	if ghost:
		base = Color("5f6b85"); acc = Color("7f8aa6")
	var belly := base.lerp(Color(1, 0.97, 0.9), 0.55)
	var L := 1.6; var H := 0.62; var W := 0.42
	match shape:
		0: L = 1.25; H = 0.95; W = 0.6
		2: L = 1.25; H = 1.05; W = 0.34
		3: L = 1.8; H = 0.46; W = 0.36
	var mbody := Geo.shader_mat(FISH_SHADER, {"base": base, "accent": acc, "belly": belly, "pattern": 0 if ghost else FISH_PAT[sp], "len": L})
	# body: blunt nose (+x), tapering to the tail stalk (-x)
	var body_f := func(u: float, v: float) -> Vector3:
		var x := lerpf(-L * 0.5, L * 0.5, u)
		var t := u  # 0 tail .. 1 nose
		var prof := pow(sin(PI * clampf(t * 0.92 + 0.04, 0.0, 1.0)), 0.55)
		prof *= lerpf(0.32, 1.0, smoothstep(0.0, 0.45, t))
		var a := v * TAU
		var y := sin(a) * H * 0.5 * prof
		var z := cos(a) * W * 0.5 * prof
		y += 0.04 * sin(PI * t) # slight hump
		return Vector3(x, y, z)
	var body := Geo.inst(Geo.surface(body_f, 64, 48), mbody)
	root.add_child(body)
	var fin_col := base.darkened(0.12) if not ghost else base
	var fin := Geo.mat(fin_col, 0.4, 0.0, 0.3, 0.4)
	# tail fin (swings with [tail])
	var tail_node := Node3D.new()
	tail_node.position = Vector3(-L * 0.5 + 0.06, 0, 0)
	tail_node.rotation_degrees = Vector3(0, tail * 38.0, tail * 6.0)
	var tp := PackedVector2Array([Vector2(0.06, 0.0), Vector2(-0.14, 0.2), Vector2(-0.4, 0.38), Vector2(-0.46, 0.22), Vector2(-0.33, 0.0), Vector2(-0.46, -0.22), Vector2(-0.4, -0.38), Vector2(-0.14, -0.2)])
	if shape == 3: tp = PackedVector2Array([Vector2(0.06, 0.0), Vector2(-0.12, 0.14), Vector2(-0.36, 0.28), Vector2(-0.38, 0.12), Vector2(-0.28, 0.0), Vector2(-0.38, -0.12), Vector2(-0.36, -0.28), Vector2(-0.12, -0.14)])
	tail_node.add_child(Geo.slab(tp, 0.05, fin))
	root.add_child(tail_node)
	# dorsal fin
	var dp := PackedVector2Array([Vector2(-L * 0.3, H * 0.34), Vector2(-L * 0.18, H * 0.62), Vector2(-L * 0.02, H * 0.74), Vector2(L * 0.14, H * 0.58), Vector2(L * 0.2, H * 0.38), Vector2(-L * 0.05, H * 0.4)])
	root.add_child(Geo.slab(dp, 0.04, fin))
	if shape == 2:
		var vp := PackedVector2Array([Vector2(-L * 0.25, -H * 0.36), Vector2(-L * 0.14, -H * 0.66), Vector2(-L * 0.02, -H * 0.78), Vector2(L * 0.14, -H * 0.56), Vector2(L * 0.16, -H * 0.36)])
		root.add_child(Geo.slab(vp, 0.04, fin))
	# pectoral fin
	var pf := Geo.slab(PackedVector2Array([Vector2(0.02, 0), Vector2(-0.12, 0.09), Vector2(-0.26, 0.06), Vector2(-0.24, -0.08), Vector2(-0.1, -0.08)]), 0.03, Geo.mat(belly.lerp(fin_col, 0.5), 0.4, 0, 0.4))
	pf.position = Vector3(L * 0.08, -H * 0.12, W * 0.42)
	pf.rotation_degrees = Vector3(0, -20, -15 + tail * 10.0)
	root.add_child(pf)
	# eyes
	var ex := L * 0.28; var ey := H * 0.12
	var er := minf(H, 0.7) * 0.2
	var white := Geo.mat(Color(1, 1, 1), 0.15, 0, 0.8, 0)
	var pupil := Geo.mat(Color("1a1030"), 0.1, 0, 1.0, 0)
	for s in [1]:
		var z: float = W * 0.36 * float(s)
		root.add_child(Geo.sphere(er, white, Vector3(ex, ey, z)))
		root.add_child(Geo.sphere(er * 0.62, pupil, Vector3(ex + er * 0.12, ey - er * 0.02, z + er * 0.48)))
		root.add_child(Geo.sphere(er * 0.2, Geo.mat(Color(1, 1, 1), 0.1, 0, 0, 0), Vector3(ex + er * 0.3, ey + er * 0.28, z + er * 0.9)))
	# cheek + smile
	root.add_child(Geo.sphere(er * 0.42, Geo.mat(Color(1.0, 0.5, 0.6, 1.0), 0.6, 0, 0, 0), Vector3(ex - er * 0.1, -H * 0.12, W * 0.38), Vector3(1, 0.6, 0.3)))
	root.add_child(Geo.sphere(0.05, Geo.mat(base.darkened(0.55), 0.5, 0, 0, 0), Vector3(L * 0.48, -H * 0.08, W * 0.12), Vector3(0.5, 0.45, 1.3)))
	if ghost:
		root.add_child(Geo.label("?", 260, Color(1, 1, 1), Vector3(-L * 0.06, -0.05, W * 0.55), Color(0.2, 0.2, 0.35)))
	root.rotation_degrees = Vector3(0, -18, 0)
	return root

# ================================================================== Candy pods
static func pod(cap: int) -> Node3D:
	var n := Node3D.new()
	var h := 0.5 * cap + 0.7
	var g := Geo.glass(Color(0.9, 0.95, 1.0), 0.16)
	var tube := Geo.capsule(0.5, h, g)
	n.add_child(tube)
	# soft inner tint so the pod reads against bright backgrounds
	var inner := Geo.glass(Color(0.75, 0.7, 1.0), 0.07)
	n.add_child(Geo.capsule(0.46, h - 0.06, inner))
	# collar at the mouth (top) and a foot cap at the bottom
	var plastic := Geo.mat(Color("b28dff"), 0.3, 0.0, 0.8, 0.3)
	n.add_child(Geo.cyl(0.56, 0.56, 0.2, plastic, Vector3(0, h * 0.5 - 0.1, 0)))
	n.add_child(Geo.torus(0.5, 0.6, plastic, Vector3(0, h * 0.5 - 0.0, 0)))
	n.add_child(Geo.torus(0.48, 0.56, Geo.mat(Color("d9c8ff"), 0.25, 0, 0.8, 0.3), Vector3(0, h * 0.5 - 0.2, 0)))
	return n

# ================================================================== Bubble Reef extras
static func clam(open_deg: float) -> Node3D:
	var n := Node3D.new()
	var outer := Geo.mat(Color("f7b7cf"), 0.32, 0.15, 0.8, 0.4)
	var inner := Geo.mat(Color("fff1f6"), 0.18, 0.25, 1.0, 0.3)
	outer.cull_mode = BaseMaterial3D.CULL_DISABLED
	inner.cull_mode = BaseMaterial3D.CULL_DISABLED
	var R := 0.85
	var half := func(sign_y: float) -> Callable:
		return func(u: float, v: float) -> Vector3:
			var a := lerpf(-1.25, 1.25, v)
			var r := u * R
			var rib := 0.035 * absf(sin(a * 9.0)) * u
			var x := r * sin(a)
			var z := -0.4 + r * cos(a)
			var y := sign_y * (0.34 * sin(PI * minf(u, 1.0) * 0.55) * (1.0 - 0.25 * absf(a)) + rib)
			return Vector3(x, y, z)
	var bottom := Node3D.new()
	bottom.add_child(Geo.inst(Geo.surface(half.call(-1.0), 30, 60), outer))
	var bin := Geo.inst(Geo.surface(half.call(-1.0), 30, 60), inner)
	bin.position.y = 0.02
	bin.scale = Vector3(0.94, 0.8, 0.94)
	bottom.add_child(bin)
	n.add_child(bottom)
	var top := Node3D.new()
	top.position = Vector3(0, 0.02, -0.4)
	var tshell := Geo.inst(Geo.surface(half.call(1.0), 30, 60), outer)
	tshell.position = Vector3(0, 0, 0.4)
	top.add_child(tshell)
	var tin := Geo.inst(Geo.surface(half.call(1.0), 30, 60), inner)
	tin.position = Vector3(0, -0.02, 0.4)
	tin.scale = Vector3(0.94, 0.8, 0.94)
	top.add_child(tin)
	top.rotation_degrees = Vector3(-open_deg, 0, 0)
	n.add_child(top)
	n.add_child(Geo.sphere(0.07, Geo.mat(Color("e98aa8"), 0.4), Vector3(0, 0, -0.42), Vector3(2.2, 1, 1)))
	n.add_child(Geo.sphere(0.12, Geo.mat(Color("fbf6ff"), 0.12, 0.35, 1.0, 0.5), Vector3(0, -0.12, 0.05)))
	n.rotation_degrees = Vector3(22, 0, 0)
	return n

static func bubble() -> Node3D:
	var n := Node3D.new()
	var g := Geo.glass(Color(0.85, 0.97, 1.0), 0.07)
	n.add_child(Geo.sphere(1.0, g))
	# a faint iridescent film
	var film := Geo.glass(Color(0.95, 0.8, 1.0), 0.05)
	n.add_child(Geo.sphere(0.985, film))
	return n

# ================================================================== Lantern Market goods
static func m(c: String, rough := 0.3, metal := 0.0, cc := 0.6) -> StandardMaterial3D:
	return Geo.mat(Color(c), rough, metal, cc, 0.25)

static func leaf(n: Node3D, pos: Vector3, rot: Vector3, sz := 0.28) -> void:
	var l := Geo.superellipsoid(Vector3(sz, 0.035, sz * 0.45), 2.2, m("4caf50", 0.4, 0, 0.4))
	l.position = pos; l.rotation_degrees = rot
	n.add_child(l)

static func good(t: int) -> Node3D:
	var n := Node3D.new()
	match t:
		0: # apple
			n.add_child(Geo.lathe(PackedVector2Array([Vector2(0.0, -0.4), Vector2(0.12, -0.44), Vector2(0.3, -0.42), Vector2(0.42, -0.28), Vector2(0.47, -0.06), Vector2(0.45, 0.14), Vector2(0.36, 0.3), Vector2(0.2, 0.36), Vector2(0.08, 0.3), Vector2(0.0, 0.25)]), m("e8343f", 0.28, 0, 0.7)))
			n.add_child(Geo.cyl(0.025, 0.035, 0.26, m("6b3a1a", 0.7), Vector3(0.02, 0.38, 0), Vector3(0, 0, -12)))
			leaf(n, Vector3(0.16, 0.42, 0.02), Vector3(0, -20, 25))
		1: # pear
			n.add_child(Geo.lathe(PackedVector2Array([Vector2(0.0, -0.44), Vector2(0.22, -0.46), Vector2(0.38, -0.32), Vector2(0.4, -0.12), Vector2(0.3, 0.06), Vector2(0.2, 0.2), Vector2(0.18, 0.32), Vector2(0.1, 0.4), Vector2(0.0, 0.42)]), m("a8d046", 0.36, 0, 0.5)))
			n.add_child(Geo.cyl(0.02, 0.03, 0.2, m("6b3a1a", 0.7), Vector3(0.0, 0.48, 0), Vector3(0, 0, -15)))
			leaf(n, Vector3(0.13, 0.5, 0), Vector3(0, 10, 30), 0.24)
		2: # lemon
			var lem := Geo.superellipsoid(Vector3(0.86, 0.6, 0.6), 2.0, m("ffd93b", 0.45, 0, 0.3))
			lem.rotation_degrees = Vector3(0, -15, 8); n.add_child(lem)
			n.add_child(Geo.sphere(0.07, m("f5c000", 0.45), Vector3(0.43, 0.06, 0.1)))
			n.add_child(Geo.sphere(0.06, m("f5c000", 0.45), Vector3(-0.43, -0.06, -0.1)))
		3: # cherries
			for sx in [-0.2, 0.2]:
				n.add_child(Geo.sphere(0.22, m("c81d3a", 0.18, 0, 0.9), Vector3(sx, -0.2, 0.02 * sx)))
			n.add_child(Geo.cyl(0.018, 0.018, 0.62, m("3e7d2a", 0.6), Vector3(-0.1, 0.12, 0), Vector3(0, 0, -22)))
			n.add_child(Geo.cyl(0.018, 0.018, 0.62, m("3e7d2a", 0.6), Vector3(0.1, 0.12, 0), Vector3(0, 0, 22)))
			leaf(n, Vector3(0.12, 0.44, 0), Vector3(0, 0, 20), 0.26)
		4: # strawberry
			var berry := Geo.lathe(PackedVector2Array([Vector2(0.0, -0.42), Vector2(0.1, -0.36), Vector2(0.24, -0.16), Vector2(0.36, 0.06), Vector2(0.38, 0.2), Vector2(0.28, 0.3), Vector2(0.0, 0.32)]), m("f0384d", 0.3, 0, 0.7))
			n.add_child(berry)
			for k in range(22):
				var yy := lerpf(-0.3, 0.22, fmod(k * 0.37, 1.0))
				var rr := lerpf(0.12, 0.37, clampf((yy + 0.36) / 0.6, 0.0, 1.0)) + 0.005
				var a := k * 2.4
				n.add_child(Geo.sphere(0.018, m("fff0a0", 0.4), Vector3(cos(a) * rr, yy, sin(a) * rr), Vector3(1, 1.6, 1)))
			for k in range(6):
				leaf(n, Vector3(cos(k * 1.05) * 0.14, 0.33, sin(k * 1.05) * 0.14), Vector3(0, -k * 60.0, 25), 0.22)
		5: # grapes
			var pts := [Vector3(-0.2, 0.22, 0), Vector3(0, 0.25, 0.05), Vector3(0.2, 0.22, 0), Vector3(-0.27, 0.02, 0.03), Vector3(-0.09, 0.04, 0.1), Vector3(0.09, 0.04, 0.1), Vector3(0.27, 0.02, 0.03),
				Vector3(-0.18, -0.16, 0.06), Vector3(0, -0.15, 0.12), Vector3(0.18, -0.16, 0.06), Vector3(-0.08, -0.33, 0.08), Vector3(0.1, -0.33, 0.08), Vector3(0.0, -0.46, 0.05), Vector3(0, 0.1, -0.12), Vector3(-0.12, -0.05, -0.1), Vector3(0.12, -0.05, -0.1)]
			for p in pts:
				n.add_child(Geo.sphere(0.13, m("8e4bd6", 0.2, 0, 0.9), p))
			n.add_child(Geo.cyl(0.025, 0.03, 0.2, m("6b3a1a", 0.7), Vector3(0, 0.42, 0), Vector3(0, 0, 10)))
			leaf(n, Vector3(0.12, 0.42, 0), Vector3(0, 0, 25), 0.26)
		6: # carrot
			n.add_child(Geo.lathe(PackedVector2Array([Vector2(0.0, -0.48), Vector2(0.06, -0.38), Vector2(0.14, -0.1), Vector2(0.2, 0.15), Vector2(0.22, 0.26), Vector2(0.15, 0.3), Vector2(0.0, 0.3)]), m("ff8a1f", 0.45, 0, 0.3)))
			for k in range(5):
				n.add_child(Geo.torus(0.13 + k * 0.012, 0.15 + k * 0.012, m("e8740f", 0.5), Vector3(0, -0.24 + k * 0.1, 0), Vector3(8 * (k % 2), 0, 6)))
			for k in range(3):
				var c := Geo.capsule(0.035, 0.36, m("4caf50", 0.4, 0, 0.3), Vector3((k - 1) * 0.06, 0.44, 0), Vector3(0, 0, (k - 1) * 22.0))
				n.add_child(c)
		7: # cupcake
			var wrap := func(u: float, v: float) -> Vector3:
				var a := v * TAU
				var r := lerpf(0.25, 0.36, u) * (1.0 + 0.04 * cos(a * 24.0))
				return Vector3(r * cos(a), lerpf(-0.45, -0.05, u), r * sin(a))
			n.add_child(Geo.inst(Geo.surface(wrap, 8, 96), m("f2c38a", 0.55, 0, 0.2)))
			for k in range(3):
				var rr := 0.36 - k * 0.1
				n.add_child(Geo.torus(rr - 0.12, rr + 0.04, m("ff8fc6", 0.3, 0, 0.6), Vector3(0, -0.02 + k * 0.13, 0)))
			n.add_child(Geo.sphere(0.08, m("ff8fc6", 0.3, 0, 0.6), Vector3(0, 0.33, 0)))
			n.add_child(Geo.sphere(0.08, m("e8343f", 0.15, 0, 1.0), Vector3(0.02, 0.43, 0)))
		8: # donut
			var dough := Geo.torus(0.14, 0.44, m("e0a86a", 0.5, 0, 0.2), Vector3.ZERO, Vector3(62, 0, 0))
			n.add_child(dough)
			var icing := Geo.torus(0.16, 0.42, m("ff8fc6", 0.25, 0, 0.8), Vector3(0, 0.03, 0.03), Vector3(62, 0, 0))
			icing.scale = Vector3(1, 0.55, 1)
			n.add_child(icing)
			var cols := ["ffe066", "4cc9f0", "ffffff", "7ad94a", "9b59ff"]
			for k in range(16):
				var a := k * 0.39
				var p := Vector3(cos(a) * 0.29, 0.0, sin(a) * 0.29).rotated(Vector3.RIGHT, deg_to_rad(62)) + Vector3(0, 0.08, 0.1)
				n.add_child(Geo.capsule(0.012, 0.06, m(cols[k % 5], 0.3), p, Vector3(0, k * 40.0, 90)))
		9: # ice cream cone
			n.add_child(Geo.cyl(0.26, 0.02, 0.62, m("e8b070", 0.55), Vector3(0, -0.16, 0)))
			for k in range(4):
				n.add_child(Geo.torus(0.25 - k * 0.055, 0.27 - k * 0.055, m("c98a4b", 0.6), Vector3(0, 0.08 - k * 0.12, 0)))
			n.add_child(Geo.sphere(0.3, m("8fe3c8", 0.35, 0, 0.5), Vector3(0, 0.26, 0), Vector3(1, 0.9, 1)))
			n.add_child(Geo.sphere(0.1, m("8fe3c8", 0.35, 0, 0.5), Vector3(0.2, 0.08, 0.12), Vector3(0.8, 1.4, 0.8)))
		10: # wrapped candy
			var paper := m("3f8cff", 0.25, 0.1, 0.8)
			var body := Geo.superellipsoid(Vector3(0.6, 0.42, 0.42), 2.2, paper)
			n.add_child(body)
			for sgn in [-1, 1]:
				n.add_child(Geo.cyl(0.02, 0.22, 0.3, paper, Vector3(sgn * 0.42, 0, 0), Vector3(0, 0, -sgn * 90)))
			for k in range(3):
				n.add_child(Geo.box(Vector3(0.06, 0.43, 0.43), m("ffffff", 0.3), Vector3(-0.15 + k * 0.15, 0, 0)))
			n.rotation_degrees = Vector3(0, -10, 15)
		11: # lollipop
			n.add_child(Geo.cyl(0.025, 0.025, 0.7, m("f5ead8", 0.5), Vector3(0, -0.22, -0.02)))
			var swirl := Geo.shader_mat("""
shader_type spatial;
varying vec3 lp;
void vertex() { lp = VERTEX; }
void fragment() {
	float r = length(lp.xz); float a = atan(lp.z, lp.x);
	float s = fract(a / 6.2831 * 2.0 + r * 3.0);
	ALBEDO = mix(vec3(1.0, 0.37, 0.66), vec3(1.0), smoothstep(0.45, 0.5, s) - smoothstep(0.92, 0.97, s));
	ROUGHNESS = 0.15; CLEARCOAT = 1.0; CLEARCOAT_ROUGHNESS = 0.05;
}
""")
			n.add_child(Geo.cyl(0.32, 0.32, 0.1, swirl, Vector3(0, 0.18, 0), Vector3(90, 0, 0)))
		12: # milk carton
			n.add_child(Geo.box(Vector3(0.48, 0.62, 0.36), m("f2f6fa", 0.4, 0, 0.3), Vector3(0, -0.12, 0)))
			var gable := PrismMesh.new(); gable.size = Vector3(0.48, 0.22, 0.36)
			n.add_child(Geo.inst(gable, m("f2f6fa", 0.4, 0, 0.3), Vector3(0, 0.3, 0)))
			n.add_child(Geo.box(Vector3(0.49, 0.2, 0.37), m("3f7bff", 0.4), Vector3(0, -0.06, 0)))
			n.add_child(Geo.box(Vector3(0.06, 0.06, 0.2), m("3f7bff", 0.4), Vector3(0, 0.43, 0)))
			n.add_child(Geo.label("MILK", 72, Color(1, 1, 1), Vector3(0, -0.06, 0.19)))
		13: # juice box
			n.add_child(Geo.box(Vector3(0.46, 0.7, 0.3), m("ff9f1c", 0.35, 0, 0.4), Vector3(0, -0.08, 0)))
			n.add_child(Geo.sphere(0.13, m("ffe9a8", 0.4), Vector3(0, -0.02, 0.15), Vector3(1, 1, 0.15)))
			n.add_child(Geo.sphere(0.09, m("ff8a1f", 0.3), Vector3(0, -0.02, 0.16), Vector3(1, 1, 0.15)))
			n.add_child(Geo.cyl(0.02, 0.02, 0.36, m("f5f5f5", 0.3), Vector3(0.14, 0.38, 0), Vector3(0, 0, -15)))
			n.add_child(Geo.label("JUICE", 56, Color(1, 1, 1), Vector3(0, -0.3, 0.16)))
		14: # soda can
			n.add_child(Geo.cyl(0.24, 0.24, 0.74, m("1fc2b4", 0.25, 0.35, 0.8)))
			n.add_child(Geo.cyl(0.22, 0.24, 0.06, m("dde6ee", 0.25, 0.8), Vector3(0, 0.39, 0)))
			n.add_child(Geo.cyl(0.24, 0.22, 0.05, m("dde6ee", 0.25, 0.8), Vector3(0, -0.39, 0)))
			n.add_child(Geo.cyl(0.245, 0.245, 0.2, m("ffffff", 0.35), Vector3(0, -0.02, 0)))
			n.add_child(Geo.label("FIZZ", 64, Color("1fc2b4"), Vector3(0, -0.02, 0.25)))
		15: # teapot
			n.add_child(Geo.sphere(0.34, m("b99bff", 0.25, 0, 0.8), Vector3(0, -0.08, 0), Vector3(1.15, 0.9, 1.0)))
			n.add_child(Geo.cyl(0.04, 0.08, 0.4, m("b99bff", 0.25, 0, 0.8), Vector3(-0.42, 0.04, 0), Vector3(0, 0, 50)))
			n.add_child(Geo.torus(0.14, 0.2, m("a083f0", 0.3, 0, 0.6), Vector3(0.38, -0.04, 0), Vector3(90, 0, 0)))
			n.add_child(Geo.cyl(0.2, 0.22, 0.08, m("a083f0", 0.3, 0, 0.6), Vector3(0, 0.24, 0)))
			n.add_child(Geo.sphere(0.07, m("8e6cd8", 0.3), Vector3(0, 0.33, 0)))
		16: # mug
			n.add_child(Geo.cyl(0.28, 0.25, 0.6, m("e5484d", 0.25, 0, 0.8)))
			n.add_child(Geo.cyl(0.25, 0.25, 0.02, m("5a2a1a", 0.6), Vector3(0, 0.29, 0)))
			n.add_child(Geo.torus(0.14, 0.22, m("e5484d", 0.25, 0, 0.8), Vector3(0.3, 0.0, 0), Vector3(90, 0, 0)))
		17: # jam jar
			n.add_child(Geo.cyl(0.27, 0.27, 0.56, m("c8204f", 0.2, 0, 0.9), Vector3(0, -0.12, 0)))
			n.add_child(Geo.cyl(0.24, 0.24, 0.1, m("f2f2f2", 0.3, 0.3), Vector3(0, 0.2, 0)))
			var cloth := Geo.superellipsoid(Vector3(0.68, 0.12, 0.68), 2.6, m("ffffff", 0.6))
			cloth.position = Vector3(0, 0.27, 0); n.add_child(cloth)
			n.add_child(Geo.torus(0.27, 0.3, m("e8343f", 0.5), Vector3(0, 0.22, 0)))
			n.add_child(Geo.box(Vector3(0.36, 0.2, 0.02), m("fff4e0", 0.5), Vector3(0, -0.1, 0.27)))
			n.add_child(Geo.label("JAM", 52, Color("c8204f"), Vector3(0, -0.1, 0.285)))
		18: # cookie
			var ck := Geo.superellipsoid(Vector3(0.82, 0.22, 0.82), 2.6, m("d9a35b", 0.6, 0, 0.1))
			ck.rotation_degrees = Vector3(55, 0, 0); n.add_child(ck)
			for k in range(9):
				var a := k * 2.1
				var r := 0.12 + 0.22 * fmod(k * 0.53, 1.0)
				var p := Vector3(cos(a) * r, sin(a) * r, 0.11).rotated(Vector3.RIGHT, deg_to_rad(55 - 90))
				n.add_child(Geo.sphere(0.05, m("4a2a14", 0.4), p))
		19: # cheese wedge
			var poly := PackedVector2Array([Vector2(-0.42, -0.3), Vector2(0.42, -0.3), Vector2(0.42, 0.1), Vector2(-0.3, 0.32)])
			var w := CSGPolygon3D.new(); w.polygon = poly; w.depth = 0.5; w.material = m("ffc93c", 0.45, 0, 0.3); w.position.z = -0.25
			n.add_child(w)
			for p in [Vector3(-0.1, -0.05, 0.25), Vector3(0.2, 0.02, 0.25), Vector3(0.05, -0.2, 0.25), Vector3(-0.28, -0.18, 0.25)]:
				n.add_child(Geo.sphere(0.06, m("e8a51a", 0.6), p, Vector3(1, 1, 0.3)))
			n.rotation_degrees = Vector3(0, -20, 0)
		20: # egg
			n.add_child(Geo.lathe(PackedVector2Array([Vector2(0.0, -0.42), Vector2(0.2, -0.38), Vector2(0.3, -0.2), Vector2(0.3, 0.02), Vector2(0.24, 0.22), Vector2(0.12, 0.36), Vector2(0.0, 0.4)]), m("fff4e0", 0.3, 0, 0.6)))
		21: # bread loaf
			var loaf := Geo.superellipsoid(Vector3(0.95, 0.5, 0.58), 3.0, m("d8914a", 0.55, 0, 0.2))
			loaf.position.y = -0.1; n.add_child(loaf)
			for k in range(3):
				var b := Geo.superellipsoid(Vector3(0.24, 0.12, 0.5), 2.4, m("f0b070", 0.5))
				b.position = Vector3(-0.26 + k * 0.26, 0.14, 0.0); b.rotation_degrees = Vector3(0, 0, -20); n.add_child(b)
			n.rotation_degrees = Vector3(0, -12, 0)
		22: # honey pot
			n.add_child(Geo.lathe(PackedVector2Array([Vector2(0.0, -0.42), Vector2(0.28, -0.4), Vector2(0.38, -0.18), Vector2(0.36, 0.08), Vector2(0.26, 0.2), Vector2(0.24, 0.26), Vector2(0.0, 0.26)]), m("f5b21a", 0.2, 0, 0.9)))
			n.add_child(Geo.cyl(0.29, 0.29, 0.1, m("c98a1a", 0.4), Vector3(0, 0.3, 0)))
			n.add_child(Geo.sphere(0.07, m("c98a1a", 0.4), Vector3(0, 0.38, 0)))
			n.add_child(Geo.sphere(0.06, m("ffd23f", 0.15, 0, 1.0), Vector3(0.18, 0.2, 0.18), Vector3(1, 1.8, 1)))
			n.add_child(Geo.label("HONEY", 46, Color("7a4a0a"), Vector3(0, -0.12, 0.38)))
		23: # pumpkin
			for k in range(7):
				var a := k * TAU / 7.0
				var lobe := Geo.sphere(0.24, m("ff7a1a", 0.4, 0, 0.4), Vector3(cos(a) * 0.2, -0.08, sin(a) * 0.2), Vector3(1.0, 1.25, 1.0))
				n.add_child(lobe)
			n.add_child(Geo.cyl(0.04, 0.06, 0.2, m("5a7a2a", 0.6), Vector3(0, 0.28, 0), Vector3(0, 0, 12)))
			leaf(n, Vector3(0.1, 0.3, 0.05), Vector3(0, -30, 20), 0.24)
	return n

# ================================================================== Lantern Market cubby
const WOOD := Color("e3ad72")
static func cubby(spare: bool) -> Node3D:
	var n := Node3D.new()
	var light := Color("8fd0ff") if spare else Color("e8b47a")
	var dark := Color("4a8ad0") if spare else Color("a86d3c")
	var wood := Geo.shader_mat(WOOD_SHADER, {"light_wood": light, "dark_wood": dark, "scale": 14.0})
	var back := Geo.shader_mat(WOOD_SHADER, {"light_wood": dark.darkened(0.35), "dark_wood": dark.darkened(0.6), "scale": 9.0})
	var W := 2.0; var H := 1.6; var D := 0.6; var t := 0.12
	n.add_child(Geo.box(Vector3(W, t, D), wood, Vector3(0, H * 0.5 - t * 0.5, 0)))                 # top
	n.add_child(Geo.box(Vector3(W, 0.32, D), wood, Vector3(0, -H * 0.5 + 0.16, 0)))               # bottom apron
	n.add_child(Geo.box(Vector3(t, H, D), wood, Vector3(-W * 0.5 + t * 0.5, 0, 0)))                # left
	n.add_child(Geo.box(Vector3(t, H, D), wood, Vector3(W * 0.5 - t * 0.5, 0, 0)))                 # right
	n.add_child(Geo.box(Vector3(W - 2 * t, H - t - 0.32, 0.04), back, Vector3(0, (t - 0.32) * -0.5 + 0.0 - 0.0, -D * 0.5 + 0.02)))
	# rounded front lip of the shelf
	n.add_child(Geo.cyl(0.035, 0.035, W - 2 * t, Geo.shader_mat(WOOD_SHADER, {"light_wood": light.lightened(0.15), "dark_wood": light, "scale": 14.0}), Vector3(0, -H * 0.5 + 0.32, D * 0.5 - 0.035), Vector3(0, 0, 90)))
	return n

# ================================================================== Bolt Forge
static func nut(col: Color, rot: float, hidden := false, gold := false) -> Node3D:
	var n := Node3D.new()
	var mat := Geo.mat(col, 0.22 if not gold else 0.18, 0.08 if not gold else 0.75, 1.0, 0.35)
	if hidden: mat = Geo.mat(col, 0.5, 0.1, 0.2, 0.2)
	var comb := CSGCombiner3D.new()
	var hex := CSGCylinder3D.new(); hex.radius = 0.5; hex.height = 0.3; hex.sides = 6; hex.material = mat
	comb.add_child(hex)
	var round := CSGCylinder3D.new(); round.radius = 0.47; round.height = 0.32; round.sides = 64; round.operation = CSGShape3D.OPERATION_INTERSECTION; round.material = mat
	comb.add_child(round)
	var cham := CSGCylinder3D.new(); cham.radius = 0.62; cham.height = 0.6; cham.cone = false; cham.sides = 64; cham.material = mat
	var hole := CSGCylinder3D.new(); hole.radius = 0.2; hole.height = 0.4; hole.sides = 48; hole.operation = CSGShape3D.OPERATION_SUBTRACTION
	hole.material = Geo.mat(col.darkened(0.6), 0.6)
	comb.add_child(hole)
	comb.rotation_degrees = Vector3(0, rot + 30.0, 0)
	n.add_child(comb)
	# bevel ring highlight on the top face
	n.add_child(Geo.torus(0.2, 0.235, Geo.mat(col.darkened(0.25) if not hidden else col, 0.3, 0.2, 0.6), Vector3(0, 0.152, 0)))
	if hidden:
		n.add_child(Geo.label("?", 150, Color(1, 1, 1), Vector3(0, -0.02, 0.48)))
	return n

static func bolt_base() -> Node3D:
	var n := Node3D.new()
	var steel := Geo.mat(Color("c7d0da"), 0.25, 0.85, 0.4, 0.3)
	n.add_child(Geo.cyl(0.62, 0.66, 0.14, steel, Vector3(0, -0.07, 0)))
	n.add_child(Geo.torus(0.58, 0.66, steel, Vector3(0, 0.0, 0)))
	n.add_child(Geo.cyl(0.14, 0.14, 0.1, steel, Vector3(0, 0.05, 0)))
	return n

static func rod_tile() -> Node3D:
	var n := Node3D.new()
	var steel := Geo.mat(Color("d4dce5"), 0.22, 0.9, 0.3, 0.3)
	n.add_child(Geo.cyl(0.12, 0.12, 0.72, steel))
	for k in range(8):
		var th := Geo.torus(0.105, 0.145, steel, Vector3(0, -0.315 + k * 0.09, 0), Vector3(0, 0, 8))
		n.add_child(th)
	return n

static func rod_tip() -> Node3D:
	var n := Node3D.new()
	var steel := Geo.mat(Color("d4dce5"), 0.22, 0.9, 0.3, 0.3)
	n.add_child(Geo.sphere(0.13, steel, Vector3(0, 0, 0), Vector3(1, 0.7, 1)))
	n.add_child(Geo.cyl(0.13, 0.13, 0.1, steel, Vector3(0, -0.05, 0)))
	return n

# ================================================================== Nest Grove birds
const BIRD_COL := ["f23a4a", "2f8cff", "ffcf2e", "2ecc71", "9b59ff", "ff8c1a", "ff6ec7", "1ed6e0", "b5e61d", "9c6233", "3443b8", "f2f4f8", "7d8799", "8e1f4f"]

static func bird(sp: int, wing: int, hidden: bool, asleep: bool) -> Node3D:
	var n := Node3D.new()
	var base := Color("6e7488") if hidden else Color(BIRD_COL[sp])
	var bodym := Geo.mat(base, 0.45, 0, 0.35, 0.45)
	var bellym := Geo.mat(base.lerp(Color(1, 0.97, 0.92), 0.6), 0.5, 0, 0.2, 0.3)
	var dark := Geo.mat(base.darkened(0.25), 0.45, 0, 0.3, 0.3)
	# body (egg) + belly
	n.add_child(Geo.sphere(0.42, bodym, Vector3(0, 0.0, 0), Vector3(1.0, 1.02, 0.92)))
	n.add_child(Geo.sphere(0.3, bellym, Vector3(0.12, -0.1, 0.18), Vector3(0.9, 0.9, 0.7)))
	# tail
	var tail := Geo.superellipsoid(Vector3(0.36, 0.06, 0.22), 2.2, dark)
	tail.position = Vector3(-0.44, 0.0, -0.02); tail.rotation_degrees = Vector3(0, 0, 28); n.add_child(tail)
	# wing (frames: 0 folded, 1 raised, 2 mid)
	var wing_rot: float = [8.0, 75.0, 40.0][wing]
	var wg := Node3D.new()
	wg.position = Vector3(-0.04, 0.06, 0.32)
	wg.rotation_degrees = Vector3(0, 0, wing_rot)
	var wm := Geo.superellipsoid(Vector3(0.42, 0.28, 0.07), 2.3, dark)
	wm.position = Vector3(-0.14, -0.04, 0); wg.add_child(wm)
	n.add_child(wg)
	# crest
	var crest := 4 if hidden else sp % 5
	match crest:
		0:
			for k in range(3):
				n.add_child(Geo.cyl(0.0, 0.05, 0.2, dark, Vector3(-0.05 + k * 0.06, 0.48, 0), Vector3(0, 0, 20 - k * 20)))
		1:
			var c := Geo.torus(0.06, 0.1, dark, Vector3(0.0, 0.5, 0), Vector3(90, 0, 0)); c.scale = Vector3(1, 1, 1); n.add_child(c)
		2:
			for k in range(3):
				n.add_child(Geo.sphere(0.06, Geo.mat(base.lightened(0.15), 0.3, 0, 0.6), Vector3(-0.08 + k * 0.08, 0.46 + (0.04 if k == 1 else 0.0), 0)))
		3:
			var pl := Geo.capsule(0.05, 0.36, dark, Vector3(-0.12, 0.5, 0), Vector3(0, 0, 55)); n.add_child(pl)
	# eye
	var ex := 0.2; var ey := 0.12; var ez := 0.3
	if asleep:
		n.add_child(Geo.capsule(0.018, 0.13, Geo.mat(Color("2a1458"), 0.4), Vector3(ex, ey, ez), Vector3(0, 0, 90)))
		var cap := Geo.cyl(0.0, 0.22, 0.4, Geo.mat(Color("5b6cff"), 0.5), Vector3(-0.05, 0.5, 0), Vector3(0, 0, 30))
		n.add_child(cap)
		n.add_child(Geo.sphere(0.07, Geo.mat(Color(1, 1, 1), 0.6), Vector3(-0.17, 0.68, 0)))
	else:
		n.add_child(Geo.sphere(0.1, Geo.mat(Color(1, 1, 1), 0.15, 0, 0.8, 0), Vector3(ex, ey, ez)))
		n.add_child(Geo.sphere(0.065, Geo.mat(Color("1e1240"), 0.1, 0, 1.0, 0), Vector3(ex + 0.025, ey - 0.005, ez + 0.06)))
		n.add_child(Geo.sphere(0.022, Geo.mat(Color(1, 1, 1), 0.1, 0, 0, 0), Vector3(ex + 0.045, ey + 0.03, ez + 0.11)))
	n.add_child(Geo.sphere(0.06, Geo.mat(Color(1, 0.48, 0.6), 0.6, 0, 0, 0), Vector3(ex + 0.02, -0.03, ez + 0.02), Vector3(1, 0.6, 0.3)))
	# beak
	n.add_child(Geo.cyl(0.0, 0.08, 0.2, Geo.mat(Color("ffb02e"), 0.3, 0, 0.6), Vector3(0.44, 0.02, 0.06), Vector3(0, 0, -90)))
	# feet
	var foot := Geo.mat(Color("ff9f2e"), 0.4)
	for fx in [-0.1, 0.1]:
		n.add_child(Geo.cyl(0.02, 0.02, 0.16, foot, Vector3(fx, -0.46, 0.05)))
		n.add_child(Geo.capsule(0.022, 0.16, foot, Vector3(fx + 0.04, -0.54, 0.08), Vector3(0, 0, 90)))
	if hidden:
		n.add_child(Geo.label("?", 140, Color(1, 1, 1), Vector3(0.02, -0.1, 0.42)))
	n.rotation_degrees = Vector3(0, -22, 0)
	return n

# ================================================================== Knot Harbor
static func pin(col: Color) -> Node3D:
	var n := Node3D.new()
	n.add_child(Geo.cyl(0.46, 0.5, 0.16, Geo.mat(Color("eeeaf6"), 0.2, 0.3, 1.0, 0.3), Vector3(0, -0.08, 0)))
	var dome := Geo.sphere(0.34, Geo.mat(col, 0.16, 0.0, 1.0, 0.4), Vector3(0, 0.02, 0), Vector3(1, 0.75, 1))
	n.add_child(dome)
	return n

static func screw() -> Node3D:
	var n := Node3D.new()
	var brass := Geo.mat(Color("e0b04a"), 0.25, 0.85, 0.5, 0.3)
	n.add_child(Geo.sphere(0.44, brass, Vector3(0, -0.05, 0), Vector3(1, 0.45, 1)))
	n.add_child(Geo.box(Vector3(0.62, 0.08, 0.1), Geo.mat(Color("6b4a1a"), 0.6), Vector3(0, 0.15, 0), Vector3(0, 45, 0)))
	n.add_child(Geo.box(Vector3(0.62, 0.08, 0.1), Geo.mat(Color("6b4a1a"), 0.6), Vector3(0, 0.15, 0), Vector3(0, -45, 0)))
	return n

static func rock() -> Node3D:
	var n := Node3D.new()
	var f := func(u: float, v: float) -> Vector3:
		var th := (u - 0.5) * PI; var ph := v * TAU
		var r := 0.45 * (1.0 + 0.12 * sin(ph * 3.0 + 1.0) * cos(th * 2.0) + 0.06 * sin(ph * 7.0 + th * 5.0))
		return Vector3(cos(th) * cos(ph) * r, sin(th) * r * 0.62, cos(th) * sin(ph) * r)
	n.add_child(Geo.inst(Geo.surface(f, 32, 48), Geo.mat(Color("9aa3b0"), 0.75, 0.0, 0.0, 0.2)))
	return n
