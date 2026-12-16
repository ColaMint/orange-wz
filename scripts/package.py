#!/usr/bin/env python3
"""Bundle one encrypted JAR with platform-specific, checksum-verified Java runtimes."""

import argparse
import hashlib
import json
import os
from pathlib import Path, PurePosixPath
import shutil
import stat
import subprocess
import sys
import tarfile
import tempfile
from urllib.parse import unquote, urlparse
import zipfile

ROOT = Path(__file__).resolve().parent.parent
MANIFEST = Path(__file__).with_name("runtimes.json")
TARGETS = {"windows": "windows-x64", "mac": "macos-aarch64"}


def checksum(path):
    digest = hashlib.sha256()
    with path.open("rb") as source:
        for block in iter(lambda: source.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()


def cached_runtime(asset, cache):
    name = Path(unquote(urlparse(asset["url"]).path)).name
    archive = cache / (asset["sha256"][:16] + "-" + name)
    cache.mkdir(parents=True, exist_ok=True)
    if archive.is_file() and checksum(archive) == asset["sha256"]:
        print("使用 JRE 缓存: " + str(archive), flush=True)
        return archive
    print("下载 JRE: " + name, flush=True)
    temporary = None
    try:
        with tempfile.NamedTemporaryFile(dir=cache, suffix=".download", delete=False) as target:
            temporary = Path(target.name)
        subprocess.run([
            "curl", "--fail", "--location", "--show-error", "--silent",
            "--retry", "3", "--connect-timeout", "20", "--max-time", "600",
            "--user-agent", "OrzRepacker-packager/1.0", "--output", str(temporary), asset["url"],
        ], check=True)
        if checksum(temporary) != asset["sha256"]:
            raise RuntimeError("JRE SHA-256 校验失败: " + name)
        temporary.replace(archive)
        return archive
    finally:
        if temporary is not None:
            temporary.unlink(missing_ok=True)


def safe_path(directory, name):
    # Check both separators so a Windows-style archive cannot escape on a Unix build host.
    path = PurePosixPath(name.replace("\\", "/"))
    if path.is_absolute() or ".." in path.parts or (path.parts and ":" in path.parts[0]):
        raise RuntimeError("不安全的归档路径: " + name)
    target = directory.joinpath(*path.parts)
    if os.path.commonpath([directory.resolve(), target.resolve()]) != str(directory.resolve()):
        raise RuntimeError("归档路径超出解压目录: " + name)
    return target


def extract_runtime(archive, directory, target):
    if target == "windows-x64":
        with zipfile.ZipFile(archive) as bundle:
            for entry in bundle.infolist():
                path = safe_path(directory, entry.filename)
                if stat.S_ISLNK(entry.external_attr >> 16):
                    raise RuntimeError("Windows JRE 归档不应包含符号链接")
                if entry.is_dir():
                    path.mkdir(parents=True, exist_ok=True)
                else:
                    path.parent.mkdir(parents=True, exist_ok=True)
                    with bundle.open(entry) as source, path.open("wb") as output:
                        shutil.copyfileobj(source, output)
    else:
        with tarfile.open(archive, "r:gz") as bundle:
            for entry in bundle:
                path = safe_path(directory, entry.name)
                if entry.issym():
                    link = path.parent / entry.linkname
                    if os.path.commonpath([directory.resolve(), link.resolve()]) != str(directory.resolve()):
                        raise RuntimeError("JRE 符号链接超出解压目录")
                elif entry.islnk():
                    safe_path(directory, entry.linkname)
                elif not (entry.isfile() or entry.isdir()):
                    raise RuntimeError("JRE 归档包含不支持的条目: " + entry.name)
                bundle.extract(entry, directory)
    executable = "java.exe" if target == "windows-x64" else "java"
    homes = [path.parent.parent for path in directory.rglob("bin/" + executable)]
    if len(homes) != 1 or not (homes[0] / "release").is_file():
        raise RuntimeError("无法找到唯一的 JRE Home: " + target)
    return homes[0]


def validate_jar(jar):
    if not jar.is_file():
        raise RuntimeError("找不到加密 JAR，请先执行 make build: " + str(jar))
    with zipfile.ZipFile(jar) as bundle:
        manifest = bundle.read("META-INF/MANIFEST.MF").decode("utf-8")
        if "Premain-Class: net.roseboy.classfinal.CoreAgent" not in manifest:
            raise RuntimeError("指定的 JAR 未包含 ClassFinal 解密代理，请先执行 make build")
        if not any(name.startswith("BOOT-INF/lib/") and name.endswith(".jar") for name in bundle.namelist()):
            raise RuntimeError("JAR 缺少内置依赖库，请先执行 make build")


def package(target, asset, jar, output, cache):
    archive = cached_runtime(asset, cache)
    output.mkdir(parents=True, exist_ok=True)
    destination = output / ("OrzRepacker-" + target + ".zip")
    # Keep extraction/staging outside the repository and write the ZIP atomically.
    with tempfile.TemporaryDirectory(prefix="orz-package-") as temporary:
        temporary = Path(temporary)
        extracted = temporary / "runtime"
        extracted.mkdir()
        home = extract_runtime(archive, extracted, target)
        folder = temporary / ("OrzRepacker-" + target)
        folder.mkdir()
        shutil.copytree(home, folder / "jre")
        shutil.copy2(jar, folder / "OrzRepacker.jar")
        launchers = ["OrzRepacker.bat"] if target == "windows-x64" else ["OrzRepacker.command", "OrzRepacker.sh"]
        for name in launchers:
            shutil.copy2(ROOT / name, folder / name)
            if target == "windows-x64":
                (folder / name).write_bytes((ROOT / name).read_text(encoding="utf-8").replace("\n", "\r\n").encode("utf-8"))
            if target != "windows-x64":
                (folder / name).chmod(0o755)
        if target != "windows-x64":
            (folder / "jre/bin/java").chmod(0o755)
        start = "OrzRepacker.bat" if target == "windows-x64" else "OrzRepacker.command"
        (folder / "README.txt").write_text(
            "OrzRepacker — " + target + "\n\n"
            "完整解压后，双击 " + start + " 启动。\n"
            "已包含 Java 21 运行时，无需另外安装 Java。\n"
            "日志保存在 logs 目录。请使用启动脚本，不要直接双击 JAR。\n",
            encoding="utf-8",
        )
        (folder / "runtime-info.json").write_text(json.dumps(asset, indent=2) + "\n", encoding="utf-8")
        with tempfile.NamedTemporaryFile(dir=output, suffix=".zip.tmp", delete=False) as stream:
            zip_path = Path(stream.name)
        try:
            with zipfile.ZipFile(zip_path, "w", zipfile.ZIP_DEFLATED, compresslevel=6) as bundle:
                for path in sorted(folder.rglob("*")):
                    if path.is_file():
                        bundle.write(path, str(path.relative_to(folder.parent)))
            zip_path.chmod(0o644)
            zip_path.replace(destination)
        finally:
            zip_path.unlink(missing_ok=True)
    print("已生成: " + str(destination), flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("target", choices=["all", "windows", "mac"], nargs="?", default="all")
    parser.add_argument("--jar", type=Path, default=ROOT / "target/OrzRepacker-encrypted.jar")
    parser.add_argument("--output", type=Path, default=ROOT / "target/dist")
    parser.add_argument("--cache", type=Path, default=Path.home() / ".cache/orange-wz/runtimes")
    args = parser.parse_args()
    validate_jar(args.jar)
    assets = json.loads(MANIFEST.read_text(encoding="utf-8"))
    targets = list(TARGETS.values()) if args.target == "all" else [TARGETS[args.target]]
    for target in targets:
        package(target, assets[target], args.jar, args.output, args.cache)


if __name__ == "__main__":
    try:
        main()
    except (OSError, RuntimeError, subprocess.CalledProcessError, zipfile.BadZipFile, tarfile.TarError) as error:
        print("打包失败: " + str(error), file=sys.stderr)
        sys.exit(1)
