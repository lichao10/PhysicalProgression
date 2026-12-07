"""Compile six tagged NeoForge variants into one version-selecting JAR."""

import hashlib
import json
import os
import re
import subprocess
import tempfile
from io import BytesIO
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

import tomllib

ROOT = Path(__file__).resolve().parents[1]
TOOLS = ROOT / "compatibility"
NAME = "physical_progression"
VERSIONS = ("1.21.1", "1.21.4", "1.21.8", "1.21.11", "26.1.2", "26.2")
VERSION = re.search(
    r"^mod_version=(\S+)", (ROOT / "gradle.properties").read_text("utf8"), re.M
).group(1)
WORK = ROOT / "build/universal" / VERSION
OUT = WORK / "jars"
UNIVERSAL = OUT / f"PhysicalProgression-universal-neoforge-{VERSION}.jar"


def project(v):
    return WORK / "projects" / v


def tag(v):
    return f"v{VERSION}-mc{v}-neoforge"


def prefix(v):
    return "mc" + v.replace(".", "")


def java(v):
    key = "JAVA25_HOME" if v.startswith("26.") else "JAVA21_HOME"
    if not os.getenv(key):
        raise RuntimeError(f"Set {key} to the matching JDK directory")
    return Path(os.environ[key]) / "bin"


def release(v):
    filename = (
        f"physical_progression-{VERSION}.jar"
        if v == "1.21.1"
        else f"PhysicalProgression-{v}-neoforge-{VERSION}.jar"
    )
    return project(v) / "build/libs" / filename


def relocate(src, v):
    # Keep mod ids, translations, data paths and registry keys intact.
    src = re.sub(
        r'(?<![\w."])physical_progression\.(?!api[.;])', NAME + "." + prefix(v) + ".", src
    )
    return src.replace(
        "package physical_progression;",
        "package physical_progression." + prefix(v) + ";",
    )


def compile_files(v, files, dst, extra=None):
    cp = (project(v) / "build/moddev/universal-compile.txt").read_text("utf8")
    if extra:
        cp = str(extra) + os.pathsep + cp
    args = [
        "-proc:none",
        "-encoding",
        "UTF-8",
        "-classpath",
        cp,
        "-d",
        str(dst),
        *map(str, files),
    ]
    argfile = dst.parent / (prefix(v) + "-" + dst.name + ".args")
    argfile.write_text(
        "\n".join('"' + x.replace("\\", "/") + '"' for x in args), "utf8"
    )
    subprocess.run([str(java(v) / "javac"), "@" + str(argfile)], check=True)


def sources(v):
    blob = subprocess.check_output(
        [
            "git",
            "archive",
            "--format=zip",
            tag(v),
            "src/main/java",
            "src/main/resources",
        ],
        cwd=ROOT,
    )
    return ZipFile(BytesIO(blob))


def build_classes(v, work, bootstrap):
    src = work / prefix(v)
    dst = src / "classes"
    dst.mkdir(parents=True)
    files = []
    auto = set()
    with sources(v) as archive:
        for path in archive.namelist():
            if not path.endswith(".java") or "/gametest/" in path:
                continue
            text = archive.read(path).decode("utf8")
            if "@EventBusSubscriber(" in text:
                auto.add(Path(path).stem)
            text = re.sub(r"(?m)^@(?:Mod|EventBusSubscriber)\([^)]*\)\s*\n", "", text)
            file = src / Path(path).name
            if file.exists():
                raise RuntimeError(f"Duplicate source file name in {v}: {file.name}")
            file.write_text(relocate(text, v), "utf8")
            files.append(file)
    assert auto == {
        "CombatEventHandler",
        "ConditioningCommands",
        "ConditioningClient",
        "ItemUseEventHandler",
        "ItemWeightData",
        "ModNetworking",
        "PlayerTickHandler",
    }, auto
    variant = src / "Variant.java"
    variant.write_text(
        relocate((TOOLS / "Variant.java.in").read_text("utf8"), v), "utf8"
    )
    files.append(variant)
    if bootstrap:
        files.extend(sorted(TOOLS.glob("*.java")))
    compile_files(v, files, dst)
    return {
        file.relative_to(dst).as_posix(): file.read_bytes()
        for file in dst.rglob("*.class")
    }


def encode(x):
    return (json.dumps(x, ensure_ascii=False, indent=2) + "\n").encode()


def jarfile(dest, contents):
    with ZipFile(dest, "w") as output:
        for n, content in sorted(contents.items()):
            output.writestr(
                ZipInfo(n), content, compress_type=ZIP_DEFLATED, compresslevel=9
            )


