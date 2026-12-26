"""Checks a signed release before it ships. The release workflow and a local run use the same command:

    python scripts/check_release.py <tag> <certificate SHA-256> <apk> <aab>

It fails when the tag is not v<versionName>, when the APK or the bundle is not signed by exactly that certificate,
when a 64-bit native library cannot load on a device with 16 KB pages, or when the draft or settings format it writes
has no file in fixtures/released, which later versions are tested against.
"""

import json
import os
import pathlib
import re
import shutil
import struct
import subprocess
import sys
import zipfile

PAGE = 16 * 1024
PT_LOAD = 1
ROOT = pathlib.Path(__file__).parent.parent
BUILD_FILE = ROOT / "androidApp" / "build.gradle.kts"
SHARED = ROOT / "shared" / "src"
CODE = SHARED / "commonMain" / "kotlin" / "moe" / "nikableh" / "censorka"
RELEASED = SHARED / "commonTest" / "fixtures" / "released"
FORMATS = {
    "draft": CODE / "data" / "draft" / "DraftCodec.kt",
    "settings": CODE / "domain" / "settings" / "Settings.kt",
}


def run(*command):
    done = subprocess.run(command, capture_output=True, text=True)
    if done.returncode != 0:
        sys.exit(f"{command[0]} failed:\n{done.stdout}{done.stderr}")
    return done.stdout


def build_tool(name):
    root = pathlib.Path(os.environ["ANDROID_HOME"]) / "build-tools"
    newest = max(root.iterdir(), key=lambda p: [int(n) for n in re.findall(r"\d+", p.name)])
    return shutil.which(name, path=str(newest)) or sys.exit(f"No {name} in {newest}")


def plain(fingerprint):
    return re.sub(r"^\s*SHA256:|[\s:]", "", fingerprint, flags=re.I).lower()


def misaligned(archive):
    """64-bit libraries with a LOAD segment aligned to less than 16 KB."""
    found = []
    with zipfile.ZipFile(archive) as files:
        for name in files.namelist():
            if not re.search(r"lib/(arm64-v8a|x86_64)/[^/]+\.so$", name):
                continue
            data = files.read(name)
            table = struct.unpack_from("<Q", data, 32)[0]
            size, count = struct.unpack_from("<HH", data, 54)
            for start in range(table, table + size * count, size):
                kind = struct.unpack_from("<I", data, start)[0]
                align = struct.unpack_from("<Q", data, start + 48)[0]
                if kind == PT_LOAD and align < PAGE:
                    found.append(name)
                    break
    return found


def unfrozen():
    """Formats this release writes that fixtures/released has no file of."""
    problems = []
    for name, source in FORMATS.items():
        version = int(re.search(r"const val FORMAT_VERSION: Int = (\d+)", source.read_text("utf-8")).group(1))
        file = RELEASED / f"{name}-{version}.json"
        if not file.exists():
            problems.append(f"{file.relative_to(ROOT)} is missing, see docs/releasing.md")
        elif json.loads(file.read_text("utf-8"))["formatVersion"] != version:
            problems.append(f"{file.relative_to(ROOT)} is not of version {version}")
    return problems


def main(tag, certificate, apk, bundle):
    problems = unfrozen()

    version = re.search(r'^\s*versionName = "(.+)"$', BUILD_FILE.read_text("utf-8"), re.M).group(1)
    if tag != f"v{version}":
        problems.append(f"Tag {tag} does not match versionName {version}")

    expected = plain(certificate)
    if not re.fullmatch(r"[0-9a-f]{64}", expected):
        problems.append("The expected certificate is not a SHA-256 fingerprint")
    signers = {
        apk: re.findall(r"certificate SHA-256 digest: (\w+)", run(build_tool("apksigner"), "verify", "--print-certs", apk)),
        bundle: re.findall(r"SHA256: ([0-9A-F:]+)", run("keytool", "-J-Duser.language=en", "-printcert", "-jarfile", bundle)),
    }
    for file, digests in signers.items():
        if {plain(d) for d in digests} != {expected}:
            problems.append(f"{file} is not signed by the production key, found {digests or 'no signature'}")

    run(build_tool("zipalign"), "-c", "-P", "16", "4", apk)
    for file in (apk, bundle):
        for library in misaligned(file):
            problems.append(f"{library} in {file} is not aligned to 16 KB pages")

    if problems:
        sys.exit("\n".join(problems))
    print(f"Censorka {version} is ready to release")


if __name__ == "__main__":
    if len(sys.argv) != 5:
        sys.exit(__doc__)
    main(*sys.argv[1:])
