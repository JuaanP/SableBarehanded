# Changelog

All notable changes to this project will be documented in this file.

## [1.7.0] - 2026-12-25

### Added
- **Snap Rotation & Toggle Keybind (V):** Added SNAP_TOGGLE_KEY (V by default) to cycle snap rotation angles with network sync (RotateGrabPacket), 24-state 90 deg world-grid snapping / YXZ Euler snap with persistent world-grid lock, mass-scaled smooth snap slew, and a HUD snap indicator.
- **Throwing & Release Velocity Caps:** Added throwVelocityMultiplier (1.25), maxReleaseLinearSpeed (12.0), and maxReleaseAngularSpeed (4.0) with encumbrance-scaled release throw velocity and anti-yeet clamping.
- **Heavy-Physics & Leverage Configs (v19):** Added snapSlewBaseSpeed (8.5), heavyRotationMinSpeed (1.1), heavyDragHorizontalFactor (1.35), and closeCarryLeverageBonus (0.25) with automatic server config migration from v13-v18 to v19.
- **Held-Sublevel Interaction:** Added allowHeldSubLevelInteraction with tightened HUD hints, post-release input gating, reliable right-click interaction on held sub-levels, and first-person/third-person right-arm swinging animations.
- **Disassembly API Hooks:** Added and wired BarehandedEvents.onBeforeDisassemble and BarehandedEvents.onDisassemble hooks with Throwable isolation and error logging.
- **Config Screen & Localization:** Exposed v17-v19 snap rotation, throw velocity, and heavy-physics options in BarehandedConfigScreen with localized tooltips, added all 27 new v17-v19 keys across all 30 non-English locales (404/404 keys matching en_us.json), and fixed the rotationRebuildThreshold.threshold typo in zh_cn, zh_hk, and zh_tw.

### Changed
- **Core Grab Physics Overhaul (v17-v19):** Tuned critically damped tracking (damping: 48.0), mass-aware turntable/snap rotation (maxRotationSpeed: 0.22, rotationMassDampingFactor: 0.04), honest torque/inertia scaling, vertical lift vs. horizontal drag split, and close-carry leverage bonus.
- **Snap-Mode Trigger & Axis Gating:** Switched snap mode to accumulate raw yaw/pitch (independent of mass slew) with a gentle angle-scaled trigger (0.14 + (clampedSnapDeg / 90.0) * 0.18), dominant-axis gating, and accumulator resets on snap to prevent runaway or wrong-axis follow-up snaps.
- **Default Disassembly Limit:** Raised the default server disassembly limit from 6 to 8.
- **Encumbrance Tuning:** Updated weightPenaltyMultiplier (0.40) and heavyObjectMaxForceFactor (0.0) along with a refined encumbrance movement penalty curve.
- **Impact Disassembly Tuning:** Adjusted impactSlowdownRatio (0.25), impactRotationTolerance (32.0), and impactPositionTolerance (0.42) alongside stricter PlayerIntentValidator checks for reliable intentional camera-flick slamming.
- **API & Compat Hardening:** Wired BarehandedEvents.fireOnGrab and hardened BarehandedAPI/BarehandedEvents with Throwable isolation and Constants.LOG.error, improved NeoForgeRagdollCompat performance and owner matching, replaced deprecated block key lookups with BuiltInRegistries.BLOCK.getKey, made GrabSessionHelper cache sets immutable (Set.copyOf), and updated platform entrypoints for clean lifecycle cleanup.

### Fixed
- **24-State Cube Disassembly & Sublevel Merging:** Implemented exact 3x3 integer rotation matrix alignment and safe directional/axis/facing BlockState property remapping for axis-aligned cube disassembly and sub-level merging, plus relaxed grid alignment tolerance.
- **Fragile Blocks & Replaceable Flora:** Added fragile/non-full attached block partitioning (structuralBlocks vs. fragileToDrop), clean Block.getDrops popping without double drops, structural-only support checks in DisassembleHandler, and replaceable grass/flora clearing during assemble and disassemble.
- **Multiblock Rip-Off Staging:** Added findStagingOrigin/canPlaceAllAt fallback search, Block.UPDATE_SUPPRESS_DROPS staging flags to prevent flora duplication, and isEmptyBlock handling in the simulated level proxy during rip-off assembly.
- **Physics & Alignment:** Fixed GrabPhysicsController clamping localOffset relative to anchor origin, used actual VoxelShape centers for asymmetric blocks when grabbing, fixed 3D quaternion alignment and merge bounds during disassembly, and corrected relativeOrientation and tension threshold ordering.
- **Duplication & Exploits:** Fixed item duplication during sub-level disassemble/merge and dependent block rip-off; added atomic rip-off handling, BFS caps, unbreakable assembly tick guards, payload NaN/Inf guards, physics place reach checks, and dedicated-server collision safety.
- **Client Rendering, Input & Config:** Fixed HUD element overlap, added PlayerRenderer instanceof guards and try/finally state cleanup, reset arm transitions and input states on disconnect/menu hold, deduplicated ClientGhostState, enforced JAVA_21 mixin compatibility, and added config sanitization guards.

