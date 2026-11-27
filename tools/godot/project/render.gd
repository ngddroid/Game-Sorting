## Entry point:  Godot --path tools/godot/project --script res://render.gd -- <out_dir> <groups...>
extends SceneTree

const Studio = preload("res://studio.gd")
const Art = preload("res://art.gd")

func _initialize() -> void:
	_run.call_deferred()

func _run() -> void:
	var args := OS.get_cmdline_user_args()
	var out_dir: String = args[0] if args.size() > 0 else ProjectSettings.globalize_path("res://../out")
	var groups := args.slice(1) if args.size() > 1 else PackedStringArray(["test"])
	var st := Studio.new(self, out_dir)
	var t0 := Time.get_ticks_msec()
	for g in groups:
		print("== rendering group ", g)
		await Art.render_group(st, g)
		await st.flush()
	print("DONE in ", Time.get_ticks_msec() - t0, " ms")
	quit()
