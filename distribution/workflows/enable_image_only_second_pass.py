"""Add image-only refinement and source audio to the current H3 workflow."""
import argparse
import copy
import json
from pathlib import Path


DETAIL_PROMPT = (
    "Enhance overall visual quality with refined details, clear textures, precise contours, "
    "well-defined materials, balanced lighting, natural color depth, and clean high-frequency detail. "
    "Maintain consistent subject appearance, accurate proportions, coherent scene geometry, smooth "
    "motion continuity, stable camera perspective, and temporal consistency throughout the video. "
    "Produce a polished, high-fidelity result with crisp yet natural details, cohesive shading, "
    "and stable visual quality across all frames."
)


def find_node(workflow, node_id):
    return next(node for node in workflow["nodes"] if node["id"] == node_id)


def add_link(workflow, link_id, source_id, source_slot, target_id, target_slot, link_type):
    source = find_node(workflow, source_id)["outputs"][source_slot]
    target = find_node(workflow, target_id)["inputs"][target_slot]
    if source.get("links") is None:
        source["links"] = []
    source["links"].append(link_id)
    target["link"] = link_id
    workflow["links"].append([link_id, source_id, source_slot, target_id, target_slot, link_type])


def build_node(node_id, node_type, title, position, size, inputs, outputs, widgets,
               properties, order):
    return {
        "id": node_id,
        "type": node_type,
        "pos": position,
        "size": size,
        "flags": {},
        "order": order,
        "mode": 0,
        "inputs": inputs,
        "outputs": outputs,
        "title": title,
        "properties": properties,
        "widgets_values": widgets,
    }


def make_switch(node_id, position, order, title, value=False):
    return build_node(
        node_id, "easy boolean", title, position, [370, 60],
        [{"label": "值", "name": "value", "type": "BOOLEAN", "widget": {"name": "value"}, "link": None}],
        [{"label": "布尔", "name": "boolean", "type": "BOOLEAN", "links": []}],
        [value],
        {"cnr_id": "comfyui-easy-use", "ver": "unknown", "Node name for S&R": "easy boolean",
         "ue_properties": {"widget_ue_connectable": {}, "version": "8.0.1", "input_ue_unconnectable": {}}},
        order,
    )


def make_text(node_id, position, order, title, value):
    return build_node(
        node_id, "PrimitiveStringMultiline", title, position, [500, 360],
        [{"label": "值", "name": "value", "type": "STRING", "widget": {"name": "value"}, "link": None}],
        [{"label": "字符串", "name": "STRING", "type": "STRING", "links": []}],
        [value],
        {"cnr_id": "comfy-core", "ver": "0.4", "Node name for S&R": "PrimitiveStringMultiline",
         "ue_properties": {"widget_ue_connectable": {}, "version": "8.0.1", "input_ue_unconnectable": {}}},
        order,
    )


def make_if_else(node_id, position, order, title):
    return build_node(
        node_id, "easy ifElse", title, position, [190, 100],
        [
            {"label": "真时", "name": "on_true", "type": "*", "link": None},
            {"label": "假时", "name": "on_false", "type": "*", "link": None},
            {"label": "布尔", "name": "boolean", "type": "BOOLEAN",
             "widget": {"name": "boolean"}, "link": None},
        ],
        [{"label": "输出", "name": "*", "type": "*", "links": []}],
        [False],
        {"cnr_id": "comfyui-easy-use", "ver": "unknown", "Node name for S&R": "easy ifElse",
         "ue_properties": {"widget_ue_connectable": {}, "version": "8.0.1", "input_ue_unconnectable": {}}},
        order,
    )


def connect_source_audio(workflow):
    audio_vae_nodes = {7, 5983, 5984, 5985, 5988, 6139}
    audio_vae_name = Path(find_node(workflow, 7)["widgets_values"][0]).name
    for link in workflow["links"][:]:
        if link[1] in audio_vae_nodes:
            find_node(workflow, link[3])["inputs"][link[4]]["link"] = None
            workflow["links"].remove(link)
    workflow["nodes"] = [node for node in workflow["nodes"] if node["id"] not in audio_vae_nodes]
    workflow["extra"]["anomalous_hashes"].pop(f"7_{audio_vae_name}", None)
    workflow["extra"]["anomalous_model_sources"].pop(audio_vae_name, None)
    install_note = find_node(workflow, 6151)
    guide = "\n".join(
        line for line in install_note["widgets_values"][0].splitlines()
        if not line.startswith("| 音频 VAE |")
    )
    install_note["widgets_values"][0] = guide
    install_note["widgets_values_named"]["text"] = guide

    template = json.loads((Path(__file__).parent / "v1.1-no-audio-vae" / "motion-no-audio-vae.json")
                          .read_text(encoding="utf-8"))
    audio_source = find_node(template["motion"]["workflow"], 6201)
    audio_source.update(pos=[-9710, 4190], order=163, title="原声来源 · 选择与 Video 1 相同的视频")
    for output in audio_source["outputs"]:
        output["links"] = []
    workflow["nodes"].append(audio_source)

    subgraphs = {graph["id"]: graph for graph in workflow["definitions"]["subgraphs"]}
    for node_id, slot, link_id in ((39, 1, 3996), (6012, 2, 3997)):
        decoder = find_node(workflow, node_id)
        subgraph = subgraphs[decoder["type"]]
        audio_decode = next(node for node in subgraph["nodes"] if node["type"] == "VAEDecodeAudio")
        audio_link = next(link for link in subgraph["links"] if link["origin_id"] == audio_decode["id"])
        audio_link.update(origin_id=subgraph["inputNode"]["id"], origin_slot=slot)
        subgraph["nodes"].remove(audio_decode)
        removed_links = {link["id"] for link in subgraph["links"] if link["target_id"] == audio_decode["id"]}
        subgraph["links"] = [link for link in subgraph["links"] if link["id"] not in removed_links]
        for port in subgraph["inputs"]:
            port["linkIds"] = [port_link for port_link in port["linkIds"] if port_link not in removed_links]
        port = {"name": "source_audio", "label": "Video 1 原声", "type": "AUDIO"}
        subgraph["inputs"][slot].update(port, localized_name="Video 1 原声", linkIds=[audio_link["id"]])
        decoder["inputs"][slot].update(port)
        add_link(workflow, link_id, audio_source["id"], 1, node_id, slot, "AUDIO")


