# Changelog

All notable changes to this project will be documented in this file.

## [2.0.0] - 2026-12-28

> **Highlights**
> - **Immersive Hand Grabbing:** New default two-handed dynamic hand animation system where your hands track held objects, pull back to charge throws, shake under heavy loads, and physically interact with levers, cranks, and buttons.
> - **Ghost Block Disassembly Preview:** Optional real-time translucent ghost preview of the actual grabbed block(s) at the exact snapped position and cardinal rotation where they will place (green when valid, red when blocked or misaligned).
> - **Chargeable Throw (Z), Cooperative Lifting & Kinetic Damage:** Hold Z to charge throws scaled by weight, energy, and hunger, lift heavy sub-levels together with other players, and deal configurable mass/velocity impact damage.
> - **SMP Protection, Entity Attributes, Commands & Presets:** Land-claim checks (FTB Chunks, Flan, Cadmus, spawn/border), barehanded:grab_strength / barehanded:grab_reach / barehanded:max_disassemble_blocks, /barehanded commands, and one-click Quick Presets.
> - **Smoother Carrying & Lighting:** Eliminated held-object lag while walking, fixed first-person hands turning pitch black near solid blocks, and made barrels fast-lift like chests.

### Added
- **Immersive Hands:** Dynamic first-person and third-person two-handed grab animations are now the default, featuring surface-contact tracking, action impulses (throws, slams, disassembling, distance scrolling), and fine-tuning options under Client > Immersive Hands.
- **Diegetic Hand Animations (Throw Charge & Heavy Strain):** Holding Z visually pulls both hands back with building tension tremor and thrusts them forward proportionally on release. Carrying heavy loads or high tether strain above visualShakeThreshold subtly shakes and weighs down your hands as a diegetic force cue.
- **Legacy Hand Animations Toggle:** Added a Legacy Hand Animations option in Client Config to switch back to the classic outstretched pose anytime.
- **Immersive HUD Mode & Optional Crosshair Bars:** Added Immersive Mode under Client > HUD (OFF by default) to hide all mod HUD overlays and alerts, individual toggles for every permanent reminder and brief actionbar alert, optional vanilla-style crosshair bars for weight/strain (showDiegeticWeightCue, OFF by default) and throw charge (showThrowChargeBar, OFF by default), and a one-time first-grab chat tip (showFirstGrabHint).
- **Interactive Hand Anchors:** Your closer hand physically flips levers, turns rotary cranks and valves (such as Create hand cranks), and presses buttons on held objects.
- **Ghost Block Disassembly Preview:** Renders a translucent ghost of the actual grabbed block(s) (up to 256 blocks) at the exact world-grid position and orthogonal rotation where they will place on both Fabric and NeoForge (showDisassembleGhostPreview, OFF by default).
- **Chargeable Throw / Shove (Z) & Kinetic Throw Damage:** Added ThrownSubLevelTracker, ShoveGrabPacket, and rebindable SHOVE_KEY (Z). Holding Z charges the throw slower for heavier objects and low hunger (faster with super strength); releasing applies velocity scaled by weight, energy, and charge, adds hunger exhaustion (throwBaseExhaustion, throwChargeExhaustion), applies recoil on heavy throws, and deals configurable impact damage.
- **Cooperative Multi-Player Lifting:** Pools maxForce and splits encumbrance, exhaustion, and throw load across all players holding the same sub-level (enableCooperativeLifting, cooperativeForceBonusPerExtraPlayer).
- **Velocity-Gated Wind Swoosh & Tactile Feedback:** Plays a subtle wind swoosh sound when rotating a held object fast (angular speed >= 3.2 rad/s, staying silent for slow-rotating heavy objects), plus charge-scaled throw audio and impact crit feedback (enableTactileAudioAndParticles).
- **Land-Claim Protection:** Checks vanilla world border, spawn protection, mayInteract, and optional FTB Chunks, Flan, and Cadmus claims before assembling (enableLandClaimProtection).
- **Entity Attributes:** Registered barehanded:grab_strength, barehanded:grab_reach, and barehanded:max_disassemble_blocks on players via MixinPlayer.createAttributes.
- **Admin & Utility Commands:** Added /barehanded reload, /barehanded drop <targets>, /barehanded superstrength <targets> [enabled], and /barehanded inspect [target].
- **Quick Config Presets:** Added VANILLA_BALANCED, REALISTIC_HEAVY, SANDBOX_FUN, and SMP_SAFE presets at the top of Server Settings, with automatic config migrations for barehanded-server.json (v22 -> v24) and barehanded-client.json (v13 -> v17).
- **Material-Aware Audio, Sticky Blocks & Fluid Splashes:** Samples held block SoundType with randomized pitch, volume, and sound-event variation for grab, set-down, and slam cues with restrained dust bursts; plays subtle, varied rattle cues when jolting non-empty chests, barrels, or shulker boxes; makes slime and honey blocks stick to your hands on throw attempts with squelch audio and particles; and triggers water splash or lava sizzle audio, particles, and underwater drag.
- **Fragile Block Shattering on Hard Throws:** High-speed thrown impacts can shatter glass, glass panes, ice, decorated pots, and flower pots with loud shatter audio and full break particle bursts, and slamming decorated or flower pots also shatters them so Q keybind disassembly is required to set them down safely (enableFragileThrowShatter).
- **Carryable Ambient Particles & Fatigue Cues:** Carried lit campfires, torches, soul torches/lanterns, candles, furnaces, and crying obsidian emit trailing particles; carrying near max capacity adds weighty walk bob and subtle low-hunger effort cues.
- **Survival Potion Effects & Surface-Rest Assist:** Weakness reduces lifting strength, Haste and Mining Fatigue scale assembly speed, and gentle floor-proximity damping helps crates and furniture settle smoothly without bouncing.
- **Cooperative Latch Feedback & Safety Cleanup:** Co-lifters trigger a tactile latch cue and immediately re-sync reduced effective mass so hand-shake strain eases; teleports, dimension/portal changes, sleeping, and heavy ladder climbing release grabs cleanly, and underwater throws have realistic drag.
- **Config UI & Localization:** Exposed all new server and client options in BarehandedConfigScreen and synced translation keys across all 31 locales.

