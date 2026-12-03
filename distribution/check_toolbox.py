"""Read-only source preflight for H3 phone updates; never imports Toolbox."""
import argparse
import ast
import hashlib
import json
from pathlib import Path


def check(package, contract):
    issues, trees, routes, nodes = [], {}, set(), set()
    digest = hashlib.sha256()
    for file in sorted(package.rglob("*")):
        if not file.is_file() or any(part in (".git", "__pycache__", ".pytest_cache") for part in file.parts):
            continue
        relative = file.relative_to(package).as_posix()
        content = file.read_bytes()
        digest.update(relative.encode("utf-8") + b"\0" + content + b"\0")
        if file.suffix != ".py":
            continue
        tree = ast.parse(content.decode("utf-8-sig"), filename=relative)
        trees[relative] = tree
        constants = {}
        for entry in tree.body:
            if isinstance(entry, ast.Assign) and isinstance(entry.value, ast.Constant):
                for target in entry.targets:
                    if isinstance(target, ast.Name):
                        constants[target.id] = entry.value.value
        for entry in ast.walk(tree):
            if isinstance(entry, ast.Assign) and isinstance(entry.value, ast.Constant):
                if any(isinstance(target, ast.Attribute) and target.attr == "node_id" for target in entry.targets):
                    name = entry.value.value
                    if isinstance(name, str):
                        nodes.add(name if name.startswith("AmiaomiaoH3_") else "AmiaomiaoH3_" + name)
            if isinstance(entry, ast.Call):
                for keyword in entry.keywords:
                    if keyword.arg == "node_id":
                        value = keyword.value
                        name = value.value if isinstance(value, ast.Constant) else constants.get(value.id) if isinstance(value, ast.Name) else None
                        if isinstance(name, str):
                            nodes.add(name if name.startswith("AmiaomiaoH3_") else "AmiaomiaoH3_" + name)
            if isinstance(entry, (ast.FunctionDef, ast.AsyncFunctionDef)):
                for decorator in entry.decorator_list:
                    if isinstance(decorator, ast.Call) and isinstance(decorator.func, ast.Attribute) and decorator.func.attr in ("get", "post"):
                        if decorator.args and isinstance(decorator.args[0], ast.Constant):
                            routes.add(decorator.args[0].value)
    for relative, functions in contract["functions"].items():
        tree = trees.get(relative)
        found = {node.name: node for node in tree.body if isinstance(node, ast.FunctionDef)} if tree else {}
        for name, count in functions.items():
            node = found.get(name)
            if node is None:
                issues.append(f"缺少接口 {relative}: {name}")
                continue
            args = node.args
            positional = len(args.posonlyargs) + len(args.args)
            if count < positional - len(args.defaults) or (args.vararg is None and count > positional) or any(value is None for value in args.kw_defaults):
                issues.append(f"参数契约变化 {relative}: {name}")
    for route in contract["routes"]:
        if route not in routes:
            issues.append(f"缺少路由 {route}")
    for node in contract["nodes"]:
        if node not in nodes:
            issues.append(f"缺少工作流节点 {node}")
    requirements_file = package / "requirements.txt"
    requirements = requirements_file.read_text(encoding="utf-8-sig").splitlines() if requirements_file.exists() else []
    clean = lambda lines: sorted(line.strip() for line in lines if line.strip() and not line.lstrip().startswith("#"))
    if clean(requirements) != clean(contract["requirements"]):
        issues.append("依赖清单已变化；请先适配新的运行依赖，再更新兼容契约")
    return {"compatible": not issues, "protocol": contract["protocol"], "package_sha256": digest.hexdigest(),
            "issues": issues, "python_files": len(trees), "nodes": len(nodes), "routes": len(routes)}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("package", type=Path)
    parser.add_argument("--report", type=Path)
    options = parser.parse_args()
    contract = json.loads(Path(__file__).with_name("toolbox-contract.json").read_text(encoding="utf-8"))
    report = check(options.package.resolve(strict=True), contract)
    text = json.dumps(report, ensure_ascii=False, indent=2)
    if options.report:
        options.report.write_text(text + "\n", encoding="utf-8")
    print(text)
    raise SystemExit(0 if report["compatible"] else 1)
