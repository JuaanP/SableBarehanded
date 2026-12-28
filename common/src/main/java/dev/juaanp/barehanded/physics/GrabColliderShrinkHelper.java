package dev.juaanp.barehanded.physics;

import dev.juaanp.barehanded.Constants;
import dev.juaanp.barehanded.config.ServerConfig;
import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class GrabColliderShrinkHelper {
private static final int MAX_CACHE_ENTRIES = 4096;


private record ShrinkCacheKey(BlockState state, int marginMilli) {}
private record ShrunkSubLevelRecord(ServerSubLevel subLevel, PhysicsPipeline pipeline, List<BlockPos> modifiedPositions) {}

private static final Map<ShrinkCacheKey, Integer> SHRUNK_HANDLE_CACHE = new ConcurrentHashMap<>();
private static final Map<UUID, ShrunkSubLevelRecord> SHRUNK_SUBLEVELS = new ConcurrentHashMap<>();

private static volatile boolean initialized = false;
private static volatile boolean available = false;

private static Class<?> rapierPipelineClass;
private static Field sceneField;
private static Field bakeryField;
private static Field acceleratorField;
private static Method sceneHandleMethod;
private static Method packBlockStateMethod;

private static Method bakeryGetPhysicsDataMethod;
private static Field bakeryLevelField;
private static Method colliderBlockGetterSetupMethod;

private static Method rapierCreateVoxelEntryMethod;
private static Method rapierChangeBlockMethod;
private static Method colliderDataHandleMethod;
private static Method colliderDataAddBoxMethod;

private static Method neighborhoodGetStateMethod;
private static Method neighborhoodIsLiquidMethod;

private static Method propGetFrictionMethod;
private static Method propGetVolumeMethod;
private static Method propGetRestitutionMethod;
private static Method callbackGetMethod;
private static Class<?> customShapeInterface;
private static Method customShapeGetMethod;

private GrabColliderShrinkHelper() {}

private static boolean ensureInitialized() {
    if (initialized) return available;
    synchronized (GrabColliderShrinkHelper.class) {
        if (initialized) return available;
        try {
            rapierPipelineClass = Class.forName("dev.ryanhcode.sable.physics.impl.rapier.RapierPhysicsPipeline");
            sceneField = rapierPipelineClass.getDeclaredField("scene");
            sceneField.setAccessible(true);
            bakeryField = rapierPipelineClass.getDeclaredField("colliderBakery");
            bakeryField.setAccessible(true);
            acceleratorField = rapierPipelineClass.getDeclaredField("accelerator");
            acceleratorField.setAccessible(true);

            Class<?> sceneClass = Class.forName("dev.ryanhcode.sable.physics.impl.rapier.RapierPhysicsScene");
            sceneHandleMethod = sceneClass.getDeclaredMethod("handle");
            sceneHandleMethod.setAccessible(true);

            Class<?> neighborhoodClass = Class.forName("dev.ryanhcode.sable.physics.chunk.VoxelNeighborhoodState");
            packBlockStateMethod = rapierPipelineClass.getDeclaredMethod("packBlockState", neighborhoodClass, int.class);
            packBlockStateMethod.setAccessible(true);

            Class<?> bakeryClass = Class.forName("dev.ryanhcode.sable.physics.impl.rapier.collider.RapierVoxelColliderBakery");
            bakeryGetPhysicsDataMethod = bakeryClass.getDeclaredMethod("getPhysicsDataForBlock", BlockState.class);
            bakeryGetPhysicsDataMethod.setAccessible(true);
            bakeryLevelField = bakeryClass.getDeclaredField("level");
            bakeryLevelField.setAccessible(true);

            Class<?> colliderBlockGetterClass = Class.forName("dev.ryanhcode.sable.physics.impl.rapier.collider.PhysicsColliderBlockGetter");
            colliderBlockGetterSetupMethod = colliderBlockGetterClass.getDeclaredMethod("setup", BlockState.class);
            colliderBlockGetterSetupMethod.setAccessible(true);

            Class<?> rapier3dClass = Class.forName("dev.ryanhcode.sable.physics.impl.rapier.Rapier3D");
            Class<?> callbackInterface = Class.forName("dev.ryanhcode.sable.api.physics.callback.BlockSubLevelCollisionCallback");
            rapierCreateVoxelEntryMethod = rapier3dClass.getDeclaredMethod(
                    "createVoxelColliderEntry", double.class, double.class, double.class, boolean.class, callbackInterface);
            rapierCreateVoxelEntryMethod.setAccessible(true);
            rapierChangeBlockMethod = rapier3dClass.getDeclaredMethod(
                    "changeBlock", long.class, int.class, int.class, int.class, int.class);
            rapierChangeBlockMethod.setAccessible(true);

            Class<?> colliderDataClass = Class.forName("dev.ryanhcode.sable.physics.impl.rapier.collider.RapierVoxelColliderData");
            colliderDataHandleMethod = colliderDataClass.getDeclaredMethod("handle");
            colliderDataHandleMethod.setAccessible(true);
            colliderDataAddBoxMethod = colliderDataClass.getDeclaredMethod("addBox", Vector3dc.class, Vector3dc.class);
            colliderDataAddBoxMethod.setAccessible(true);

            Class<?> acceleratorClass = Class.forName("dev.ryanhcode.sable.util.LevelAccelerator");
            neighborhoodGetStateMethod = neighborhoodClass.getDeclaredMethod("getState", acceleratorClass, BlockPos.class, LevelChunk.class);
            neighborhoodGetStateMethod.setAccessible(true);
            neighborhoodIsLiquidMethod = neighborhoodClass.getDeclaredMethod("isLiquid", BlockState.class);
            neighborhoodIsLiquidMethod.setAccessible(true);

            Class<?> propHelperClass = Class.forName("dev.ryanhcode.sable.physics.config.block_properties.PhysicsBlockPropertyHelper");
            propGetFrictionMethod = propHelperClass.getDeclaredMethod("getFriction", BlockState.class);
            propGetVolumeMethod = propHelperClass.getDeclaredMethod("getVolume", BlockState.class);
            propGetRestitutionMethod = propHelperClass.getDeclaredMethod("getRestitution", BlockState.class);

            Class<?> callbackHolderClass = Class.forName("dev.ryanhcode.sable.api.block.BlockWithSubLevelCollisionCallback");
            callbackGetMethod = callbackHolderClass.getDeclaredMethod("sable$getCallback", BlockState.class);

            customShapeInterface = Class.forName("dev.ryanhcode.sable.api.block.BlockSubLevelCollisionShape");
            customShapeGetMethod = customShapeInterface.getDeclaredMethod("getSubLevelCollisionShape", BlockGetter.class, BlockState.class);

            available = true;
        } catch (Throwable t) {
            Constants.LOG.debug("Grab collider shrinking unavailable for current Sable physics backend: {}", t.getMessage());
            available = false;
        }
        initialized = true;
        return available;
    }
}

public static void onGrabStart(ServerSubLevel subLevel, PhysicsPipeline pipeline) {
    if (subLevel == null || subLevel.isRemoved() || pipeline == null) return;
    if (!ensureInitialized() || !rapierPipelineClass.isInstance(pipeline)) return;

    double margin = ServerConfig.INSTANCE.grabColliderShrinkMargin;
    int maxBlocks = ServerConfig.INSTANCE.grabColliderShrinkMaxBlocks;
    if (!Double.isFinite(margin) || margin <= 1.0E-4 || maxBlocks <= 0) return;
    margin = Mth.clamp(margin, 0.0, 0.15);

    UUID subId = subLevel.getUniqueId();
    if (SHRUNK_SUBLEVELS.containsKey(subId)) return;

    ServerLevel level = subLevel.getLevel();
    if (level == null || subLevel.getPlot() == null) return;

    List<BlockPos> exposedPositions = new ArrayList<>();
    int totalBlocks = 0;
    BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
    BlockPos.MutableBlockPos neighbor = new BlockPos.MutableBlockPos();

    for (PlotChunkHolder chunk : subLevel.getPlot().getLoadedChunks()) {
        if (chunk == null || chunk.getBoundingBox() == null) continue;
        var box = chunk.getBoundingBox();
        int baseX = chunk.getPos().getMinBlockX();
        int baseZ = chunk.getPos().getMinBlockZ();
        for (int x = box.minX(); x <= box.maxX(); x++) {
            for (int y = box.minY(); y <= box.maxY(); y++) {
                for (int z = box.minZ(); z <= box.maxZ(); z++) {
                    cursor.set(baseX + x, y, baseZ + z);
                    BlockState state = level.getBlockState(cursor);
                    if (state == null || state.isAir()) continue;
                    totalBlocks++;
                    if (totalBlocks > maxBlocks) {
                        return;
                    }
                    if (isBlockExposed(level, cursor, neighbor)) {
                        exposedPositions.add(cursor.immutable());
                    }
                }
            }
        }
    }

    if (exposedPositions.isEmpty()) return;

    try {
        Object scene = sceneField.get(pipeline);
        if (scene == null) return;
        long sceneHandle = (Long) sceneHandleMethod.invoke(scene);
        if (sceneHandle == 0L) return;

        Object bakery = bakeryField.get(pipeline);
        Object accelerator = acceleratorField.get(pipeline);
        if (bakery == null || accelerator == null) return;

        List<BlockPos> modified = new ArrayList<>(exposedPositions.size());
        for (BlockPos pos : exposedPositions) {
            BlockState state = level.getBlockState(pos);
            if (state == null || state.isAir()) continue;
            int shrunkHandle = getOrBakeShrunkHandle(bakery, state, margin);
            if (shrunkHandle < 0) continue;

            Object neighborhoodState = neighborhoodGetStateMethod.invoke(null, accelerator, pos, null);
            int packed = (Integer) packBlockStateMethod.invoke(null, neighborhoodState, shrunkHandle + 1);
            rapierChangeBlockMethod.invoke(null, sceneHandle, pos.getX(), pos.getY(), pos.getZ(), packed);
            modified.add(pos);
        }

        if (!modified.isEmpty()) {
            SHRUNK_SUBLEVELS.put(subId, new ShrunkSubLevelRecord(subLevel, pipeline, modified));
            pipeline.wakeUp(subLevel);
        }
    } catch (Throwable t) {
        Constants.LOG.debug("Failed to apply grab collider shrink: {}", t.getMessage());
    }
}

public static void onGrabEnd(ServerSubLevel subLevel) {
    if (subLevel == null) return;
    UUID subId = subLevel.getUniqueId();
    if (ServerGrabManager.getLifterCount(subId) > 0) return;

    ShrunkSubLevelRecord rec = SHRUNK_SUBLEVELS.remove(subId);
    if (rec == null) return;
    restoreRecord(rec);
}

public static void clearAll() {
    if (SHRUNK_SUBLEVELS.isEmpty()) return;
    List<ShrunkSubLevelRecord> records = new ArrayList<>(SHRUNK_SUBLEVELS.values());
    SHRUNK_SUBLEVELS.clear();
    for (ShrunkSubLevelRecord rec : records) {
        restoreRecord(rec);
    }
}

private static void restoreRecord(ShrunkSubLevelRecord rec) {
    if (rec == null || rec.subLevel() == null || rec.subLevel().isRemoved() || rec.pipeline() == null) return;
    if (!ensureInitialized() || !rapierPipelineClass.isInstance(rec.pipeline())) return;
    ServerLevel level = rec.subLevel().getLevel();
    if (level == null) return;

    try {
        Object scene = sceneField.get(rec.pipeline());
        if (scene == null) return;
        long sceneHandle = (Long) sceneHandleMethod.invoke(scene);
        if (sceneHandle == 0L) return;

        Object bakery = bakeryField.get(rec.pipeline());
        Object accelerator = acceleratorField.get(rec.pipeline());
        if (bakery == null || accelerator == null) return;

        for (BlockPos pos : rec.modifiedPositions()) {
            BlockState currentState = level.getBlockState(pos);
            Object normalData = currentState != null ? bakeryGetPhysicsDataMethod.invoke(bakery, currentState) : null;
            int normalHandlePlusOne = normalData == null ? 0 : ((Integer) colliderDataHandleMethod.invoke(normalData)) + 1;
            Object neighborhoodState = neighborhoodGetStateMethod.invoke(null, accelerator, pos, null);
            int packed = (Integer) packBlockStateMethod.invoke(null, neighborhoodState, normalHandlePlusOne);
            rapierChangeBlockMethod.invoke(null, sceneHandle, pos.getX(), pos.getY(), pos.getZ(), packed);
        }
        rec.pipeline().wakeUp(rec.subLevel());
    } catch (Throwable t) {
        Constants.LOG.debug("Failed to restore grab collider: {}", t.getMessage());
    }
}

private static boolean isBlockExposed(ServerLevel level, BlockPos pos, BlockPos.MutableBlockPos neighbor) {
    for (Direction dir : Direction.values()) {
        neighbor.setWithOffset(pos, dir);
        BlockState nState = level.getBlockState(neighbor);
        if (nState == null || !nState.isCollisionShapeFullBlock(level, neighbor)) {
            return true;
        }
    }
    return false;
}

private static int getOrBakeShrunkHandle(Object bakery, BlockState state, double margin) throws Throwable {
    int marginMilli = (int) Math.round(margin * 1000.0);
    ShrinkCacheKey key = new ShrinkCacheKey(state, marginMilli);
    Integer cached = SHRUNK_HANDLE_CACHE.get(key);
    if (cached != null) return cached;

    if (SHRUNK_HANDLE_CACHE.size() >= MAX_CACHE_ENTRIES) {
        return -1;
    }

    int baked = bakeShrunkHandle(bakery, state, marginMilli / 1000.0);
    SHRUNK_HANDLE_CACHE.put(key, baked);
    return baked;
}

private static int bakeShrunkHandle(Object bakery, BlockState state, double margin) throws Throwable {
    boolean isLiquid = (Boolean) neighborhoodIsLiquidMethod.invoke(null, state);
    if (isLiquid) return -1;

    Object colliderLevel = bakeryLevelField.get(bakery);
    if (colliderLevel == null) return -1;

    VoxelShape shape;
    synchronized (bakery) {
        colliderBlockGetterSetupMethod.invoke(colliderLevel, state);
        Block block = state.getBlock();
        if (customShapeInterface.isInstance(block)) {
            shape = (VoxelShape) customShapeGetMethod.invoke(block, colliderLevel, state);
        } else {
            shape = state.getCollisionShape((BlockGetter) colliderLevel, BlockPos.ZERO);
        }
    }

    if (shape == null || shape.isEmpty()) return -1;

    List<double[]> shrunkBoxes = new ArrayList<>();
    boolean[] anyChanged = new boolean[]{false};

    shape.forAllBoxes((minX, minY, minZ, maxX, maxY, maxZ) -> {
        double[] bx = insetAxis(minX, maxX, margin);
        double[] by = insetAxis(minY, maxY, margin);
        double[] bz = insetAxis(minZ, maxZ, margin);
        if (bx[0] != minX || bx[1] != maxX || by[0] != minY || by[1] != maxY || bz[0] != minZ || bz[1] != maxZ) {
            anyChanged[0] = true;
        }
        shrunkBoxes.add(new double[]{bx[0], by[0], bz[0], bx[1], by[1], bz[1]});
    });

    if (!anyChanged[0] || shrunkBoxes.isEmpty()) {
        return -1;
    }

    double friction = (Double) propGetFrictionMethod.invoke(null, state);
    double volume = (Double) propGetVolumeMethod.invoke(null, state);
    double restitution = (Double) propGetRestitutionMethod.invoke(null, state);
    Object callback = callbackGetMethod.invoke(null, state);

    Object data = rapierCreateVoxelEntryMethod.invoke(null, friction, volume, restitution, false, callback);
    for (double[] box : shrunkBoxes) {
        colliderDataAddBoxMethod.invoke(data, new Vector3d(box[0], box[1], box[2]), new Vector3d(box[3], box[4], box[5]));
    }
    return (Integer) colliderDataHandleMethod.invoke(data);
}

private static double[] insetAxis(double min, double max, double margin) {
    double span = max - min;
    if (!Double.isFinite(span) || span <= 1.0E-4) {
        return new double[]{min, max};
    }
    double maxInset = span * 0.2;
    double newMin = (min < margin) ? Math.min(margin, min + maxInset) : min;
    double newMax = (max > 1.0 - margin) ? Math.max(1.0 - margin, max - maxInset) : max;
    if (newMax - newMin < 1.0E-4) {
        return new double[]{min, max};
    }
    return new double[]{newMin, newMax};
}

}
