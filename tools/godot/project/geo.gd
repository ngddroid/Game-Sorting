## Procedural geometry + materials for the Lumo Sort art studio.
extends RefCounted

# ---------------------------------------------------------------- materials
static func mat(color: Color, rough := 0.35, metal := 0.0, clearcoat := 0.0, rim := 0.25) -> StandardMaterial3D:
	var m := StandardMaterial3D.new()
	m.albedo_color = color
	m.roughness = rough
	m.metallic = metal
	if clearcoat > 0.0:
		m.clearcoat_enabled = true
		m.clearcoat = clearcoat
		m.clearcoat_roughness = 0.08
	if rim > 0.0:
		m.rim_enabled = true
		m.rim = rim
		m.rim_tint = 0.4
	return m

static func glass(tint: Color, alpha := 0.22) -> StandardMaterial3D:
	var m := StandardMaterial3D.new()
	m.albedo_color = Color(tint.r, tint.g, tint.b, alpha)
	m.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA
	m.roughness = 0.04
	m.metallic = 0.0
	m.specular_mode = BaseMaterial3D.SPECULAR_SCHLICK_GGX
	m.rim_enabled = true
	m.rim = 1.0
	m.rim_tint = 0.0
	m.cull_mode = BaseMaterial3D.CULL_DISABLED
	return m

static func shader_mat(code: String, params := {}) -> ShaderMaterial:
	var s := Shader.new()
	s.code = code
	var m := ShaderMaterial.new()
	m.shader = s
	for k in params:
		m.set_shader_parameter(k, params[k])
	return m

# ---------------------------------------------------------------- mesh helpers
static func inst(mesh: Mesh, material: Material, pos := Vector3.ZERO, rot := Vector3.ZERO, scl := Vector3.ONE) -> MeshInstance3D:
	var mi := MeshInstance3D.new()
	mi.mesh = mesh
	mi.material_override = material
	mi.position = pos
	mi.rotation_degrees = rot
	mi.scale = scl
	return mi

static func sphere(r: float, material: Material, pos := Vector3.ZERO, scl := Vector3.ONE) -> MeshInstance3D:
	var m := SphereMesh.new()
	m.radius = r
	m.height = r * 2.0
	m.radial_segments = 48
	m.rings = 24
	return inst(m, material, pos, Vector3.ZERO, scl)

static func cyl(r_top: float, r_bot: float, h: float, material: Material, pos := Vector3.ZERO, rot := Vector3.ZERO, segs := 48) -> MeshInstance3D:
	var m := CylinderMesh.new()
	m.top_radius = r_top
	m.bottom_radius = r_bot
	m.height = h
	m.radial_segments = segs
	return inst(m, material, pos, rot)

static func box(size: Vector3, material: Material, pos := Vector3.ZERO, rot := Vector3.ZERO) -> MeshInstance3D:
	var m := BoxMesh.new()
	m.size = size
	return inst(m, material, pos, rot)

static func torus(inner: float, outer: float, material: Material, pos := Vector3.ZERO, rot := Vector3.ZERO) -> MeshInstance3D:
	var m := TorusMesh.new()
	m.inner_radius = inner
	m.outer_radius = outer
	m.rings = 48
	m.ring_segments = 24
	return inst(m, material, pos, rot)

static func capsule(r: float, h: float, material: Material, pos := Vector3.ZERO, rot := Vector3.ZERO) -> MeshInstance3D:
	var m := CapsuleMesh.new()
	m.radius = r
	m.height = h
	m.radial_segments = 48
	m.rings = 16
	return inst(m, material, pos, rot)

## Parametric surface: f(u, v) -> Vector3 with u, v in [0, 1]. Smooth normals.
static func surface(f: Callable, nu: int, nv: int) -> ArrayMesh:
	var st := SurfaceTool.new()
	st.begin(Mesh.PRIMITIVE_TRIANGLES)
	for i in range(nu + 1):
		for j in range(nv + 1):
			var u := float(i) / nu
			var v := float(j) / nv
			st.set_uv(Vector2(u, v))
			st.add_vertex(f.call(u, v))
	for i in range(nu):
		for j in range(nv):
			var a := i * (nv + 1) + j
			var b := a + nv + 1
			st.add_index(a); st.add_index(b); st.add_index(a + 1)
			st.add_index(a + 1); st.add_index(b); st.add_index(b + 1)
	st.generate_normals()
	return st.commit()

