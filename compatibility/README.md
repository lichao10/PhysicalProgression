# Universal NeoForge build

The release tag is `v1.1.0-universal-neoforge`. Each source tag follows `v1.1.0-mc<version>-neoforge` and points at its corresponding support branch commit. The main branch mirrors support/1.21.1. The Gradle build in each branch remains available for single-version development.

## Build from a checkout

Use Python 3.11 or newer. Set JAVA21_HOME and JAVA25_HOME to the two JDK directories. The build reads the version from gradle.properties and needs all six matching Git tags. Run the following commands from the repository root.

~~~sh
git fetch origin --tags
python compatibility/prepare.py
python compatibility/universal.py
python compatibility/test_universal.py
~~~

The preparation step extracts the tagged sources under build/universal/1.1.0/projects, runs each Gradle wrapper, and exports the classpaths. Use --offline with a populated Gradle cache. The optional --reuse-minecraft flag is for projects that already have the exact matching NeoForge artifacts under build/moddev/artifacts.

The output is build/universal/1.1.0/jars/PhysicalProgression-universal-neoforge-1.1.0.jar. The test runner removes the loose project classes from each launch classpath, installs this file and a separate developer-only test mod, then checks for the expected Minecraft version and 47 passing GameTests. Pass individual Minecraft versions as arguments to run a subset. The client and multiplayer checks are separate from GameTests.

The builder keeps a single Java 21 copy of physical_progression.api across all six implementations. It checks that the tagged API sources agree and creates build/universal/1.1.0/sdk/PhysicalProgression-api-1.1.0.zip for [add-on developers](../API.md).

## Compatibility

| Minecraft | Tested NeoForge | Java | Internal package |
| --- | --- | --- | --- |
| 1.21.1 | 21.1.250 | 21 | physical_progression.mc1211 |
| 1.21.4 | 21.4.161 | 21 | physical_progression.mc1214 |
| 1.21.8 | 21.8.57 | 21 | physical_progression.mc1218 |
| 1.21.11 | 21.11.48 | 21 | physical_progression.mc12111 |
| 26.1.2 | 26.1.2.125 | 25 | physical_progression.mc2612 |
| 26.2 | 26.2.0.93 | 25 | physical_progression.mc262 |

The Java 21 entry point reads the Minecraft version from FML. Only the matching implementation registers event handlers, and the Mixin plugin filters out other variants. Each supported Minecraft version is listed explicitly in the manifest. The builder merges language keys and checks common assets for conflicts.

The mod ID, player attachment and data keys, command, configuration and network protocol 7 carry over from 1.0.3. Code using internal classes, reflection or mixin targets must account for the version-specific package names. Check Variant.java.in when changing automatic event registration. The server and client must use matching Minecraft versions.
