"""Build Stockfish for Android with the NDK: one UCI executable per ABI, named libstockfish.so.

Usage:
    uv run --no-project python -I build_stockfish.py [--out DIR] [--abi ABI ...] [--jobs N] [--clean]

Downloads the source of the pinned Stockfish release and the NNUE network it needs into the cache
`stockfish-build/`, checks both, and compiles with the NDK's clang++ directly (no `make` needed).
The result is `<out>/<abi>/libstockfish.so`: a normal executable that talks UCI on stdin/stdout,
with the network embedded. It is named like a library because Android only unpacks `lib*.so` files
into the app's nativeLibraryDir, and that is the only place an app is allowed to run a program from.

The NDK is taken from ANDROID_NDK_HOME, else the highest version under ANDROID_HOME/ndk, else the
highest version under the default SDK location. Work that is already done is skipped; `--clean`
empties the cache first.

Stockfish is GPLv3: an app that ships these binaries has to offer the matching source code.
"""

import argparse
import concurrent.futures
import filecmp
import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
import tarfile
import time
import urllib.request
from pathlib import Path

# The pinned release. To move to another one, change the tag and the hash of its source archive
# (the script prints the hash it got when the check fails). The network name is read from the
# source, so it follows automatically.
STOCKFISH_TAG = "sf_19"
SOURCE_URL = f"https://github.com/official-stockfish/Stockfish/archive/refs/tags/{STOCKFISH_TAG}.tar.gz"
SOURCE_SHA256 = "519b653d0d1ffb96531d982ccbe5c6a19425e8388e0e3c2f70f34b424ab32d76"

# Where Stockfish's own scripts/net.sh gets the networks, in the same order.
NET_URLS = (
    "https://tests.stockfishchess.org/api/nn/{name}",
    "https://github.com/official-stockfish/networks/raw/master/{name}",
)

MIN_API = 26  # Android 8.0, the app's minSdk
MIN_NDK = 27  # Stockfish's Makefile: "To cross-compile for Android, use NDK version r27c or later"

# Per ABI: the clang target, the Stockfish ARCH it corresponds to, and the flags the Stockfish
# Makefile adds for that ARCH (sections 3.5 "prefetch and popcount" and 3.6 "SIMD architectures").
# x86-64-sse41-popcnt needs nothing beyond what Android's x86_64 ABI guarantees (SSE4.2, POPCNT).
ABIS = {
    "arm64-v8a": {
        "target": "aarch64-linux-android",
        "arch": "armv8",
        "flags": ["-DUSE_POPCNT", "-DUSE_NEON=8"],
    },
    "x86_64": {
        "target": "x86_64-linux-android",
        "arch": "x86-64-sse41-popcnt",
        "flags": [
            "-msse", "-msse3", "-mpopcnt", "-DUSE_POPCNT", "-DUSE_SSE41", "-msse4.1",
            "-DUSE_SSSE3", "-mssse3", "-DUSE_SSE2", "-msse2",
        ],
    },
}

ROOT = Path(__file__).resolve().parent
CACHE = ROOT / "stockfish-build"
DOWNLOADS = CACHE / "downloads"
SOURCE = CACHE / "src"
OBJ = CACHE / "obj"
DEFAULT_OUT = ROOT / "app" / "src" / "main" / "jniLibs"
BINARY_NAME = "libstockfish.so"


def compile_flags(abi: str) -> list[str]:
    """CXXFLAGS of `make build COMP=ndk ARCH=<arch>` in the Stockfish Makefile, with one change:
    the target is API 26 (the Makefile's compiler name hardcodes API 29)."""
    cfg = ABIS[abi]
    return [
        f"--target={cfg['target']}{MIN_API}",
        "-Wall", "-Wcast-qual", "-fno-exceptions", "-std=c++17",  # 3.1 base flags
        "-stdlib=libc++",                                         # 3.1 COMP=ndk
        "-DNDEBUG",                                               # 3.2.1 debug=no
        "-O3", "-funroll-loops",                                  # 3.3 optimize=yes
        "-DIS_64BIT",                                             # 3.4 bits=64
        *cfg["flags"],                                            # 3.5, 3.6
        f"-DARCH={cfg['arch']}",                                  # 3.8.2
        "-flto=full",                                             # 3.9 link time optimization
        "-fPIE",                                                  # 3.10 Android needs PIE
        "-Xclang", "-mllvm", "-Xclang", "-inline-threshold=500",  # 3.11 inline settings
    ]


