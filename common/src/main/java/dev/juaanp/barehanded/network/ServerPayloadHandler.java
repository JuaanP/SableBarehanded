package dev.juaanp.barehanded.network;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import dev.juaanp.barehanded.Constants;
import dev.juaanp.barehanded.config.ServerConfig;
import dev.juaanp.barehanded.physics.*;
import dev.juaanp.barehanded.platform.Services;
import dev.juaanp.barehanded.util.AssemblyBehaviorHelper;
import dev.juaanp.barehanded.util.GrabSessionHelper;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

import java.util.List;

/**
 * Server-side handlers for incoming Barehanded network payloads with validation and permission checks.
 */
public class ServerPayloadHandler {
    private static final Gson GSON = new Gson();
    private static final double DEFAULT_BLOCK_REACH = 4.5;
    private static final double PHYSICS_PLACE_REACH_GRACE = 1.5;

    private static void sendStopIfNotGrabbing(ServerPlayer player) {
        if (player != null && !ServerGrabManager.isPlayerGrabbing(player)) {
            Services.NETWORK.sendStopGrabbingAnimation(player);
        }
    }

    /**
     * Handles a client request to grab an existing sub-level at the target block position.
     *
     * @param player the requesting player
     * @param packet the grab request payload
     */
    public static void handleRequestGrab(ServerPlayer player, RequestGrabPacket packet) {
        if (player == null || packet == null || packet.blockPos() == null) return;
        GrabActionHandler.startGrabbing(player, packet.blockPos());
    }

    /**
     * Handles a client request to assemble world blocks and immediately grab the resulting sub-level.
     *
     * @param player the requesting player
     * @param packet the assemble-and-grab payload
     */
    public static void handleAssembleGrab(ServerPlayer player, AssembleGrabPacket packet) {
        if (player == null || packet == null || packet.blockPos() == null) return;
        GrabActionHandler.assembleAndGrab(player, packet.blockPos(), packet.unsneakOnTreeBreak());
    }

    /**
     * Handles a client rotation input packet after validating that all numeric values are finite.
     *
     * @param player the sending player
     * @param packet the rotation delta and snap angle payload
     */
    public static void handleRotateGrab(ServerPlayer player, RotateGrabPacket packet) {
        if (player == null || packet == null) return;
        if (!Double.isFinite(packet.deltaX()) || !Double.isFinite(packet.deltaY()) || !Float.isFinite(packet.snapAngleDegrees())) {
            return;
        }
        GrabRotationController.applyRotation(player, packet.deltaX(), packet.deltaY(), packet.rotateAroundCenter(), packet.snapAngleDegrees());
    }

    /**
     * Handles a client request to disassemble their currently held sub-level.
     *
     * @param packet the disassemble request payload
     * @param player the requesting player
     */
    public static void handleDisassembleRequest(DisassembleRequestPacket packet, ServerPlayer player) {
        if (player == null || packet == null) return;
        GrabSession grab = ServerGrabManager.getGrabSession(player);
        if (grab != null && grab.subLevel != null && !grab.subLevel.isRemoved()) {
            KeybindDisassembleHandler.attemptDisassemble(player, grab.subLevel, packet.isAltDown());
        }
    }

    /**
     * Updates the modifier key (ALT) state on the player's active grab session.
     *
     * @param packet the modifier state payload
     * @param player the sending player
     */
    public static void handleAltState(AltStateC2SPacket packet, ServerPlayer player) {
        if (player == null || packet == null) return;
        GrabSession grab = ServerGrabManager.getGrabSession(player);
        if (grab != null) {
            grab.isAltDown = packet.isAltDown();
        }
    }

    /**
     * Stops the player's active grab session.
     *
     * @param player the sending player
     * @param packet the stop-grabbing payload
     */
    public static void handleStopGrabbing(ServerPlayer player, StopGrabbingPacket packet) {
        if (player == null || packet == null) return;
        ServerGrabManager.stopGrabbing(player.getUUID());
    }