## [1.6.7]

### Added
- **Grab Keybind Block Detaching:** Pressing the Grab keybind (`G` by default) while looking at a world block can now detach/assemble it without holding Shift (and `ALT + G` rips a single block off a sub-level).
- **Client Assembly & Disassembly Toggles:** Added `enableClientAssembly` and `enableClientDisassembly` client configuration options (both enabled by default), synced to the server so players can independently disable assembling or disassembling.
- **Health & Hunger Strength Scaling:** Added opt-in server configuration options `enableHealthHungerStrengthScaling` (disabled by default) and `minHealthHungerStrengthFactor` (`0.25`) to scale grab strength down when health or hunger is low.

### Changed
- **Whitelist Mode on Assembled Objects:** When `useWhitelistMode` is enabled, already-assembled sub-levels are now also validated against `#barehanded:grabbable` before they can be grabbed.
- **Disassembly Priority (`Q` vs `ALT + Q`):** Pressing `Q` now attempts world-grid disassembly first and silently falls back to sub-level merging only when world placement fails (e.g., mid-air), while `ALT + Q` explicitly targets sub-level merging.
- **Sable 2.0.6 Update:** Updated development and compatibility testing to Sable `2.0.6` (maintaining `>=2.0.0` compatibility on both Fabric and NeoForge).

