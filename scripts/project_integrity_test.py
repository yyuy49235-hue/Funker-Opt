#!/usr/bin/env python3
"""Static project integrity checks for the Android source archive."""
from pathlib import Path
import re
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "app/src/main/java/com/funkeropt"
THEMES = JAVA / "FunkerThemes.kt"
LIBRARY = JAVA / "ModsLibraryActivity.kt"
OPTIMIZER = JAVA / "PythonEngineActivity.kt"
MANIFEST = ROOT / "app/src/main/AndroidManifest.xml"
WORKFLOW = ROOT / ".github/workflows/android.yml"

for path in (THEMES, LIBRARY, OPTIMIZER, MANIFEST, WORKFLOW):
    if not path.is_file():
        raise SystemExit(f"Missing required project file: {path.relative_to(ROOT)}")

theme_source = THEMES.read_text(encoding="utf-8")
names = re.findall(r'\bp\("([^"\n]+)"\s*,', theme_source)
if len(names) != 20:
    raise SystemExit(f"Expected 20 centralized themes, found {len(names)}")
if len(set(names)) != 20:
    raise SystemExit("Theme names must be unique")

for path in (LIBRARY, OPTIMIZER):
    source = path.read_text(encoding="utf-8")
    if "FunkerThemes.showPicker" not in source:
        raise SystemExit(f"{path.name} does not use the shared theme picker")
    if "FunkerThemes.selected(this)" not in source:
        raise SystemExit(f"{path.name} does not read the shared selected palette")
    if "setSingleChoiceItems(FunkerThemes" in source:
        raise SystemExit(f"{path.name} still contains a duplicate theme picker")

manifest = ET.parse(MANIFEST).getroot()
android = "{http://schemas.android.com/apk/res/android}"
launchers = []
for activity in manifest.findall("./application/activity"):
    intent = activity.find("intent-filter")
    if intent is not None and intent.find(f"action[@{android}name='android.intent.action.MAIN']") is not None:
        launchers.append(activity.attrib.get(f"{android}name"))
if launchers != [".ModsLibraryActivity"]:
    raise SystemExit(f"Unexpected launcher activity declaration: {launchers}")

workflow = WORKFLOW.read_text(encoding="utf-8")
for required in ("platforms;android-36", "build-tools;36.0.0", "scripts/project_integrity_test.py"):
    if required not in workflow:
        raise SystemExit(f"CI workflow is missing required setup/check: {required}")

print("Project integrity passed: 20 unique themes, shared picker, launcher, and Android SDK CI setup.")

# The source mod must never be cleared or replaced in place.
if "deleteChildren" in OPTIMIZER.read_text(encoding="utf-8"):
    raise SystemExit("Optimizer must not clear the source mod folder")
print("Source-protection check passed.")
