#!/usr/bin/env python3
"""ROUND 4: fast parallel search for official Fixture B bytes by SHA-256."""
import os, sys, hashlib, zipfile
from concurrent.futures import ProcessPoolExecutor

TARGETS = {
    "1eba41cd3a88dfdadcdef45d6e63b54ccdddd5d94770da2bb57034c608a2d809": "official Fixture B JSON",
    "83dc4ff8f2b1607b425a4a24dacafe3f1bce9443200e95d93e462ab7253e848c": "official Fixture B sidecar",
    "67e80585da09a0c5d24b35f8fef753a77c146adee5c12f33731f5f3f8ff8a101": "rusted_iron PNG (exact)",
    "adbd4804cf8409d33fcc47d83558dcea38f65f7fa78ab66f46f6922599ab32b7": "studio GLB",
    "7431540d4b7b0b786cc1138899c3d8aef5f091e44dc9a9d0a0a00511d257e00f": "CLI GLB",
    "3587dccbc6a0b430c93f6233f7d0aa2f0b6c36d3abe3e219c4fc6cd11e8f4f33": "Fixture A (legacy)",
}
# skip dirs that cannot contain fixtures (build artifacts are huge in count but let's include them anyway; skip git objects dirs to save time? No - round 3 searched git objects too. But new repo has only 18 tracked files.)
SKIP_DIRS = {"/home/z/my-project/shader_cache", "/proc", "/sys", "/dev", "/run"}

def hash_file(path):
    try:
        with open(path, "rb") as f:
            data = f.read()
        return path, hashlib.sha256(data).hexdigest()
    except Exception:
        return path, None

def main():
    files = []
    for root in ("/home/z", "/tmp"):
        for dirpath, dirnames, filenames in os.walk(root):
            if dirpath in SKIP_DIRS:
                dirnames[:] = []
                continue
            for fn in filenames:
                p = os.path.join(dirpath, fn)
                try:
                    st = os.stat(p, follow_symlinks=False)
                except OSError:
                    continue
                if os.path.islink(p) or not os.path.isfile(p):
                    continue
                # fixtures are small; skip files > 20 MB for speed but still note zips separately
                if st.st_size > 20 * 1024 * 1024:
                    continue
                files.append(p)
    print(f"scanning {len(files)} files under 20MB in /home/z and /tmp ...", flush=True)
    hits = 0
    with ProcessPoolExecutor(max_workers=8) as ex:
        for path, h in ex.map(hash_file, files, chunksize=200):
            if h and h in TARGETS:
                print(f"MATCH {TARGETS[h]}: {path}", flush=True)
                hits += 1
    print(f"direct-file hits: {hits}")
    # zip members
    zips = [f for f in files if f.endswith(".zip")]
    print(f"scanning {len(zips)} zip files ...", flush=True)
    zhits = 0
    for z in zips:
        try:
            with zipfile.ZipFile(z) as zf:
                for info in zf.infolist():
                    if info.is_dir():
                        continue
                    try:
                        data = zf.read(info)
                    except Exception:
                        continue
                    h = hashlib.sha256(data).hexdigest()
                    if h in TARGETS:
                        print(f"MATCH {TARGETS[h]}: {z} :: {info.filename}", flush=True)
                        zhits += 1
        except Exception:
            pass
    print(f"zip-member hits: {zhits}")

if __name__ == "__main__":
    main()