### Changed
- **Expanded Fast-Lifting:** Barrels (vanilla and modded c:barrels), beehives, bee nests, shulker boxes, jukeboxes, flower pots, lanterns, cakes, pumpkins, melons, TNT, hay bales, composters, note blocks, slime blocks, and honey blocks now fast-lift just like chests instead of requiring full break-time charging.
- **Walking Carry Feel:** Held objects now stay at a steady distance while walking without lunging on small steps or jumps.
- **Strength Potion Heavy-Lifting Rebalance:** Raised default `strengthLevelMultiplier` from `1.5` to `7.0` (with preset tuning and v23 -> v24 auto-migration) and scaled spring stiffness/damping, tension limits, size-lock range, and manual rotation damping with Strength (while dampening Strength's world-block pull speed boost), letting Strength I/II lift small-to-medium vehicles without altering baseline grabs.
- **Turntable Center-of-Mass Rotation & Pushback Fixes:** Anchored Center-of-Mass `[R]` rotation directly at the object's center of mass with dynamic front-surface hand re-grip (`SyncGrabStatePacket`), made Center of Mass the default pivot (`rotateAroundCenter = true`, removing automatic size-based pivot switching), made `[Alt]` toggle rotation pivot by default (`toggleRotationPivot = true`, with persistent indicators shown strictly during rotation mode), added optional `toggleRotationMode` (`false` by default, v15 -> v16 auto-migration) to make `[R]` toggleable instead of hold, paused rotation tether/impact-disassemble during rotation and settle grace (including snap slew and attached vehicle sub-levels), and gave active `[R]` / snap rotation higher torque authority while keeping turn speeds weighty.
- **Fluid Bimanual Hand Re-Grip Animations:** Upgraded immersive hands to grip across exposed adjacent blocks on multi-block structures, smoothly glide the local pivot instead of stepping between blocks, alternate hand-over-hand re-grips with staggered timing and continuous discomfort scoring (receding hand lifts first while the opposite hand stays planted), add curved 3D peel/plant arcs with wrist articulation and landing settle, and introduce subtle independent per-hand tempo, smoothing, breathing micro-sway, and rotational torque-lead.
- **Smooth Dynamic FOV & Strength Slider:** Replaced abrupt grab FOV changes with a critically damped FOV zoom transition on grab, effort changes, and release (respecting vanilla `fovEffectScale` and spyglass zoom), tightened first-person hand FOV projection sync, and added `dynamicFovStrength` (`0–200%`, default `100%`, v16 -> v17 auto-migration) under Client > Animation & Rendering.
- **Survival Snap Rotation Parity:** Balanced survival snap rotation to match non-snapped active torque and speed limits, added heavy/obstruction slew scaling and anti-windup step gating, and released grid-lock on heavy/large builds when exiting `[R]` while keeping Creative / Super Strength and light-block disassembly alignment unchanged.

### Fixed
- **First-Person Hand Darkening:** Fixed first-person hands turning pitch black when carrying or pressing against solid blocks while preserving cave, night, and shader lighting.

## [1.7.2] - 2026-12-26

> **Highlights**
> - Picking up items from the ground no longer drops the sub-level you are carrying, with a new server config option to toggle this behavior.

### Fixed
- **Item Pickup Dropping Grabbed Sub-Levels:** Picked-up items now skip the empty main-hand slot while you are actively grabbing a sub-level and route into other free inventory slots instead (or stay on the ground if no other slot is free), preventing accidental drops.

### Added
- **Prevent Item Pickup in Grabbing Hand Config:** Added the preventItemPickupInGrabbingHand server configuration option (enabled by default, with automatic migration from server config v21 to v22) in the Grab config subcategory, localized across all 31 languages.

## [1.7.1] - 2026-12-25

> **Highlights**
> - Fixed rotation tolerance limits in the config screen and enabled camera-locked rotation on both axes by default.

### Changed
- **Camera-Locked Rotation Defaults:** Enabled camera-locked rotation on both X (pitch) and Y (yaw) axes by default so grabbed objects naturally follow where you look out of the box.

### Fixed
- **Rotation Tolerance Config Limit:** Raised the maximum allowed value for both keybind and impact rotation tolerance in the in-game config screen from **45** to **90 degrees** to match server validation, so the default keybind tolerance of **55 degrees** is no longer rejected.

## [1.7.0] - 2026-12-25

> **Highlights**
> - **Snap Rotation (`V`):** Cycle snap angles on the fly to align grabbed objects cleanly with the world grid.
> - **Interact While Holding & Rotating:** Right-click levers, buttons, chests, and doors right on the sublevel you're carrying -- even while rotating it -- with proper right-hand swing animations.
> - **Sideways & Upside-Down Disassembly:** Place and merge sublevels in all 24 axis-aligned orientations, with a higher default disassembly limit of **8 blocks**.
> - **Weightier, More Predictable Physics:** Smoother carrying, controlled throwing with velocity caps, and more reliable intentional slamming.

### New Features
- **Snap Rotation Keybind (`V`):** Press `V` (rebindable) to cycle snap rotation angles while carrying an object, synced smoothly in multiplayer with a HUD indicator showing your active snap state.
- **Throwing & Safe Speed Caps:** Letting go of a moving object now gives it a satisfying, weight-aware throw while capping extreme launch and spin speeds so heavy structures stay under control.
- **Interact With Held Sublevels:** You can now right-click usable blocks on a sublevel you're actively holding, complete with a contextual HUD prompt that only shows up when you're actually aiming at something interactable.
- **Expanded Disassembly Limit:** Raised the default maximum disassembly size from **6** to **8 blocks** (with automatic config migration for existing worlds).

### Physics & Controls
- **Smoother, Weightier Grab Feel:** Overhauled carrying physics with critically damped tracking, more realistic torque and inertia on heavy objects, separate vertical lift and horizontal drag tuning, and a close-carry leverage bonus when pulling objects near your body.
- **Angle-Scaled Snap Rotation:** Snap mode now uses raw mouse movement so heavy objects still feel responsive to snap, scales the snap threshold gently with your chosen angle (15, 45, 90 degrees), and gates rotation to your dominant axis to prevent accidental wrong-way or double snaps.
- **Refined Encumbrance:** Adjusted how heavy loads slow your movement and scale your throw strength for a more natural sense of weight.
- **More Reliable Impact Disassembly:** Tuned slam detection and player intent checks so intentional camera-flick slams break objects apart consistently without triggering accidentally during normal carrying.

### Disassembly & Building
- **All 24 Cube Orientations:** You can now disassemble into the world and merge into other sublevels even when an object is tilted sideways or upside down, automatically remapping directional blocks (such as stairs, logs, levers, and buttons) to match their visual orientation.
- **Smart Handling of Fragile Blocks:** Non-solid attachments like levers, buttons, torches, redstone wire, grass, and flowers no longer block disassembly or leave awkward gaps. They clear or drop cleanly when structural blocks snap onto the grid, and they can no longer keep a structure floating on their own.
- **Replaceable Flora Clearing:** Tall grass, ferns, flowers, and similar replaceable plants are now cleared cleanly during both pulling and disassembly instead of blocking placement.
- **Cleaner Multiblock Rip-Offs:** Pulling attached or multiblock structures off existing sublevels now stages blocks more safely so everything stays intact without leaving stray items behind.

### Interactions & Animations
- **Interact While Rotating:** You can now use interactable blocks on a grabbed sublevel even while holding the rotate or pivot keys -- no more letting go of rotation just to flip a lever or press a button.
- **Right-Hand Swing & Use Animation:** Fixed the right hand staying frozen during held-sublevel interactions; your hand now plays its natural swing/use animation in both first-person and third-person while keeping the grabbing pose active.
- **Smarter HUD Prompts:** Tightened held-sublevel interaction hints so they stay hidden when looking at air, out-of-range targets, or non-interactable blocks, and fixed overlapping HUD hints across GUI scales.

### Bug Fixes
- **Item Duplication & Exploits:** Fixed duplication bugs when disassembling, merging, or ripping off dependent blocks and flora. Added safer atomic rip-off handling, reach checks on physics placement, payload validation against invalid numbers, and stronger dedicated-server collision safety.
- **Physics & Alignment:** Fixed anchor-relative offset clamping, used real block shapes for centering asymmetric blocks when grabbed, corrected 3D rotation alignment and merge bounds, and fixed relative orientation and tension ordering.
- **Rendering & State Cleanup:** Fixed rare player renderer errors, improved state cleanup on render exceptions, deduplicated ghost-state tracking, ensured mixin compatibility with Java 21, and properly reset arm transitions and input states on disconnect, respawn, or menu holds.

### Configuration & Localization
- **New In-Game Config Options:** Exposed the new snap rotation, throwing velocity cap, heavy-physics, and leverage settings directly in the configuration screen with tooltips and automatic migration from older server config versions (v13-v18).
- **Config Validation:** Added stricter sanitization guards to keep saved and synced configuration values within safe ranges.
- **30 Locales Updated:** Added all 27 new configuration and HUD translation keys across all 30 non-English language files (404/404 keys matching `en_us.json`), and fixed a tooltip key typo in Simplified and Traditional Chinese (`zh_cn`, `zh_hk`, `zh_tw`).

### Developer / API
- **Disassembly Lifecycle Events:** Added and wired `BarehandedEvents.onBeforeDisassemble` and `BarehandedEvents.onDisassemble`, alongside `BarehandedEvents.fireOnGrab`.
- **Listener Safety & Logging:** Replaced stream-based event dispatch in `BarehandedAPI` and `BarehandedEvents` with guarded loops that catch `Throwable` and log via `Constants.LOG.error`, ensuring faulty third-party listeners cannot crash server ticks.
- **Registry, Caching & Compat:** Replaced deprecated block key lookups with `BuiltInRegistries.BLOCK.getKey`, made `GrabSessionHelper` cache sets immutable (`Set.copyOf`), improved `NeoForgeRagdollCompat` performance and owner matching, and added clean lifecycle cleanup across Fabric and NeoForge entrypoints.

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
