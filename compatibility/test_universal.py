"""Run branch-local GameTests against an installed combined JAR, without loose gameplay classes."""

import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

from universal import (
    ROOT,
    UNIVERSAL,
    VERSIONS,
    WORK,
    compile_files,
    jarfile,
    java,
    project,
    relocate,
    sources,
)


def test(v):
    mod = UNIVERSAL
    d = project(v) / "build/moddev"
    run = WORK / "tests" / v
    mods = run / "mods"
    mods.mkdir(parents=True, exist_ok=True)
    assert not [
        p for p in mods.glob("*.jar") if p.name not in (mod.name, "gametests.jar")
    ]
    shutil.copyfile(mod, mods / mod.name)
    if not (run / "server.properties").exists():
        (run / "server.properties").write_text(
            "server-ip=127.0.0.1\nserver-port=0\n", "utf8"
        )
    with tempfile.TemporaryDirectory(dir=run) as tmp:
        tmp = Path(tmp)
        tests = []
        data = {}
        with sources(v) as archive:
            for name in archive.namelist():
                if name.endswith(".nbt") and name.startswith("src/main/resources/"):
                    data[name.removeprefix("src/main/resources/")] = archive.read(name)
                if (
                    not name.endswith(".java")
                    or "/gametest/" not in name
                    or "/client/" in name
                ):
                    continue
                text = relocate(archive.read(name).decode("utf8"), v)
                text = text.replace(
                    '@EventBusSubscriber(modid = "physical_progression")',
                    '@EventBusSubscriber(modid = "physical_progressionqa")',
                )
                f = tmp / Path(name).name
                f.write_text(text, "utf8")
                tests.append(f)
        stub = tmp / "Qa.java"
        stub.write_text(
            'package pairedtest; @net.neoforged.fml.common.Mod("physical_progressionqa") public final class Qa {}',
            "utf8",
        )
        tests.append(stub)
        dst = tmp / "classes"
        dst.mkdir()
        compile_files(v, tests, dst, mod)
        data.update(
            {
                p.relative_to(dst).as_posix(): p.read_bytes()
                for p in dst.rglob("*.class")
            }
        )
        data["META-INF/neoforge.mods.toml"] = (
            ROOT / "src/qa/resources/META-INF/neoforge.mods.toml"
        ).read_bytes()
        jarfile(mods / "gametests.jar", data)
    launch = json.loads((d / "universal-tests.json").read_text("utf8"))
    cp = launch["classpath"][2:]
    assert all(Path(p).suffix == ".jar" and Path(p).is_file() for p in cp)
    vm = (d / "gameTestServerRunVmArgs.txt").read_text("utf8")
    assert "modFolders" not in vm
    (run / "vm.args").write_text(vm, "utf8")
    args = (d / "gameTestServerRunProgramArgs.txt").read_text("utf8")
    args = re.sub(r"(?m)^.*gametests\.xml.*$", "gametests.xml", args)
    (run / "game.args").write_text(args, "utf8")
    command = [
        str(java(v) / "java"),
        "-Xmx1250M",
        "-XX:ActiveProcessorCount=3",
        "@vm.args",
        "-cp",
        os.pathsep.join(cp),
        launch["main"],
        "@game.args",
    ]
    print("Running", v, hashlib.sha256(mod.read_bytes()).hexdigest(), flush=True)
    log = run / "test.log"
    with log.open("wb") as output:
        result = subprocess.run(
            command, cwd=run, stdout=output, stderr=subprocess.STDOUT, timeout=180
        )
    report = log.read_text("utf8", errors="replace")
    if (
        result.returncode
        or "All 42 required tests passed" not in report
        or "Physical Progression loaded for Minecraft " + v not in report
    ):
        print(report[-1400:])
        raise RuntimeError(f"{v}: inspect {log}")
    print(v, "all 42 passed", flush=True)


if __name__ == "__main__":
    for v in sys.argv[1:] or VERSIONS:
        if v not in VERSIONS:
            raise ValueError(v)
        test(v)
