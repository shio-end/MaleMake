"""Sign the release APK locally. Stdout contains only public workflow inputs."""
import argparse
import base64
import hashlib
import json
from pathlib import Path
import shutil
import subprocess
from tempfile import TemporaryDirectory
from zipfile import ZipFile

import apksigcopier

REPO = "shio-end/MaleMake"
CERT = "9269d8043bea2773fe45baf23d38f5e9a28346d131f7844f5287f407d6ef8bb2"


def digest(path):
    with path.open("rb") as src:
        return hashlib.file_digest(src, "sha256").hexdigest()


def require(ok, message):
    if not ok:
        raise SystemExit(message)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("run_id", type=int)
    parser.add_argument("archive", type=Path)
    parser.add_argument("keys", type=Path, help="Private directory with release.p12 and password")
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    api = f"repos/{REPO}/actions/runs/{args.run_id}"
    run = json.loads(subprocess.check_output(["gh", "api", api]))
    head = subprocess.check_output(["git", "rev-parse", "HEAD"], text=True).strip()
    require(run["head_sha"] == head and run["head_branch"] == "main" and
            run["head_repository"]["full_name"] == REPO and run["conclusion"] == "success"
            and run["path"] == ".github/workflows/android.yml", "Expected successful main build at HEAD")
    artifacts = json.loads(subprocess.check_output(["gh", "api", api + "/artifacts"]))["artifacts"]
    release, = [a for a in artifacts if a["name"] == "MaleMake-release" and not a["expired"]]
    require(release["digest"] == "sha256:" + digest(args.archive), "Build artifact mismatch")
    with TemporaryDirectory() as tmp:
        unsigned = Path(tmp) / "unsigned.apk"
        signed = Path(tmp) / "signed.apk"
        with ZipFile(args.archive) as archive, archive.open("app-release-unsigned.apk") as src:
            with unsigned.open("wb") as out:
                shutil.copyfileobj(src, out)
        package = subprocess.check_output(["aapt", "dump", "badging", unsigned], text=True)
        require(package.startswith("package: name='com.shio.malemake'"), "Unexpected package")
        subprocess.run(["apksigner", "sign", "--alignment-preserved", "true",
                        "--v1-signing-enabled", "false", "--v4-signing-enabled", "false",
                        "--ks", args.keys / "release.p12", "--ks-pass", "file:" + str(args.keys / "password"),
                        "--out", signed, unsigned], check=True)
        info = subprocess.check_output(["apksigner", "verify", "--print-certs", signed], text=True)
        require("Signer #1 certificate SHA-256 digest: " + CERT in info.splitlines(), "Unexpected signer")
        apksigcopier.do_extract(str(signed), tmp)
        apksigcopier.do_patch(tmp, str(unsigned), str(args.output))
        sha = digest(signed)
        require(sha == digest(args.output), "Published file would differ from signed file")
        print(json.dumps(dict(run_id=str(args.run_id), sha256=sha,
                              offset=(Path(tmp) / "APKSigningBlockOffset").read_text().strip(),
                              signature=base64.b64encode((Path(tmp) / "APKSigningBlock").read_bytes()).decode())))


if __name__ == "__main__":
    main()
