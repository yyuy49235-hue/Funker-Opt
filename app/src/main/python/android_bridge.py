"""Android-safe API for the existing fnf2 Termux engine.

The Kotlin layer stages a selected SAF tree into app-private storage, then calls
these functions. The original mod is never passed to fnf2 directly.
"""
from __future__ import annotations

import contextlib
import importlib
import io
import json
import os
import sys
from pathlib import Path


def _engine(workspace: str):
    workspace = str(Path(workspace).resolve())
    Path(workspace).mkdir(parents=True, exist_ok=True)
    os.environ["HOME"] = workspace
    os.environ["FNF_MODS"] = workspace
    os.environ["FUNKER_ANDROID"] = "1"

    engine = importlib.import_module("fnf2")
    engine.H = workspace
    engine.MODS = workspace
    engine.BK = os.path.join(workspace, "fnf_backups2") + os.sep
    engine.CACHE.clear()
    return engine


def _capture(function, *args):
    output = io.StringIO()
    with contextlib.redirect_stdout(output):
        function(*args)
    return output.getvalue()


def _result(**values):
    return json.dumps(values, ensure_ascii=False)


def scan(mod_dir: str, workspace: str, characters_percent: int = 50,
         scripts_percent: int = 20, other_percent: int = 0) -> str:
    """Analyze a staged mod and create the fnf2 editable plan."""
    engine = _engine(workspace)
    mod = str(Path(mod_dir).resolve())
    if not Path(mod, "images").is_dir():
        return _result(ok=False, error="المجلد المحدد لا يحتوي على مجلد images الخاص بالمود.")
    values = (characters_percent, scripts_percent, other_percent)
    if any(int(value) < 0 or int(value) > 95 for value in values):
        return _result(ok=False, error="نسب التصغير لازم تكون بين 0 و95.")

    try:
        log = _capture(
            engine.do_scan, mod,
            engine.pct(str(characters_percent)),
            engine.pct(str(scripts_percent)),
            engine.pct(str(other_percent)),
        )
        rows = engine.load(mod)
        counts = {key: sum(1 for row in rows if row[1] == key)
                  for key in ("char", "lua", "other", "lock")}
        return _result(
            ok=True, stage="scan", mod_name=Path(mod).name,
            image_count=len(rows), counts=counts,
            plan_path=engine.pp(mod), log=log,
        )
    except Exception as error:
        return _result(ok=False, error=f"{type(error).__name__}: {error}")


def apply(mod_dir: str, workspace: str) -> str:
    """Apply fnf2 changes to the staged copy only."""
    engine = _engine(workspace)
    mod = str(Path(mod_dir).resolve())
    if not engine.load(mod):
        return _result(ok=False, error="مفيش خطة تحسين. اعمل Scan الأول.")
    if os.path.isfile(engine.applied_path(mod)):
        return _result(ok=True, stage="apply", already_applied=True,
                       log="الخطة مطبقة بالفعل على النسخة المؤقتة؛ إعادة تصدير النسخة مسموحة.")
    if os.path.exists(engine.bdir(mod)):
        return _result(ok=False, error="توجد نسخة احتياطية بدون سجل تطبيق مكتمل؛ أعد الفحص من البداية.")

    try:
        log = _capture(engine.do_apply, mod)
        applied = os.path.isfile(engine.applied_path(mod))
        if not applied:
            if "nothing to apply" in log.lower():
                return _result(ok=True, stage="apply", no_changes=True,
                               log=log + "\nلم توجد تعديلات آمنة؛ سيتم تصدير نسخة مطابقة للمصدر.")
            return _result(ok=False, error="المحرك لم ينشئ سجل تطبيق؛ لم يتم اعتماد النسخة.", log=log)
        return _result(ok=True, stage="apply", log=log,
                       backup_path=engine.bdir(mod),
                       applied_record=engine.applied_path(mod))
    except Exception as error:
        return _result(ok=False, error=f"{type(error).__name__}: {error}")


def verify(mod_dir: str, workspace: str) -> str:
    engine = _engine(workspace)
    mod = str(Path(mod_dir).resolve())
    try:
        return _result(ok=True, log=_capture(engine.do_verify, mod))
    except Exception as error:
        return _result(ok=False, error=f"{type(error).__name__}: {error}")


def report(mod_dir: str, workspace: str) -> str:
    engine = _engine(workspace)
    mod = str(Path(mod_dir).resolve())
    try:
        return _result(ok=True, log=_capture(engine.do_report, mod))
    except Exception as error:
        return _result(ok=False, error=f"{type(error).__name__}: {error}")


def restore(mod_dir: str, workspace: str) -> str:
    """Restore only the private staged copy, never the selected source tree."""
    engine = _engine(workspace)
    mod = str(Path(mod_dir).resolve())
    try:
        return _result(ok=True, log=_capture(engine.do_restore, mod))
    except Exception as error:
        return _result(ok=False, error=f"{type(error).__name__}: {error}")
