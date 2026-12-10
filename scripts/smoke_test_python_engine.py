#!/usr/bin/env python3
"""Fast syntax and entry-point smoke test for the embedded Python engine."""

import ast
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PYTHON_DIR = ROOT / "app" / "src" / "main" / "python"
REQUIRED = {
    "fnf2.py": {"main"},
    "android_bridge.py": set(),
}

for filename, required_functions in REQUIRED.items():
    path = PYTHON_DIR / filename
    if not path.is_file():
        raise SystemExit(f"Missing embedded engine file: {path}")
    source = path.read_text(encoding="utf-8")
    try:
        tree = ast.parse(source, filename=str(path))
    except SyntaxError as exc:
        raise SystemExit(f"Python syntax error in {filename}: {exc}") from exc

    functions = {
        node.name for node in ast.walk(tree)
        if isinstance(node, (ast.FunctionDef, ast.AsyncFunctionDef))
    }
    missing = required_functions - functions
    if missing:
        raise SystemExit(
            f"{filename} is missing required functions: {', '.join(sorted(missing))}"
        )

print("Python engine smoke test passed: embedded files exist and parse cleanly.")
