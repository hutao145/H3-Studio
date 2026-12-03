"""Adapt the author's v1.1 graph to the user's no-audio-VAE motion workflow."""
import argparse
import copy
import hashlib
from pathlib import Path

from playwright.sync_api import sync_playwright

from build_phone_workflows import EXPORT_UI, LAYOUT, prepare, read, save, semantic_graph, title

NAME = "H3双采接续-v1.1-动作迁移专用-无音频VAE"
NOTE = """H3 v1.1 · 动作迁移专用 · 无音频 VAE
以用户提供的动作迁移专用 v1 为效果参照，保留新版 V2 接续和 4 + 4 步参数。

仅保留视频 VAE。没有音频 VAE 加载器、音频 VAE 编码连接或音频解码节点。
动作视频原声由「原声来源」读取，直接送入两路画面/音频同步裁切，再合成视频。

1. 共享参考素材：Picture 1 选择角色，Video 1 选择动作视频，use_audio 关闭。
2. 原声来源：选择与 Video 1 相同的项目、来源和视频编号。
3. 一采、二采共用这一个参考素材包，不需要重复选择角色图片。
4. 二采视频参考：False 时只保留角色图并使用细节增强词。True 时参考原视频并沿用一采提示词。

保留专用版的角色替换 LoRA、主提示词、细节词、跟随参考长度、竖屏 0.6MP 与 1.25 倍放大。
使用新版加速 LoRA、latent 放大模型、Sol tau=1.3、4+4 步、Masked V2 和二采前释放文本编码器。
默认全新段落、完整双采。接续前段会同步裁掉画面与原声开头的重叠部分。

二采开关由 H3 创作的 ComfyUI-H3-Phone-Files 提供。原声用现有 Segment Picker 读取。
清空历史素材与抽卡记录，导入后选择自己的素材。
原始工作流作者：阿喵喵 Az / 熙云君。
"""


