# Physical Progression

[简体中文](README.zh-CN.md)

Physical Progression is a Minecraft mod that develops your character's physical abilities through everyday activity. Walk, run, swim, climb and use tools to improve your body through exertion and recovery, without allocating skill points.

## Features

- **Physical development:** improve cardio, lung capacity, leg and arm strength and endurance, grip, core strength, explosiveness, mobility, recovery and climbing ability.
- **Stamina and recovery:** manage separate stamina resources for the whole body, legs and each arm. Walking allows recovery; standing still restores stamina faster.
- **Wall climbing:** press **V** to enable or disable climbing (off by default). On walls taller than one block, hold **Jump** (Space) to climb and release it to slide down slowly. Exhaustion makes you fall. With both hands empty, click **Use** (right-click) to hang and look around or open a menu. Click again to drop or hold **Jump** to resume. Hanging costs about 75% as much as climbing.
- **Body overview:** press **C** to view your own player model, current resources and long-term physical abilities.
- **Training history:** inspect recent sessions, including duration, intensity, resource consumption and growth results.
- **Adjustable interface:** customize HUD, text, training notification and menu sizes. Compact resource indicators appear at the left center by default, with a bottom-left option. Recovered resources fade out, and low stamina displays a percentage.
- **Configurable progression:** adjust activity costs, recovery and growth through external configuration files.

## Installation

[Download the universal NeoForge JAR](https://github.com/lichao10/PhysicalProgression/releases/tag/v1.1.0-universal-neoforge). One file supports Minecraft **1.21.1, 1.21.4, 1.21.8, 1.21.11, 26.1.2 and 26.2**. Use Java 21 for these 1.21 versions and Java 25 for both 26 versions.

Remove the previous Physical Progression JAR before installing the universal file. In multiplayer, use the same JAR and Minecraft version on both sides. Version 1.1.0 reads existing saves and retains protocol 7 and the previous controls. New saves also remember the last 128 successful API operations per player.

## Add-on development

[Public API v1](API.md) provides immutable player snapshots and server-side operations to spend resources or record training. The optional SDK ZIP is for compilation only. Players only need the universal mod. Third-party integrations are distributed separately when available.

Physical Progression 1.1.0 is released under the [MIT License](LICENSE).

[Build and test the universal JAR](compatibility/README.md)