def build():
    versions = VERSIONS
    OUT.mkdir(exist_ok=True, parents=True)
    entries = {}
    neo_ranges, mixins = [], []
    with tempfile.TemporaryDirectory(dir=WORK) as tmp:
        for i, v in enumerate(versions):
            classes = build_classes(v, Path(tmp), i == 0)
            # Keep a single Java 21 API. Every implementation compiles against identical sources.
            with sources(v) as archive:
                path = (
                    "src/main/java/physical_progression/api/PhysicalProgressionAPI.java"
                )
                if (
                    archive.read(path).decode("utf8").splitlines()
                    != (ROOT / path).read_text("utf8").splitlines()
                ):
                    raise ValueError(f"Public API differs for {v}")
            for name, data in classes.items():
                if name.startswith("physical_progression/api/") and i:
                    if name not in entries:
                        raise ValueError(f"Unexpected API class {name} for {v}")
                    continue
                if name in entries:
                    raise ValueError(f"Duplicate class {name} for {v}")
                entries[name] = data
            with ZipFile(release(v)) as original:
                meta = original.read("META-INF/neoforge.mods.toml").decode()
                info = tomllib.loads(meta)
                deps = {
                    x["modId"]: x["versionRange"] for x in info["dependencies"][NAME]
                }
                assert (
                    deps["minecraft"] == "[" + v + "]"
                    and info["mods"][0]["version"] == VERSION
                )
                minimum = deps["neoforge"][1:].split(",")[0]
                parts = minimum.split(".")[:-1]
                parts[-1] = str(int(parts[-1]) + 1)
                neo_ranges.append("[" + minimum + "," + ".".join(parts) + ")")
                config = json.loads(original.read(NAME + ".mixins.json"))
                # Even old loaders parse every config before selecting the active one.
                config["compatibilityLevel"] = "JAVA_21"
                config["package"] = NAME + "." + prefix(v) + ".mixin"
                config["plugin"] = NAME + ".compat.VariantMixins"
                mixin = NAME + "." + prefix(v) + ".mixins.json"
                entries[mixin] = encode(config)
                mixins.append(mixin)
                for n in original.namelist():
                    if n.endswith((".class", "/")) or n in (
                        NAME + ".mixins.json",
                        "META-INF/neoforge.mods.toml",
                    ):
                        continue
                    content = original.read(n)
                    if n in entries and entries[n] != content:
                        assert "/lang/" in n, n
                        previous, current = json.loads(entries[n]), json.loads(content)
                        assert all(
                            previous[k] == current[k]
                            for k in previous.keys() & current.keys()
                        )
                        content = encode(previous | current)
                    entries[n] = content
    # Older FML builds read logoFile. Also keep the 26.2 iconFile declaration.
    meta = meta.split("[[mixins]]")[0]
    meta = meta.replace(
        'iconFile="physical_progression.png"',
        'logoFile="physical_progression.png"\niconFile="physical_progression.png"',
    )
    meta = meta.replace(deps["minecraft"], ",".join(f"[{v}]" for v in versions))
    meta = meta.replace(deps["neoforge"], ",".join(neo_ranges))
    meta += "".join('[[mixins]]\nconfig="' + m + '"\n\n' for m in mixins)
    entries["META-INF/neoforge.mods.toml"] = meta.encode()
    info = tomllib.loads(meta)
    assert len(info["mixins"]) == len(versions)
    assert info["mods"][0]["version"] == VERSION
    assert info["mods"][0]["logoFile"] == info["mods"][0]["iconFile"]
    assert not any("/gametest/" in n for n in entries)
    assert (
        int.from_bytes(
            entries["physical_progression/compat/Bootstrap.class"][6:8], "big"
        )
        == 65
    )
    assert info["license"] == "MIT"
    api = {
        n: data
        for n, data in entries.items()
        if n.startswith("physical_progression/api/")
    }
    assert "physical_progression/api/PhysicalProgressionAPI.class" in api
    assert all(int.from_bytes(data[6:8], "big") == 65 for data in api.values())
    assert not any(re.search(r"/mc[0-9]+/api/", n) for n in entries)
    api["LICENSE"] = entries["LICENSE"]
    sdk = WORK / "sdk"
    sdk.mkdir(exist_ok=True)
    library = sdk / f"PhysicalProgression-api-{VERSION}.jar"
    jarfile(library, api)
    docs = {
        name: (ROOT / name).read_text("utf8").encode()
        for name in ("API.md", "API.zh-CN.md", "LICENSE")
    }
    docs[library.name] = library.read_bytes()
    docs["PhysicalProgressionAPI.java"] = (
        ROOT / "src/main/java/physical_progression/api/PhysicalProgressionAPI.java"
    ).read_text("utf8").encode()
    jarfile(sdk / f"PhysicalProgression-api-{VERSION}.zip", docs)
    jarfile(UNIVERSAL, entries)
    print(UNIVERSAL, hashlib.sha256(UNIVERSAL.read_bytes()).hexdigest(), flush=True)


if __name__ == "__main__":
    build()
