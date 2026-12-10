import os, re, sys, json, glob, shutil, subprocess, tempfile, hashlib, time
import xml.etree.ElementTree as ET
from PIL import Image
H = os.path.expanduser("~")
MODS = os.environ.get("FNF_MODS", "/storage/emulated/0/.PsychEngine/mods")
BK = H + "/fnf_backups2/"
MINPX = 40
ENGINE_SIZE_PREFIXES = (
    "icons/", "noteskins/", "pixelui/", "androidcontrols/",
    "mainmenu/", "menubackgrounds/", "menucharacters/",
    "menudifficulties/", "storymenu/",
)
ENGINE_SIZE_NAMES = {
    "healthbar", "note_assets", "note_assets-pixel", "arrows",
    # Psych Engine rating popups and Tricky word atlases: keep source pixels intact.
    "sick", "good", "bad", "shit",
    "hitbox", "hitbox_hint",
    "checkboxanim",
    "hurtnote_assets",
    "trickystrings", "trickymissstrings", "extrickystrings",
    # Top-level menu UI assets and note splash atlas.
    "menubgblue", "menubgmagenta", "menudesat", "menubg",
    "campaign_menu_ui_assets", "menu_tracks", "hurtnotesplashes",
}
SUB = re.compile(r"<SubTexture\b[^>]*>")
ATTR = re.compile(r'\b(x|y|width|height|frameX|frameY|frameWidth|frameHeight)="(-?[\d.]+)"')
TOK = re.compile(r"""--\[(=*)\[.*?\]\1\]|--[^\n]*|\[(=*)\[.*?\]\2\]|"(?:\\.|[^"\\\n])*"|'(?:\\.|[^'\\\n])*'""", re.S)
NUMRE = re.compile(r"-?(?:\d+\.?\d*|\.\d+)")
TAGFIELD = re.compile(r"^(.+?)\.(scale|frameWidth|frameHeight|graphic|pixels|frames|origin)(?:\.|$)")
CACHE = {}
def rd(p):
    return open(p, encoding="utf-8", errors="surrogateescape", newline="").read()
def ask(q, d=""):
    s = input(q + (" [" + d + "]" if d else "") + ": ").strip()
    return s or d
def pct(s):
    r = float(s)
    if not 0 <= r <= 95:
        raise ValueError
    return round(1 - r / 100, 4)
def fmt(x):
    return repr(round(float(x), 4))
def mod_key(mod):
    path = os.path.realpath(mod)
    digest = hashlib.sha1(path.encode("utf-8", errors="surrogateescape")).hexdigest()[:10]
    return os.path.basename(os.path.normpath(mod)) + "_" + digest
def bdir(mod):
    legacy = os.path.join(BK, os.path.basename(os.path.normpath(mod)))
    current = os.path.join(BK, mod_key(mod))
    return legacy if os.path.isdir(legacy) and not os.path.exists(current) else current
def applied_path(mod):
    legacy = os.path.join(BK, os.path.basename(os.path.normpath(mod)) + ".applied.json")
    current = os.path.join(BK, mod_key(mod) + ".applied.json")
    return legacy if os.path.isfile(legacy) and not os.path.exists(current) else current
def backup(mod, p):
    dst = os.path.join(bdir(mod), os.path.relpath(p, mod))
    if not os.path.exists(dst):
        os.makedirs(os.path.dirname(dst), exist_ok=True)
        shutil.copy2(p, dst)
def atomic_write(p, data, binary=False):
    os.makedirs(os.path.dirname(p), exist_ok=True)
    fd, tmp = tempfile.mkstemp(prefix=".fnf2_write_", dir=os.path.dirname(p))
    try:
        mode = "wb" if binary else "w"
        kwargs = {} if binary else {"encoding": "utf-8", "errors": "surrogateescape", "newline": ""}
        with os.fdopen(fd, mode, **kwargs) as f:
            f.write(data)
            f.flush()
            os.fsync(f.fileno())
        os.replace(tmp, p)
    except Exception:
        try: os.remove(tmp)
        except OSError: pass
        raise
def wr(p, s):
    atomic_write(p, s)
def shrink(p, t, k):
    """Resize with VIPS on Termux; use Pillow directly inside Android."""
    if os.environ.get("FUNKER_ANDROID") != "1":
        try:
            if os.path.exists(t):
                os.remove(t)
            print("  VIPS: starting resize...", flush=True)
            r = subprocess.run(
                ["vips", "--vips-progress", "resize",
                 p + "[access=sequential]", t, str(k)],
                stdout=subprocess.DEVNULL
            )
            if r.returncode == 0 and os.path.isfile(t) and os.path.getsize(t) > 0:
                with Image.open(t) as check:
                    check.verify()
                return True
            print("  VIPS failed; falling back to Pillow...", flush=True)
        except Exception as e:
            print("  VIPS error:", e, "| falling back to Pillow...", flush=True)
    try:
        if os.path.exists(t):
            os.remove(t)
        print("  Pillow: loading image...", flush=True)
        with Image.open(p) as im:
            im.load()
            print("  Pillow: resizing...", flush=True)
            out = im.resize((max(1, round(im.width * k)), max(1, round(im.height * k))))
            print("  Pillow: saving...", flush=True)
            out.save(t, format="PNG")
        with Image.open(t) as check:
            check.verify()
        return True
    except Exception as e:
        print("  Resize failed:", e, flush=True)
        try: os.remove(t)
        except OSError: pass
        return False