### Fixed
- **Broken `#c:logs` Tag & Disappearing Logs:** Made `#c:logs` optional in `#barehanded:tree_logs` to prevent missing-tag warnings, excluded stripped logs and standalone/non-tree logs from tree-mod interception, and prevented double-firing block break events.
- **Multiblock Physics Placement:** Fixed doors, beds, tall plants, and other double-block items only placing one half during Physics Placement; newly physics-placed chests now detach cleanly as single chests without stealing adjacent world chests.
- **Crawl Forcing with Self-Collision Disabled:** Fixed grabbed sub-levels overhead forcing the grabber into crawling/sneaking poses when `ignoreCollisionsGrabSelf` is enabled, and mirrored the self-collision ignore distance check on the client.
- **Post-Impact Disassembly Ticking:** Fixed an issue where `GrabPhysicsController` continued ticking, rebuilding constraints, and applying encumbrance on a sub-level that had already been disassembled by impact earlier in the same tick (incorporating fixes from PR #22).
- **Grab Toggle & Failed Placement Cleanup:** Fixed `grabToggleActive` getting stuck when pressing `G` on air or rejected grabs, and ensured failed physics placements clear the client grabbing animation immediately.

### Compatibility
- **First Person Model:** Added compatibility with *First Person Model* so disabling custom first-person arms (`hideFirstPersonArms`) lets First Person Model render its 3D body and arms in the grab pose, while properly honoring `hideHandsWhileGrabbing` and `hideThirdPersonArms`.
- **Simulated:** Added optional compatibility with *Simulated* to prevent flight glitches when simultaneously grabbing a Simulated handle with both mouse buttons.

## [1.6.6]

### Changed
- **Rotation Movement Lock:** Refactored movement locking during object rotation to ignore movement inputs rather than overriding entity physical velocity. Also, this option is now disabled by default.
- **Exhaustion Rates:** Adjusted hunger depletion rates to be less aggressive when holding or moving heavy objects.

### Fixed
- **Rotation Collision Filtering:** Fixed an issue where `ignoreCollisionsRotationSelf` was not applied properly on the client side during active rotation. The player can now rotate objects through themselves without collision when enabled.

### Added
- **Config Option:** Exposed `preventMovementWhileRotating` (Client) (Disabled by default) in the configuration screen to allow/disallow player movement while actively rotating a sub-level.
- **Localization Support:** Added complete, language files for **31 locales**:
  `en_us`, `en_gb`, `en_ca`, `en_au`, `en_nz`, `en_in`, `es_es`, `es_mx`, `es_ar`, `es_cl`, `es_co`, `es_ec`, `es_pe`, `es_uy`, `es_ve`, `pt_br`, `pt_pt`, `de_de`, `de_at`, `de_ch`, `fr_fr`, `fr_ca`, `zh_cn`, `zh_tw`, `zh_hk`, `ru_ru`, `ja_jp`, `hi_in`, `id_id`, `ko_kr`, `pl_pl`.

> **Note:** Translations were AI made and may contain inaccuracies. Contributions on github are welcome.

## [1.6.5]

### Compatibility
- **Tree Mods:** Assembly compatibility with tree felling mods (*Tree Physics*, *FallingTree*, *HT's TreeChop*, *Dynamic Trees*, etc...).
- **Tree Logs Tag:** Added `#barehanded:tree_logs` block tag to manually register custom log blocks not automatically detected.
- **Config Options:**
  - `treeAssemblyMode` (Server): Controls tree log behavior when tree mods are present (`AUTO`, `BREAK`, `BLOCK`, `NONE`).
  - `unsneakOnTreeBreak` (Client): Toggle to temporarily un-sneak while breaking logs so tree mods trigger correctly.

## [1.6.4]

### Added
- **Ungrabbable Blocks Check:** New configuration option `preventGrabbingSubLevelsWithUngrabbableBlocks` (enabled by default) to prevent grabbing entire structures if they contain at least one block from the `#barehanded:ungrabbable` tag.

### Compatibility
- **Sable: Ragdolls:** Added new configuration options `sableRagdollsCompatAllowGrabbingPlayerRagdolls` (disabled by default), `sableRagdollsCompatAllowGrabbingMobRagdolls` (enabled by default) and `sableRagdollsCompatMobRagdollMaxSize` to allow or restrict interactions with player and mob ragdolls.
- **Sable: Ragdolls:** Strictly blocked *assemble/disassemble* actions on blocks or sub-levels that contain ragdoll parts or corpses.

## [1.6.3]

### Fixed & Compatibility
- **Sable: Ragdolls Compatibility:** Added compatibility with the *Sable: Ragdolls* mod to prevent interactions with ragdolls that cause server crashes and physics exploits.
- **HUD & Animation Flickering:** Fixed a visual bug where the grab HUD and arm animations would briefly flicker on the client when a grab attempt was rejected or canceled by the server. The client now properly delays rendering the grab state until it receives explicit server confirmation.

## [1.6.2]

### Fixed
- **Multiblock Ripping:** Fixed a bug where double chests and other multiblocks would break in half when ripped off from a sub-level.
- **Ungrabbable Config Logic:** Fixed bug where `allowGrabbingSpawners` and `allowGrabbingUnbreakableBlocks` were not properly denying interactions when set to false.
- **Tag Priorities:** Fixed `grabbable` and `ungrabbable` block tags not being respected under certain configurations. The `grabbable` tag now has absolute priority over all configuration rules.

## [1.6.1]

### Fixed
- **Grab:** Fixed a bug where players could not grab sub-levels resting on top of other sub-levels.
- **Prop-Surfing:** Added detection for mechanical bearing blocks to prevent players from flying by grabbing linked bearing parts while standing on the base.

## [1.6.0]

### Added
- **Assembling/Disassembling onto sub-levels:**  You can now merge/detach a grabbed sub-level directly into another existing sub-level.
- **Grab Keybind:** Added a dedicated keybind (default G) to toggle grabbing sub-levels without needing to hold both mouse buttons.
- **Distance Adjust Keybind:** Added new keybinds (default - and =) to push or pull grabbed objects using the keyboard, as an alternative to the mouse scroll wheel.
- **Camera-Locked Rotation:** Added new configuration options to automatically rotate the grabbed object synchronously with the player's camera pitch and/or yaw.
- **Grabbable Tag and Whitelist Mode:** Added the #barehanded:grabbable block tag and a "Whitelist Mode" config option. When enabled, only explicitly tagged blocks can be grabbed.
- **Spectator Grabbing:** Added a configuration option to allow players in Spectator mode to grab and interact with sub-levels.
- **Grab Unbreakable Blocks Config:** Added an explicit configuration option to allow grabbing unbreakable blocks (like Bedrock, Barriers, or Command Blocks).
- **Config Auto-Backups:** The mod now automatically creates .backup files of your outdated configuration files before migrating them to new versions, ensuring you never lose your custom settings during an update.

### Changed
- **Physics & Elasticity:** Grab physics have been refined. Added new parameters for "Grab Elasticity", heavy object mass curves, and sway edge factors to make handling heavy objects feel more realistic.
- **Scroll Speed:** Distance adjustment speed is now dynamically reduced based on the object's mass and the player's current encumbrance, making heavy objects feel harder to pull close.
- **Input Interception:** Changed how vanilla inputs (mining, using) are suppressed while grabbing to prevent accidental block interactions and continuous punching loops much more reliably.

### Fixed & Compatibility
- **Controller Support:** Fixed an issue where using a controller would cause the grab to drop due to input state overrides. The mod now correctly reads analog triggers without breaking the controller's internal state.
- **Prop-Surfing:** Added more physics checks and tethering to prevent players from flying or infinitely accelerating while standing on or interacting with sub-levels.

## [1.5.2]

### Added
- **Dynamic Scroll Distance:** The maximum scroll distance now automatically adapts to the player's dynamic reach.

### Fixed & Compatibility
- **Vista:** Fixed a bug where the player's body and arms would become invisible when viewed through TVs while the player was in first-person mode.
- **Grab Animation Flickering:** Fixed the visual flickering that occurred on the client when grabbing sub-levels at the maximum distance of the player's reach.

## [1.5.1]

### Fixed
- **Creative Assemble:** Fixed an issue introduced in version 1.5.0 where attempting to grab an object in Creative mode would accidentally mine/break the block instead. Adjusted the client's internal tick priority to properly intercept mouse inputs before the vanilla engine processes block destruction. (thanks to @HintSystem)

## [1.5.0]

### Changed
- **Mod ID:** Changed mod id from "sablebarehanded" to "barehanded".

### Added
- **Scroll Distance Adjustment:** You can now use the mouse scroll wheel to smoothly push or pull grabbed sub-levels closer or further away.
- **Single-Button Grab Retention:** After initially grabbing an object (Left + Right Click), you can now release one of the buttons and keep holding the object as long as either mouse button remains pressed.
- **Ungrabbable Block Tags:** Added the `#barehanded:ungrabbable` block tag, allowing modpack developers to easily blacklist specific blocks via datapacks or KubeJS from being detached or grabbed.
- **Disassembly Size Limit:** Added a new configuration option to restrict the maximum number of blocks a structure can contain in order to be disassembled.
- **Spawner Config Override:** Added a direct config toggle to explicitly allow or prevent grabbing Monster Spawners, overriding the tag system for quick and easy server setup.

### Fixed & Compatibility
- **ImmediatelyFast:** Fixed a rendering issue where first-person arms would completely disappear when grabbing objects alongside the ImmediatelyFast mod.
- **Falling Blocks Fix:** Grabbing or assembling gravity-affected blocks will no longer cause them to update and fall out of the sub-level into the void.
- **Animation Stuck:** Fixed a network desync issue where players would get permanently stuck in the grabbing animation pose if they disconnected, teleported, or died while holding an object.
- **Auto Mining:** Improved input interception to prevent accidental block mining while attempting to assemble or rotate a sub-level.
- **Continuous Punching:** Fully disabled vanilla attack/use inputs while carrying objects to prevent duplicate arms and infinite punching loops with combat animation mods like Punchy or Better Combat.

## [1.4.1]

### Fixed
- **Keybind Conflict:** Changed the default 'Toggle Pivot' keybind from `Shift` to `Alt` to resolve a conflict with the vanilla Sneak action that prevented the block detachment (assembly) mechanic from triggering properly. *(Note: Players updating from older versions will need to reset the Pivot Key to default).*

## [1.4.0]

### Added
- **Sub-Level Disassembly:** You can now disassemble grabbed sub-levels either by physically slamming them into world blocks or by using a dedicated keybind.
- **Physics Place Toggle:** Added a new keybind to toggle between normal block placement and placing blocks directly as sub-levels.
- **New Config Options:** Added settings to hide the HUD overlays while grabbing, hide custom arms, and a configuration to set a maximum block limit for grabbed structures.

### Fixed
- **Animation Mods Compatibility:** Resolved rendering conflicts with animation mods like Punchy that caused duplicate arms or visual glitches in first person.
- **Continuous Punching Bug:** Fixed an engine issue where the player character would continuously play the attack animation while holding an object.
- **Third Person Animations:** Fixed and properly synchronized third-person grabbing animations so they correctly appear for all players in multiplayer via tracking events.
- **Mount/Seat Ejection:** Fixed a bug where interacting or grabbing objects would unexpectedly kick the player out of their current seat or mount.

## [1.3.3]

### Changed
- **Sable Compatibility:** Updated to support Sable 2.0.1 or later.

## [1.3.2]

### Changed
- **Sable Compatibility:** Updated to support Sable 2.0.0 (thanks to @YassiGame for the PR)

## [1.3.1]

### Fixed
- **Block Interaction:** Fixed a bug where interactable blocks with graphical user interfaces (such as Chests and Barrels) could not be grabbed because their UI would open instead.

## [1.3.0]

### Added
- **Encumbrance System:** Object weight now realistically restricts player movement speed, prevents jumping, and reduces camera sensitivity.
- **Exhaustion System:** Holding, dragging, and pulling heavy objects dynamically drains hunger based on physical effort and tension.
- **New Config Options:** Added multiple parameters in the config menu to fine-tune penalties, hunger drain, and grab physics.

### Improved
- **Grab Realism:** Refined applied force physics, improving the sense of weight, elastic tension (tether), and inertia of heavy structures.
- **Client-Server Communication:** More robust network synchronization.