"""Phone-side Toolbox adapter; kept outside the author-managed node package."""
import asyncio
import inspect
import sys

from aiohttp import web

PROTOCOL = 1
ASSET_KINDS = ("", "single", "dual", "v2", "stage_single", "stage_dual")
# The positional calls below are also checked before exposing the adapter.
CALLS = {
    "api": {
        "get_project_clips_api": ("project", "", False, "", False),
        "_card_has_video": ("directory", "clip", {}),
        "_project_cover_url": ("directory", "project", []),
    },
    "manager": {
        "_project_lock": ("project",), "existing_project_dir": ("project",),
        "list_projects": (), "load_project_index": ("project",),
        "filter_clips_by_kind": ("project", [], ""),
    },
    "refs": {
        "read_reference_project": ("image", "project"),
        "save_references": ("image", "project", [], "revision"),
        "delete_reference_project": ("image", "project", "project"),
    },
}


def toolbox_modules():
    suffix = ".clipstream.clipbin.clip_bin_api"
    names = [name for name in list(sys.modules) if name.endswith(suffix)]
    if len(names) != 1:
        raise ValueError("请只启用一份 H3 Toolbox，并在更新后重启 ComfyUI")
    prefix = names[0][:-len(suffix)]
    paths = {"api": names[0], "manager": prefix + ".clipstream.clipbin.clip_bin_manager",
             "refs": prefix + ".long_video.comfyui.ref_presets"}
    modules = {key: sys.modules.get(name) for key, name in paths.items()}
    for key, calls in CALLS.items():
        for name, arguments in calls.items():
            function = getattr(modules[key], name, None)
            if not callable(function):
                raise ValueError(f"Toolbox 接口已变化：{key}.{name}；请更新 H3 创作配套接口")
            try:
                inspect.signature(function).bind(*arguments)
            except (TypeError, ValueError) as exc:
                raise ValueError(f"Toolbox 参数已变化：{key}.{name}；请更新 H3 创作配套接口") from exc
    return modules


def capabilities():
    result = {"bridge_protocol": PROTOCOL, "compatible": False, "strict_clip_reads": False,
              "reference_delete_files": False, "issues": []}
    try:
        modules = toolbox_modules()
    except ValueError as exc:
        result["issues"] = [str(exc)]
    else:
        result.update(compatible=True, strict_clip_reads=True,
                      reference_delete_files=callable(getattr(modules["refs"], "delete_unreferenced_media", None)))
    return result


def modules_or_error():
    try:
        return toolbox_modules()
    except ValueError as exc:
        raise web.HTTPServiceUnavailable(text=str(exc)) from exc


def read_clips(modules, project, variant_policy, probe, asset_kind, join_view):
    manager = modules["manager"]
    # Use the author's own lock, including deletion, to avoid resurrecting a removed bin.
    with manager._project_lock(project):
        try:
            manager.existing_project_dir(project)
        except FileNotFoundError:
            raise web.HTTPNotFound(text="项目已不存在，请刷新项目列表")
        result = modules["api"].get_project_clips_api(project, variant_policy, probe, asset_kind, join_view)
        if asset_kind == "stage_dual":
            workflow_by_clip = {
                card["clip_id"]: (card.get("stage_recipe") or {}).get("phone_workflow")
                for card in manager.load_project_index(project).get("clips", [])
            }
            for clip in result["clips"]:
                if workflow := workflow_by_clip.get(clip["clip_id"]):
                    clip["phone_workflow"] = workflow
        return result


def read_projects(modules, videos_only, asset_kind):
    manager, api = modules["manager"], modules["api"]
    projects = []
    for name in manager.list_projects():
        with manager._project_lock(name):
            try:
                directory = manager.existing_project_dir(name)
            except FileNotFoundError:
                continue
            index = manager.load_project_index(name)
            cards = [card for card in index.get("clips", []) if isinstance(card, dict) and card.get("clip_id")]
            total, locked = len(cards), sum(bool(card.get("locked")) for card in cards)
            cards = manager.filter_clips_by_kind(name, cards, asset_kind)
            if asset_kind and not cards and not asset_kind.startswith("stage_"):
                continue
            videos = sum(1 for card in cards if api._card_has_video(directory, card["clip_id"], card))
            if videos_only and not videos:
                continue
            projects.append({"name": name, "clips": len(cards), "total_clips": total,
                             "locked_clips": locked, "videos": videos,
                             "updated_at": str(index.get("last_updated") or ""),
                             "cover_url": api._project_cover_url(directory, name, cards)})
    return {"projects": projects}


def asset_kind(request):
    kind = request.query.get("asset_kind", "")
    if kind not in ASSET_KINDS:
        raise web.HTTPBadRequest(text="unknown asset_kind")
    return kind


def register_toolbox_routes(routes, endpoint):
    @routes.get("/h3-phone/toolbox/capabilities")
    @endpoint
    async def get_capabilities(request):
        return web.json_response(capabilities(), headers={"Cache-Control": "no-store"})

    @routes.get("/h3-phone/toolbox/clips")
    @endpoint
    async def get_clips(request):
        query = request.query
        data = await asyncio.to_thread(
            read_clips, modules_or_error(), query.get("project", "Default_Project"),
            query.get("variant_policy", ""), query.get("probe", "").lower() in ("1", "true", "yes"),
            asset_kind(request), query.get("join_view") == "1")
        return web.json_response(data, headers={"Cache-Control": "no-store"})

    @routes.get("/h3-phone/toolbox/clip_projects")
    @endpoint
    async def get_projects(request):
        data = await asyncio.to_thread(read_projects, modules_or_error(),
                                      request.query.get("videos_only", "").lower() in ("1", "true", "yes"),
                                      asset_kind(request))
        return web.json_response(data, headers={"Cache-Control": "no-store"})