def check_text(p, text):
    try:
        if p.endswith(".xml"):
            ET.fromstring(text.encode("utf-8", errors="surrogateescape"))
        elif p.endswith(".json"):
            json.loads(text)
        else:
            if os.environ.get("FUNKER_ANDROID") == "1":
                return None
            fd, tmp = tempfile.mkstemp(suffix=".lua")
            with os.fdopen(fd, "wb") as f:
                f.write(text.encode("utf-8", errors="surrogateescape"))
            try:
                r = subprocess.run(["lua5.4", "-e", "assert(loadfile(os.getenv('P')))"], capture_output=True, env=dict(os.environ, P=tmp))
                return r.returncode == 0
            finally:
                os.remove(tmp)
        return True
    except FileNotFoundError:
        return None
    except Exception:
        return False
def lua_mask(src):
    out, strs = list(src), []
    for m in TOK.finditer(src):
        s, e = m.span()
        if src[s:s + 2] == "--":
            for i in range(s, e):
                if src[i] != "\n":
                    out[i] = " "
        else:
            strs.append((s, e))
            a, b = (s + 1, e - 1) if src[s] in "'\"" else (s, e)
            for i in range(a, b):
                if src[i] != "\n":
                    out[i] = "_"
    return "".join(out), strs
def calls(code, names):
    res = []
    pat = re.compile(r"(?<![\w.:])(" + "|".join(names) + r")\s*\(")
    for m in pat.finditer(code):
        o = m.end() - 1
        depth, i, st, args, n = 0, o, o + 1, [], len(code)
        while i < n:
            c = code[i]
            if c in "([{":
                depth += 1
            elif c in ")]}":
                depth -= 1
                if depth == 0:
                    args.append((st, i))
                    break
            elif c == "," and depth == 1:
                args.append((st, i))
                st = i + 1
            i += 1
        else:
            continue
        res.append({"name": m.group(1), "open": o, "close": i, "args": args})
    return res
def lit(s):
    m = re.fullmatch(r"""(['"])(.*)\1""", s, re.S)
    if m and "\\" not in m.group(2) and m.group(1) not in m.group(2):
        return m.group(2)
    return None

def lua_static_vars(src):
    src = src.replace("\r\n", "\n").replace("\r", "\n")
    vars = {}
    pat = re.compile(r"""(?m)^[ \t]*local[ \t]+([A-Za-z_]\w*)[ \t]*=[ \t]*(['"])(.*?)\2[ \t]*(?:--[^\n]*)?$""")
    for m in pat.finditer(src):
        value = m.group(3)
        if "\\" not in value and m.group(2) not in value:
            vars[m.group(1)] = value
    return vars

def lua_static_string(src, expr):
    vars = lua_static_vars(src)
    parts = re.split(r"\s*\.\.\s*", expr.strip())
    if not parts:
        return None
    out = []
    for part in parts:
        v = lit(part)
        if v is None:
            if re.fullmatch(r"[A-Za-z_]\w*", part) and part in vars:
                v = vars[part]
            else:
                return None
        out.append(v)
    return "".join(out)

def lua_string_value(src, start, end):
    raw = src[start:end]
    if raw.startswith(("'", '"')):
        return lit(raw)
    m = re.match(r"^\[(=*)\[", raw, re.S)
    if m:
        close = "]" + m.group(1) + "]"
        if raw.endswith(close):
            value = raw[m.end():-len(close)]
            return value[1:] if value.startswith("\n") else value
    return None
def atext(src, a):
    return src[a[0]:a[1]].strip()
def tkey(src, a):
    t = atext(src, a)
    v = lit(t)
    return ("L", v) if v is not None else ("E", re.sub(r"\s+", "", t))
def parse_lua(src):
    code, strs = lua_mask(src)
    return {"src": src, "strs": strs, "make": calls(code, ["makeLuaSprite", "makeAnimatedLuaSprite"]),
            "scale": calls(code, ["scaleObject", "scaleLuaSprite"]), "setp": calls(code, ["setProperty"]),
            "load": calls(code, ["loadGraphic", "loadFrames", "loadMultipleFrames"])}
def fix_axis(v, pos, size, fpos, fsize, r, n):
    if pos in v and size in v:
        a, b = round(v[pos] * r), round((v[pos] + v[size]) * r)
        n[pos], n[size] = a, max(1, b - a)
    elif pos in v:
        n[pos] = round(v[pos] * r)
    elif size in v:
        n[size] = max(1, round(v[size] * r))
    if fsize in v:
        left = round(-v.get(fpos, 0.0) * r)
        if fpos in v:
            n[fpos] = -left
        n[fsize] = max(round(v[fsize] * r), left + n.get(size, 0), 1)
def fix_tag(t, rx, ry):
    v = {k: float(s) for k, s in ATTR.findall(t)}
    n = {}
    fix_axis(v, "x", "width", "frameX", "frameWidth", rx, n)
    fix_axis(v, "y", "height", "frameY", "frameHeight", ry, n)
    return ATTR.sub(lambda m: m.group(1) + '="' + str(n.get(m.group(1), m.group(2))) + '"', t)
def fsize(t):
    v = {k: float(s) for k, s in ATTR.findall(t)}
    return v.get("frameWidth", v.get("width", 0.0)), v.get("frameHeight", v.get("height", 0.0))
def fix_xml(xs, rx, ry):
    return SUB.sub(lambda m: fix_tag(m.group(0), rx, ry), xs)
def textfiles(mod):
    for r, ds, fs in os.walk(mod):
        top = os.path.relpath(r, mod).split(os.sep)[0]
        if top in (".git", "songs", "music", "sounds", "videos", "fonts", "shaders"):
            continue
        for f in sorted(fs):
            p = os.path.join(r, f)
            e = f.lower().rsplit(".", 1)[-1]
            if e in ("lua", "hx"):
                yield p, e
            elif e == "json" and top != "data" and os.path.getsize(p) < 3000000:
                yield p, e