def link_flags(abi: str) -> list[str]:
    """LDFLAGS of the same Makefile configuration (static libc++, lld, the compile flags again
    for the LTO code generation, PIE), plus 16 KB page alignment, which Android 15+ devices with
    16 KB pages require. NDK r28 and later align that way by default; this makes it explicit."""
    return [
        "-static-libstdc++", "-fuse-ld=lld", *compile_flags(abi), "-fPIE", "-pie",
        "-Wl,-z,max-page-size=16384",
    ]


def sha256_of(path: Path) -> str:
    with open(path, "rb") as fh:
        return hashlib.file_digest(fh, "sha256").hexdigest()


def size_mb(path: Path) -> str:
    return f"{path.stat().st_size / 1_000_000:,.1f} MB"


def download(url: str, dest: Path) -> None:
    """Download to `dest` (which the caller then checks), without leaving a partial file behind."""
    part = dest.with_name(dest.name + ".part")
    request = urllib.request.Request(url, headers={"User-Agent": "build_stockfish.py"})
    try:
        with urllib.request.urlopen(request, timeout=60) as response, open(part, "wb") as fh:
            shutil.copyfileobj(response, fh, 1 << 20)
        os.replace(part, dest)
    finally:
        part.unlink(missing_ok=True)


def fetch_source() -> Path:
    """Download the release's source archive, check its pinned SHA-256 and unpack it.
    Returns Stockfish's `src` directory."""
    archive = DOWNLOADS / f"Stockfish-{STOCKFISH_TAG}.tar.gz"
    if not (archive.is_file() and sha256_of(archive) == SOURCE_SHA256):
        print(f"Downloading {SOURCE_URL}")
        try:
            download(SOURCE_URL, archive)
        except OSError as error:
            sys.exit(f"Could not download the Stockfish source: {error}")
        actual = sha256_of(archive)
        if actual != SOURCE_SHA256:
            archive.unlink()
            sys.exit(
                f"The source archive's SHA-256 is {actual},\nbut this script expects {SOURCE_SHA256}.\n"
                "Nothing was built. If GitHub changed how it packs archives, compare the contents with "
                f"the {STOCKFISH_TAG} tag before updating SOURCE_SHA256."
            )

    marker = SOURCE / ".extracted"
    src = SOURCE / f"Stockfish-{STOCKFISH_TAG}" / "src"
    if not (marker.is_file() and marker.read_text() == SOURCE_SHA256 and (src / "Makefile").is_file()):
        print(f"Unpacking {archive.name}")
        shutil.rmtree(SOURCE, ignore_errors=True)
        SOURCE.mkdir(parents=True)
        with tarfile.open(archive) as tar:
            tar.extractall(SOURCE, filter="data")
        if not (src / "Makefile").is_file():
            sys.exit(f"{archive.name} doesn't contain Stockfish-{STOCKFISH_TAG}/src/Makefile")
        marker.write_text(SOURCE_SHA256)
    return src


def net_is_valid(path: Path) -> bool:
    """Stockfish's own check: the file is called nn-<first 12 hex digits of its SHA-256>.nnue."""
    return path.is_file() and path.name == f"nn-{sha256_of(path)[:12]}.nnue"


def fetch_nets(src: Path) -> list[str]:
    """Download the network(s) named in evaluate.h and put them next to the sources, where the
    compiler picks them up to embed them in the binary (as `make net` does)."""
    names = re.findall(
        r'^\s*#define\s+EvalFileDefaultName\w*\s+"(nn-[0-9a-f]{12}\.nnue)"',
        (src / "evaluate.h").read_text(encoding="utf-8"),
        re.MULTILINE,
    )
    if not names:
        sys.exit("No network name (EvalFileDefaultName) found in evaluate.h")

    for name in names:
        cached = DOWNLOADS / name
        if not net_is_valid(cached):
            for template in NET_URLS:
                url = template.format(name=name)
                print(f"Downloading {url}")
                try:
                    download(url, cached)
                except OSError as error:
                    print(f"  failed: {error}")
                    continue
                if net_is_valid(cached):
                    break
                print("  the downloaded file doesn't match its name, removed")
                cached.unlink()
            else:
                sys.exit(f"Could not download {name}")
            print(f"  {name}: {size_mb(cached)}, SHA-256 matches its name")

        in_src = src / name
        if not (in_src.is_file() and filecmp.cmp(cached, in_src, shallow=False)):
            in_src.unlink(missing_ok=True)
            try:
                os.link(cached, in_src)  # no second copy on disk
            except OSError:
                shutil.copyfile(cached, in_src)
    return names


