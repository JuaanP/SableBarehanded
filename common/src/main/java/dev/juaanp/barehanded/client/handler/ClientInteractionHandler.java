package dev.juaanp.barehanded.client.handler;

import dev.juaanp.barehanded.client.ClientAssemblyTracker;
import dev.juaanp.barehanded.client.ClientGrabSession;
import dev.juaanp.barehanded.client.ClientInputTracker;
import dev.juaanp.barehanded.client.ClientTickOrchestrator;
import dev.juaanp.barehanded.client.KeyBindings;
import dev.juaanp.barehanded.compat.SimulatedCompatHelper;
import dev.juaanp.barehanded.config.ClientConfig;
import dev.juaanp.barehanded.config.ServerConfig;
import dev.juaanp.barehanded.physics.GrabPhysicsController;
import dev.juaanp.barehanded.platform.Services;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client-side interaction gating for grabbing, assembly, held-sublevel use, and physics block placement.
 */
public class ClientInteractionHandler {

    private static final Map<Class<?>, Boolean> INTERACTABLE_METHOD_CACHE = new ConcurrentHashMap<>();

    /**
     * Returns whether the player may currently interact with blocks on their held sub-level.
     *
     * @param mc  the active Minecraft client instance
     * @param hit the current raycast hit result
     * @return {@code true} if interaction with the held sub-level should pass through
     */
    public static boolean canInteractWithHeldSubLevel(Minecraft mc, HitResult hit) {
        if (ServerConfig.INSTANCE == null || !ServerConfig.INSTANCE.allowHeldSubLevelInteraction) {
            return false;
        }
        if (ClientInputTracker.awaitingInitialUseRelease
                || ClientInputTracker.suppressUseUntilRelease
                || ClientTickOrchestrator.isActionDown(KeyBindings.ROTATE_KEY)
                || ClientTickOrchestrator.isActionDown(KeyBindings.PIVOT_KEY)) {
            return false;
        }
        if (!ClientGrabSession.isHoldingGrab || ClientGrabSession.isWaitingForGrabSync || ClientAssemblyTracker.isActive()) {
            return false;
        }
        if (ClientGrabSession.grabbedSubLevelId == null || mc == null || mc.player == null || mc.level == null || hit == null || hit.getType() != HitResult.Type.BLOCK || Sable.HELPER == null) {
            return false;
        }
        BlockHitResult blockHit = (BlockHitResult) hit;
        BlockPos blockPos = blockHit.getBlockPos();
        Vec3 hitLoc = blockHit.getLocation();
        if (blockPos == null || hitLoc == null) {
            return false;
        }
        SubLevel subLevel = Sable.HELPER.getContaining(mc.level, blockPos);
        if (subLevel == null) {
            Vector3d hitPos = new Vector3d(hitLoc.x, hitLoc.y, hitLoc.z);
            subLevel = Sable.HELPER.getContaining(mc.level, hitPos);
        }
        if (subLevel == null || !ClientGrabSession.grabbedSubLevelId.equals(subLevel.getUniqueId())) {
            return false;
        }
        double reach = mc.player.blockInteractionRange();
        Vec3 eyePos = mc.player.getEyePosition();
        if (!Double.isFinite(reach) || reach <= 0.0 || eyePos == null || subLevel.logicalPose() == null) {
            return false;
        }
        Vec3 localEye = subLevel.logicalPose().transformPositionInverse(eyePos);
        if (localEye == null || !Double.isFinite(localEye.x) || !Double.isFinite(localEye.y) || !Double.isFinite(localEye.z)) {
            return false;
        }
        if (new AABB(blockPos).distanceToSqr(localEye) > reach * reach) {
            return false;
        }
        BlockState state = mc.level.getBlockState(blockPos);
        return isInteractableBlock(mc.level, blockPos, state);
    }

    /**
     * Returns whether the target block state can be interacted with by right-clicking.
     * @param level the client level containing the block
     * @param pos   the block position
     * @param state the block state at {@code pos}
     * @return {@code true} if the block exposes a menu or overrides a use handler
     */
    public static boolean isInteractableBlock(Level level, BlockPos pos, BlockState state) {
        if (level == null || pos == null || state == null || state.isAir()) {
            return false;
        }
        Block block = state.getBlock();
        if (block instanceof DoorBlock door) {
            return door.type().canOpenByHand();
        }
        if (block instanceof TrapDoorBlock trapDoor) {
            return canOpenTrapDoorByHand(trapDoor);
        }
        if (state.getMenuProvider(level, pos) != null) {
            return true;
        }
        if (level.getBlockEntity(pos) instanceof MenuProvider) {
            return true;
        }
        return hasInteractiveUseMethod(block.getClass());
    }

    private static final Method TRAPDOOR_BLOCK_SET_TYPE_METHOD = findTrapDoorBlockSetTypeMethod();