def engine_size_lock_reason(rel):
    """Return a reason when the engine derives runtime size from this image."""
    key = rel.replace("\\\\", "/").strip("/").lower()
    base = os.path.splitext(key.rsplit("/", 1)[-1])[0]
    if key == "healthbar":
        return "engine HUD: Bar derives its dimensions from the healthBar image"
    if key.startswith(ENGINE_SIZE_PREFIXES) or base in ENGINE_SIZE_NAMES:
        return "engine-managed UI/note asset: runtime sizing depends on source dimensions"
    return None

def analyze(mod):
    img = mod + "/images/"
    I, chars, S, notes = {}, [], {}, []
    for r, _, fs in os.walk(img):
        for f in fs:
            if f.lower().endswith(".png") and not f.endswith(".fnf.png"):
                rel = os.path.relpath(os.path.join(r, f), img)[:-4].replace(os.sep, "/")
                try:
                    with Image.open(img + rel + ".png") as im:
                        w, h = im.size
                except Exception:
                    continue
                x = os.path.exists(img + rel + ".xml")
                I[rel] = {"w": w, "h": h, "xml": x, "users": [], "locks": [], "kmin": 0.0}
                engine_reason = engine_size_lock_reason(rel)
                if engine_reason:
                    I[rel]["locks"].append(engine_reason)
                if not x and os.path.exists(img + rel + ".txt"):
                    I[rel]["locks"].append("packer atlas (.txt)")
                if not x and os.path.exists(img + rel + ".json"):
                    I[rel]["locks"].append("has a .json next to it (animate atlas or menu character)")
    for p, kind in textfiles(mod):
        rel = os.path.relpath(p, mod)
        s = rd(p)
        if kind == "lua":
            S[p] = parse_lua(s)
        elif kind == "hx":
            for m in re.finditer(r"""(['"])([^'"\n]{1,200})\1""", s):
                v = m.group(2)[:-4] if m.group(2).endswith(".png") else m.group(2)
                if v in I:
                    I[v]["locks"].append("used by hscript " + rel)
        else:
            try:
                d = json.loads(s)
            except Exception:
                d = None
            if isinstance(d, dict) and isinstance(d.get("animations"), list) and isinstance(d.get("image"), str):
                chars.append((p, s, d))
            else:
                for m in re.finditer(r'"([^"\\\n]{1,200})"', s):
                    v = m.group(1)[:-4] if m.group(1).endswith(".png") else m.group(1)
                    if v in I:
                        I[v]["locks"].append("named in " + rel)
    for p, s, d in chars:
        parts = [x.strip() for x in d["image"].split(",")]
        for x in parts:
            if x not in I:
                continue
            I[x]["users"].append("char " + os.path.basename(p))
            if len(parts) > 1:
                I[x]["locks"].append("multi-atlas character " + os.path.basename(p))
            elif not I[x]["xml"]:
                I[x]["locks"].append("character atlas has no xml")
            else:
                tags = SUB.findall(rd(img + x + ".xml"))
                dims = [fsize(tag) for tag in tags]
                valid = sorted(min(w, h) for w, h in dims if w > 0 and h > 0)
                if not valid:
                    I[x]["locks"].append("no frame size in xml")
                else:
                    smallest = valid[0]
                    effective_min = smallest

                    # Ignore one isolated undersized frame only when the
                    # atlas has at least 12 valid frames and every other
                    # frame is at least MINPX. Never ignore multiple small
                    # frames or small-frame atlases.
                    if (len(valid) >= 12 and smallest < MINPX
                            and valid[1] >= MINPX):
                        effective_min = valid[1]

                    if MINPX / effective_min >= 0.97:
                        I[x]["locks"].append(
                            "smallest usable frame too small (%dpx) to shrink precisely"
                            % effective_min
                        )
                    else:
                        I[x]["kmin"] = max(
                            I[x]["kmin"], MINPX / effective_min
                        )
    tagimgs, dyn, filemk = {}, [], {}
    for p, L in S.items():
        src, rel = L["src"], os.path.relpath(p, mod)
        for c in L["make"]:
            a = c["args"]
            if len(a) < 2:
                continue
            tag, t = tkey(src, a[0]), atext(src, a[1])
            v = lua_static_string(src, t)
            if v is not None:
                if v in I:
                    tagimgs.setdefault(tag, set()).add(v)
                    filemk.setdefault(p, set()).add(v)
                    I[v]["users"].append("lua %s:%s" % (rel, tag[1]))
            elif t not in ("nil", ""):
                m = re.match(r"""(['"])([^'"\\]+)\1\s*\.\.""", t)
                if m:
                    dyn.append((m.group(2), rel))
                else:
                    notes.append("image name is a variable in " + rel)
        for c in L["load"]:
            a = c["args"]
            v = lit(atext(src, a[1])) if len(a) > 1 else None
            if v in I:
                I[v]["locks"].append("loaded with %s in %s" % (c["name"], rel))
    for tag, ims in tagimgs.items():
        if len(ims) > 1:
            for v in ims:
                I[v]["locks"].append("tag '%s' is reused for several images" % tag[1])
    for pre, rel in dyn:
        for v in I:
            if v.startswith(pre):
                I[v]["locks"].append("image name built dynamically in " + rel)
    t2i = {t: next(iter(i)) for t, i in tagimgs.items() if len(i) == 1}
    for p, L in S.items():
        src, rel, ok = L["src"], os.path.relpath(p, mod), set()
        for c in L["setp"]:
            a = c["args"]
            if not a:
                continue
            t = atext(src, a[0])
            v = lit(t)
            if v is None:
                if "scale" in t:
                    for im in filemk.get(p, ()):
                        I[im]["locks"].append("dynamic scale call in " + rel)
            else:
                m = re.fullmatch(r"(.+)\.scale\.([xy])", v)
                if m and ("L", m.group(1)) in t2i and len(a) == 2:
                    ok.add(a[0][0] + len(src[a[0][0]:a[0][1]]) - len(src[a[0][0]:a[0][1]].lstrip()))
        for c in L["scale"]:
            a = c["args"]
            if a and lit(atext(src, a[0])) is None and tkey(src, a[0]) not in tagimgs:
                for im in filemk.get(p, ()):
                    I[im]["locks"].append("dynamic scale call in " + rel)
        for s, e in L["strs"]:
            v = lua_string_value(src, s, e) or ""
            m = TAGFIELD.match(v)
            if m and ("L", m.group(1)) in tagimgs and s not in ok:
                for im in tagimgs[("L", m.group(1))]:
                    I[im]["locks"].append("script %s uses '%s'" % (rel, v))
    return {"imgs": I, "chars": chars, "lua": S, "t2i": t2i, "notes": sorted(set(notes))}
