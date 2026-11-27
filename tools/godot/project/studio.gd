## Renders 3D models into transparent PNG sprites.
extends RefCounted

var tree: SceneTree
var out_root: String

func _init(t: SceneTree, out_dir: String) -> void:
	tree = t
	out_root = out_dir

var queue: Array = []

## Queues [model]; flush() renders all queued models in parallel (one viewport each).
func render(model: Node3D, group: String, name: String, px := 512, extent := 1.2, view := "front", key_dir := Vector3(-0.6, -1.0, -0.7), warm := true) -> void:
	queue.append([model, group, name, px, extent, view, key_dir, warm])
	if queue.size() >= 24:
		await flush()

func flush() -> void:
	if queue.is_empty(): return
	var jobs := queue.duplicate()
	queue.clear()
	var vps := []
	for j in jobs:
		vps.append(_setup(j[0], j[3], j[4], j[5], j[6], j[7]))
	for i in range(5):
		await tree.process_frame
	await RenderingServer.frame_post_draw
	for k in range(jobs.size()):
		var j = jobs[k]
		var img: Image = vps[k].get_texture().get_image()
		var dir: String = out_root.path_join(j[1])
		DirAccess.make_dir_recursive_absolute(dir)
		img.save_png(dir.path_join(j[2] + ".png"))
		vps[k].queue_free()
	await tree.process_frame

func _setup(model: Node3D, px: int, extent: float, view: String, key_dir: Vector3, warm: bool) -> SubViewport:
	var vp := SubViewport.new()
	vp.size = Vector2i(px, px)
	vp.transparent_bg = true
	vp.own_world_3d = true
	vp.msaa_3d = Viewport.MSAA_8X
	vp.render_target_update_mode = SubViewport.UPDATE_ALWAYS
	tree.root.add_child(vp)

	var env := Environment.new()
	env.background_mode = Environment.BG_CLEAR_COLOR
	env.ambient_light_source = Environment.AMBIENT_SOURCE_COLOR
	env.ambient_light_color = Color(0.92, 0.94, 1.0)
	env.ambient_light_energy = 0.42
	env.tonemap_mode = Environment.TONE_MAPPER_LINEAR
	env.tonemap_exposure = 1.0
	var sky_mat := ProceduralSkyMaterial.new()
	sky_mat.sky_top_color = Color(0.62, 0.78, 1.0)
	sky_mat.sky_horizon_color = Color(1.0, 0.95, 0.9)
	sky_mat.ground_bottom_color = Color(0.25, 0.2, 0.35)
	sky_mat.ground_horizon_color = Color(0.9, 0.85, 0.85)
	var sky := Sky.new()
	sky.sky_material = sky_mat
	env.sky = sky
	env.reflected_light_source = Environment.REFLECTION_SOURCE_SKY
	var we := WorldEnvironment.new()
	we.environment = env
	vp.add_child(we)

	var cam := Camera3D.new()
	cam.projection = Camera3D.PROJECTION_ORTHOGONAL
	cam.size = extent * 2.0
	var cpos := Vector3(0, 0.55, 3.0)
	if view == "side": cpos = Vector3(0, 0.0, 3.0)
	elif view == "top": cpos = Vector3(0, 3.0, 0.4)
	elif view == "high": cpos = Vector3(0, 1.4, 2.7)
	cam.transform = Transform3D(Basis.looking_at(-cpos.normalized(), Vector3.UP), cpos * 3.0)
	cam.near = 0.05
	cam.far = 50.0
	vp.add_child(cam)

	var key := DirectionalLight3D.new()
	key.light_energy = 1.05
	key.light_color = Color(1.0, 0.96, 0.88) if warm else Color(1, 1, 1)
	key.shadow_enabled = true
	key.shadow_blur = 2.0
	key.directional_shadow_mode = DirectionalLight3D.SHADOW_ORTHOGONAL
	key.transform = Transform3D(Basis.looking_at(key_dir.normalized(), Vector3.UP), Vector3.ZERO)
	vp.add_child(key)
	var fill := DirectionalLight3D.new()
	fill.light_energy = 0.32
	fill.light_color = Color(0.75, 0.85, 1.0)
	fill.transform = Transform3D(Basis.looking_at(Vector3(0.8, -0.3, -0.6).normalized(), Vector3.UP), Vector3.ZERO)
	vp.add_child(fill)
	var rimL := DirectionalLight3D.new()
	rimL.light_energy = 0.75
	rimL.transform = Transform3D(Basis.looking_at(Vector3(0.2, -0.4, 1.0).normalized(), Vector3.UP), Vector3.ZERO)
	vp.add_child(rimL)
	vp.add_child(model)
	return vp
