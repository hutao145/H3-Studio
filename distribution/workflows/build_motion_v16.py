"""Convert the selected v1.6 ComfyUI workflow to the Android motion template."""
import argparse
from pathlib import Path

from playwright.sync_api import sync_playwright

from build_phone_workflows import read, save


def export(source, server):
    with sync_playwright() as playwright:
        browser = playwright.chromium.launch(channel="msedge", headless=True)
        page = browser.new_page()
        page.goto(server, wait_until="domcontentloaded")
        page.wait_for_function(
            "() => !!window.LiteGraph?.registered_node_types?.AmiaomiaoH3_MiniMaxClipBinDualPicker && !!window.comfyAPI?.app?.app?.canvas"
        )
        return page.evaluate("""async workflow => {
            const {app} = await import('/scripts/app.js');
            await app.loadGraphData(workflow);
            return (await app.graphToPrompt()).output;
        }""", source)


def prepare(source, api):
    nodes = {str(n["id"]): n for n in source["nodes"]}
    definitions = {s["id"]: s for s in source["definitions"]["subgraphs"]}
    for parent in source["nodes"]:
        subgraph = definitions.get(parent["type"])
        if subgraph:
            nodes.update({f"{parent['id']}:{n['id']}": n for n in subgraph["nodes"]})

    is_link = lambda value: isinstance(value, list) and len(value) == 2 and value[0] in api
    # KJ's virtual Set/Get nodes may be retained in frontend exports of older graphs.
    setters = {node["widgets_values"][0]: next(v for v in api[key]["inputs"].values() if is_link(v))
               for key, node in nodes.items() if node["type"] == "SetNode"}
    for spec in api.values():
        for key, value in spec["inputs"].items():
            if is_link(value) and nodes[value[0]]["type"] == "GetNode":
                spec["inputs"][key] = setters[nodes[value[0]]["widgets_values"][0]]

    def inputs(key):
        return api[key]["inputs"]

    project = "H3_动作迁移_手机"
    inputs("5142")["project_name"] = project
    inputs("5143")["prompt"] = ["5518", 0]
    inputs("5759").update(project_name=project, segment_id=1, source_mode="uploads")
    inputs("5828").update(media_files="[]", project_name=project)
    inputs("5900")["filename_prefix"] = "H3手机/动作迁移v1.6/二采"
    inputs("426").pop("text", None)
    # Reuse the desktop's bypassed first-pass export for the phone's draft preview.
    api["5899"] = {
        "class_type": "VideoCombineV2",
        "inputs": dict(inputs("5900"), filename_prefix="H3手机/动作迁移v1.6/一采",
                       images=["5847", 0], audio=["5847", 1], save_output=False),
    }

    reachable = set()

    def visit(key):
        if key not in reachable:
            reachable.add(key)
            for value in inputs(key).values():
                if is_link(value):
                    visit(value[0])

    for key in ("418", "5143", "5899", "5900", "426"):
        visit(key)

    def flat_id(key):
        return key.rsplit(":", 1)[-1]

    prompt = {}
    workflow_nodes = {}
    for key in api:
        if key not in reachable:
            continue
        node = nodes[key]
        node_id = flat_id(key)
        assert node_id not in prompt and api[key]["class_type"] == node["type"], key
        prompt[node_id] = api[key]
        node.update(id=int(node_id), mode=4 if node_id == "5899" else 0)
        if ":" in key:
            parent = nodes[key.split(":")[0]]
            node["pos"] = [parent["pos"][0] + (node["order"] % 3 + 1) * 330,
                           parent["pos"][1] + (node["order"] // 3) * 240]
        names = list(node.get("widgets_values_named", {}))
        for name, value in inputs(key).items():
            if is_link(value):
                inputs(key)[name] = [flat_id(value[0]), value[1]]
            elif name in names:
                node["widgets_values_named"][name] = value
                widgets = node["widgets_values"]
                if isinstance(widgets, list):
                    widgets[names.index(name)] = value
                else:
                    widgets[name] = value
        workflow_nodes[node_id] = node

    # Keep the saved workflow importable, including H3's dynamic reference sockets.
    for node in workflow_nodes.values():
        for port in node.setdefault("inputs", []):
            port["link"] = None
        for port in node.setdefault("outputs", []):
            port["links"] = []
    links = []
    for key, node in workflow_nodes.items():
        for name, value in prompt[key]["inputs"].items():
            if not isinstance(value, list):
                continue
            upstream, output_slot = value
            output = workflow_nodes[upstream]["outputs"][output_slot]
            port = next((port for port in node["inputs"] if port["name"] == name), None)
            if port is None:
                port = {"name": name, "type": output["type"]}
                if name in node.get("widgets_values_named", {}):
                    port["widget"] = {"name": name}
                node["inputs"].append(port)
            link_id = len(links) + 1
            port["link"] = link_id
            output["links"].append(link_id)
            links.append([link_id, int(upstream), output_slot, int(key), node["inputs"].index(port), output["type"]])
    source.update(nodes=list(workflow_nodes.values()), links=links, last_link_id=len(links))
    source.pop("definitions")
    source["extra"]["h3_phone_workflow"] = {"version": "1.6"}
    return {"workflow": source, "output": prompt}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("--server", default="http://127.0.0.1:8188")
    args = parser.parse_args()
    workflow = read(args.source)
    workflow.setdefault("extra", {})["linearMode"] = False
    save(args.output, prepare(workflow, export(workflow, args.server)))