def get_analysis(mod):
    if mod not in CACHE:
        CACHE[mod] = analyze(mod)
    return CACHE[mod]
def pp(mod):
    # Keep the original plan filename so existing plans remain usable.
    return H + "/plan2_" + os.path.basename(mod) + ".txt"
def load(mod):
    rows = []
    if os.path.exists(pp(mod)):
        for l in open(pp(mod)):
            a = l.rstrip("\n").split("\t")
            if len(a) >= 4:
                w, h = a[3].split("x")
                rows.append([float(a[0]), a[1], a[2], int(w), int(h), a[4] if len(a) > 4 else ""])
    return rows
def save(mod, rows):
    with open(pp(mod), "w") as o:
        for r in rows:
            o.write("%s\t%s\t%s\t%dx%d\t%s\n" % (r[0], r[1], r[2], r[3], r[4], r[5].replace("\t", " ")))
def est(rows):
    b = sum(r[3] * r[4] * 4 for r in rows) / 1048576
    a = sum(r[3] * r[4] * 4 * r[0] * r[0] for r in rows) / 1048576
    return int(b), int(a)
def shared_assets_dir():
    """Psych Engine's shared assets folder; can be overridden for custom installs."""
    default = os.path.join(os.path.dirname(os.path.abspath(MODS.rstrip(os.sep))), "assets", "shared")
    return os.environ.get("FNF_SHARED_ASSETS", default)

def _file_same(a, b):
    try:
        if os.path.getsize(a) != os.path.getsize(b):
            return False
        h1, h2 = hashlib.sha256(), hashlib.sha256()
        with open(a, "rb") as f:
            for block in iter(lambda: f.read(1024 * 1024), b""):
                h1.update(block)
        with open(b, "rb") as f:
            for block in iter(lambda: f.read(1024 * 1024), b""):
                h2.update(block)
        return h1.digest() == h2.digest()
    except OSError:
        return False

def _mod_character_refs(mod, known_ids):
    """Find character IDs explicitly referenced by week/song/script files."""
    found = {x for x in ("bf", "gf", "dad") if x in known_ids}
    exts = {".json", ".lua", ".hx", ".txt"}
    skip = {"images", "songs", "music", "sounds", "videos", "fonts", "shaders", ".git"}
    patterns = {cid: re.compile(r"(?<![\w-])([\"'])" + re.escape(cid) + r"\1") for cid in known_ids}
    for root, dirs, files in os.walk(mod):
        dirs[:] = [d for d in dirs if d not in skip]
        for name in files:
            path = os.path.join(root, name)
            if os.path.splitext(name)[1].lower() not in exts:
                continue
            try:
                if os.path.getsize(path) > 4 * 1024 * 1024:
                    continue
                data = rd(path)
            except (OSError, UnicodeError):
                continue
            for cid, pattern in patterns.items():
                if cid not in found and pattern.search(data):
                    found.add(cid)
            if len(found) == len(known_ids):
                return found
    return found