def build_graph(source):
    workflow = copy.deepcopy(source)
    original_reference = copy.deepcopy(find_node(workflow, 35))

    conditioning_link = next(link for link in workflow["links"] if link[0] == 3823)
    workflow["links"].remove(conditioning_link)
    workflow["nodes"].remove(find_node(workflow, conditioning_link[1]))

    boolean_node = make_switch(
        6162, [-9710, 3020], 157,
        "二采视频参考开关：True启用 / False仅图片",
    )
    detail_node = make_text(
        6163, [-9710, 3320], 158,
        "二采细节增强词（视频参考关闭时使用）", DETAIL_PROMPT,
    )
    if_else_node = make_if_else(6164, [-9710, 3750], 159, "二采提示词切换")

    refs_filter = build_node(
        6160,
        "H3PhoneSecondPassInputs",
        "二采素材分流：关闭时仅保留图片",
        [-9480, 3750],
        [220, 120],
        [
            {"name": "refs", "type": "H3_REFS", "link": None},
            {"name": "settings", "type": "H3_GENERATION_SETTINGS", "link": None},
            {"label": "启用原视频参考", "name": "video_reference", "type": "BOOLEAN",
             "widget": {"name": "video_reference"}, "link": None},
        ],
        [{"name": "二采素材包", "type": "H3_REFS", "links": []},
         {"name": "二采生成设置", "type": "H3_GENERATION_SETTINGS", "links": []}],
        [False],
        {"Node name for S&R": "H3PhoneSecondPassInputs",
         "ue_properties": {"widget_ue_connectable": {}, "version": "8.0.1",
                            "input_ue_unconnectable": {}}},
        156,
    )

    second_pass_reference = original_reference
    second_pass_reference.update(id=6161, pos=[-9710, 3930], size=[330, 200], order=161,
                                 title="二采 · 独立参考编码")
    for input_slot in second_pass_reference["inputs"]:
        input_slot["link"] = None
    for output in second_pass_reference["outputs"]:
        output["links"] = []
    second_pass_reference["widgets_values_named"]["sampling_pass"] = "二采"
    second_pass_reference["widgets_values"][-1] = "二采"

    workflow["nodes"].extend([refs_filter, boolean_node, detail_node, if_else_node, second_pass_reference])
    add_link(workflow, 3823, 6161, 0, 32, 0, "CONDITIONING")
    add_link(workflow, 3985, 6048, 0, 6160, 0, "H3_REFS")
    add_link(workflow, 3986, 6162, 0, 6160, 2, "BOOLEAN")
    add_link(workflow, 3987, 6160, 0, 6161, 1, "H3_REFS")
    add_link(workflow, 3988, 5993, 0, 6161, 0, "CLIP")
    add_link(workflow, 3989, 5980, 0, 6161, 2, "VAE")
    add_link(workflow, 3990, 6111, 0, 6160, 1, "H3_GENERATION_SETTINGS")
    add_link(workflow, 3991, 6160, 1, 6161, 4, "H3_GENERATION_SETTINGS")
    add_link(workflow, 3992, 6131, 0, 6164, 0, "STRING")
    add_link(workflow, 3993, 6163, 0, 6164, 1, "STRING")
    add_link(workflow, 3994, 6162, 0, 6164, 2, "BOOLEAN")
    add_link(workflow, 3995, 6164, 0, 6161, 5, "STRING")
    note = build_node(
        6166, "MarkdownNote", "二采视频参考开关说明", [-9710, 3120], [500, 150], [], [],
        ["**False（默认）**：二采用角色图和细节增强词。\n\n"
         "**True**：二采用完整素材包和一采提示词。\n\n"
         "成片使用原声。在「原声来源」选择与 Video 1 相同的视频。"],
        {"ue_properties": {"version": "8.0.1", "widget_ue_connectable": {},
                            "input_ue_unconnectable": {}}},
        162,
    )
    workflow["nodes"].append(note)

    connect_source_audio(workflow)
    workflow["last_node_id"] = max(node["id"] for node in workflow["nodes"] if isinstance(node["id"], int))
    workflow["last_link_id"] = 3997
    return workflow


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", type=Path)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    source = json.loads(args.source.read_text(encoding="utf-8"))
    result = build_graph(source)
    args.output.write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"Wrote {args.output} ({len(result['nodes'])} nodes, {len(result['links'])} links)")


if __name__ == "__main__":
    main()
