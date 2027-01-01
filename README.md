# Sable: Barehanded

Grab, rotate, assemble, disassemble, and throw Sable sub-levels using your bare hands.

## Features

- **Spring-Based Grabbing & Carrying:** Critically damped spring tracking with mass-aware torque/inertia scaling, separate vertical lift and horizontal drag forces, and a close-carry leverage bonus.
- **Throwing & Release Caps:** Encumbrance-scaled throw velocity on release with configurable linear and angular speed caps (`throwVelocityMultiplier`, `maxReleaseLinearSpeed`, `maxReleaseAngularSpeed`).
- **Turntable & Snap Rotation:** Rotate held objects smoothly with the mouse, or snap them to the world grid (24-state 90 deg cube snap / YXZ Euler snap) or relative angles with mass-scaled smooth snap slew.
- **Assembling & Rip-Off:** Pull connected blocks out of the world into physics sub-levels, or tear individual blocks off an existing sub-level.
- **Disassembling & Slamming:** Return held sub-levels to the world grid (falling back to merging into a nearby sub-level if world placement fails), merge explicitly into another sub-level, or slam them intentionally into world blocks.
- **Physics Block Placement:** Toggle a mode that places blocks directly as physics sub-levels.
- **Held-Sublevel Interaction:** Interact with blocks and containers on a held sub-level when enabled (`allowHeldSubLevelInteraction`).
- **Encumbrance, Tethering & Exhaustion:** Object weight dynamically scales movement speed, jump/sneak restrictions, camera sensitivity, physical arm tether recoil, and hunger drain. Optional health and hunger strength scaling is also available.


- **Immersive Hands & Interactive Anchors (2.0.0+):** Dynamic first-person and third-person two-handed grab animations with surface-contact tracking, action impulses, and physical interaction with levers, cranks, and buttons on held objects.

- **Ghost Block Disassembly Preview & Diegetic Cues:** Translucent ghost preview of the actual grabbed block(s) at the exact snapped position and cardinal rotation (green when valid, red when blocked/misaligned), a compact crosshair load/strain bar, velocity-gated wind swoosh audio on fast rotations, and a one-time first-grab tip.

- **Cooperative Lifting & Chargeable Throws:** Multiple players can grab the same sub-level together to pool force and split encumbrance/exhaustion. Hold Z (rebindable) to charge a throw scaled by weight, energy, and hunger, dealing configurable kinetic impact damage.

- **SMP Protection, Attributes & Commands:** Land-claim protection checks (vanilla spawn/border, FTB Chunks, Flan, Cadmus), entity attributes (barehanded:grab_strength, barehanded:grab_reach, barehanded:max_disassemble_blocks), and /barehanded admin/utility commands (reload, drop, superstrength, inspect).

- **In-Game Config, Presets & Tags:** Client and server config screens (barehanded-client.json v15, barehanded-server.json v24) with Quick Presets (VANILLA_BALANCED, REALISTIC_HEAVY, SANDBOX_FUN, SMP_SAFE), auto-backups/migrations, and tag support (#barehanded:grabbable, #barehanded:ungrabbable, #barehanded:tree_logs).

## Controls

All keybinds are customizable in Minecraft Controls under **Barehanded**.

| Input | Action |
| --- | --- |
| `Hold Z` | Charge throw / shove grabbed sub-level |
| `Left Click + Right Click` | Grab a sub-level (hold either button after grabbing to keep holding) |
| `G` | Toggle grab / detach (assemble) a world block into a sub-level |
| `ALT + G` | Rip a single block off a sub-level |
| `R` | Hold to rotate the grabbed sub-level with the mouse |
| `ALT` | Toggle rotation pivot (Center of Mass by default) / modifier key (`ALT + G`, `ALT + Q`) |
| `V` | Cycle snap rotation angle / mode |
| `Q` | Disassemble grabbed sub-level (world-grid first, falls back to sub-level merge) |
| `ALT + Q` | Explicitly merge grabbed sub-level into another sub-level |
| `X` | Toggle Physics Placement mode |
| `Scroll Wheel` / `-` / `=` | Pull held object closer or push it further away |

## Configuration

- **Server (`config/barehanded-server.json`, v24):** Grab force, distance, reach bonus, block/disassemble limits, whitelist/unbreakable/spawner rules, held-sublevel interaction, rotation/snap slew and angle defaults, throw velocity caps, heavy drag and close-carry leverage bonus, impact/keybind disassembly tolerances, encumbrance/tethering/exhaustion curves, collision filters, and compat options (`treeAssemblyMode`, `sableRagdollsCompat*`).
- **Client (`config/barehanded-client.json`, v15):** Rotation/scroll sensitivities and inversion, pivot/movement lock options, arm offsets and transition tuning, visual shake, HUD toggles, assembly/disassembly client toggles, and `unsneakOnTreeBreak`.

Outdated configs are automatically migrated when supported or backed up to `.backup` before resetting to defaults.

## Compatibility

- **Sable:** `>=2.0.0` on both Fabric and NeoForge.
- **Rendering & Animation Mods:** Compatibility fixes for *First Person Model*, *ImmediatelyFast*, *Vista*, *Punchy*, and *Better Combat*.
- **Sable: Ragdolls:** Blocks assembling/disassembling ragdoll parts and provides configurable player/mob ragdoll grab limits.
- **Simulated & Create:** Mechanical bearing prop-surfing protection (`surfMechanicalBlocks`) and optional *Simulated* handle compatibility.
- **Tree-Felling Mods:** Compatible with *Tree Physics*, *FallingTree*, *TreeChop*, *Dynamic Trees*, and custom logs via `#barehanded:tree_logs` and `treeAssemblyMode`.
- **Controllers:** Analog trigger reading avoids dropping grabs or breaking controller state.

## For Developers

Other mods can use the API to intercept, force, or react to player interactions.

### Setup (build.gradle)

Add the Modrinth Maven repository and the Sable: Barehanded dependency to your `build.gradle`:

```gradle
repositories {
    maven {
        name = "Modrinth"
        url = "https://api.modrinth.com/maven"
        content {
            includeGroup "maven.modrinth"
        }
    }
}

dependencies {
    api "maven.modrinth:barehanded:<version>"
}
```

### Examples using the API

```
import dev.juaanp.barehanded.api.BarehandedAPI;

// Check if a player is grabbing something
boolean isGrabbing = BarehandedAPI.isPlayerGrabbing(player);

// Get the currently grabbed sub-level
ServerSubLevel subLevel = BarehandedAPI.getGrabbedSubLevel(player);

// Force the player to drop the object
BarehandedAPI.forceDrop(player);
```

#### Cancel a grab

```
BarehandedEvents.onBeforeGrab((player, subLevel) -> {
if (subLevel.getMassTracker().getMass() > 50000) {
player.sendSystemMessage(Component.literal("This object is too heavy to grab."));
return false; // Cancels the grab
}
return true; // Allows the grab
});
```
#### React to Grab / Release

```
BarehandedEvents.onGrab((player, subLevel) -> {
System.out.println(player.getName().getString() + " grabbed a sub-level!");
});

BarehandedEvents.onRelease((player, subLevel) -> {
System.out.println("Sub-level released.");
});
```