def _localize_shared_characters(mod):
    """Copy missing engine character definitions and their atlases into a mod."""
    shared = shared_assets_dir()
    src_chars = os.path.join(shared, "characters")
    src_images = os.path.join(shared, "images")
    if not os.path.isdir(src_chars) or not os.path.isdir(src_images):
        print("shared character assets not found; skipped engine-character localization:", shared)
        return []

    char_files = [f for f in os.listdir(src_chars) if f.lower().endswith(".json")]
    known = {os.path.splitext(f)[0] for f in char_files}
    wanted = _mod_character_refs(mod, known)
    dst_chars = os.path.join(mod, "characters")
    dst_images = os.path.join(mod, "images")
    copied = []

    for filename in sorted(char_files):
        char_id = os.path.splitext(filename)[0]
        src_json = os.path.join(src_chars, filename)
        dst_json = os.path.join(dst_chars, filename)
        if char_id not in wanted or os.path.exists(dst_json):
            continue
        try:
            with open(src_json, encoding="utf-8") as f:
                char_data = json.load(f)
            image_value = char_data.get("image", "")
            if not isinstance(image_value, str) or not image_value.strip():
                continue
            original_parts = [part.strip().replace("\\", "/") for part in image_value.split(",")]
            new_parts = []
            for part in original_parts:
                rel = part.lstrip("/")
                if rel.lower().endswith(".png"):
                    rel = rel[:-4]
                if not rel or ".." in rel.split("/"):
                    new_parts.append(part)
                    continue
                src_base = os.path.join(src_images, *rel.split("/"))
                src_png = src_base + ".png"
                if not os.path.isfile(src_png):
                    new_parts.append(part)
                    continue
                target_rel = rel
                dst_base = os.path.join(dst_images, *target_rel.split("/"))
                dst_png = dst_base + ".png"
                conflict = any(os.path.exists(dst_base + ext) and os.path.exists(src_base + ext)
                               and not _file_same(src_base + ext, dst_base + ext)
                               for ext in (".png", ".xml", ".txt", ".json"))
                if conflict:
                    base = os.path.basename(rel)
                    target_rel = "fnf2_shared/" + char_id + "/" + base
                    dst_base = os.path.join(dst_images, *target_rel.split("/"))
                    dst_png = dst_base + ".png"
                    suffix = 2
                    while any(os.path.exists(dst_base + ext) and os.path.exists(src_base + ext)
                              and not _file_same(src_base + ext, dst_base + ext)
                              for ext in (".png", ".xml", ".txt", ".json")):
                        target_rel = "fnf2_shared/" + char_id + "/" + base + "_" + str(suffix)
                        dst_base = os.path.join(dst_images, *target_rel.split("/"))
                        dst_png = dst_base + ".png"
                        suffix += 1
                os.makedirs(os.path.dirname(dst_png), exist_ok=True)
                if not os.path.exists(dst_png):
                    shutil.copy2(src_png, dst_png)
                # Copy atlas metadata beside the PNG without overwriting mod files.
                dst_base = os.path.join(dst_images, *target_rel.split("/"))
                for ext in (".xml", ".txt", ".json"):
                    sm, dm = src_base + ext, dst_base + ext
                    if os.path.isfile(sm) and not os.path.exists(dm):
                        os.makedirs(os.path.dirname(dm), exist_ok=True)
                        shutil.copy2(sm, dm)
                new_parts.append(target_rel)
            if new_parts != original_parts:
                char_data["image"] = ",".join(new_parts)
                os.makedirs(dst_chars, exist_ok=True)
                with open(dst_json, "w", encoding="utf-8") as f:
                    json.dump(char_data, f, ensure_ascii=False, indent=2)
                    f.write("\n")
            else:
                os.makedirs(dst_chars, exist_ok=True)
                shutil.copy2(src_json, dst_json)
            copied.append(char_id)
        except Exception as exc:
            print("could not localize shared character", char_id, ":", exc)

    if copied:
        print("copied engine characters into mod:", ", ".join(copied))
    else:
        print("no missing shared characters referenced by this mod")
    return copied

# FNF2_UI_PATCH_V2
def copied_path(mod):
    return os.path.join(BK, mod_key(mod) + ".copied.json")


def _files_under(mod):
    found = set()
    for folder in ("characters", "images"):
        base = os.path.join(mod, folder)
        if not os.path.isdir(base):
            continue
        for root, _, files in os.walk(base):
            for name in files:
                found.add(os.path.abspath(os.path.join(root, name)))
    return found


def _file_sha256(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b""):
            h.update(chunk)
    return h.hexdigest()


def _remove_empty_localization_dirs(paths, mod):
    root = os.path.realpath(mod) + os.sep
    dirs = {os.path.dirname(path) for path in paths}
    for start in sorted(dirs, key=len, reverse=True):
        d = start
        while os.path.realpath(d).startswith(root) and os.path.isdir(d):
            try:
                os.rmdir(d)
            except OSError:
                break
            d = os.path.dirname(d)


def localize_shared_characters(mod):
    before = _files_under(mod)
    copied = _localize_shared_characters(mod)
    created = _files_under(mod) - before
    if not created:
        return copied

    os.makedirs(BK, exist_ok=True)
    record = copied_path(mod)
    old_records = {}
    try:
        if os.path.exists(record):
            with open(record, "r", encoding="utf-8") as f:
                old_records = json.load(f)
            if not isinstance(old_records, dict):
                raise ValueError("invalid copied-files registry format")

        for path in sorted(created):
            old_records[path] = _file_sha256(path)

        atomic_write(
            record,
            json.dumps(old_records, ensure_ascii=False, indent=2),
        )
    except Exception:
        for path in created:
            try:
                if os.path.isfile(path):
                    os.remove(path)
            except OSError:
                pass
        _remove_empty_localization_dirs(created, mod)
        raise

    return copied


def do_scan(mod, kc, kl, ko):
    localize_shared_characters(mod)
    CACHE.pop(mod, None)
    A = get_analysis(mod)
    rows = []
    for rel in sorted(A["imgs"]):
        i = A["imgs"][rel]
        ch = [u for u in i["users"] if u.startswith("char")]
        lu = [u for u in i["users"] if u.startswith("lua")]
        if i["locks"]:
            cat, k, why = "lock", 1.0, i["locks"][0]
        elif ch:
            cat, k, why = "char", max(kc, round(i["kmin"], 4)), ""
            if k > kc:
                why = "limited by first frame size"
        elif lu:
            cat, k, why = "lua", kl, ""
        else:
            cat, k, why = "other", ko, "not referenced: loaded by the game itself"
        rows.append([k, cat, rel, i["w"], i["h"], why])
    save(mod, rows)
    n = {c: len([1 for r in rows if r[1] == c]) for c in ("char", "lua", "other", "lock")}
    print("plan written | characters %(char)d | script sprites %(lua)d | other %(other)d | locked %(lock)d" % n)
    mobile_controls = os.path.join(mod, "mobile", "images", "virtualpad")
    if os.path.isdir(mobile_controls):
        print("mobile touch-control overrides found outside images/; left untouched:", mobile_controls)
def scale_arg(src, span, f):
    text = src[span[0]:span[1]]
    core = text.strip()
    lead, trail = text[:len(text) - len(text.lstrip())], text[len(text.rstrip()):]
    new = fmt(float(core) * f) if NUMRE.fullmatch(core) else "(" + core + ")*" + fmt(f)
    return (span[0], span[1], lead + new + trail)
def apply_edits(src, ed):
    for s, e, t in sorted(ed, key=lambda z: (z[0], z[1]), reverse=True):
        src = src[:s] + t + src[e:]
    return src