def source_files(src: Path) -> list[str]:
    """The SRCS list from the Stockfish Makefile."""
    makefile = (src / "Makefile").read_text(encoding="utf-8").replace("\\\n", " ")
    match = re.search(r"^SRCS\s*=\s*(.+)$", makefile, re.MULTILINE)
    if not match:
        sys.exit("No SRCS list found in the Stockfish Makefile")
    return match.group(1).split()


def version_key(name: str) -> tuple[int, ...]:
    return tuple(int(part) for part in re.findall(r"\d+", name))


def find_ndk() -> tuple[Path, str]:
    """Returns the directory with the NDK's clang++ and llvm-strip, and the NDK's version."""
    if os.environ.get("ANDROID_NDK_HOME"):
        ndk = Path(os.environ["ANDROID_NDK_HOME"])
    else:
        if os.environ.get("ANDROID_HOME"):
            sdk = Path(os.environ["ANDROID_HOME"])
        elif os.name == "nt":
            sdk = Path(os.environ.get("LOCALAPPDATA", Path.home() / "AppData" / "Local")) / "Android" / "Sdk"
        elif sys.platform == "darwin":
            sdk = Path.home() / "Library" / "Android" / "sdk"
        else:
            sdk = Path.home() / "Android" / "Sdk"
        installed = [d for d in (sdk / "ndk").glob("*") if (d / "source.properties").is_file()]
        if not installed:
            sys.exit(f"No NDK found under {sdk / 'ndk'}. Install one, or set ANDROID_NDK_HOME.")
        ndk = max(installed, key=lambda d: version_key(d.name))

    properties = ndk / "source.properties"
    revision = re.search(r"^Pkg\.Revision\s*=\s*(\S+)", properties.read_text(), re.MULTILINE) if properties.is_file() else None
    if not revision:
        sys.exit(f"{ndk} is not an NDK (no source.properties with Pkg.Revision)")
    if version_key(revision.group(1))[0] < MIN_NDK:
        sys.exit(f"NDK {revision.group(1)} at {ndk} is too old: Stockfish needs r{MIN_NDK} or later")

    exe = ".exe" if os.name == "nt" else ""
    for bin_dir in (ndk / "toolchains" / "llvm" / "prebuilt").glob("*/bin"):
        if (bin_dir / f"clang++{exe}").is_file() and (bin_dir / f"llvm-strip{exe}").is_file():
            return bin_dir, revision.group(1)
    sys.exit(f"No clang++ found under {ndk / 'toolchains' / 'llvm' / 'prebuilt'}")


