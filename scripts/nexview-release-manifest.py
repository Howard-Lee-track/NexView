"""Sign a NexView GitHub Releases manifest using a local Windows DPAPI key."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile

import win32crypt
from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PrivateKey

PLATFORMS = {"windows-x64": ("nexview-win-x64", "exe"),
             "android-arm64": ("nexview-android-arm64", "apk")}
MAX_PATCH_BASE = 64 * 1024 * 1024
KEY_PATH = Path(os.environ["LOCALAPPDATA"]) / "NexViewReleaseSigning" / "ed25519.dpapi"


def signing_key(create=False):
    if create and not KEY_PATH.exists():
        KEY_PATH.parent.mkdir(parents=True, exist_ok=True)
        sealed = win32crypt.CryptProtectData(
            Ed25519PrivateKey.generate().private_bytes_raw(), "NexView update signing", None, None, None, 1)
        with KEY_PATH.open("xb") as output:
            output.write(sealed)
    if not KEY_PATH.is_file():
        raise SystemExit("Update signing key is absent. Run with --init-key.")
    _, raw = win32crypt.CryptUnprotectData(KEY_PATH.read_bytes(), None, None, None, 1)
    return Ed25519PrivateKey.from_private_bytes(raw)


def checksum(path):
    with path.open("rb") as contents:
        return hashlib.file_digest(contents, "sha256").hexdigest()


def patch_metadata(old, new, base_version):
    if max(old.stat().st_size, new.stat().st_size) > MAX_PATCH_BASE:
        return None
    executable = shutil.which("zstd")
    if not executable:
        raise SystemExit("zstd is required when generating a release from a previous version.")
    filename = new.name + ".from-" + base_version + ".zst"
    with tempfile.TemporaryDirectory(prefix="nexview-patch-", dir=new.parent) as tmp:
        patch = Path(tmp) / filename
        restored = Path(tmp) / new.name
        subprocess.run([executable, "-q", "-9", f"--patch-from={old}", str(new), "-o", str(patch)], check=True)
        if patch.stat().st_size >= new.stat().st_size:
            return None
        subprocess.run([executable, "-q", "-d", f"--patch-from={old}", str(patch), "-o", str(restored)], check=True)
        if checksum(restored) != checksum(new):
            raise ValueError(f"Patch reconstruction failed for {new.name}")
        metadata = {"base_version": base_version, "base_size": old.stat().st_size,
                    "base_sha256": checksum(old), "filename": filename,
                    "size": patch.stat().st_size, "sha256": checksum(patch)}
        os.replace(patch, new.parent / filename)
        return metadata


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--init-key", action="store_true", help="Create the local key if absent and print the public key.")
    parser.add_argument("--public-key", action="store_true", help="Print the public key.")
    parser.add_argument("--repository")
    parser.add_argument("--release", type=Path)
    parser.add_argument("--version")
    parser.add_argument("--android-build", type=int)
    parser.add_argument("--previous", type=Path)
    parser.add_argument("--previous-version")
    parser.add_argument("--notes", type=Path)
    args = parser.parse_args()
    key = signing_key(create=args.init_key)
    if args.init_key or args.public_key:
        print(key.public_key().public_bytes_raw().hex())
        return
    version_pattern = r"[0-9]+\.[0-9]+\.[0-9]+"
    if (not re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9-]*/[A-Za-z0-9_.-]+", args.repository or "")
            or not re.fullmatch(version_pattern, args.version or "")
            or not args.release or not args.android_build or args.android_build < 1):
        parser.error("Release generation requires a GitHub repository, release directory, version and Android build number.")
    if bool(args.previous) != bool(args.previous_version) or (args.previous_version and
            (not re.fullmatch(version_pattern, args.previous_version)
             or tuple(map(int, args.previous_version.split("."))) >= tuple(map(int, args.version.split("."))))):
        parser.error("Supply an older --previous-version and its --previous directory together.")
    notes = args.notes.read_text(encoding="utf-8") if args.notes else ""
    if len(notes.encode("utf-8")) > 16 * 1024:
        parser.error("Release notes exceed 16 KiB.")
    downloads = {}
    for platform, (product, extension) in PLATFORMS.items():
        name = f"{product}-v{args.version}.{extension}"
        path = (args.release / name).resolve(strict=True)
        payload = {"schema": 1, "version": args.version, "platform": platform,
                   "filename": name, "size": path.stat().st_size, "sha256": checksum(path),
                   "url": f"https://github.com/{args.repository}/releases/download/v{args.version}/{name}",
                   "notes": notes}
        if platform == "android-arm64":
            payload["version_code"] = args.android_build
        if args.previous:
            previous = (args.previous / f"{product}-v{args.previous_version}.{extension}").resolve(strict=True)
            if delta := patch_metadata(previous, path, args.previous_version):
                payload["delta"] = delta
        wire = json.dumps(payload, separators=(",", ":"), ensure_ascii=False)
        downloads[platform] = {"update": {"payload": wire, "signature": key.sign(wire.encode("utf-8")).hex()}}
    target = args.release / "nexview-update.json"
    with tempfile.NamedTemporaryFile(mode="w", newline="\n", encoding="utf-8",
                                     dir=args.release, delete=False) as output:
        json.dump({"downloads": downloads}, output, ensure_ascii=False, separators=(",", ":"))
        output.write("\n")
        temporary = Path(output.name)
    os.replace(temporary, target)
    print(target)


if __name__ == "__main__":
    main()