def build(mod, A, T):
    img = mod + "/images/"
    F = {r: (v[0] / v[2], v[1] / v[3]) for r, v in T.items()}
    files, touched, cnt, T0, T1 = {}, {}, {"chars": 0, "make": 0, "scale": 0, "prop": 0}, {}, {}
    for rel, (ow, oh, nw, nh) in T.items():
        x = img + rel + ".xml"
        if os.path.exists(x):
            xs = rd(x)
            t0 = SUB.search(xs)
            if t0:
                T0[rel], T1[rel] = t0.group(0), fix_tag(t0.group(0), nw / ow, nh / oh)
            files[x], touched[x] = fix_xml(xs, nw / ow, nh / oh), {rel}
    for p, s, d in A["chars"]:
        parts = [x.strip() for x in d["image"].split(",")]
        if len(parts) != 1 or parts[0] not in T or parts[0] not in T0:
            continue
        fw0, fh0 = fsize(T0[parts[0]])
        fw1, fh1 = fsize(T1[parts[0]])
        s0 = float(d.get("scale", 1))
        s1 = round((fw0 * s0 + 0.5) / fw1, 4)
        dx = round(0.5 * ((fw0 - fw1) + (fw1 * s1 - fw0 * s0)))
        dy = round(0.5 * ((fh0 - fh1) + (fh1 * s1 - fh0 * s0)))
        d2 = json.loads(s)
        d2["scale"] = s1
        for an in d2.get("animations", []):
            o = an.get("offsets") or [0, 0]
            an["offsets"] = [o[0] - dx, o[1] - dy]
        files[p], touched[p] = json.dumps(d2, indent=2), {parts[0]}
        cnt["chars"] += 1
    tagimg = {t: i for t, i in A["t2i"].items() if i in T}
    for p, L in A["lua"].items():
        src, ed, tch = L["src"], [], set()
        for c in L["make"]:
            a = c["args"]
            v = lua_static_string(src, atext(src, a[1])) if len(a) > 1 else None
            if v in T:
                ed.append((c["close"] + 1, c["close"] + 1, ";scaleObject(" + atext(src, a[0]) + ", " + fmt(F[v][0]) + ", " + fmt(F[v][1]) + ")"))
                tch.add(v)
                cnt["make"] += 1
        for c in L["scale"]:
            a = c["args"]
            im = tagimg.get(tkey(src, a[0])) if a else None
            if im is None:
                continue
            fx, fy = F[im]
            if len(a) == 1:
                ed.append((c["close"], c["close"], ", " + fmt(fx) + ", " + fmt(fy)))
            else:
                ed.append(scale_arg(src, a[1], fx))
                if len(a) == 2:
                    ed.append((c["close"], c["close"], ", " + fmt(fy)))
                else:
                    ed.append(scale_arg(src, a[2], fy))
            tch.add(im)
            cnt["scale"] += 1
        for c in L["setp"]:
            a = c["args"]
            v = lit(atext(src, a[0])) if len(a) == 2 else None
            m = re.fullmatch(r"(.+)\.scale\.([xy])", v) if v else None
            if m and ("L", m.group(1)) in tagimg:
                im = tagimg[("L", m.group(1))]
                ed.append(scale_arg(src, a[1], F[im][0 if m.group(2) == "x" else 1]))
                tch.add(im)
                cnt["prop"] += 1
        if ed:
            files[p], touched[p] = apply_edits(src, ed), tch
    return files, touched, cnt
