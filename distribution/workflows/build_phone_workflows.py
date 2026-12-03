"""Build importable H3 phone workflows, without queueing or changing app assets.

Requires the installed ComfyUI frontend (and Playwright). All graph conversion
runs in an isolated headless browser. Only output files in --output are written.
"""
from __future__ import annotations

import argparse
import copy
import hashlib
import json
from pathlib import Path

from playwright.sync_api import sync_playwright

PREFIX = "AmiaomiaoH3_"
NAMES = {"video": "H3-v1.1-手机视频生成", "motion": "H3-v1.1-手机动作迁移"}
MOTION_IDS = ["40", "6152", "6153", "6154", *map(str, range(6200, 6211))]


def read(path):
    return json.loads(Path(path).read_text(encoding="utf-8-sig"))


def save(path, value):
    Path(path).write_text(json.dumps(value, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def normalize(graph):
    result = {}
    for key, node in graph.items():
        node = copy.deepcopy(node)
        for name, value in node["inputs"].items():
            if isinstance(value, list) and len(value) == 2 and value[0] in graph:
                node["inputs"][name] = [value[0].replace(":", "_"), value[1]]
        result[key.replace(":", "_")] = node
    return result


def title(graph, key, text):
    graph[key].setdefault("_meta", {})["title"] = text


def prepare(author, old_motion, mode):
    graph = normalize(author)
    graph["53"]["inputs"].pop("text", None)  # Display-only widget, not a backend input.
    project = "H3_视频生成" if mode == "video" else "H3_动作迁移"
    # Start independently instead of continuing a user's unrelated latest card.
    graph["6108"]["inputs"].update(project_name=project, mode="全新段落", clip_selection="latest",
        refine_clip="", refine_revision="", stage_plan="", draft_only=False)
    graph["5994"]["inputs"]["references"] = json.dumps({
        "version": 1, "images": [], "audios": [], "videos": [],
        "ui": {"page": "image", "density": "medium", "image_view": "grid", "audio_layout": "strip"}
    }, ensure_ascii=False)
    graph["31"]["inputs"]["guides"] = json.dumps({
        "schema_version": 1, "fps": 24, "guides": [],
        "keyframe_release": {"enabled": False, "threshold": 0.182}
    })
    for node_id, motion in [("6010", "36"), ("6004", "42")]:
        graph[node_id]["inputs"]["link"] = [motion, 5]
    graph["6155"]["inputs"]["link"] = ["42", 5]
    for node_id, stage in [("45", "一采"), ("46", "二采")]:
        graph[node_id]["inputs"]["filename_prefix"] = f"H3手机/{project}/{stage}"
    titles = {
        "5994": "01 · 参考素材（可选）", "27": "02 · 视频提示词", "21": "03 · 生成尺寸与时长",
        "6108": "04 · 项目、全新生成 / 接续 / 补二采", "38": "随机种子",
        "22": "新版双采参数 · 4 + 4 步", "31": "一采时间线引导（可选）",
        "32": "二采时间线引导（可选）", "36": "一采接续 · V2 Masked",
        "42": "二采接续 · V2 Masked", "6155": "二采准备之后锁帧 · V2",
        "23": "一采重叠恢复（只对 Pinned 生效）", "24": "二采重叠恢复（只对 Pinned 生效）",
        "6091": "二采前释放文本编码器", "45": "一采草稿预览", "46": "二采成片保存",
        "50": "项目归档 · 保存双采 latent 与视频", "47": "一采 / 二采视频预览",
    }
    if mode == "motion":
        for node_id in MOTION_IDS:
            graph[node_id] = copy.deepcopy(old_motion[node_id])
        graph["21"] = copy.deepcopy(old_motion["21"])
        graph["27"] = copy.deepcopy(old_motion["27"])
        graph["5994"]["inputs"].update(target_megapixels=4, resampling_method="Nearest")
        graph["6200"]["inputs"].update(media_files="[]", project_name=project)
        graph["6201"]["inputs"].update(project_name=project, segment_id=1, source_mode="uploads")
        # Keep the existing optional second-pass role/video conditioning.
        graph["32"]["inputs"].update(positive=["40", 0], latent=["6208", 0])
        graph["41"]["inputs"]["template"] = ["6208", 0]
        graph["42"]["inputs"]["latent"] = ["6208", 0]
        graph["35"]["inputs"].update(follow_reference=True, pad_reference=True)
        for node_id in ["39_5900", "6012_6001"]:
            graph[node_id]["inputs"]["audio"] = ["6210", 0]
        # Original audio is explicitly supplied by the segment picker.
        # These generated-audio decoders have no consumers in motion mode.
        del graph["39_5898"], graph["6012_5999"]
        titles.update({
            "5994": "01 · 一采角色图 + Video 1 动作参考",
            "27": "02 · 动作迁移提示词", "21": "03 · 跟随动作视频长度 / 保留结尾",
            "6200": "二采角色图 · 与一采选择相同图片和顺序",
            "6201": "动作视频与原声 · 与 Video 1 选择同一素材",
            "6152": "二采是否再次参考动作视频", "6153": "二采细节提示词（视频参考关闭时）",
            "6209": "保留动作视频原声（关闭为静音）", "6210": "原声 / 静音选择",
        })
    for key, value in titles.items():
        title(graph, key, value)
    return graph


LAYOUT = [
    ("01 · 输入与任务", ["5994", "27", "21", "6108", "38"]),
    ("02 · 模型与新版性能设置", ["4", "8", "10", "11", "13", "14", "15", "16", "19", "5", "6", "7", "9"]),
    ("03 · 动作迁移参考（普通视频版无此组）", ["6200", "6201", "6152", "6153", "6154", "6209", "6210", "6206", "6202", "6203", "6204", "6205", "6207"]),
    ("04 · 一采生成", ["18", "22", "35", "31", "36", "6011_6006", "6011_6007", "6011_6009", "6011_6008", "23", "6010"]),
    ("05 · 一采解码与预览", ["39_5899", "39_5898", "39_5900", "45"]),
    ("06 · 二采生成", ["17", "40", "6208", "32", "42", "41", "6155", "6091", "6090", "6005_6000", "6005_5995", "6005_5997", "6005_5996", "24", "6004"]),
    ("07 · 二采解码与归档", ["6012_5998", "6012_5999", "6012_6001", "46", "50", "47", "51", "52", "53"]),
]

COMMON_NOTE = """H3 v1.1 · 手机工作流预备版
基于阿喵喵 & 熙云的 H3 双采接续 v1.1 测试工作流 (2)，保留作者模型与新版 V2 接续算法。

普通运行：选择参考素材（普通视频可不选），填写提示词，设置项目和画幅，再运行。
默认全新段落；要延续已有视频，在片段选择中改为「接续前段」。
4 + 4 步、Sol tau=1.3、0.1GB 保留显存、head_chunks=1、二采前释放文本编码器。
V2 两采均为 masked、不裁尾；如要改 pinned / 裁尾，请改各采的 Motion Context 控件。
图片与视频不随 JSON 打包。所有历史素材路径和抽卡记录均已清空。

本文件可在电脑 ComfyUI 导入。手机 App 的模板尚未替换，待接入后同步这些设置。
"""
MOTION_NOTE = """
动作迁移输入：
1. #5994 选角色图片，并将动作视频作为 Video 1；视频卡的 use_audio 关闭。
2. #6200 选择同一组角色图，顺序一致；#6201 选择与 Video 1 完全相同的项目、来源和视频编号。
   保留原来手机接口的两个参考入口；手机接入后由 App 自动同步，电脑手动运行需同步选择。
3. 默认跟随参考视频长度、保留结尾；默认二采不重复视频参考，继续使用角色图与细节提示词。
4. 默认保留原声；关闭 #6209 为静音，不合成新的声音。接续前段时会同时裁掉画面和原声开头的重叠部分（22 帧约 0.917 秒）；要保留完整动作片段，请使用全新段落。
"""


EXPORT_UI = """async ({graph, name, layout, note, provenance}) => {
    const {app} = await import('/scripts/app.js');
    await app.loadApiJson(graph, name);
    const nodes = new Map(app.graph._nodes.map(n => [String(n.id), n]));
    for (const [id, spec] of Object.entries(graph)) {
        const node = nodes.get(id);
        if (!node) throw new Error(`Missing imported node ${id}`);
        node.title = spec._meta?.title || node.title;
        if (spec.class_type === 'Power Lora Loader (rgthree)') {
            node.loraWidgetsCounter = 0;
            node.configureFromApiJson(graph);
        }
        // loadApiJson creates widget controls; values are re-applied by NAME,
        // so control_after_generate and dynamically added options cannot shift them.
        for (const widget of node.widgets || []) {
            const value = spec.inputs[widget.name];
            if (value !== undefined && !Array.isArray(value)) widget.value = value;
        }
    }
    const groups = [];
    let x = 0;
    for (const [heading, ids] of layout) {
        const groupNodes = ids.map(id => nodes.get(id)).filter(Boolean);
        if (!groupNodes.length) continue;
        const width = Math.max(420, ...groupNodes.map(n => n.size[0]));
        let y = x === 0 ? 760 : 80;
        const startY = y;
        for (const node of groupNodes) {
            node.pos = [x + 30, y];
            y += node.size[1] + 65;
        }
        groups.push({title: heading, bounding: [x, startY - 50, width + 60, y - startY + 45],
            color: '#3f6578', font_size: 26, flags: {}});
        x += width + 180;
    }
    const result = await app.graphToPrompt();
    result.workflow.nodes.push({id: 9000, type: 'MarkdownNote', title: name + ' · 使用说明',
        pos: [0, 0], size: [600, 650], flags: {}, order: result.workflow.nodes.length,
        mode: 0, inputs: [], outputs: [], properties: {}, widgets_values: [note]});
    result.workflow.last_node_id = Math.max(9000, result.workflow.last_node_id);
    result.workflow.groups = groups;
    result.workflow.extra = {...result.workflow.extra, linearMode: false,
        ds: {scale: 0.65, offset: [30, 30]}, h3_phone_workflow: provenance};
    return result;
}"""


def semantic_graph(graph):
    # Metadata and UI-only rgthree widgets are irrelevant to execution.
    return {str(k): {"class_type": n["class_type"], "inputs": n["inputs"]} for k, n in graph.items()}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", type=Path, required=True)
    parser.add_argument("--motion-template", type=Path, default=Path(__file__).resolve().parents[2] / "h3-studio-android/app/src/main/assets/workflows.json")
    parser.add_argument("--output", type=Path, default=Path(__file__).parent / "v1.1")
    parser.add_argument("--server", default="http://127.0.0.1:8188")
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    source = read(args.source)
    source.setdefault("extra", {})["linearMode"] = False
    old_motion = read(args.motion_template)["motion"]["output"]
    provenance = {"source": args.source.name, "sha256": hashlib.sha256(args.source.read_bytes()).hexdigest(),
        "author": "阿喵喵 & 熙云", "version": "1.1-phone-draft", "app_integrated": False}
    bundle = {}
    with sync_playwright() as playwright:
        browser = playwright.chromium.launch(channel="msedge", headless=True)
        page = browser.new_page(viewport={"width": 1400, "height": 900})
        page.goto(args.server, wait_until="domcontentloaded")
        page.wait_for_function("() => !!window.LiteGraph?.registered_node_types?.AmiaomiaoH3_MiniMaxClipStagePickerMotionV2 && !!window.comfyAPI?.app?.app?.canvas", timeout=60000)
        author = page.evaluate("""async workflow => {
            const {app} = await import('/scripts/app.js');
            await app.loadGraphData(workflow);
            return await app.graphToPrompt();
        }""", source)["output"]
        for mode, name in NAMES.items():
            page.goto(args.server, wait_until="domcontentloaded")
            page.wait_for_function("() => !!window.LiteGraph?.registered_node_types?.AmiaomiaoH3_MiniMaxClipStagePickerMotionV2 && !!window.LiteGraph?.registered_node_types?.MarkdownNote && !!window.comfyAPI?.app?.app?.canvas && !!document.querySelector('canvas.lgraphcanvas')", timeout=60000)
            graph = prepare(author, old_motion, mode)
            result = page.evaluate(EXPORT_UI, {"graph": graph, "name": name, "layout": LAYOUT,
                "note": COMMON_NOTE + (MOTION_NOTE if mode == "motion" else ""),
                "provenance": {**provenance, "mode": mode}})
            if semantic_graph(result["output"]) != semantic_graph(graph):
                differences = {key: {"expected": graph.get(key), "actual": result["output"].get(key)}
                    for key in graph.keys() | result["output"].keys()
                    if semantic_graph(graph).get(key) != semantic_graph(result["output"]).get(key)}
                save(args.output / f"{mode}-export-differences.json", differences)
                raise ValueError(f"{mode}: frontend export changed graph inputs; inspect differences")
            for field in ("anomalous_hashes", "anomalous_model_sources"):
                if field in source.get("extra", {}):
                    result["workflow"]["extra"][field] = copy.deepcopy(source["extra"][field])
            save(args.output / f"{name}.json", result["workflow"])
            save(args.output / f"{name}-API.json", result["output"])
            bundle[mode] = result
            print(f"{mode}: {len(graph)} execution nodes -> {name}.json", flush=True)
        browser.close()
    save(args.output / "phone-workflows-v1.1.json", bundle)
    save(args.output / "source.json", provenance)


if __name__ == "__main__":
    main()