    /**
     * Handles a client request to place a block as a physics sub-level within validated reach.
     *
     * @param player the requesting player
     * @param packet the placement target and hand payload
     */
    public static void handlePhysicsPlaceRequest(ServerPlayer player, PhysicsPlaceRequestPacket packet) {
        if (player == null || packet == null) return;
        if (!ServerConfig.INSTANCE.enablePhysicsBlockPlacement || packet.pos() == null || packet.face() == null) {
            sendStopIfNotGrabbing(player);
            return;
        }

        if (player.isSpectator() || player.isRemoved() || !player.isAlive()) {
            sendStopIfNotGrabbing(player);
            return;
        }

        InteractionHand hand = packet.isMainHand() ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        ItemStack stack = player.getItemInHand(hand);

        if (stack.isEmpty() || !(stack.getItem() instanceof BlockItem blockItem)) {
            sendStopIfNotGrabbing(player);
            return;
        }

        AttributeInstance reachAttr = player.getAttribute(Attributes.BLOCK_INTERACTION_RANGE);
        double baseReach = (reachAttr != null && Double.isFinite(reachAttr.getValue()))
            ? reachAttr.getValue()
            : DEFAULT_BLOCK_REACH;
        double maxReach = Math.max(0.0, baseReach) + PHYSICS_PLACE_REACH_GRACE;
        double maxReachSq = maxReach * maxReach;

        SubLevel hitSubLevel = Sable.HELPER.getContaining(player.level(), packet.pos());
        if (hitSubLevel instanceof ServerSubLevel serverSubLevel) {
            ServerLevel level = (ServerLevel) player.level();
            BlockState stateToPlace = blockItem.getBlock().defaultBlockState();

            Vector3d localHit = new Vector3d(packet.pos().getX() + 0.5, packet.pos().getY() + 0.5, packet.pos().getZ() + 0.5);
            Vector3d globalHit = serverSubLevel.logicalPose().transformPosition(localHit);

            if (!Double.isFinite(globalHit.x) || !Double.isFinite(globalHit.y) || !Double.isFinite(globalHit.z)
                || player.getEyePosition().distanceToSqr(globalHit.x, globalHit.y, globalHit.z) > maxReachSq) {
                sendStopIfNotGrabbing(player);
                return;
            }

            BlockPos placePos = BlockPos.containing(
                globalHit.x + packet.face().getStepX(),
                globalHit.y + packet.face().getStepY(),
                globalHit.z + packet.face().getStepZ()
            );

            if (!level.isInWorldBounds(placePos) || !level.isLoaded(placePos)
                || AssemblyBehaviorHelper.isIgnored(level, placePos, stateToPlace)) {
                sendStopIfNotGrabbing(player);
                return;
            }

            BlockState previousState = level.getBlockState(placePos);
            if (previousState.canBeReplaced()) {
                level.setBlock(placePos, stateToPlace, 3);
                SubLevel newSubLevel = SubLevelAssemblyHelper.assembleBlocks(
                    level, placePos, List.of(placePos), BoundingBox3i.from(List.of(placePos))
                );

                if (newSubLevel != null) {
                    if (!player.isCreative()) stack.shrink(1);
                    level.playSound(null, placePos, stateToPlace.getSoundType().getPlaceSound(), SoundSource.BLOCKS, 1.0f, 0.8f);
                } else {
                    level.setBlock(placePos, previousState, 3);
                }
            }
            sendStopIfNotGrabbing(player);
            return;
        }

        if (!player.level().isLoaded(packet.pos())
                || player.getEyePosition().distanceToSqr(Vec3.atCenterOf(packet.pos())) > maxReachSq) {
            sendStopIfNotGrabbing(player);
            return;
        }

        BlockHitResult hitResult = new BlockHitResult(
            Vec3.atCenterOf(packet.pos()),
            packet.face(), packet.pos(), false
        );

        UseOnContext useOnContext = new UseOnContext(player, hand, hitResult);

        ServerGrabManager.markPendingPhysicsPlacement(player);
        try {
            stack.useOn(useOnContext);
        } finally {
            ServerGrabManager.clearPendingPhysicsPlacement(player);
        }

        sendStopIfNotGrabbing(player);
    }

