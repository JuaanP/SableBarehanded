package dev.juaanp.barehanded.client;

import dev.juaanp.barehanded.client.handler.ClientInteractionHandler;
import dev.juaanp.barehanded.compat.SimulatedCompatHelper;
import dev.juaanp.barehanded.config.ClientConfig;
import dev.juaanp.barehanded.config.ServerConfig;
import dev.juaanp.barehanded.mixin.accesor.MultiPlayerGameModeAccessor;
import dev.juaanp.barehanded.physics.GrabPhysicsController;
import dev.juaanp.barehanded.platform.Services;
import dev.juaanp.barehanded.util.AssemblyBehaviorHelper;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.player.Player;
import org.joml.Vector3d;

/**
 * Coordinates client-side grab, assembly, rotation, disassembly, and lifecycle reset logic each tick.
 */
public class ClientTickOrchestrator {
    private static Level lastLevel = null;
    private static Player lastPlayer = null;
    private static boolean wasDisassembleKeyDown = false;
    private static boolean wasAssemblingLastTick = false;
    private static float lastSentPullIntensity = -1.0F;
    private static float lastSentChargeProgress = -1.0F;
    private static int ticksSinceAssemblySync = 0;
    private static net.minecraft.core.BlockPos lastSentAssemblyTarget = null;
    private static boolean wasAltDownLastTick = false;
private static boolean wasShoveKeyDown = false;

    /**
     * Resets all client grab, input, assembly, and payload state.
     */
    public static void reset() {
        onClientDisconnect();
    }

    /**
     * Clears all client-side state when disconnecting from a world or server.
     */
public static void onClientDisconnect() {
ClientGrabSession.reset();
ClientGrabSession.resetFovSmoothing();
ClientAssemblyTracker.reset();
ClientInputTracker.reset();
ClientPayloadHandler.reset();
KeyBindings.reset();
dev.juaanp.barehanded.client.handler.ImmersiveHandGrabState.reset();
wasDisassembleKeyDown = false;
wasAssemblingLastTick = false;
wasAltDownLastTick = false;
lastLevel = null;
lastPlayer = null;
}

    /**
     * Checks whether the given key mapping is currently pressed, polling GLFW directly when needed.
     *
     * @param mapping the key mapping to inspect
     * @return {@code true} if the mapped key or mouse button is currently down
     */
    public static boolean isActionDown(net.minecraft.client.KeyMapping mapping) {
        if (mapping == null) return false;
        if (mapping.isDown()) return true;
        if (mapping.isUnbound()) return false;

        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) return false;

        com.mojang.blaze3d.platform.InputConstants.Key key = com.mojang.blaze3d.platform.InputConstants.getKey(mapping.saveString());
        if (key.getValue() == com.mojang.blaze3d.platform.InputConstants.UNKNOWN.getValue()) return false;
        long window = mc.getWindow().getWindow();

        if (key.getType() == com.mojang.blaze3d.platform.InputConstants.Type.MOUSE) {
            return org.lwjgl.glfw.GLFW.glfwGetMouseButton(window, key.getValue()) == org.lwjgl.glfw.GLFW.GLFW_PRESS;
        } else if (key.getType() == com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM) {
            return org.lwjgl.glfw.GLFW.glfwGetKey(window, key.getValue()) == org.lwjgl.glfw.GLFW.GLFW_PRESS;
        }
        return false;
    }

    /**
     * Runs one client tick for grab lifecycle, input gating, assembly charging, rotation, and disassembly sync.
     *
     * @param mc the active Minecraft client instance
     */