    private static Method findTrapDoorBlockSetTypeMethod() {
        try {
            for (Method m : TrapDoorBlock.class.getDeclaredMethods()) {
                if (m.getParameterCount() == 0 && m.getReturnType() == BlockSetType.class) {
                    m.setAccessible(true);
                    return m;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static boolean canOpenTrapDoorByHand(TrapDoorBlock trapDoor) {
        if (TRAPDOOR_BLOCK_SET_TYPE_METHOD != null) {
            try {
                Object result = TRAPDOOR_BLOCK_SET_TYPE_METHOD.invoke(trapDoor);
                if (result instanceof BlockSetType setType) {
                    return setType.canOpenByHand();
                }
            } catch (Throwable ignored) {
            }
        }
        return trapDoor != net.minecraft.world.level.block.Blocks.IRON_TRAPDOOR;
    }

    private static boolean hasInteractiveUseMethod(Class<?> blockClass) {
        return INTERACTABLE_METHOD_CACHE.computeIfAbsent(blockClass, cls -> {
            try {
                Class<?> current = cls;
                while (current != null && current != BlockBehaviour.class && current != Block.class && current != Object.class) {
                    for (Method m : current.getDeclaredMethods()) {
                        Class<?>[] params = m.getParameterTypes();
                        if (params.length == 5
                                && params[0] == BlockState.class
                                && params[1] == Level.class
                                && params[2] == BlockPos.class
                                && params[3] == Player.class
                                && params[4] == BlockHitResult.class
                                && m.getReturnType() == InteractionResult.class) {
                            return true;
                        }
                        if (params.length == 7
                                && params[0] == ItemStack.class
                                && params[1] == BlockState.class
                                && params[2] == Level.class
                                && params[3] == BlockPos.class
                                && params[4] == Player.class
                                && params[5] == InteractionHand.class
                                && params[6] == BlockHitResult.class) {
                            return true;
                        }
                    }
                    current = current.getSuperclass();
                }
            } catch (Throwable ignored) {
                return false;
            }
            return false;
        });
    }

    /**
     * Returns whether the current use action should be cancelled based on {@code mc.hitResult}.
     *
     * @return {@code true} to cancel the use action
     */
    public static boolean shouldCancelUse() {
        Minecraft mc = Minecraft.getInstance();
        return mc != null && shouldCancelUse(mc.hitResult);
    }

    /**
     * Returns whether a use action against the given hit result should be cancelled.
     *
     * @param hit the target hit result
     * @return {@code true} to cancel the use action
     */
    public static boolean shouldCancelUse(HitResult hit) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.level == null) return false;

        if (!ClientInputTracker.suppressUseUntilRelease
                && !ClientInputTracker.awaitingInitialUseRelease
                && canInteractWithHeldSubLevel(mc, hit)) {
            return false;
        }

        return shouldCancelInteraction();
    }

    /**
     * Returns whether generic block/item interaction should be cancelled while grabbing or initiating a grab.
     *
     * @return {@code true} to cancel the interaction
     */
    public static boolean shouldCancelInteraction() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.level == null) return false;

        if (ClientInputTracker.suppressMiningUntilRelease || ClientInputTracker.suppressUseUntilRelease) {
            return true;
        }

        if (ClientAssemblyTracker.isActive() || ClientGrabSession.isHoldingGrab || ClientGrabSession.isWaitingForGrabSync) {
            return true;
        }

        if (SimulatedCompatHelper.isClientHoldInteractionActive()) {
            return false;
        }

        boolean attackDown = ClientTickOrchestrator.isActionDown(mc.options.keyAttack);
        boolean useDown = ClientTickOrchestrator.isActionDown(mc.options.keyUse);
        boolean bothDown = attackDown && useDown;
        boolean grabToggle = ClientInputTracker.grabToggleActive;

        if (bothDown || grabToggle) {
            if (isValidGrabTarget(mc)) {
                return true;
            }
        }

        return false;
    }

