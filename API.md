# Physical Progression API v1

[简体中文](API.zh-CN.md)

## Add the dependency

Download [PhysicalProgression-api-1.1.0.zip](https://github.com/lichao10/PhysicalProgression/releases/download/v1.1.0-universal-neoforge/PhysicalProgression-api-1.1.0.zip) and extract its JAR to your NeoForge project's `libs` directory. The SDK targets Java 21. Use the JDK and Minecraft dependencies for the game version you target.

```groovy
dependencies {
    compileOnly files("libs/PhysicalProgression-api-1.1.0.jar")
}
```

Install the full universal mod in the development run and on both sides of a multiplayer instance. Never put the SDK in `mods`, shade it or bundle it with your add-on. For a required dependency, replace `your_addon` below with your mod ID in neoforge.mods.toml.

```toml
[[dependencies.your_addon]]
modId="physical_progression"
type="required"
versionRange="[1.1.0,2.0.0)"
ordering="AFTER"
side="BOTH"
```

## Record one verified exercise

Run on the logical server thread after mod construction. Verify the exercise and its outcome on the server. Choose your own costs and derive a stable UUID from the source mod, player and unique result ID. Keep this UUID unchanged across retries.

```java
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import physical_progression.api.PhysicalProgressionAPI;

final class Workout {
    static PhysicalProgressionAPI.Result onPull(ServerPlayer player, UUID validatedResultId) {
        var api = PhysicalProgressionAPI.get();
        var cost = new PhysicalProgressionAPI.ResourceCost(3, 0, 1, 1);
        var training = new PhysicalProgressionAPI.Training(
            validatedResultId, PhysicalProgressionAPI.Exercise.PULL, cost, 2.0);
        return api.recordTraining(player, training);
    }
}
```

## Contract

- `getResources(player)` returns current and maximum whole-body stamina, legs, left arm and right arm. Sides are anatomical. `getAttributes(player)` returns twelve ability values. `getTrainingState(player)` reports activity, whole-body session load and timers, climbing and exhaustion. A breath or arm session may be active with zero whole-body load. Activity strings are display hints and may expand. Snapshots are immutable. Read again for fresh values.
- Choose **one** operation per action. `tryConsume(player, id, cost)` spends resources without recording training. `recordTraining(player, training)` pays and records a stimulus for the normal recovery system. A successful call does not guarantee a level increase. Never also award a parallel attribute modifier for the same effect.
- Each resource cost is finite, from 0 to 100000 units, with at least one positive amount. Training requires positive stamina plus legs for CARDIO or LOWER_BODY, at least one arm for UPPER_BODY or PULL, and legs plus at least one arm for FULL_BODY. Resistance is a finite normalized multiplier from 0.1 to 8, independent of the machine's unit of weight. Invalid numeric inputs throw IllegalArgumentException. Required references must be non-null.
- APPLIED means all costs were paid. DUPLICATE means this player already paid for that ID. Both calls share a saved window of the last 128 successful IDs per player. Keep your own persistent cursor for older records. On first connection establish a baseline and skip past history.
- INSUFFICIENT leaves all resources untouched. INELIGIBLE covers dead or removed players, creative, spectator, flying and gliding. Seated exercise is supported. Neither failure consumes the ID. Calling before initialization or accessing player data off the server thread throws IllegalStateException.
- If another mod supplies the workout, skip practice, assisted and failed results. Assign one system to each lasting bonus. A result received after the workout cannot prevent it from starting. Verify available resources beforehand if the other mod provides such a hook.

## Compatibility and license

Starting with 1.1.0, the public caller surface of `physical_progression.api.PhysicalProgressionAPI` and its nested types is shared by all six supported builds. API_VERSION is 1. Existing caller signatures are preserved throughout 1.x. New values may be added, so handle unknown values. Avoid subclassing, internal packages and mixins. Recheck Minecraft and loader compatibility separately. The SDK and original mod code are MIT licensed. Third-party mods retain their own terms.