def do_apply(mod):
    if os.path.exists(bdir(mod)):
        print("already applied: restore first")
        return
    rows = load(mod)
    if not rows:
        print("no plan yet: run scan first")
        return
    CACHE.pop(mod, None)
    A = get_analysis(mod)
    I, K, T, TMP = A["imgs"], {}, {}, {}
    try:
        for r in rows:
            if r[2] in I and not I[r[2]]["locks"]:
                k = round(max(r[0], I[r[2]]["kmin"]), 4)
                if k < 1:
                    K[r[2]] = k
        items = sorted(K.items())
        total = len(items)
        for idx, (rel, k) in enumerate(items, 1):
            p = os.path.join(mod, "images", *rel.split("/")) + ".png"
            started = time.perf_counter()
            print(f"\n[{idx}/{total}] {os.path.basename(rel)}", flush=True)
            print(f"  Scale: {k}x | Original: {I[rel]['w']}x{I[rel]['h']}", flush=True)
            fd, tmp = tempfile.mkstemp(prefix=".fnf2_", suffix=".png", dir=os.path.dirname(p))
            os.close(fd)
            os.remove(tmp)
            TMP[rel] = tmp
            if not shrink(p, tmp, k):
                print("failed:", rel, flush=True)
                continue
            with Image.open(tmp) as im:
                im.load()
                nw, nh = im.size
            elapsed = time.perf_counter() - started
            print(f"  Done: {nw}x{nh} | {elapsed:.1f}s", flush=True)
            if (nw, nh) == (I[rel]["w"], I[rel]["h"]):
                os.remove(tmp)
                TMP.pop(rel, None)
                continue
            T[rel] = (I[rel]["w"], I[rel]["h"], nw, nh)
        files, touched, cnt, warned = {}, {}, {}, False
        while T:
            files, touched, cnt = build(mod, A, T)
            bad = set()
            for path, text in files.items():
                ok = check_text(path, text)
                if ok is None and not warned:
                    if os.environ.get("FUNKER_ANDROID") == "1":
                        print("Lua syntax runtime unavailable on Android; script-dependent image edits will be held back")
                    else:
                        print("lua5.4 not found: Lua results are not syntax-checked")
                    warned = True
                if ok is None and os.environ.get("FUNKER_ANDROID") == "1" and path.endswith(".lua"):
                    bad |= touched.get(path, set())
                    if touched.get(path):
                        print("held back (Lua syntax cannot be verified on Android):", ", ".join(sorted(touched[path])))
                elif ok is False:
                    bad |= touched.get(path, set())
                    print("dropped (result would be invalid):", ", ".join(sorted(touched.get(path, set()))))
            if not bad:
                break
            for rel in bad:
                try: os.remove(TMP[rel])
                except (KeyError, OSError): pass
                TMP.pop(rel, None)
                T.pop(rel, None)
        if not T:
            print("nothing to apply")
            return

        # Back up every target before changing any original file.
        os.makedirs(BK, exist_ok=True)
        try:
            for rel in T:
                backup(mod, os.path.join(mod, "images", *rel.split("/")) + ".png")
            for path in files:
                backup(mod, path)
        except Exception:
            shutil.rmtree(bdir(mod), ignore_errors=True)
            raise

        committed = []
        try:
            for rel in T:
                original = os.path.join(mod, "images", *rel.split("/")) + ".png"
                os.replace(TMP[rel], original)
                committed.append(original)
                print("shrunk:", rel, "%dx%d -> %dx%d" % T[rel])
            for path, text in files.items():
                wr(path, text)
                committed.append(path)
            record = {"images": T, "files": sorted(files)}
            atomic_write(applied_path(mod), json.dumps(record, indent=2))
        except Exception:
            print("apply failed; rolling back changed files...")
            rollback_errors = []
            for original in reversed(committed):
                saved = os.path.join(bdir(mod), os.path.relpath(original, mod))
                try:
                    if os.path.isfile(saved):
                        os.makedirs(os.path.dirname(original), exist_ok=True)
                        shutil.copy2(saved, original)
                except Exception as exc:
                    rollback_errors.append((original, str(exc)))
            if not rollback_errors:
                shutil.rmtree(bdir(mod), ignore_errors=True)
            else:
                print("WARNING: rollback incomplete; backups kept at:", bdir(mod))
                for path, error in rollback_errors[:5]:
                    print(" rollback issue:", path, error)
            raise

        CACHE.pop(mod, None)
        b = sum(v[0] * v[1] for v in T.values()) * 4 / 1048576
        a = sum(v[2] * v[3] for v in T.values()) * 4 / 1048576
        print("images shrunk: %d | characters fixed: %d | sprites compensated: %d | scale calls adjusted: %d" % (len(T), cnt["chars"], cnt["make"], cnt["scale"] + cnt["prop"]))
        print("est. RAM of changed images: %d MB -> %d MB" % (b, a))
        do_verify(mod)
    except Exception as exc:
        print("ERROR:", exc)
    finally:
        for tmp in TMP.values():
            try: os.remove(tmp)
            except OSError: pass
def do_verify(mod):
    bad = 0
    lua_check_skipped = False
    for p in glob.glob(mod + "/**/*.lua", recursive=True) + glob.glob(mod + "/images/**/*.xml", recursive=True) + glob.glob(mod + "/characters/*.json", recursive=True):
        ok = check_text(p, rd(p))
        if ok is None:
            if not lua_check_skipped:
                print("Lua syntax check unavailable in Android; structural checks continue")
                lua_check_skipped = True
            continue
        if ok is False:
            print("syntax error:", os.path.relpath(p, mod))
            bad += 1
    print("syntax problems:", bad)
    if not os.path.exists(applied_path(mod)):
        return
    rec = json.load(open(applied_path(mod)))
    miss, total = [], 0
    for p in rec["files"]:
        if not p.endswith(".lua"):
            continue
        L = parse_lua(rd(p))
        for c in L["make"]:
            a = c["args"]
            v = lua_static_string(L["src"], atext(L["src"], a[1])) if len(a) > 1 else None
            if v in rec["images"]:
                total += 1
                if not L["src"][c["close"] + 1:].startswith(";scaleObject(" + atext(L["src"], a[0]) + ", "):
                    miss.append(os.path.relpath(p, mod) + ": " + atext(L["src"], a[0]))
    print("script sprites with forced scale: %d/%d" % (total - len(miss), total))
    for m in miss[:8]:
        print("   MISSING:", m)
    O, rows = bdir(mod) + "/", []
    for jp in sorted(glob.glob(O + "characters/*.json")):
        n = os.path.basename(jp)
        try:
            a, b = json.loads(rd(jp)), json.loads(rd(mod + "/characters/" + n))
            im = a["image"].split(",")[0].strip()
            w0, h0 = fsize(SUB.search(rd(O + "images/" + im + ".xml")).group(0))
            w1, h1 = fsize(SUB.search(rd(mod + "/images/" + im + ".xml")).group(0))
            s0 = float(a.get("scale", 1))
            ew, eh = w1 * b["scale"] / (w0 * s0) - 1, h1 * b["scale"] / (h0 * s0) - 1
        except Exception:
            continue
        rows.append((max(abs(ew), abs(eh)), n, ew, eh, int(w1), int(h1)))
    rows.sort(reverse=True)
    print("characters checked:", len(rows), "| visual size error above 1%:", len([r for r in rows if r[0] > 0.01]))
    for r in rows[:6]:
        print("   %-22s width %+.1f%%  height %+.1f%%  first frame %dx%d" % (r[1], r[2] * 100, r[3] * 100, r[4], r[5]))