def run(command: list[str], cwd: Path) -> None:
    result = subprocess.run(command, cwd=cwd, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    if result.returncode != 0:
        raise RuntimeError(f"{subprocess.list2cmdline(command)}\n{result.stdout}")
    if result.stdout.strip():
        print(result.stdout.rstrip())


def run_all(pool: concurrent.futures.Executor, jobs: list[tuple]) -> None:
    """Run `fn(*args)` for every (fn, *args) job in the pool; stop at the first failure."""
    futures = [pool.submit(*job) for job in jobs]
    try:
        for future in concurrent.futures.as_completed(futures):
            future.result()
    except RuntimeError as error:
        for future in futures:
            future.cancel()
        sys.exit(f"Build failed:\n{error}")


def compile_one(clang: Path, flags: list[str], src: Path, source: str, obj: Path) -> None:
    # Run inside Stockfish's src directory with relative paths, the way its Makefile does:
    # the embedded network is found relative to the working directory.
    part = obj.with_name(obj.name + ".part")
    run([str(clang), *flags, "-c", "-o", str(part), source], cwd=src)
    os.replace(part, obj)


def link_one(bin_dir: Path, flags: list[str], src: Path, objects: list[Path], binary: Path) -> None:
    exe = ".exe" if os.name == "nt" else ""
    unstripped = binary.with_name("stockfish")
    part = binary.with_name(binary.name + ".part")
    # Also run in src: with LTO the network is embedded during the link.
    run([str(bin_dir / f"clang++{exe}"), "-o", str(unstripped), *map(str, objects), *flags], cwd=src)
    run([str(bin_dir / f"llvm-strip{exe}"), "-o", str(part), str(unstripped)], cwd=src)
    os.replace(part, binary)


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    parser.add_argument("--out", type=Path, default=DEFAULT_OUT,
                        help="output directory; gets <abi>/libstockfish.so (default: app/src/main/jniLibs)")
    parser.add_argument("--abi", nargs="+", choices=list(ABIS), default=list(ABIS), metavar="ABI",
                        help=f"ABIs to build (default: {' '.join(ABIS)})")
    parser.add_argument("--jobs", type=int, default=min(8, os.cpu_count() or 1), metavar="N",
                        help="compiler processes to run at once (default: %(default)s)")
    parser.add_argument("--clean", action="store_true",
                        help="delete the cached downloads, sources and object files first")
    args = parser.parse_args()
    abis = list(dict.fromkeys(args.abi))
    started = time.time()

    if args.clean:
        for directory in (DOWNLOADS, SOURCE, OBJ):
            shutil.rmtree(directory, ignore_errors=True)
    DOWNLOADS.mkdir(parents=True, exist_ok=True)

    bin_dir, ndk_revision = find_ndk()
    print(f"NDK {ndk_revision}: {bin_dir}")
    src = fetch_source()
    nets = fetch_nets(src)
    sources = source_files(src)
    print(f"Stockfish {STOCKFISH_TAG}: {len(sources)} source files, network {' '.join(nets)}")

    # An ABI's object directory is reused only if everything that goes into it is unchanged.
    exe = ".exe" if os.name == "nt" else ""
    compile_jobs, link_jobs = [], []
    for abi in abis:
        fingerprint = json.dumps({
            "stockfish": STOCKFISH_TAG, "source_sha256": SOURCE_SHA256, "nets": nets, "ndk": ndk_revision,
            "sources": sources, "compile": compile_flags(abi), "link": link_flags(abi),
        }, indent=1)
        obj_dir = OBJ / abi
        stamp = obj_dir / "fingerprint.json"
        if not (stamp.is_file() and stamp.read_text() == fingerprint):
            shutil.rmtree(obj_dir, ignore_errors=True)
            obj_dir.mkdir(parents=True)
            stamp.write_text(fingerprint)
        if (obj_dir / BINARY_NAME).is_file():
            print(f"{abi}: already built")
            continue
        objects = [obj_dir / f"{Path(source).stem}.o" for source in sources]
        if len(set(objects)) != len(objects):
            sys.exit("Two Stockfish source files have the same name")
        missing = [(source, obj) for source, obj in zip(sources, objects) if not obj.is_file()]
        print(f"{abi}: compiling {len(missing)} of {len(sources)} files")
        compile_jobs += [(compile_one, bin_dir / f"clang++{exe}", compile_flags(abi), src, source, obj)
                         for source, obj in missing]
        link_jobs.append((link_one, bin_dir, link_flags(abi), src, objects, obj_dir / BINARY_NAME))

    if link_jobs:
        with concurrent.futures.ThreadPoolExecutor(max_workers=max(1, args.jobs)) as pool:
            run_all(pool, compile_jobs)
            print("Linking with link-time optimization (the slow step) ...")
            run_all(pool, link_jobs)

    for abi in abis:
        built = OBJ / abi / BINARY_NAME
        target = args.out / abi / BINARY_NAME
        if not (target.is_file() and filecmp.cmp(built, target, shallow=False)):
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(built, target)
        print(f"{target}: {target.stat().st_size:,} bytes ({size_mb(target)}), SHA-256 {sha256_of(target)}")
    print(f"Done in {time.time() - started:.0f}s")


if __name__ == "__main__":
    main()
