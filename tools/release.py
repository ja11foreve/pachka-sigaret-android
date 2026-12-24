#!/usr/bin/env python3
"""Deterministic release script for «Ритм потока».

Reads versionName/versionCode from app/build.gradle and release metadata from
store/release_meta/v<version>.json, builds APK/AAB, tags and pushes the source,
creates the GitHub release with the APK asset, updates the distribution README,
F-Droid repo (Pages) and GitLab RFP comment, updates fdroiddata yml, then
verifies downloads and the live Pages repo.

Usage: python3 tools/release.py            (current app/build.gradle version)
"""
import base64
import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
JAVA_HOME = "/home/user/toolchains/jdk21"
ANDROID_HOME = "/home/user/Android/Sdk"
GRADLE_BIN = "/home/user/toolchains/gradle-8.10.2/bin"
BUILD_TOOLS = f"{ANDROID_HOME}/build-tools/36.0.0"
F_DROID_BIN = "/tmp/opencode/fdroid-venv/bin/fdroid"
SRC_REPO = "pachka-sigaret-android"
DIST_REPO_NAME = "pachka-sigaret"
GITLAB_PROJECT = "2167965"
GITLAB_ISSUE = "5110"


def load_env_file(path: str):
    p = Path(os.path.expanduser(path))
    if not p.exists():
        return
    for line in p.read_text(encoding="utf-8").splitlines():
        line = line.strip()
        if not line or line.startswith("#"):
            continue
        if line.startswith("export "):
            line = line[len("export "):].strip()
        if "=" not in line:
            continue
        k, v = line.split("=", 1)
        v = v.strip().strip('"').strip("'")
        os.environ.setdefault(k.strip(), v)


load_env_file("~/.config/github.env")
load_env_file("~/.config/gitlab.env")
GH_TOKEN = os.environ.get("GITHUB_TOKEN", "")
GH_USER = os.environ.get("GITHUB_USER", "ja11foreve")
GH_EMAIL = os.environ.get("GITHUB_EMAIL", "ja11foreve@gmail.com")
GL_TOKEN = os.environ.get("GITLAB_TOKEN", "")
if not GH_TOKEN or not GL_TOKEN:
    sys.exit("Missing GITHUB_TOKEN or GITLAB_TOKEN")


def redacted(s: str) -> str:
    s = re.sub(r"(x-access-token:)[^@]+@", r"\1***@", s)
    s = re.sub(r"(PRIVATE-TOKEN: )[^\s]+", r"\1***", s)
    return s


def run(cmd, cwd=ROOT, env=None, check=True, quiet=False):
    if not quiet:
        shown = [redacted(str(c)) for c in cmd[:4]]
        if len(cmd) > 4:
            shown.append("...")
        print("+ " + " ".join(shown))
    r = subprocess.run([str(c) for c in cmd], cwd=str(cwd), env=env,
                       text=True, capture_output=True)
    if check and r.returncode != 0:
        print(r.stdout[-2000:])
        print(r.stderr[-2000:], file=sys.stderr)
        raise SystemExit(f"Command failed rc={r.returncode}: {cmd[:2]}")
    return r


def env_with_tools():
    env = os.environ.copy()
    env["JAVA_HOME"] = JAVA_HOME
    env["ANDROID_HOME"] = ANDROID_HOME
    env["ANDROID_SDK_ROOT"] = ANDROID_HOME
    env["PATH"] = ":".join([f"{JAVA_HOME}/bin", GRADLE_BIN, BUILD_TOOLS,
                            f"{ANDROID_HOME}/platform-tools",
                            "/tmp/opencode/fdroid-venv/bin", env.get("PATH", "")])
    return env


def gh_api(method, url, data=None, content_type=None):
    headers = {"Authorization": f"Bearer {GH_TOKEN}",
               "Accept": "application/vnd.github+json",
               "User-Agent": "breath-release-script"}
    if content_type:
        headers["Content-Type"] = content_type
    req = urllib.request.Request(url, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=90) as r:
            return r.status, r.read()
    except urllib.error.HTTPError as e:
        return e.code, e.read()


def gh_json(method, url, payload=None):
    data = json.dumps(payload).encode("utf-8") if payload is not None else None
    st, body = gh_api(method, url, data, "application/json" if data else None)
    try:
        obj = json.loads(body.decode("utf-8")) if body else {}
    except Exception:
        obj = {"raw": body[:500].decode("utf-8", "replace")}
    return st, obj


