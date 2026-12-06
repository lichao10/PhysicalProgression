"""Prepare isolated Gradle projects from the annotated release tags for the local compatibility build."""

import os
import subprocess
import sys
from io import BytesIO
from zipfile import ZipFile

from universal import ROOT, TOOLS, VERSIONS, java, project, tag


def prepare(v, offline):
    target = project(v)
    target.mkdir(exist_ok=True, parents=True)
    archive = subprocess.check_output(
        ["git", "archive", "--format=zip", tag(v)], cwd=ROOT
    )
    with ZipFile(BytesIO(archive)) as z:
        for member in z.namelist():
            if member.endswith("/"):
                continue
            path = target / member
            if path.exists():
                if path.read_bytes() != z.read(member):
                    raise RuntimeError(f"Local change in {path}, refusing to overwrite")
            else:
                z.extract(member, target)
    cmd = [
        str(java(v) / "java"),
        "-classpath",
        "gradle/wrapper/gradle-wrapper.jar",
        "org.gradle.wrapper.GradleWrapperMain",
        "--no-configuration-cache",
        "--max-workers=3",
        "-I",
        str(TOOLS / "export.gradle"),
        "verifyReleaseJar",
        "prepareGameTestServerRun",
        "exportUniversalClasspath",
    ]
    if "--reuse-minecraft" in sys.argv:
        artifacts = target / "build/moddev/artifacts"
        if not any(artifacts.glob("*.jar")):
            raise RuntimeError(f"No cached Minecraft dependencies for {v}")
        cmd.extend(["-x", "createMinecraftArtifacts"])
    if offline:
        cmd.append("--offline")
    subprocess.run(
        cmd, cwd=target, env=dict(os.environ, JAVA_HOME=str(java(v).parent)), check=True
    )


if __name__ == "__main__":
    for v in VERSIONS:
        prepare(v, "--offline" in sys.argv)