def configure_second_pass(graph):
    graph["6202"] = {"class_type": "H3PhoneSecondPassInputs", "inputs": {
        "refs": ["5994", 0], "settings": ["21", 0], "video_reference": ["6152", 0]},
        "_meta": {"title": "H3 创作 · 二采参考分流"}}
    graph["6203"] = {"class_type": "EmptyMiniMaxH3LatentAV", "inputs": {
        "width": ["21", 3], "height": ["21", 4], "length": ["21", 5]},
        "_meta": {"title": "二采 · H3 空 AV Latent"}}
    graph["40"]["inputs"].update(refs=["6202", 0], settings=["6202", 1])
    graph["42"]["inputs"]["latent"] = ["6203", 0]
    graph["41"]["inputs"]["template"] = ["6203", 0]
    title(graph, "6152", "二采视频参考（关闭时仅保留图片）")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", type=Path, required=True)
    parser.add_argument("--reference", type=Path, required=True)
    parser.add_argument("--output", type=Path, default=Path(__file__).parent / "v1.1-no-audio-vae")
    args = parser.parse_args()
    source, reference = read(args.source), read(args.reference)
    reference_nodes = {str(n["id"]): n for n in reference["nodes"]}
    args.output.mkdir(parents=True, exist_ok=True)
    source.setdefault("extra", {})["linearMode"] = False
    provenance = {"source": args.source.name, "source_sha256": hashlib.sha256(args.source.read_bytes()).hexdigest(),
        "motion_reference": args.reference.name, "reference_sha256": hashlib.sha256(args.reference.read_bytes()).hexdigest(),
        "audio_vae": False, "app_integrated": False}
    with sync_playwright() as p:
        browser = p.chromium.launch(channel="msedge", headless=True)
        page = browser.new_page(viewport={"width": 1400, "height": 900})
        def ready():
            page.goto("http://127.0.0.1:8188/", wait_until="domcontentloaded")
            page.wait_for_function("() => !!window.LiteGraph?.registered_node_types?.AmiaomiaoH3_MiniMaxClipStagePickerMotionV2 && !!window.LiteGraph?.registered_node_types?.MarkdownNote && !!window.comfyAPI?.app?.app?.canvas", timeout=60000)
        ready()
        author = page.evaluate("""async w => { const {app} = await import('/scripts/app.js');
            await app.loadGraphData(w); return (await app.graphToPrompt()).output; }""", source)
        graph = prepare(author, {}, "video")
        for key in ["7", "39_5898", "6012_5999", "31", "32"]:
            del graph[key]
        for node in graph.values():
            node["inputs"].pop("audio_vae", None)
        graph["21"]["inputs"].update(reference_nodes["21"]["widgets_values_named"])
        graph["5994"]["inputs"].update(target_megapixels=1, resampling_method="Nearest")
        graph["18"]["inputs"]["lora_1"] = {k: v for k, v in reference_nodes["18"]["widgets_values_named"]["lora_1"].items() if v is not None}
        graph["27"]["inputs"]["text"] = reference_nodes["27"]["widgets_values_named"]["text"]
        graph["35"]["inputs"].update(follow_reference=True, pad_reference=False)
        graph["40"] = copy.deepcopy(graph["35"])
        graph["40"]["inputs"].update(prompt=["6154", 0], sampling_pass="二采")
        graph["36"]["inputs"]["conditioning"] = ["35", 0]
        graph["42"]["inputs"].update(conditioning=["40", 0], latent=["40", 1])
        graph["41"]["inputs"]["template"] = ["40", 1]
        graph["6108"]["inputs"]["project_name"] = "H3_动作迁移"
        graph["6152"] = {"class_type": "easy boolean", "inputs": {"value": False}}
        graph["6153"] = {"class_type": "PrimitiveStringMultiline", "inputs": {"value": reference_nodes["6153"]["widgets_values_named"]["value"]}}
        graph["6154"] = {"class_type": "easy ifElse", "inputs": {"boolean": ["6152", 0], "on_true": ["27", 0], "on_false": ["6153", 0]}}
        configure_second_pass(graph)
        graph["6201"] = {"class_type": "AmiaomiaoH3_H3 Segment Picker", "inputs": {
            "project_name": "H3_动作迁移", "segment_id": 1, "source_mode": "uploads",
            "output_size": "原始（不缩放）", "custom_max_side": 1920}}
        for key in ["39_5900", "6012_6001"]:
            graph[key]["inputs"]["audio"] = ["6201", 1]
        for key, stage in [("45", "一采"), ("46", "二采")]:
            graph[key]["inputs"]["filename_prefix"] = f"动作迁移专用v1.1/{stage}"
        titles = {"5994": "01 · 共享参考素材：角色图 + 动作视频", "6201": "02 · 原声来源：与 Video 1 选择同一素材",
            "27": "03 · 动作迁移主提示词", "21": "04 · 跟随动作长度 / 画幅与放大", "35": "一采 · 角色与动作参考（无音频 VAE）",
            "40": "二采 · 独立参考编码（无音频 VAE）", "18": "一采 · 角色替换 LoRA",
            "6153": "二采细节增强词", "6154": "二采提示词切换", "45": "一采预览 · 源视频原声", "46": "二采成片 · 源视频原声"}
        for key, text in titles.items():
            title(graph, key, text)
        layout = copy.deepcopy(LAYOUT)
        layout[2] = ("03 · 原声与二采参考", ["6201", "6152", "6153", "6154", "6202", "6203"])
        ready()
        result = page.evaluate(EXPORT_UI, {"graph": graph, "name": NAME, "layout": layout,
            "note": NOTE, "provenance": provenance})
        expected = semantic_graph(graph)
        actual = semantic_graph(result["output"])
        if expected != actual:
            differences = {key: {"expected": expected.get(key), "actual": actual.get(key)}
                for key in expected.keys() | actual.keys() if expected.get(key) != actual.get(key)}
            save(args.output / "export-differences.json", differences)
            raise ValueError("Workflow export did not preserve input values")
        for field in ("anomalous_hashes", "anomalous_model_sources"):
            result["workflow"]["extra"][field] = source["extra"][field]
        save(args.output / f"{NAME}.json", result["workflow"])
        save(args.output / f"{NAME}-API.json", result["output"])
        save(args.output / "motion-no-audio-vae.json", {"motion": result})
        save(args.output / "source.json", provenance)
        browser.close()
    print(NAME, len(graph), "nodes; audio VAE and VAEDecodeAudio removed")


if __name__ == "__main__":
    main()