## Catmull-Rom point on an open polyline.
static func spline(pts: PackedVector2Array, t: float) -> Vector2:
	var n := pts.size() - 1
	var x := clampf(t, 0.0, 1.0) * n
	var i := mini(int(x), n - 1)
	var k := x - i
	var p0 := pts[maxi(i - 1, 0)]; var p1 := pts[i]; var p2 := pts[i + 1]; var p3 := pts[mini(i + 2, n)]
	return 0.5 * ((2.0 * p1) + (-p0 + p2) * k + (2.0 * p0 - 5.0 * p1 + 4.0 * p2 - p3) * k * k + (-p0 + 3.0 * p1 - 3.0 * p2 + p3) * k * k * k)

## Smooth closed outline through [pts].
static func closed_spline(pts: PackedVector2Array, per := 10) -> PackedVector2Array:
	var out := PackedVector2Array()
	var n := pts.size()
	for i in range(n):
		var p0 := pts[(i - 1 + n) % n]; var p1 := pts[i]; var p2 := pts[(i + 1) % n]; var p3 := pts[(i + 2) % n]
		for s in range(per):
			var k := float(s) / per
			out.append(0.5 * ((2.0 * p1) + (-p0 + p2) * k + (2.0 * p0 - 5.0 * p1 + 4.0 * p2 - p3) * k * k + (-p0 + 3.0 * p1 - 3.0 * p2 + p3) * k * k * k))
	return out

## Solid of revolution around Y from a profile of (radius, y) points (bottom -> top), spline-smoothed.
static func lathe(profile: PackedVector2Array, material: Material, segs := 72) -> MeshInstance3D:
	var f := func(u: float, v: float) -> Vector3:
		var p := spline(profile, u)
		var a := v * TAU
		return Vector3(maxf(p.x, 0.0) * cos(a), p.y, maxf(p.x, 0.0) * sin(a))
	return inst(surface(f, profile.size() * 10, segs), material)

static func spow(x: float, e: float) -> float:
	return sign(x) * pow(absf(x), e)

## Rounded box / pillow / gumball: superellipsoid with exponent p (2 = sphere, high = cube).
static func superellipsoid(size: Vector3, p: float, material: Material) -> MeshInstance3D:
	var e := 2.0 / p
	var f := func(u: float, v: float) -> Vector3:
		var th := (u - 0.5) * PI
		var ph := v * TAU
		var ct := cos(th); var stt := sin(th)
		return Vector3(spow(ct, e) * spow(cos(ph), e) * size.x * 0.5, spow(stt, e) * size.y * 0.5, spow(ct, e) * spow(sin(ph), e) * size.z * 0.5)
	return inst(surface(f, 40, 64), material)

## Extruded flat polygon (in XY) with thickness along Z.
static func slab(points: PackedVector2Array, depth: float, material: Material, smooth := true) -> CSGPolygon3D:
	var c := CSGPolygon3D.new()
	c.polygon = closed_spline(points, 8) if smooth else points
	c.depth = depth
	c.material = material
	c.smooth_faces = true
	c.position.z = -depth * 0.5
	return c

static func label(text: String, size_px: int, color: Color, pos: Vector3, outline := Color(0, 0, 0, 0)) -> Label3D:
	var l := Label3D.new()
	l.text = text
	l.font_size = size_px
	l.pixel_size = 0.0025
	l.modulate = color
	l.outline_modulate = outline
	l.outline_size = 8 if outline.a > 0.0 else 0
	l.position = pos
	l.shaded = false
	l.double_sided = false
	var font := FontFile.new()
	var fp := ProjectSettings.globalize_path("res://").path_join("../../../app/src/main/assets/fonts/fredoka.ttf").simplify_path()
	if font.load_dynamic_font(fp) == OK:
		l.font = font
	return l