    private static boolean isValidGrabTarget(Minecraft mc) {
        if (!ClientInputTracker.canInitiateGrab()) return false;
        if (!mc.player.getMainHandItem().isEmpty()) return false;

        HitResult hit = mc.hitResult;
        if (hit == null || hit.getType() != HitResult.Type.BLOCK) {
            return false;
        }

        BlockHitResult blockHit = (BlockHitResult) hit;
        Vector3d hitPos = new Vector3d(blockHit.getLocation().x, blockHit.getLocation().y, blockHit.getLocation().z);
        double distanceToHitExact = mc.player.getEyePosition().distanceTo(blockHit.getLocation());

        SubLevel subLevel = Sable.HELPER.getContaining(mc.level, blockHit.getBlockPos());
        if (subLevel == null) {
            subLevel = Sable.HELPER.getContaining(mc.level, hitPos);
        }
        boolean isAltDown = ClientTickOrchestrator.isActionDown(KeyBindings.PIVOT_KEY);

        if (subLevel != null) {
            if (ClientConfig.INSTANCE.enableClientAssembly
                    && (mc.player.isShiftKeyDown() || ClientInputTracker.grabToggleActive)
                    && isAltDown && ServerConfig.INSTANCE.enableRipOffBlocks) {
                Vector3d localCenter = new Vector3d(blockHit.getBlockPos().getX() + 0.5, blockHit.getBlockPos().getY() + 0.5, blockHit.getBlockPos().getZ() + 0.5);
                Vector3d globalCenter = subLevel.logicalPose().transformPosition(localCenter);
                if (!Double.isFinite(globalCenter.x) || !Double.isFinite(globalCenter.y) || !Double.isFinite(globalCenter.z)) return false;
                double distanceToHitCenter = mc.player.getEyePosition().distanceTo(new Vec3(globalCenter.x, globalCenter.y, globalCenter.z));
                return Double.isFinite(distanceToHitCenter) && distanceToHitCenter <= ServerConfig.INSTANCE.barehandedAssemblyMaxDistance;
            } else {
                double reach = GrabPhysicsController.getGrabReach(mc.player);
                return Double.isFinite(distanceToHitExact) && distanceToHitExact <= reach;
            }
        }

        if (!ClientConfig.INSTANCE.enableClientAssembly || !ServerConfig.INSTANCE.enableBarehandedAssembly) return false;
        if (!mc.player.isShiftKeyDown() && !ClientInputTracker.grabToggleActive) return false;

        double distanceToHitCenter = mc.player.getEyePosition().distanceTo(Vec3.atCenterOf(blockHit.getBlockPos()));
        return Double.isFinite(distanceToHitCenter) && distanceToHitCenter <= ServerConfig.INSTANCE.barehandedAssemblyMaxDistance;
    }

    /**
     * Intercepts item-use-on-block callbacks for grab suppression, held-sublevel interaction, and physics block placement.
     *
     * @param player    the interacting player
     * @param hand      the hand used
     * @param hitResult the target block hit result
     * @return an override {@link InteractionResult}, or {@code null} to allow vanilla handling
     */
    public static InteractionResult handleItemUseOn(Player player, InteractionHand hand, BlockHitResult hitResult) {
        if (player == null || hand == null || hitResult == null || hitResult.getBlockPos() == null || hitResult.getDirection() == null) return null;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.level == null) return null;

        if (ClientInputTracker.suppressUseUntilRelease || ClientInputTracker.awaitingInitialUseRelease) {
            return InteractionResult.FAIL;
        }

        if (ClientGrabSession.isHoldingGrab && !ClientAssemblyTracker.isActive() && !ClientGrabSession.isWaitingForGrabSync) {
            if (canInteractWithHeldSubLevel(mc, hitResult)) {
                return null;
            }
            return InteractionResult.FAIL;
        }

        if (ClientAssemblyTracker.isActive() || ClientGrabSession.isWaitingForGrabSync) {
            return InteractionResult.FAIL;
        }

        if (ClientInputTracker.isPlaceToggleActive() && ServerConfig.INSTANCE.enablePhysicsBlockPlacement) {
            if (Sable.HELPER.getContainingClient(hitResult.getBlockPos()) != null) {
                return null;
            }

            ItemStack stack = player.getItemInHand(hand);
            if (stack.getItem() instanceof BlockItem blockItem) {
                BlockState defaultState = blockItem.getBlock().defaultBlockState();
                SoundType soundType = defaultState.getSoundType();
                BlockPos placePos = hitResult.getBlockPos().relative(hitResult.getDirection());
                mc.level.playSound(player, placePos, soundType.getPlaceSound(), SoundSource.BLOCKS, (soundType.getVolume() + 1.0F) / 2.0F, soundType.getPitch() * 0.8F);

                ClientGrabSession.startWaiting();
                Services.NETWORK.sendPhysicsPlaceRequest(hitResult.getBlockPos(), hitResult.getDirection(), hand == InteractionHand.MAIN_HAND);
                player.swing(hand);

                return InteractionResult.SUCCESS;
            }
        }
        return null;
    }

    /**
     * Intercepts generic item-use callbacks while grabbing, waiting for sync, or assembling.
     *
     * @param player the interacting player
     * @param hand   the hand used
     * @return {@link InteractionResult#FAIL} to suppress use, or {@code null} to allow vanilla handling
     */
    public static InteractionResult handleItemUse(Player player, InteractionHand hand) {
        if (ClientInputTracker.suppressUseUntilRelease || ClientInputTracker.awaitingInitialUseRelease) {
            return InteractionResult.FAIL;
        }

        if (ClientGrabSession.isHoldingGrab || ClientGrabSession.isWaitingForGrabSync || ClientAssemblyTracker.isActive()) {
            return InteractionResult.FAIL;
        }
        return null;
    }

    /**
     * Returns whether entity interactions should be suppressed during an active grab or assembly.
     *
     * @return {@code true} to cancel entity interaction
     */
    public static boolean shouldCancelEntityInteraction() {
        return ClientGrabSession.isHoldingGrab || ClientGrabSession.isWaitingForGrabSync || ClientAssemblyTracker.isActive();
    }
}
