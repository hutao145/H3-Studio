"""Archive and replay the phone's v1.6 motion workflow with the Toolbox clip bin."""
import copy
import json
import logging
from importlib import import_module

from comfy_api.latest import io

from .toolbox_bridge import toolbox_modules

PICKER = "H3PhoneMotionStagePicker"
WORKFLOW = "motion-v1.6"
LOGGER = logging.getLogger(__name__)


def clip_module(name):
    package = toolbox_modules()["manager"].__package__
    return import_module(f"{package}.{name}")


class H3PhoneMotionStagePicker(io.ComfyNode):
    @classmethod
    def define_schema(cls):
        return io.Schema(
            node_id=PICKER,
            display_name="H3 创作 · 动作迁移草稿",
            category="H3 创作/动作迁移",
            inputs=[
                io.String.Input("project_name", default="H3_动作迁移_手机"),
                io.Combo.Input("mode", options=["全新段落", "接续前段"], default="全新段落"),
                io.String.Input("clip_selection", default="latest"),
                io.Combo.Input("context_length", options=["22", "5", "39", "56"], default="22"),
                io.String.Input("refine_clip", default="", optional=True),
                io.String.Input("refine_revision", default="", optional=True),
                io.String.Input("stage_plan", default="", optional=True),
            ],
            outputs=[
                io.Latent.Output(display_name="一采接续"),
                io.Latent.Output(display_name="二采接续"),
                io.Custom("H3_CLIP_LINK").Output(display_name="接续信息"),
                io.Image.Output(display_name="尾帧"),
                io.Latent.Output(display_name="已存一采"),
            ],
        )

    @classmethod
    def fingerprint_inputs(cls, **kwargs):
        return float("nan")

    @classmethod
    def execute(cls, **inputs):
        return clip_module("v2_nodes").H3ClipStagePickerMotionV2.execute(**inputs)


def route_motion_stage(data):
    graph = data.get("prompt", {})
    if graph.get("5142", {}).get("class_type") != PICKER:
        return data
    try:
        stage = clip_module("clip_stage")
        picker = graph["5142"]["inputs"]
        clip_id = picker.get("refine_clip")
        if clip_id:
            project, revision = picker["project_name"], picker["refine_revision"]
            card = stage.get_stage_card(project, clip_id, revision)
            recipe = card["stage_recipe"]
            if recipe.get("phone_workflow") != WORKFLOW:
                raise ValueError("请选择使用 v1.6 生成的草稿。")
            prompt = copy.deepcopy(recipe["prompt"])
            plan = {"stage": "second", "clip_id": clip_id, "revision": revision,
                    "seeds": {"二采": card["seed"]}}
            prompt["5142"]["inputs"].update(project_name=project, refine_clip=clip_id, refine_revision=revision)
        else:
            replay = copy.deepcopy(graph)
            # The upscaler and archive both consume the saved first-pass latent on replay.
            replay["5721"]["inputs"]["av_latent"] = ["5142", 4]
            replay["5143"]["inputs"]["latent_1"] = ["5142", 4]
            reached = stage._closure(replay, ["5143"])
            if "5843" in reached or "5737" not in reached:
                raise ValueError("v1.6 草稿的二采分支连接有误。")
            prompt = copy.deepcopy(graph)
            archive = prompt["5143"]["inputs"]
            archive["video"] = ["5899", 0]
            archive.pop("latent_2")
            seed = graph["5778"]["inputs"]["seed"]
            plan = {"stage": "first", "seed": seed, "seeds": {"一采": seed},
                    "recipe": {"phone_workflow": WORKFLOW, "prompt": stage._slice(replay, reached)}}
            prompt = stage._slice(prompt, stage._closure(prompt, ["5143"]))
        prompt["5142"]["inputs"]["stage_plan"] = json.dumps(plan, ensure_ascii=False)
        return {**data, "prompt": prompt, "partial_execution_targets": ["5143"]}
    except (ValueError, KeyError, TypeError) as exc:
        LOGGER.warning("H3 phone motion archive: %s", exc)
        error = {"class_type": "AmiaomiaoH3_MiniMaxClipStageError",
                 "inputs": {"message": f"H3 动作迁移草稿：{exc}"}}
        return {**data, "prompt": {"5142": error}, "partial_execution_targets": ["5142"]}