def do_restore(mod):
    done = False
    B = bdir(mod)

    if os.path.exists(B):
        shutil.copytree(B, mod, dirs_exist_ok=True)
        shutil.rmtree(B)
        if os.path.exists(applied_path(mod)):
            os.remove(applied_path(mod))
        done = True

    record = copied_path(mod)
    remaining = {}
    removed_paths = []

    if os.path.exists(record):
        with open(record, "r", encoding="utf-8") as f:
            records = json.load(f)
        if not isinstance(records, dict):
            raise ValueError("invalid copied-files registry; refusing cleanup")

        root = os.path.realpath(mod) + os.sep
        for path, expected_hash in records.items():
            try:
                absolute = os.path.abspath(path)
                real = os.path.realpath(absolute)
                if not real.startswith(root) or not os.path.isfile(absolute):
                    continue

                if _file_sha256(absolute) == expected_hash:
                    os.remove(absolute)
                    removed_paths.append(absolute)
                    done = True
                else:
                    remaining[absolute] = expected_hash
            except OSError:
                remaining[path] = expected_hash

        _remove_empty_localization_dirs(removed_paths, mod)

        if remaining:
            atomic_write(
                record,
                json.dumps(remaining, ensure_ascii=False, indent=2),
            )
            print("some localized files were kept because they changed")
        else:
            os.remove(record)

    CACHE.pop(mod, None)
    print("restored" if done else "nothing to restore")
def do_report(mod):
    CACHE.pop(mod, None)
    A = get_analysis(mod)
    I = A["imgs"]
    ls = [(r, i) for r, i in sorted(I.items()) if i["locks"]]
    print("images:", len(I), "| used by characters:", len([1 for i in I.values() if any(u.startswith("char") for u in i["users"])]),
          "| used by scripts:", len([1 for i in I.values() if any(u.startswith("lua") for u in i["users"])]),
          "| locked:", len(ls), "| not referenced:", len([1 for i in I.values() if not i["users"] and not i["locks"]]))
    for r, i in ls[:15]:
        print("  locked:", r, "->", i["locks"][0])
    if len(ls) > 15:
        print("  ... and", len(ls) - 15, "more locked")
    for n in A["notes"][:8]:
        print("  note:", n)
def pick():
    ds = sorted(d for d in os.listdir(MODS) if os.path.isdir(MODS + "/" + d + "/images"))
    for i, d in enumerate(ds, 1):
        print("%2d  %s" % (i, d))
    s = ask("mod number, or full path (Enter = cancel)")
    try:
        if s.startswith("/") and os.path.isdir(s + "/images"):
            return s.rstrip("/")
        return MODS + "/" + ds[int(s) - 1]
    except Exception:
        return None
def copy(mod):
    dst = MODS + "/" + os.path.basename(mod) + " fnf"
    if os.path.exists(dst):
        print("copy already exists, switching to it")
        return dst
    print("copying...")
    shutil.copytree(mod, dst)
    print("done:", os.path.basename(dst))
    return dst
def edit(mod):
    rows = load(mod)
    if not rows:
        print("no plan yet: run scan first")
        return
    order = sorted(range(len(rows)), key=lambda i: (rows[i][1] == "lock", -rows[i][3] * rows[i][4]))
    while True:
        print("\nest. RAM if all images loaded: %d MB -> %d MB" % est(rows))
        for n, i in enumerate(order[:20], 1):
            r = rows[i]
            print("%2d  -%2d%%  %-5s %dx%d  %s%s" % (n, round((1 - r[0]) * 100), r[1], r[3], r[4], r[2], ("  [" + r[5][:38] + "]") if r[5] else ""))
        s = ask("'3 60' shrink #3 by 60% | 'c char 50' all of a type (char/lua/other) | 'i 3' details | b = back").split()
        if not s:
            continue
        if s[0] == "b":
            return
        try:
            if s[0] == "i":
                r = rows[order[int(s[1]) - 1]]
                i = get_analysis(mod)["imgs"][r[2]]
                print(r[2], "|", r[1], "|", ", ".join(i["users"]) or "no users found")
                for l in i["locks"]:
                    print("   locked:", l)
                continue
            if s[0] == "c":
                v = pct(s[2])
                for r in rows:
                    if r[1] == s[1]:
                        r[0] = v
            else:
                r = rows[order[int(s[0]) - 1]]
                if r[1] == "lock":
                    print("this image is locked: it cannot be shrunk safely")
                    continue
                r[0] = pct(s[1])
        except Exception:
            print("bad input (percent must be 0 to 95)")
            continue
        save(mod, rows)
def main():
    mod = None
    while True:
        print("\n== FNF mod optimizer ==")
        print("mod:", os.path.basename(mod) if mod else "(none)")
        if mod:
            print("plan:", "yes" if os.path.exists(pp(mod)) else "no", "| applied:", "yes" if os.path.exists(bdir(mod)) else "no")
        print("1 select mod  2 make copy (recommended)  3 scan")
        print("4 edit percents  5 apply  6 verify  7 restore  8 analysis  0 exit")
        c = ask("choose")
        if c == "0":
            return
        if c == "1":
            mod = pick() or mod
            continue
        if not mod:
            print("select a mod first")
            continue
        if c == "2":
            mod = copy(mod)
        elif c == "3":
            if os.path.exists(bdir(mod)):
                print("already applied: restore first")
                continue
            print("enter how much to shrink, in percent (50 = half size, 0 = untouched)")
            try:
                k = [pct(ask("characters shrink %", "50")), pct(ask("script sprites/backgrounds shrink %", "20")), pct(ask("other images (buttons, icons) shrink %", "0"))]
            except ValueError:
                print("percent must be between 0 and 95")
                continue
            do_scan(mod, *k)
        elif c == "4":
            edit(mod)
        elif c == "5":
            if ask("apply to this mod? originals are backed up (y/n)", "n") == "y":
                do_apply(mod)
        elif c == "6":
            do_verify(mod)
        elif c == "7":
            if ask("restore originals? (y/n)", "n") == "y":
                do_restore(mod)
        elif c == "8":
            do_report(mod)
if __name__ == "__main__":
    main()
