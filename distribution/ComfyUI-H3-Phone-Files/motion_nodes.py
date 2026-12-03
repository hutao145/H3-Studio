from comfy_api.latest import ComfyExtension, io
from .motion_stages import H3PhoneMotionStagePicker


H3Refs = io.Custom("H3_REFS")
H3Settings = io.Custom("H3_GENERATION_SETTINGS")


class H3PhoneSecondPassInputs(io.ComfyNode):
    @classmethod
    def define_schema(cls):
        return io.Schema(
            node_id="H3PhoneSecondPassInputs",
            display_name="H3 创作 · 二采参考分流",
            category="H3 创作/动作迁移",
            inputs=[
                H3Refs.Input("refs", display_name="素材包"),
                H3Settings.Input("settings", display_name="生成设置"),
                io.Boolean.Input("video_reference", default=False, display_name="二采参考原视频"),
            ],
            outputs=[
                H3Refs.Output(display_name="二采素材包"),
                H3Settings.Output(display_name="二采生成设置"),
            ],
        )

    @classmethod
    def execute(cls, refs, settings, video_reference):
        if video_reference:
            return io.NodeOutput(refs, settings)
        images = [item for item in refs["items"] if item["kind"] == "image"]
        manifest = refs["manifest"].splitlines()
        filtered = {**refs, "videos": [], "audios": [], "items": images,
                    "manifest": "\n".join(manifest[:len(images) + 1]) if images else "参考素材：无。"}
        return io.NodeOutput(filtered, {**settings, "follow_reference": False})


class H3PhoneExtension(ComfyExtension):
    async def get_node_list(self):
        return [H3PhoneSecondPassInputs, H3PhoneMotionStagePicker]


async def comfy_entrypoint():
    return H3PhoneExtension()