public static void tick(Minecraft mc) {
if (mc == null || mc.player == null || mc.level == null) {
onClientDisconnect();
return;
}
        ClientPayloadHandler.GRABBING_PLAYERS.removeIf(uuid -> mc.level.getPlayerByUUID(uuid) == null);
        ClientPayloadHandler.ASSEMBLING_PLAYERS.removeIf(uuid -> mc.level.getPlayerByUUID(uuid) == null);

        if (mc.level != lastLevel || mc.player != lastPlayer) {
            ClientGrabSession.forceResetAndNotify();
            ClientGrabSession.resetFovSmoothing();
            ClientAssemblyTracker.reset();
            ClientInputTracker.reset();
            ClientPayloadHandler.clear();
            wasDisassembleKeyDown = false;
            if (wasAssemblingLastTick) {
                Services.NETWORK.sendAssemblyStateToServer(false);
                wasAssemblingLastTick = false;
            }
            if (wasAltDownLastTick) {
                Services.NETWORK.sendAltStateToServer(false);
                wasAltDownLastTick = false;
            }
            lastLevel = mc.level;
            lastPlayer = mc.player;
        }

        if (!mc.player.isAlive()) {
            if (ClientGrabSession.isHoldingGrab || ClientGrabSession.isWaitingForGrabSync) {
                ClientGrabSession.forceResetAndNotify();
            }
            ClientAssemblyTracker.cancel();
            ClientInputTracker.reset();
            wasDisassembleKeyDown = false;
            if (wasAssemblingLastTick) {
                Services.NETWORK.sendAssemblyStateToServer(false);
                wasAssemblingLastTick = false;
            }
            if (wasAltDownLastTick) {
                Services.NETWORK.sendAltStateToServer(false);
                wasAltDownLastTick = false;
            }
            return;
        }

        ClientGrabSession.tickDynamicFov(mc.player);

        if (ClientGrabSession.isWaitingForGrabSync) {
            ClientGrabSession.waitingTicks++;
            if (ClientGrabSession.waitingTicks > 40) {
                ClientGrabSession.forceResetAndNotify();
            }
        }

        if (ClientGrabSession.isHoldingGrab) {
            mc.player.yBodyRot = mc.player.yHeadRot;
            mc.player.yBodyRotO = mc.player.yHeadRotO;
            ClientGrabSession.tickTetherStrain(mc.player);

            if (ServerConfig.INSTANCE.enableDistanceScroll) {
                double distanceDelta = 0.0;
if (isActionDown(KeyBindings.PULL_KEY)) distanceDelta -= ClientConfig.INSTANCE.scrollDistanceSensitivity * 0.25;
if (isActionDown(KeyBindings.PUSH_KEY)) distanceDelta += ClientConfig.INSTANCE.scrollDistanceSensitivity * 0.25;
if (distanceDelta != 0.0) {
dev.juaanp.barehanded.client.handler.ImmersiveHandGrabState.triggerPullPushImpulse(distanceDelta);
ClientGrabSession.recordDistanceInput(Math.abs(distanceDelta));
            Services.NETWORK.sendAdjustDistance(distanceDelta);
}
}

if (!ClientGrabSession.isWaitingForGrabSync && ClientGrabSession.grabbedSubLevelId != null) {
SubLevelContainer container = SubLevelContainer.getContainer(mc.level);
SubLevel grabbed = container != null ? container.getSubLevel(ClientGrabSession.grabbedSubLevelId) : null;
if (grabbed == null || grabbed.isRemoved()) {
dev.juaanp.barehanded.client.handler.ImmersiveHandGrabState.triggerServerStopOrSlamImpulse();
ClientGrabSession.forceResetAndNotify();
}
}
}

        if (mc.screen != null) {
            ClientInputTracker.cancelPendingPivotTap();
            ClientInputTracker.clearRotateToggle();
            boolean isDeathOrDead = mc.screen instanceof net.minecraft.client.gui.screens.DeathScreen || !mc.player.isAlive();
            if (isDeathOrDead) {
                if (ClientGrabSession.isHoldingGrab || ClientGrabSession.isWaitingForGrabSync) {
                    ClientGrabSession.forceResetAndNotify();
                }
                ClientInputTracker.heldThroughMenu = false;
                ClientInputTracker.grabToggleActive = false;
                ClientInputTracker.awaitingInitialUseRelease = false;
            } else if (ClientGrabSession.isHoldingGrab) {
                ClientInputTracker.heldThroughMenu = true;
                ClientInputTracker.grabToggleActive = true;
                ClientInputTracker.awaitingInitialUseRelease = true;
            } else if (ClientGrabSession.isWaitingForGrabSync) {
                ClientGrabSession.forceResetAndNotify();
            }
            ClientAssemblyTracker.cancel();
            ClientInputTracker.suppressMiningUntilRelease = false;
            ClientInputTracker.suppressUseUntilRelease = false;
            ClientInputTracker.pendingYaw = 0.0;
            ClientInputTracker.pendingPitch = 0.0;
            if (wasAssemblingLastTick) {
                Services.NETWORK.sendAssemblyStateToServer(false);
                wasAssemblingLastTick = false;
            }
            return;
        }

        ClientAssemblyTracker.tickAssemblyTether(mc);

        boolean attackDown = isActionDown(mc.options.keyAttack);
        boolean useDown = isActionDown(mc.options.keyUse);
        boolean bothDown = attackDown && useDown;
        boolean eitherDown = attackDown || useDown;

        boolean isGrabbingOrAssembling = ClientAssemblyTracker.isActive() || ClientGrabSession.isHoldingGrab || ClientGrabSession.isWaitingForGrabSync;
        if (!isGrabbingOrAssembling) {
            ClientInputTracker.awaitingInitialUseRelease = false;
            ClientInputTracker.heldThroughMenu = false;
        } else if (ClientGrabSession.isHoldingGrab && !ClientGrabSession.isWaitingForGrabSync && !ClientAssemblyTracker.isActive() && !useDown) {
            ClientInputTracker.awaitingInitialUseRelease = false;
        }

        boolean allowingHeldSubLevelUse = !ClientInputTracker.suppressUseUntilRelease
                && !ClientInputTracker.awaitingInitialUseRelease
                && ClientInteractionHandler.canInteractWithHeldSubLevel(mc, mc.hitResult);

        if (isGrabbingOrAssembling && attackDown) {
            ClientInputTracker.suppressMiningUntilRelease = true;
        }

        if (isGrabbingOrAssembling && useDown && (!allowingHeldSubLevelUse || ClientInputTracker.awaitingInitialUseRelease)) {
            ClientInputTracker.suppressUseUntilRelease = true;
        }

        if (!attackDown) {
            ClientInputTracker.suppressMiningUntilRelease = false;
        }

        if (!useDown) {
            ClientInputTracker.suppressUseUntilRelease = false;
        }

        if (ClientInputTracker.suppressMiningUntilRelease) {
            if (mc.gameMode != null) {
                mc.gameMode.stopDestroyBlock();
            }
        }

        if (ClientInputTracker.suppressUseUntilRelease) {
            mc.options.keyUse.setDown(false);
        }

        boolean grabKeyPressed = isActionDown(KeyBindings.GRAB_KEY);
        boolean isSneaking = mc.player.isShiftKeyDown();
        boolean isAltDown = isActionDown(KeyBindings.PIVOT_KEY);

        if (isAltDown != wasAltDownLastTick) {
            Services.NETWORK.sendAltStateToServer(isAltDown);
            wasAltDownLastTick = isAltDown;
        }

        boolean isGrabbingState = ClientGrabSession.isHoldingGrab || ClientGrabSession.isWaitingForGrabSync || ClientAssemblyTracker.isActive();

        if (isGrabbingState) {
            SimulatedCompatHelper.stopClientHoldInteraction();
        }

        if (ClientGrabSession.isHoldingGrab && !ClientGrabSession.isWaitingForGrabSync
&& !mc.player.isCreative() && !mc.player.isSpectator()) {
double heavyRatio = ClientGrabSession.getEncumbranceRatio(mc.player);
if (heavyRatio >= 0.78) {
if (mc.player.getDeltaMovement().horizontalDistanceSqr() > 0.002) {
float extraBob = (float) (0.014 * net.minecraft.util.Mth.clamp((heavyRatio - 0.75) / 0.25, 0.0, 1.0));
mc.player.bob = Math.min(0.1F, mc.player.bob + extraBob);
}
if (mc.player.getFoodData().getFoodLevel() <= 8 && ServerConfig.INSTANCE.enableTactileAudioAndParticles) {
if (ClientGrabSession.fatigueCueCooldownTicks > 0) {
ClientGrabSession.fatigueCueCooldownTicks--;
} else {
mc.player.playSound(net.minecraft.sounds.SoundEvents.WIND_CHARGE_THROW, 0.045f, 0.44f);
float t = (float) net.minecraft.util.Mth.clamp((heavyRatio - 0.78) / 0.22, 0.0, 1.0);
ClientGrabSession.fatigueCueCooldownTicks = Math.round(net.minecraft.util.Mth.lerp(t, 70.0f, 45.0f));
}
}
}
}
boolean shoveDown = isActionDown(KeyBindings.SHOVE_KEY);
if (ClientGrabSession.isHoldingGrab && !ClientGrabSession.isWaitingForGrabSync) {
if (shoveDown) {
if (!ClientGrabSession.isChargingThrow) {
ClientGrabSession.isChargingThrow = true;
ClientGrabSession.throwChargeProgress = 0.0f;
}
boolean superStrength = dev.juaanp.barehanded.physics.GrabSession.hasSuperStrength(mc.player);
double encRatio = ClientGrabSession.getEncumbranceRatio(mc.player);
double massSpeedFactor = superStrength ? 1.5 : net.minecraft.util.Mth.lerp(encRatio, 1.0, 0.35);
if (!superStrength && ServerConfig.INSTANCE.enableExhaustion
&& !mc.player.isCreative() && !mc.player.isSpectator()
&& mc.player.getFoodData().getFoodLevel() <= 4) {
massSpeedFactor *= 0.55;
}
double maxChargeTicks = Math.max(4.0, ServerConfig.INSTANCE.throwMaxChargeTicks);
ClientGrabSession.throwChargeProgress = net.minecraft.util.Mth.clamp(
ClientGrabSession.throwChargeProgress + (float) (massSpeedFactor / maxChargeTicks),
0.0f, 1.0f);
} else if (ClientGrabSession.isChargingThrow) {
float chargeToSend = ClientGrabSession.throwChargeProgress;
ClientGrabSession.isChargingThrow = false;
ClientGrabSession.throwChargeProgress = 0.0f;
dev.juaanp.barehanded.client.handler.ImmersiveHandGrabState.triggerChargedThrowImpulse(mc.player, chargeToSend);
Services.NETWORK.sendShoveGrabRequest(chargeToSend);
}
} else {
ClientGrabSession.isChargingThrow = false;
ClientGrabSession.throwChargeProgress = 0.0f;
}
wasShoveKeyDown = shoveDown;



    ClientInputTracker.tickDebounce(eitherDown, bothDown, grabKeyPressed);


        boolean isTryingToGrab = bothDown || ClientInputTracker.grabToggleActive;
        boolean isMaintainingGrab = eitherDown || ClientInputTracker.grabToggleActive;

        if (isTryingToGrab && !isGrabbingState && SimulatedCompatHelper.isClientHoldInteractionActive()) {
            ClientInputTracker.grabToggleActive = false;
            isTryingToGrab = false;
        }

        if (isTryingToGrab && !isGrabbingState && mc.player.getMainHandItem().isEmpty() && ClientInputTracker.canInitiateGrab()) {
            if (!ClientAssemblyTracker.isActive()) {
                double reach = GrabPhysicsController.getGrabReach(mc.player);
                HitResult hit = mc.player.pick(reach, 0.0f, false);

                if (hit != null && hit.getType() == HitResult.Type.BLOCK) {
                    BlockHitResult blockHit = (BlockHitResult) hit;
                    BlockPos currentPos = blockHit.getBlockPos();
                    Vec3 blockCenter = Vec3.atCenterOf(currentPos);
                    double distanceToHit = mc.player.getEyePosition().distanceTo(blockCenter);
                    BlockState state = mc.level.getBlockState(currentPos);
                    boolean isIgnored = AssemblyBehaviorHelper.isIgnored(mc.level, currentPos, state);
                    Vector3d hitPos = new Vector3d(blockHit.getLocation().x, blockHit.getLocation().y, blockHit.getLocation().z);

                    boolean preventDueToMining = false;
                    if (ClientConfig.INSTANCE.preventAssemblyWhenMining && mc.gameMode != null) {
                        float miningProgress = ((MultiPlayerGameModeAccessor) mc.gameMode).getDestroyProgress();
                        if (miningProgress > ClientConfig.INSTANCE.barehandedAssemblyMiningThreshold) preventDueToMining = true;
                    }

                    boolean isSubLevel = Sable.HELPER.getContaining(mc.level, currentPos) != null
                            || Sable.HELPER.getContaining(mc.level, hitPos) != null;
                    boolean viaGrabKey = ClientInputTracker.grabToggleActive && !bothDown;

                    if (isSubLevel) {
                        if (ClientConfig.INSTANCE.enableClientAssembly && (isSneaking || viaGrabKey) && isAltDown && ServerConfig.INSTANCE.enableRipOffBlocks) {
                            ClientAssemblyTracker.tryStartAssembly(mc, blockHit, isSneaking, isAltDown, viaGrabKey);
                            if (ClientAssemblyTracker.isActive()) {
                                ClientInputTracker.awaitingInitialUseRelease = true;
                                if (useDown) {
                                    ClientInputTracker.suppressUseUntilRelease = true;
                                    mc.options.keyUse.setDown(false);
                                }
                            }
                        } else {
                            Services.NETWORK.sendRequestGrab(currentPos);
                            ClientGrabSession.startWaiting();
                            ClientInputTracker.awaitingInitialUseRelease = true;
                            if (useDown) {
                                ClientInputTracker.suppressUseUntilRelease = true;
                                mc.options.keyUse.setDown(false);
                            }
                            if (mc.gameMode != null) mc.gameMode.stopDestroyBlock();
                            ClientAssemblyTracker.reset();
                        }
                    } else if (ClientConfig.INSTANCE.enableClientAssembly && (isSneaking || viaGrabKey) && ServerConfig.INSTANCE.enableBarehandedAssembly && distanceToHit <= ServerConfig.INSTANCE.barehandedAssemblyMaxDistance && !isIgnored && !preventDueToMining) {
                        ClientAssemblyTracker.tryStartAssembly(mc, blockHit, isSneaking, isAltDown, viaGrabKey);
                        if (ClientAssemblyTracker.isActive()) {
                            ClientInputTracker.awaitingInitialUseRelease = true;
                            if (useDown) {
                                ClientInputTracker.suppressUseUntilRelease = true;
                                mc.options.keyUse.setDown(false);
                            }
                        }
                    }
                }
            }
        } else if (ClientAssemblyTracker.isActive()) {
            if (isMaintainingGrab) {
                ClientAssemblyTracker.tickCharge(mc, isSneaking);
            } else {
ClientAssemblyTracker.cancel();
}
} else if (!isMaintainingGrab && (ClientGrabSession.isHoldingGrab || ClientGrabSession.isWaitingForGrabSync)) {
if (ClientGrabSession.isHoldingGrab) {
dev.juaanp.barehanded.client.handler.ImmersiveHandGrabState.triggerReleaseOrThrowImpulse(mc.player);
}
ClientGrabSession.forceResetAndNotify();
ClientAssemblyTracker.reset();
} else if (ClientGrabSession.isHoldingGrab && !mc.player.getMainHandItem().isEmpty()) {
dev.juaanp.barehanded.client.handler.ImmersiveHandGrabState.triggerReleaseOrThrowImpulse(mc.player);
ClientGrabSession.forceResetAndNotify();
ClientInputTracker.grabToggleActive = false;
}

if (ClientInputTracker.grabToggleActive && !ClientGrabSession.isHoldingGrab
&& !ClientGrabSession.isWaitingForGrabSync && !ClientAssemblyTracker.isActive()) {
ClientInputTracker.grabToggleActive = false;
}

        boolean isRotateKeyDown = ClientInputTracker.isRotationModeActive();
        boolean snapStateChanged = ClientInputTracker.consumeSnapStateDirty();
        if (!Double.isFinite(ClientInputTracker.pendingYaw)) ClientInputTracker.pendingYaw = 0.0;
        if (!Double.isFinite(ClientInputTracker.pendingPitch)) ClientInputTracker.pendingPitch = 0.0;
        if (ClientGrabSession.isHoldingGrab && ServerConfig.INSTANCE.enableRotation
                && (isRotateKeyDown || snapStateChanged || ClientInputTracker.pendingYaw != 0.0 || ClientInputTracker.pendingPitch != 0.0)) {
            boolean useCenter = ClientGrabSession.isEffectiveCenterPivot(isAltDown);
            float snapAngle = ClientInputTracker.getActiveSnapAngleDegrees();
            ClientGrabSession.recordRotateInput(Math.hypot(ClientInputTracker.pendingYaw, ClientInputTracker.pendingPitch));
            Services.NETWORK.sendRotateGrab(ClientInputTracker.pendingYaw, ClientInputTracker.pendingPitch, useCenter, snapAngle);

            ClientInputTracker.pendingYaw = 0.0;
            ClientInputTracker.pendingPitch = 0.0;
        } else if (!ClientGrabSession.isHoldingGrab || !ServerConfig.INSTANCE.enableRotation) {
            ClientInputTracker.pendingYaw = 0.0;
            ClientInputTracker.pendingPitch = 0.0;
        }

boolean isDisassembleKeyDown = ClientConfig.INSTANCE.enableClientDisassembly
&& ServerConfig.INSTANCE.enableKeybindDisassemble
&& isActionDown(KeyBindings.DISASSEMBLE_KEY);
if (ClientGrabSession.isHoldingGrab && isDisassembleKeyDown && !wasDisassembleKeyDown) {
dev.juaanp.barehanded.client.handler.ImmersiveHandGrabState.triggerDisassembleImpulse();
Services.NETWORK.sendDisassembleRequest(isAltDown);
}
wasDisassembleKeyDown = isDisassembleKeyDown;
        boolean currentAssemblyState = ClientAssemblyTracker.isActive();
        if (currentAssemblyState) {
            float pull = Float.isFinite(ClientAssemblyTracker.smoothPullIntensity) ? Math.max(0.0F, Math.min(1.0F, ClientAssemblyTracker.smoothPullIntensity)) : 0.0F;
            float maxTicks = Math.max(1.0F, (float) ClientAssemblyTracker.currentRequiredAssemblyTicks);
            float charge = Math.max(0.0F, Math.min(1.0F, (float) ClientAssemblyTracker.assemblyChargeTicks / maxTicks));
            ticksSinceAssemblySync++;
            boolean hasTarget = ClientAssemblyTracker.assemblyTargetPos != null && ClientAssemblyTracker.assemblySubLevel == null;
            net.minecraft.core.BlockPos targetPos = hasTarget ? ClientAssemblyTracker.assemblyTargetPos : net.minecraft.core.BlockPos.ZERO;
            boolean targetChanged = hasTarget ? !targetPos.equals(lastSentAssemblyTarget) : lastSentAssemblyTarget != null;
            if (!wasAssemblingLastTick || targetChanged || Math.abs(pull - lastSentPullIntensity) >= 0.05F || Math.abs(charge - lastSentChargeProgress) >= 0.05F || ticksSinceAssemblySync >= 10) {
                Services.NETWORK.sendAssemblyStateToServer(true, pull, charge, hasTarget, targetPos);
                lastSentPullIntensity = pull;
                lastSentChargeProgress = charge;
                lastSentAssemblyTarget = hasTarget ? targetPos : null;
                ticksSinceAssemblySync = 0;
            }
            wasAssemblingLastTick = true;
        } else if (wasAssemblingLastTick) {
            Services.NETWORK.sendAssemblyStateToServer(false, 0.0F, 0.0F, false, net.minecraft.core.BlockPos.ZERO);
            wasAssemblingLastTick = false;
            lastSentPullIntensity = -1.0F;
            lastSentChargeProgress = -1.0F;
            lastSentAssemblyTarget = null;
            ticksSinceAssemblySync = 0;
        }
        dev.juaanp.barehanded.client.handler.AssemblyParticleHandler.tickRemoteAssemblyParticles(mc);
    }
}