    /**
     * Applies an authorized server configuration update from a singleplayer host or operator (level 2+).
     * Validates payload length, JSON object structure, and sanitizes all fields before saving and broadcasting.
     *
     * @param player the sending player
     * @param packet the serialized config update payload
     */
    public static void handleUpdateServerConfig(ServerPlayer player, UpdateServerConfigPacket packet) {
        if (player == null || player.server == null || packet == null) return;

        boolean isHost = player.server.isSingleplayerOwner(player.getGameProfile());
        if (!isHost && !player.hasPermissions(2)) {
            Constants.LOG.warn("Rejected unauthorized server config update from {}", player.getGameProfile().getName());
            return;
        }

        String rawJson = packet.json();
        if (rawJson == null || rawJson.isBlank()) {
            Constants.LOG.warn("Rejected empty server config update from {}", player.getGameProfile().getName());
            return;
        }
        if (rawJson.length() > UpdateServerConfigPacket.MAX_JSON_LENGTH) {
            Constants.LOG.warn("Rejected oversized server config update ({} chars) from {}", rawJson.length(), player.getGameProfile().getName());
            return;
        }

        try {
            JsonElement parsed = JsonParser.parseString(rawJson);
            if (parsed == null || !parsed.isJsonObject()) {
                Constants.LOG.warn("Rejected non-object server config update from {}", player.getGameProfile().getName());
                return;
            }

            ServerConfig updated = GSON.fromJson(parsed, ServerConfig.class);
            if (updated == null) {
                Constants.LOG.warn("Rejected null server config update from {}", player.getGameProfile().getName());
                return;
            }
            ServerConfig.INSTANCE = updated;
            ServerConfig.INSTANCE.sanitize();
            GrabSessionHelper.clearCache();
            ServerConfig.save();

            Services.NETWORK.broadcastSyncConfig(player.server, GSON.toJson(ServerConfig.INSTANCE));
        } catch (JsonParseException e) {
            Constants.LOG.warn("Rejected malformed server config JSON from {}", player.getGameProfile().getName(), e);
        } catch (Exception e) {
            Constants.LOG.error("Failed to update server config", e);
        }
    }

    /**
     * Broadcasts the player's current assembly-charge state to tracking clients.
     *
     * @param player the sending player
     * @param packet the assembly state payload
     */
    public static void handleAssemblyState(ServerPlayer player, AssemblyStateC2SPacket packet) {
        if (player == null || packet == null) return;
        Services.NETWORK.broadcastAssemblyStateToTrackers(player, packet.active());
    }

    /**
     * Adjusts the target hold distance for the player's active grab session within configured bounds.
     *
     * @param player the sending player
     * @param packet the distance delta payload
     */
    public static void handleAdjustDistance(ServerPlayer player, AdjustDistancePacket packet) {
        if (player == null || packet == null) return;
        if (!ServerConfig.INSTANCE.enableDistanceScroll) return;
        if (!Double.isFinite(packet.amount())) return;

        GrabSession grab = ServerGrabManager.getGrabSession(player);
        if (grab == null || grab.subLevel == null || grab.subLevel.isRemoved()) return;

        double minAllowed = Double.isFinite(ServerConfig.INSTANCE.scrollMinDistance) ? ServerConfig.INSTANCE.scrollMinDistance : 0.5;
        double maxAllowed = GrabPhysicsController.getMaxScrollDistance(player);
        if (!Double.isFinite(maxAllowed) || maxAllowed < minAllowed) {
            maxAllowed = minAllowed;
        }

        grab.targetDistance = (float) Mth.clamp(grab.targetDistance + packet.amount(), minAllowed, maxAllowed);
        Services.NETWORK.sendSyncGrabState(player, grab.subLevel.getMassTracker().getMass(), grab.subLevel.getUniqueId(), grab.localPivot, grab.targetDistance);
    }

    /**
     * Updates per-player client preference flags stored on the server.
     *
     * @param player the sending player
     * @param packet the client preferences payload
     */
    public static void handleClientPreferences(ServerPlayer player, ClientPreferencesC2SPacket packet) {
        if (player == null || packet == null) return;
        ServerGrabManager.setClientDisassemblyEnabled(player, packet.enableDisassembly());
    }
}