def http_download(url, dest: Path, timeout=120):
    req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"})
    with urllib.request.urlopen(req, timeout=timeout) as r, open(dest, "wb") as f:
        shutil.copyfileobj(r, f)
    return dest


def sha256_file(p: Path) -> str:
    h = hashlib.sha256()
    with open(p, "rb") as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b""):
            h.update(chunk)
    return h.hexdigest()


def main():
    gradle_file = (ROOT / "app/build.gradle").read_text(encoding="utf-8")
    vm = re.search(r'versionName\s+"([^"]+)"', gradle_file)
    vc = re.search(r"versionCode\s+(\d+)", gradle_file)
    if not vm or not vc:
        sys.exit("Cannot read versionName/versionCode from app/build.gradle")
    version_name = vm.group(1)
    version_code = vc.group(1)
    tag = f"v{version_name}"
    meta_path = ROOT / "store/release_meta" / f"{tag}.json"
    if not meta_path.exists():
        sys.exit(f"Missing release metadata: {meta_path}")
    meta = json.loads(meta_path.read_text(encoding="utf-8"))
    if str(meta.get("versionName")) != version_name or str(meta.get("versionCode")) != version_code:
        sys.exit("Metadata version does not match app/build.gradle")

    dirty = subprocess.run(["git", "status", "--porcelain"], cwd=str(ROOT),
                           text=True, capture_output=True).stdout.strip()
    if dirty:
        sys.exit("Working tree is not clean:\n" + dirty)

    env = env_with_tools()
    print(f"=== Building Ритм потока {version_name} ({version_code}) ===")
    run(["gradle", "assembleRelease", "bundleRelease", "--console=plain"], env=env)
    apk = ROOT / "app/build/outputs/apk/release/app-release.apk"
    aab = ROOT / "app/build/outputs/bundle/release/app-release.aab"
    if not apk.exists() or not aab.exists():
        sys.exit("APK/AAB not found after build")
    badging = run([f"{BUILD_TOOLS}/aapt2", "dump", "badging", apk], quiet=True).stdout
    expected = f"name='app.breath' versionCode='{version_code}' versionName='{version_name}'"
    if expected not in badging:
        sys.exit(f"Badging mismatch, expected: {expected}")
    sha = sha256_file(apk)
    size = apk.stat().st_size
    short_sha = subprocess.run(["git", "rev-parse", "--short=7", "HEAD"], cwd=str(ROOT),
                               text=True, capture_output=True).stdout.strip()
    print(f"APK {size} bytes, sha256={sha}")

    # Git tag and push source
    tag_exists = subprocess.run(["git", "rev-parse", "-q", "--verify", f"refs/tags/{tag}"],
                                cwd=str(ROOT), capture_output=True).returncode == 0
    if not tag_exists:
        run(["git", "tag", tag])
    src_url = f"https://x-access-token:{GH_TOKEN}@github.com/{GH_USER}/{SRC_REPO}.git"
    run(["git", "push", "-q", src_url, "main", tag])

    # Release body
    body_vars = {"versionName": version_name, "versionCode": version_code,
                 "tag": tag, "sha256": sha, "short_sha": short_sha, "size": str(size)}
    body_path = ROOT / meta["body_file"]
    body = body_path.read_text(encoding="utf-8").format(**body_vars)
    release_name = meta.get("release_name", f"Ритм потока {version_name}")

    print("=== GitHub release ===")
    dist = f"{GH_USER}/{DIST_REPO_NAME}"
    st, rel = gh_json("GET", f"https://api.github.com/repos/{dist}/releases/tags/{tag}")
    if st == 404:
        st, rel = gh_json("POST", f"https://api.github.com/repos/{dist}/releases", {
            "tag_name": tag, "target_commitish": "main", "name": release_name,
            "body": body, "draft": False, "prerelease": False})
        if st not in (200, 201):
            sys.exit(f"Release create failed: {st} {rel}")
    elif st != 200:
        sys.exit(f"Release lookup failed: {st} {rel}")
    rid = rel["id"]
    asset_name = f"pachka-sigaret-{version_name}.apk"
    existing_assets = {a["name"]: a for a in rel.get("assets", [])}
    if asset_name not in existing_assets:
        q = urllib.parse.urlencode({"name": asset_name})
        st, body_raw = gh_api("POST", f"https://uploads.github.com/repos/{dist}/releases/{rid}/assets?{q}",
                              apk.read_bytes(), "application/vnd.android.package-archive")
        if st not in (200, 201):
            sys.exit(f"Asset upload failed: {st} {body_raw[:300]}")
        uploaded = json.loads(body_raw.decode("utf-8"))
        print(f"asset uploaded: {uploaded.get('name')} {uploaded.get('size')} bytes")
    else:
        print(f"asset already present: {asset_name}")

    print("=== Distribution README ===")
    st, cur = gh_json("GET", f"https://api.github.com/repos/{dist}/contents/README.md")
    if st != 200:
        sys.exit("Cannot fetch dist README")
    readme = base64.b64decode(cur["content"]).decode("utf-8")
    for old, new in meta.get("readme_replace", []):
        if old not in readme:
            sys.exit(f"README replacement source not found: {old[:60]}")
        readme = readme.replace(old, new)
    for anchor, addition in meta.get("readme_add_after", []):
        if addition not in readme:
            if anchor not in readme:
                sys.exit(f"README anchor not found: {anchor[:60]}")
            readme = readme.replace(anchor, anchor + "\n" + addition, 1)
    b64 = base64.b64encode(readme.encode("utf-8")).decode("ascii")
    st, res = gh_json("PUT", f"https://api.github.com/repos/{dist}/contents/README.md", {
        "message": f"README: Ритм потока {version_name}",
        "content": b64, "sha": cur["sha"]})
    if st not in (200, 201):
        sys.exit(f"README update failed: {st} {res}")
    print("readme updated:", res.get("commit", {}).get("sha", "")[:7])

    print("=== F-Droid repo ===")
    fdroid_dir = ROOT / "fdroid/repo"
    for old in fdroid_dir.glob("pachka-sigaret-*.apk"):
        old.unlink()
    shutil.copy2(apk, fdroid_dir / asset_name)
    run([F_DROID_BIN, "update", "--no-color"], cwd=ROOT / "fdroid", env=env, quiet=True)
    idx = json.loads((fdroid_dir / "index-v1.json").read_text(encoding="utf-8"))
    pkg = idx["packages"]["app.breath"][0]
    if pkg["versionName"] != version_name or pkg["versionCode"] != int(version_code):
        sys.exit(f"F-Droid index mismatch: {pkg['versionName']}/{pkg['versionCode']}")
    print(f"fdroid index: {pkg['versionName']}/{pkg['versionCode']} {pkg['apkName']} {pkg['size']}")

    print("=== Pages repo ===")
    pages = Path("/tmp/opencode/pachka-pages-release")
    if pages.exists():
        shutil.rmtree(pages)
    run(["git", "clone", "-q", f"https://x-access-token:{GH_TOKEN}@github.com/{dist}.git", pages])
    run(["git", "config", "user.name", GH_USER], cwd=pages)
    run(["git", "config", "user.email", GH_EMAIL], cwd=pages)
    if (pages / "fdroid/repo").exists():
        shutil.rmtree(pages / "fdroid/repo")
    shutil.copytree(fdroid_dir, pages / "fdroid/repo")
    shutil.copy2(ROOT / "store/privacy.html", pages / "index.html")
    landing_path = pages / "fdroid/index.html"
    landing = landing_path.read_text(encoding="utf-8")
    landing = re.sub(r"версия \d+\.\d+", f"версия {version_name}", landing)
    landing_path.write_text(landing, encoding="utf-8")
    run(["git", "add", "-A"], cwd=pages)
    if subprocess.run(["git", "diff", "--cached", "--quiet"], cwd=str(pages)).returncode != 0:
        run(["git", "commit", "-q", "-m", f"Ритм потока {version_name}: F-Droid repo and landing"], cwd=pages)
    run(["git", "push", "-q", f"https://x-access-token:{GH_TOKEN}@github.com/{dist}.git", "main"], cwd=pages)
    pages_sha = subprocess.run(["git", "rev-parse", "--short=7", "HEAD"], cwd=str(pages),
                               text=True, capture_output=True).stdout.strip()
    print("pages commit:", pages_sha)

    print("=== GitLab RFP note & fdroiddata yml ===")
    note = meta["gitlab_note"].format(**body_vars)
    req = urllib.request.Request(
        f"https://gitlab.com/api/v4/projects/{GITLAB_PROJECT}/issues/{GITLAB_ISSUE}/notes",
        data=json.dumps({"body": note}).encode("utf-8"),
        headers={"PRIVATE-TOKEN": GL_TOKEN, "Content-Type": "application/json"},
        method="POST")
    try:
        with urllib.request.urlopen(req, timeout=90) as r:
            note_resp = json.loads(r.read().decode("utf-8"))
            note_id = note_resp.get("id")
    except urllib.error.HTTPError as e:
        sys.exit(f"GitLab note failed: {e.code} {e.read()[:300]!r}")
    print("gitlab note:", note_id)

    yml = ROOT / "store/fdroiddata-app.breath.yml"
    y = yml.read_text(encoding="utf-8")
    y = re.sub(r"versionName: '[^']*'", f"versionName: '{version_name}'", y)
    y = re.sub(r"versionCode: \d+", f"versionCode: {version_code}", y)
    y = re.sub(r"commit: v[0-9.]+", f"commit: {tag}", y)
    y = re.sub(r"CurrentVersion: '[^']*'", f"CurrentVersion: '{version_name}'", y)
    y = re.sub(r"CurrentVersionCode: \d+", f"CurrentVersionCode: {version_code}", y)
    yml.write_text(y, encoding="utf-8")

    print("=== Verification ===")
    dl = Path(f"/tmp/opencode/dl-{tag}.apk")
    url = f"https://github.com/{dist}/releases/download/{tag}/{asset_name}"
    for attempt in range(6):
        try:
            http_download(url, dl)
            if sha256_file(dl) == sha:
                break
        except Exception as e:
            print("download retry:", e)
        time.sleep(5)
    else:
        sys.exit("GitHub APK verification failed")
    print("GitHub APK OK:", sha)

    st, latest = gh_json("GET", f"https://api.github.com/repos/{dist}/releases/latest")
    if st != 200 or latest.get("tag_name") != tag:
        sys.exit(f"Latest release mismatch: {latest.get('tag_name')}")

    pages_index = None
    for attempt in range(45):
        try:
            u = f"https://ja11foreve.github.io/pachka-sigaret/fdroid/repo/index-v1.json?x={int(time.time())}"
            with urllib.request.urlopen(u, timeout=30) as r:
                d = json.loads(r.read().decode("utf-8"))
            p = d["packages"]["app.breath"][0]
            if p["versionName"] == version_name and p["versionCode"] == int(version_code):
                pages_index = p
                break
        except Exception:
            pass
        if attempt == 5:
            gh_json("POST", f"https://api.github.com/repos/{dist}/pages/builds", {})
        time.sleep(8)
    if not pages_index:
        sys.exit("Pages F-Droid index did not update in time")
    fd_dl = Path(f"/tmp/opencode/dl-fdroid-{tag}.apk")
    http_download(f"https://ja11foreve.github.io/pachka-sigaret/fdroid/repo/{asset_name}?x={int(time.time())}", fd_dl)
    if sha256_file(fd_dl) != sha:
        sys.exit("F-Droid repo APK sha mismatch")
    with urllib.request.urlopen(f"https://ja11foreve.github.io/pachka-sigaret/fdroid/?x={int(time.time())}", timeout=30) as r:
        landing_live = r.read().decode("utf-8", "replace")
    if f"версия {version_name}" not in landing_live:
        sys.exit("Landing version not updated")
    print("Pages index/APK/landing OK")

    # record notes (ignored by git)
    notes = ROOT / "NOTES.md"
    if notes.exists():
        entry = (f"\n- **Релиз {version_name} выпущен ({time.strftime('%d.%m.%Y, %H:%M')}):** "
                 f"скрипт `tools/release.py`; коммит `{short_sha}`, тег `{tag}`; GitHub release v{version_name} "
                 f"id {rid}: https://github.com/{dist}/releases/tag/{tag}; asset {asset_name} {size} байт, "
                 f"SHA-256 `{sha}`, badging {version_code}/{version_name}; AAB {aab.stat().st_size}; "
                 f"README dist `{res.get('commit', {}).get('sha', '')[:7]}`; F-Droid repo {version_name}/{version_code}; "
                 f"Pages commit `{pages_sha}` (index/APK/landing проверены); GitLab note {note_id}; "
                 f"yml {version_name}/{version_code}/{tag}.\n")
        notes.write_text(notes.read_text(encoding="utf-8") + entry, encoding="utf-8")

    result = {"versionName": version_name, "versionCode": int(version_code), "tag": tag,
              "commit": short_sha, "release_id": rid, "asset": asset_name, "size": size,
              "sha256": sha, "pages_commit": pages_sha, "gitlab_note": note_id,
              "notes_at": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime())}
    (ROOT / "store" / f"release_result_{tag}.json").write_text(
        json.dumps(result, ensure_ascii=False, indent=2), encoding="utf-8")
    print("=== DONE ===")
    print(json.dumps(result, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
