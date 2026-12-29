package dev.juaanp.barehanded.util;

import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.FrontAndTop;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BambooLeaves;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BellAttachType;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.ComparatorMode;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.DripstoneThickness;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.block.state.properties.PistonType;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.level.block.state.properties.RedstoneSide;
import net.minecraft.world.level.block.state.properties.SculkSensorPhase;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.block.state.properties.StairsShape;
import net.minecraft.world.level.block.state.properties.StructureMode;
import net.minecraft.world.level.block.state.properties.Tilt;
import net.minecraft.world.level.block.state.properties.WallSide;
import net.minecraft.world.level.block.entity.trialspawner.TrialSpawnerState;
import net.minecraft.world.level.block.entity.vault.VaultState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Shared client/server geometry and property-driven BlockState matching utilities
 * for disassembling and merging Sable sub-levels.
 */
public final class DisassemblePlacementHelper {
    private static final int MAX_SHAPE_BOUNDS_BLOCKS = 64;
    private static final int MAX_CANDIDATES = 128;
    private static final int MAX_DISCOVERY_ENUM_VALUES = 16;
    private static final double EPS = 1.0E-9;
    private static final double SCORE_TIE_EPS = 1.0E-4;
    private static final double SURVIVAL_BONUS = 0.35;

    private static final Direction[] DIRS = Direction.values();
    private static final BooleanProperty[] DIR_BOOL_PROPS = new BooleanProperty[]{
            BlockStateProperties.DOWN,
            BlockStateProperties.UP,
            BlockStateProperties.NORTH,
            BlockStateProperties.SOUTH,
            BlockStateProperties.WEST,
            BlockStateProperties.EAST
    };

    private static final Set<Class<?>> EXCLUDED_ENUM_CLASSES = Set.of(
            DoubleBlockHalf.class,
            BedPart.class,
            ChestType.class,
            DoorHingeSide.class,
            StairsShape.class,
            WallSide.class,
            RedstoneSide.class,
            RailShape.class,
            DripstoneThickness.class,
            ComparatorMode.class,
            StructureMode.class,
            NoteBlockInstrument.class,
            PistonType.class,
            BambooLeaves.class,
            Tilt.class,
            SculkSensorPhase.class,
            TrialSpawnerState.class,
            VaultState.class
    );

    private static final Set<Class<?>> ALWAYS_KEEP_ENUM_CLASSES = Set.of(
            Direction.class,
            Direction.Axis.class,
            FrontAndTop.class,
            Half.class,
            SlabType.class,
            AttachFace.class,
            BellAttachType.class
    );

    /**
     * Right-handed 3D orthogonal cardinal rotation matrix with cached quaternion and Y-rotation info.
     */
    public record OrthoRotation(
            int m00, int m01, int m02,
            int m10, int m11, int m12,
            int m20, int m21, int m22,
            Quaterniond quaternion,
            boolean pureY,
            Rotation yRotation
    ) {
        public int rotX(int x, int y, int z) { return m00 * x + m01 * y + m02 * z; }
        public int rotY(int x, int y, int z) { return m10 * x + m11 * y + m12 * z; }
        public int rotZ(int x, int y, int z) { return m20 * x + m21 * y + m22 * z; }
        public double rotX(double x, double y, double z) { return m00 * x + m01 * y + m02 * z; }
        public double rotY(double x, double y, double z) { return m10 * x + m11 * y + m12 * z; }
        public double rotZ(double x, double y, double z) { return m20 * x + m21 * y + m22 * z; }

        public BlockPos applyPos(BlockPos pos, BlockPos srcAnchor, BlockPos dstAnchor) {
            int dx = pos.getX() - srcAnchor.getX();
            int dy = pos.getY() - srcAnchor.getY();
            int dz = pos.getZ() - srcAnchor.getZ();
            return new BlockPos(
                    dstAnchor.getX() + rotX(dx, dy, dz),
                    dstAnchor.getY() + rotY(dx, dy, dz),
                    dstAnchor.getZ() + rotZ(dx, dy, dz)
            );
        }

        public Direction rotateDirection(Direction dir) {
            Direction mapped = Direction.fromDelta(
                    rotX(dir.getStepX(), dir.getStepY(), dir.getStepZ()),
                    rotY(dir.getStepX(), dir.getStepY(), dir.getStepZ()),
                    rotZ(dir.getStepX(), dir.getStepY(), dir.getStepZ())
            );
            return mapped != null ? mapped : dir;
        }

        public Direction.Axis rotateAxis(Direction.Axis axis) {
            int dx = axis == Direction.Axis.X ? 1 : 0;
            int dy = axis == Direction.Axis.Y ? 1 : 0;
            int dz = axis == Direction.Axis.Z ? 1 : 0;
            if (rotX(dx, dy, dz) != 0) return Direction.Axis.X;
            if (rotY(dx, dy, dz) != 0) return Direction.Axis.Y;
            return Direction.Axis.Z;
        }

        @SuppressWarnings("unchecked")
        public BlockState applyBaseState(BlockState state) {
            if (state == null || state.isAir()) return state;
            if (pureY) return state.rotate(yRotation);

            BlockState result = state;
            boolean upsideDown = m11 == -1;

            for (Property<?> prop : state.getProperties()) {
                if (prop instanceof EnumProperty<?> enumProp) {
                    Class<?> valueClass = enumProp.getValueClass();
                    if (valueClass == Direction.class) {
                        Property<Direction> dirProp = (Property<Direction>) enumProp;
                        Direction next = rotateDirection(result.getValue(dirProp));
                        if (dirProp.getPossibleValues().contains(next)) {
                            result = result.setValue(dirProp, next);
                        }
                    } else if (valueClass == Direction.Axis.class) {
                        Property<Direction.Axis> axisProp = (Property<Direction.Axis>) enumProp;
                        Direction.Axis next = rotateAxis(result.getValue(axisProp));
                        if (axisProp.getPossibleValues().contains(next)) {
                            result = result.setValue(axisProp, next);
                        }
                    } else if (valueClass == FrontAndTop.class) {
                        Property<FrontAndTop> oriProp = (Property<FrontAndTop>) enumProp;
                        FrontAndTop oldOri = result.getValue(oriProp);
                        FrontAndTop next = FrontAndTop.fromFrontAndTop(
                                rotateDirection(oldOri.front()),
                                rotateDirection(oldOri.top())
                        );
                        if (oriProp.getPossibleValues().contains(next)) {
                            result = result.setValue(oriProp, next);
                        }
                    } else if (upsideDown && valueClass == Half.class) {
                        Property<Half> halfProp = (Property<Half>) enumProp;
                        Half cur = result.getValue(halfProp);
                        Half next = cur == Half.TOP ? Half.BOTTOM : Half.TOP;
                        if (halfProp.getPossibleValues().contains(next)) {
                            result = result.setValue(halfProp, next);
                        }
                    } else if (upsideDown && valueClass == SlabType.class) {
                        Property<SlabType> slabProp = (Property<SlabType>) enumProp;
                        SlabType cur = result.getValue(slabProp);
                        if (cur == SlabType.TOP || cur == SlabType.BOTTOM) {
                            SlabType next = cur == SlabType.TOP ? SlabType.BOTTOM : SlabType.TOP;
                            if (slabProp.getPossibleValues().contains(next)) {
                                result = result.setValue(slabProp, next);
                            }
                        }
                    } else if (upsideDown && valueClass == AttachFace.class) {
                        Property<AttachFace> faceProp = (Property<AttachFace>) enumProp;
                        AttachFace cur = result.getValue(faceProp);
                        if (cur == AttachFace.FLOOR || cur == AttachFace.CEILING) {
                            AttachFace next = cur == AttachFace.FLOOR ? AttachFace.CEILING : AttachFace.FLOOR;
                            if (faceProp.getPossibleValues().contains(next)) {
                                result = result.setValue(faceProp, next);
                            }
                        }
                    }
                }
            }

            if (result.hasProperty(BlockStateProperties.NORTH)
                    && result.hasProperty(BlockStateProperties.SOUTH)
                    && result.hasProperty(BlockStateProperties.EAST)
                    && result.hasProperty(BlockStateProperties.WEST)) {
                boolean[] present = new boolean[6];
                boolean[] values = new boolean[6];
                for (int i = 0; i < DIRS.length; i++) {
                    BooleanProperty bp = DIR_BOOL_PROPS[i];
                    if (result.hasProperty(bp)) {
                        present[i] = true;
                        values[i] = result.getValue(bp);
                    }
                }
                for (int i = 0; i < DIRS.length; i++) {
                    if (!present[i]) continue;
                    Direction mapped = rotateDirection(DIRS[i]);
                    BooleanProperty targetProp = dirBoolProp(mapped);
                    if (result.hasProperty(targetProp)) {
                        result = result.setValue(targetProp, values[i]);
                    }
                }
            }

            return result;
        }
    }

    /**
     * Disjoint AABB decomposition of a block's shape in cell-local [0, 1]^3 coordinates.
     */
    public record ShapeBoxes(
            double[] boxes,
            double minX, double minY, double minZ,
            double maxX, double maxY, double maxZ,
            double volume,
            double cx, double cy, double cz
    ) {}

    public static final OrthoRotation IDENTITY_ORTHO = new OrthoRotation(
            1, 0, 0, 0, 1, 0, 0, 0, 1, new Quaterniond(), true, Rotation.NONE
    );
    public static final OrthoRotation[] CARDINAL_ORIENTATIONS = buildCardinalOrientations();

    private DisassemblePlacementHelper() {}

    private static BooleanProperty dirBoolProp(Direction dir) {
        return DIR_BOOL_PROPS[dir.ordinal()];
    }

    private static OrthoRotation[] buildCardinalOrientations() {
        List<OrthoRotation> list = new ArrayList<>(24);
        for (int rx = 0; rx < 3; rx++) {
            for (int sx = -1; sx <= 1; sx += 2) {
                int c0x = rx == 0 ? sx : 0;
                int c0y = rx == 1 ? sx : 0;
                int c0z = rx == 2 ? sx : 0;
                for (int ry = 0; ry < 3; ry++) {
                    if (ry == rx) continue;
                    for (int sy = -1; sy <= 1; sy += 2) {
                        int c1x = ry == 0 ? sy : 0;
                        int c1y = ry == 1 ? sy : 0;
                        int c1z = ry == 2 ? sy : 0;
                        int c2x = c0y * c1z - c0z * c1y;
                        int c2y = c0z * c1x - c0x * c1z;
                        int c2z = c0x * c1y - c0y * c1x;
                        Quaterniond q = new Matrix3d(c0x, c0y, c0z, c1x, c1y, c1z, c2x, c2y, c2z)
                                .getUnnormalizedRotation(new Quaterniond()).normalize();
                        boolean pureY = c1x == 0 && c1y == 1 && c1z == 0;
                        Rotation yRot = Rotation.NONE;
                        if (pureY) {
                            if (c0x == 1 && c2z == 1) yRot = Rotation.NONE;
                            else if (c0z == 1 && c2x == -1) yRot = Rotation.CLOCKWISE_90;
                            else if (c0x == -1 && c2z == -1) yRot = Rotation.CLOCKWISE_180;
                            else yRot = Rotation.COUNTERCLOCKWISE_90;
                        }
                        list.add(new OrthoRotation(c0x, c1x, c2x, c0y, c1y, c2y, c0z, c1z, c2z, q, pureY, yRot));
                    }
                }
            }
        }
        return list.toArray(new OrthoRotation[0]);
    }

    public static OrthoRotation forYRotation(Rotation rotation) {
        if (rotation == null) return IDENTITY_ORTHO;
        for (OrthoRotation candidate : CARDINAL_ORIENTATIONS) {
            if (candidate.pureY() && candidate.yRotation() == rotation) {
                return candidate;
            }
        }
        return IDENTITY_ORTHO;
    }

    public static OrthoRotation getNearestOrthoRotation(Quaterniondc orientation) {
        if (orientation == null) return IDENTITY_ORTHO;
        double lenSq = orientation.lengthSquared();
        if (!Double.isFinite(lenSq) || lenSq < 1.0E-12) return IDENTITY_ORTHO;
        Quaterniond q = new Quaterniond(orientation).normalize();
        OrthoRotation best = IDENTITY_ORTHO;
        double bestDot = -1.0;
        for (OrthoRotation candidate : CARDINAL_ORIENTATIONS) {
            double absDot = Math.abs(q.dot(candidate.quaternion()));
            if (absDot > bestDot) {
                bestDot = absDot;
                best = candidate;
            }
        }
        return best;
    }

    public static double getMinCardinalAngleDegrees(Quaterniondc orientation) {
        if (orientation == null) return 180.0;
        double lenSq = orientation.lengthSquared();
        if (!Double.isFinite(lenSq) || lenSq < 1.0E-12) return 180.0;
        Quaterniond q = new Quaterniond(orientation).normalize();
        double minAngle = 180.0;
        for (OrthoRotation cardinal : CARDINAL_ORIENTATIONS) {
            double clampedDot = Math.min(1.0, Math.max(0.0, Math.abs(q.dot(cardinal.quaternion()))));
            double angle = Math.toDegrees(2.0 * Math.acos(clampedDot));
            if (angle < minAngle) {
                minAngle = angle;
            }
        }
        return minAngle;
    }

    public static OrthoRotation getRelativeOrthoRotation(SubLevel source, SubLevel target) {
        if (source == null || target == null || source.logicalPose() == null || target.logicalPose() == null) {
            return IDENTITY_ORTHO;
        }
        Quaterniond targetInv = new Quaterniond(target.logicalPose().orientation()).invert();
        Quaterniond rel = targetInv.mul(source.logicalPose().orientation());
        return getNearestOrthoRotation(rel);
    }

    @Nullable
    public static ShapeBoxes extractShapeBoxes(BlockGetter level, BlockPos pos, BlockState state) {
        if (state == null || state.isAir()) return null;
        BlockGetter safeLevel = level != null ? level : EmptyBlockGetter.INSTANCE;
        BlockPos safePos = pos != null ? pos : BlockPos.ZERO;

        VoxelShape shape = safeGetOutlineShape(safeLevel, safePos, state);
        if (shape == null || shape.isEmpty()) {
            shape = safeGetCollisionShape(safeLevel, safePos, state);
        }
        if (shape == null || shape.isEmpty()) return null;

        List<double[]> list = new ArrayList<>(4);
        double[] stats = new double[]{
                Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY,
                Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY,
                0.0, 0.0, 0.0, 0.0
        };

        try {
            shape.forAllBoxes((x0, y0, z0, x1, y1, z1) -> {
                if (!Double.isFinite(x0) || !Double.isFinite(y0) || !Double.isFinite(z0)
                        || !Double.isFinite(x1) || !Double.isFinite(y1) || !Double.isFinite(z1)) {
                    return;
                }
                double dx = x1 - x0;
                double dy = y1 - y0;
                double dz = z1 - z0;
                double v = dx * dy * dz;
                if (dx <= 0.0 || dy <= 0.0 || dz <= 0.0 || v <= 0.0 || !Double.isFinite(v)) {
                    return;
                }
                list.add(new double[]{x0, y0, z0, x1, y1, z1});
                if (x0 < stats[0]) stats[0] = x0;
                if (y0 < stats[1]) stats[1] = y0;
                if (z0 < stats[2]) stats[2] = z0;
                if (x1 > stats[3]) stats[3] = x1;
                if (y1 > stats[4]) stats[4] = y1;
                if (z1 > stats[5]) stats[5] = z1;
                stats[6] += v;
                stats[7] += v * (x0 + x1) * 0.5;
                stats[8] += v * (y0 + y1) * 0.5;
                stats[9] += v * (z0 + z1) * 0.5;
            });
        } catch (Throwable ignored) {
            return null;
        }

        if (list.isEmpty() || stats[6] <= EPS || !Double.isFinite(stats[6])) return null;

        double[] flat = new double[list.size() * 6];
        for (int i = 0; i < list.size(); i++) {
            double[] b = list.get(i);
            int off = i * 6;
            flat[off] = b[0];
            flat[off + 1] = b[1];
            flat[off + 2] = b[2];
            flat[off + 3] = b[3];
            flat[off + 4] = b[4];
            flat[off + 5] = b[5];
        }

        return new ShapeBoxes(
                flat,
                stats[0], stats[1], stats[2],
                stats[3], stats[4], stats[5],
                stats[6],
                stats[7] / stats[6],
                stats[8] / stats[6],
                stats[9] / stats[6]
        );
    }

    @Nullable
    private static VoxelShape safeGetOutlineShape(BlockGetter level, BlockPos pos, BlockState state) {
        try {
            return state.getShape(level, pos);
        } catch (Throwable ignored) {
            if (level != EmptyBlockGetter.INSTANCE) {
                try {
                    return state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
                } catch (Throwable ignoredAgain) {
                    return null;
                }
            }
            return null;
        }
    }

    @Nullable
    private static VoxelShape safeGetCollisionShape(BlockGetter level, BlockPos pos, BlockState state) {
        try {
            return state.getCollisionShape(level, pos);
        } catch (Throwable ignored) {
            if (level != EmptyBlockGetter.INSTANCE) {
                try {
                    return state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
                } catch (Throwable ignoredAgain) {
                    return null;
                }
            }
            return null;
        }
    }

    public static Vector3d getLocalAnchorPoint(BlockGetter level, BlockPos pos) {
        if (pos == null) return new Vector3d(0.5, 0.5, 0.5);
        if (level == null) return new Vector3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        BlockState state = level.getBlockState(pos);
        ShapeBoxes sb = extractShapeBoxes(level, pos, state);
        if (sb == null) {
            return new Vector3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        }
        double lx = clamp((sb.minX() + sb.maxX()) * 0.5, 0.01, 0.99);
        double ly = clamp((sb.minY() + sb.maxY()) * 0.5, 0.01, 0.99);
        double lz = clamp((sb.minZ() + sb.maxZ()) * 0.5, 0.01, 0.99);
        return new Vector3d(pos.getX() + lx, pos.getY() + ly, pos.getZ() + lz);
    }

    public static BoundingBox3dc computeWorldShapeBounds(SubLevel subLevel) {
        if (subLevel == null) return BoundingBox3d.EMPTY;
        BoundingBox3dc fallback = subLevel.boundingBox();
        Level plotLevel = subLevel.getLevel();
        LevelPlot plot = subLevel.getPlot();
        if (plotLevel == null || plot == null || subLevel.logicalPose() == null) {
            return fallback;
        }

        double minX = Double.POSITIVE_INFINITY;
        double minY = Double.POSITIVE_INFINITY;
        double minZ = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY;
        double maxY = Double.NEGATIVE_INFINITY;
        double maxZ = Double.NEGATIVE_INFINITY;
        int count = 0;

        for (PlotChunkHolder chunk : plot.getLoadedChunks()) {
            BoundingBox3ic bounds = chunk.getBoundingBox();
            if (bounds == null || bounds == BoundingBox3i.EMPTY) continue;
            int minBx = chunk.getPos().getMinBlockX();
            int minBz = chunk.getPos().getMinBlockZ();
            for (int x = bounds.minX(); x <= bounds.maxX(); x++) {
                for (int y = bounds.minY(); y <= bounds.maxY(); y++) {
                    for (int z = bounds.minZ(); z <= bounds.maxZ(); z++) {
                        BlockPos pos = new BlockPos(x + minBx, y, z + minBz);
                        BlockState state = plotLevel.getBlockState(pos);
                        if (state.isAir()) continue;
                        count++;
                        if (count > MAX_SHAPE_BOUNDS_BLOCKS) {
                            return fallback;
                        }
                        ShapeBoxes sb = extractShapeBoxes(plotLevel, pos, state);
                        double bx0, by0, bz0, bx1, by1, bz1;
                        if (sb != null) {
                            bx0 = pos.getX() + sb.minX();
                            by0 = pos.getY() + sb.minY();
                            bz0 = pos.getZ() + sb.minZ();
                            bx1 = pos.getX() + sb.maxX();
                            by1 = pos.getY() + sb.maxY();
                            bz1 = pos.getZ() + sb.maxZ();
                        } else {
                            bx0 = pos.getX();
                            by0 = pos.getY();
                            bz0 = pos.getZ();
                            bx1 = bx0 + 1.0;
                            by1 = by0 + 1.0;
                            bz1 = bz0 + 1.0;
                        }
                        if (bx0 < minX) minX = bx0;
                        if (by0 < minY) minY = by0;
                        if (bz0 < minZ) minZ = bz0;
                        if (bx1 > maxX) maxX = bx1;
                        if (by1 > maxY) maxY = by1;
                        if (bz1 > maxZ) maxZ = bz1;
                    }
                }
            }
        }

        if (count == 0
                || !Double.isFinite(minX) || !Double.isFinite(minY) || !Double.isFinite(minZ)
                || !Double.isFinite(maxX) || !Double.isFinite(maxY) || !Double.isFinite(maxZ)) {
            return fallback;
        }

        BoundingBox3d worldBounds = new BoundingBox3d(minX, minY, minZ, maxX, maxY, maxZ)
                .transform(subLevel.logicalPose());
        if (!Double.isFinite(worldBounds.minX()) || !Double.isFinite(worldBounds.minY()) || !Double.isFinite(worldBounds.minZ())
                || !Double.isFinite(worldBounds.maxX()) || !Double.isFinite(worldBounds.maxY()) || !Double.isFinite(worldBounds.maxZ())) {
            return fallback;
        }
        return worldBounds;
    }

    public static boolean isPositionAligned(BlockGetter plotLevel, BlockPos plotAnchor, Vector3d targetCenter,
                                            OrthoRotation ortho, double posTol) {
        if (posTol >= 1.0) return true;
        if (targetCenter == null || !isFinite(targetCenter) || !Double.isFinite(posTol)) return false;

        OrthoRotation rot = ortho != null ? ortho : IDENTITY_ORTHO;
        double spanX = 1.0;
        double spanY = 1.0;
        double spanZ = 1.0;
        if (plotLevel != null && plotAnchor != null) {
            ShapeBoxes sb = extractShapeBoxes(plotLevel, plotAnchor, plotLevel.getBlockState(plotAnchor));
            if (sb != null) {
                spanX = clamp(sb.maxX() - sb.minX(), 0.0, 1.0);
                spanY = clamp(sb.maxY() - sb.minY(), 0.0, 1.0);
                spanZ = clamp(sb.maxZ() - sb.minZ(), 0.0, 1.0);
            }
        }

        double halfX = (Math.abs(rot.m00()) * spanX + Math.abs(rot.m01()) * spanY + Math.abs(rot.m02()) * spanZ) * 0.5;
        double halfY = (Math.abs(rot.m10()) * spanX + Math.abs(rot.m11()) * spanY + Math.abs(rot.m12()) * spanZ) * 0.5;
        double halfZ = (Math.abs(rot.m20()) * spanX + Math.abs(rot.m21()) * spanY + Math.abs(rot.m22()) * spanZ) * 0.5;

        int goodCoords = 0;
        if (axisError(targetCenter.x, halfX) <= posTol) goodCoords++;
        if (axisError(targetCenter.y, halfY) <= posTol) goodCoords++;
        if (axisError(targetCenter.z, halfZ) <= posTol) goodCoords++;
        return goodCoords >= 2;
    }

    private static double axisError(double coord, double halfSpan) {
        double frac = coord - Math.floor(coord);
        double errCenter = Math.abs(frac - 0.5);
        if (halfSpan >= 0.499) {
            return errCenter;
        }
        double errLow = Math.abs(frac - halfSpan);
        double errHigh = Math.abs(frac - (1.0 - halfSpan));
        return Math.min(errCenter, Math.min(errLow, errHigh));
    }

    public static boolean[] computeAllowShiftAxes(Collection<BlockPos> dstPositions) {
        if (dstPositions == null || dstPositions.isEmpty()) {
            return new boolean[]{false, false, false};
        }
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE;
        int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
        int minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        for (BlockPos p : dstPositions) {
            if (p.getX() < minX) minX = p.getX();
            if (p.getX() > maxX) maxX = p.getX();
            if (p.getY() < minY) minY = p.getY();
            if (p.getY() > maxY) maxY = p.getY();
            if (p.getZ() < minZ) minZ = p.getZ();
            if (p.getZ() > maxZ) maxZ = p.getZ();
        }
        return new boolean[]{minX == maxX, minY == maxY, minZ == maxZ};
    }

    @Nullable
    public static Vector3d computeActualLocalCenter(SubLevel sourceSubLevel, @Nullable SubLevel targetSubLevel,
                                                    BlockGetter sourceLevel, BlockPos srcPos, BlockPos dstPos,
                                                    @Nullable Direction impactFace, OrthoRotation ortho) {
        if (sourceSubLevel == null || sourceSubLevel.logicalPose() == null || sourceLevel == null
                || srcPos == null || dstPos == null) {
            return null;
        }
        if (targetSubLevel != null && targetSubLevel.logicalPose() == null) {
            return null;
        }
        OrthoRotation rot = ortho != null ? ortho : IDENTITY_ORTHO;

        Vector3d localAnchor = getLocalAnchorPoint(sourceLevel, srcPos);
        Vector3d globalAnchor = sourceSubLevel.logicalPose().transformPosition(localAnchor);
        Vector3d targetAnchor = targetSubLevel != null
                ? targetSubLevel.logicalPose().transformPositionInverse(new Vector3d(globalAnchor))
                : globalAnchor;
        if (!isFinite(targetAnchor)) return null;

        Vector3d cellLocal = new Vector3d(
                targetAnchor.x - dstPos.getX(),
                targetAnchor.y - dstPos.getY(),
                targetAnchor.z - dstPos.getZ()
        );

        if (impactFace != null) {
            ShapeBoxes sb = extractShapeBoxes(sourceLevel, srcPos, sourceLevel.getBlockState(srcPos));
            double spanX = sb != null ? clamp(sb.maxX() - sb.minX(), 0.0, 1.0) : 1.0;
            double spanY = sb != null ? clamp(sb.maxY() - sb.minY(), 0.0, 1.0) : 1.0;
            double spanZ = sb != null ? clamp(sb.maxZ() - sb.minZ(), 0.0, 1.0) : 1.0;
            double halfX = (Math.abs(rot.m00()) * spanX + Math.abs(rot.m01()) * spanY + Math.abs(rot.m02()) * spanZ) * 0.5;
            double halfY = (Math.abs(rot.m10()) * spanX + Math.abs(rot.m11()) * spanY + Math.abs(rot.m12()) * spanZ) * 0.5;
            double halfZ = (Math.abs(rot.m20()) * spanX + Math.abs(rot.m21()) * spanY + Math.abs(rot.m22()) * spanZ) * 0.5;
            boolean positive = impactFace.getAxisDirection() == Direction.AxisDirection.POSITIVE;
            switch (impactFace.getAxis()) {
                case X -> cellLocal.x = positive ? (1.0 - halfX) : halfX;
                case Y -> cellLocal.y = positive ? (1.0 - halfY) : halfY;
                case Z -> cellLocal.z = positive ? (1.0 - halfZ) : halfZ;
            }
        }
        return cellLocal;
    }

    public static BlockState resolveBestState(BlockGetter sourceLevel, BlockPos srcPos, BlockState srcState,
                                              @Nullable LevelReader destLevel, BlockPos dstPos,
                                              OrthoRotation ortho, @Nullable Vector3d actualLocalCenter,
                                              boolean[] allowShift, boolean allowSurvivalBonus) {
        OrthoRotation rot = ortho != null ? ortho : IDENTITY_ORTHO;
        BlockState baseState = rot.applyBaseState(srcState);
        if (srcState == null || srcState.isAir() || baseState == null || baseState.isAir()) {
            return baseState;
        }
        if (sourceLevel == null || srcPos == null || dstPos == null) {
            return baseState;
        }

        ShapeBoxes srcBoxes = extractShapeBoxes(sourceLevel, srcPos, srcState);
        if (srcBoxes == null) {
            return baseState;
        }

        ShapeBoxes rotatedBoxes = rotateShapeBoxes(srcBoxes, rot);
        double rotSpanX = rotatedBoxes.maxX() - rotatedBoxes.minX();
        double rotSpanY = rotatedBoxes.maxY() - rotatedBoxes.minY();
        double rotSpanZ = rotatedBoxes.maxZ() - rotatedBoxes.minZ();

        double shiftX = 0.0;
        double shiftY = 0.0;
        double shiftZ = 0.0;
        if (actualLocalCenter != null && allowShift != null && isFinite(actualLocalCenter)) {
            if (allowShift.length > 0 && allowShift[0] && rotSpanX < 0.99) {
                double raw = actualLocalCenter.x - (rotatedBoxes.minX() + rotatedBoxes.maxX()) * 0.5;
                shiftX = clamp(raw, -rotatedBoxes.minX(), 1.0 - rotatedBoxes.maxX());
            }
            if (allowShift.length > 1 && allowShift[1] && rotSpanY < 0.99) {
                double raw = actualLocalCenter.y - (rotatedBoxes.minY() + rotatedBoxes.maxY()) * 0.5;
                shiftY = clamp(raw, -rotatedBoxes.minY(), 1.0 - rotatedBoxes.maxY());
            }
            if (allowShift.length > 2 && allowShift[2] && rotSpanZ < 0.99) {
                double raw = actualLocalCenter.z - (rotatedBoxes.minZ() + rotatedBoxes.maxZ()) * 0.5;
                shiftZ = clamp(raw, -rotatedBoxes.minZ(), 1.0 - rotatedBoxes.maxZ());
            }
        }

        ShapeBoxes desiredBoxes = (shiftX != 0.0 || shiftY != 0.0 || shiftZ != 0.0)
                ? shiftShapeBoxes(rotatedBoxes, shiftX, shiftY, shiftZ)
                : rotatedBoxes;

        BlockGetter baseDelegate = destLevel != null ? destLevel : sourceLevel;
        BlockEntity sourceBE = sourceLevel.getBlockEntity(srcPos);
        SingleBlockOverrideGetter overrideGetter = new SingleBlockOverrideGetter(baseDelegate, dstPos, sourceBE);

        EvalResult baseEval = evaluateCandidate(desiredBoxes, srcBoxes.volume(), baseState, overrideGetter, destLevel, dstPos, allowSurvivalBonus);
        if (baseEval.boxes != null
                && baseEval.iou >= 0.99
                && baseEval.extentError <= 0.02
                && baseEval.centerDist <= 0.02
                && (!allowSurvivalBonus || baseEval.survives)) {
            return baseState;
        }

        double volTol = Math.max(0.02, srcBoxes.volume() * 0.25);
        List<Property<?>> adjustableProps = discoverAdjustableProperties(baseState, overrideGetter, srcBoxes.volume(), volTol, baseEval.boxes, baseEval.survives);
        boolean hasOpen = baseState.hasProperty(BlockStateProperties.OPEN);

        if (adjustableProps.isEmpty() && !hasOpen) {
            return baseState;
        }

        SearchResult pass1 = runSearchPass(
                baseState, baseState, adjustableProps, desiredBoxes, srcBoxes.volume(), volTol,
                overrideGetter, destLevel, dstPos, allowSurvivalBonus
        );

        SearchResult best = pass1;
        if (hasOpen && pass1.bestExtentError > 0.1) {
            boolean curOpen = baseState.getValue(BlockStateProperties.OPEN);
            BlockState flippedOpen = baseState.setValue(BlockStateProperties.OPEN, !curOpen);
            SearchResult pass2 = runSearchPass(
                    flippedOpen, baseState, adjustableProps, desiredBoxes, srcBoxes.volume(), volTol,
                    overrideGetter, destLevel, dstPos, allowSurvivalBonus
            );
            if (isBetter(pass2.bestScore, pass2.bestDiff, best.bestScore, best.bestDiff)) {
                best = pass2;
            }
        }

        if (best.bestState != null && best.bestScore > baseEval.score + SCORE_TIE_EPS) {
            return best.bestState;
        }
        return baseState;
    }

    private static List<Property<?>> discoverAdjustableProperties(BlockState baseState, SingleBlockOverrideGetter overrideGetter,
                                                                  double srcVolume, double volTol,
                                                                  @Nullable ShapeBoxes baseBoxes, boolean baseSurvives) {
        List<Property<?>> kept = new ArrayList<>();
        for (Property<?> prop : baseState.getProperties()) {
            if (prop instanceof IntegerProperty) continue;
            if (prop instanceof BooleanProperty) {
                if (prop == BlockStateProperties.HANGING) {
                    kept.add(prop);
                }
                continue;
            }
            if (prop instanceof EnumProperty<?> enumProp) {
                Class<?> valueClass = enumProp.getValueClass();
                if (EXCLUDED_ENUM_CLASSES.contains(valueClass)) continue;
                if (ALWAYS_KEEP_ENUM_CLASSES.contains(valueClass)) {
                    kept.add(prop);
                    continue;
                }
                Collection<?> values = enumProp.getPossibleValues();
                if (values.size() <= 1 || values.size() > MAX_DISCOVERY_ENUM_VALUES) continue;
                if (hasGeometricEffect(baseState, enumProp, overrideGetter, srcVolume, volTol, baseBoxes, baseSurvives)) {
                    kept.add(prop);
                }
            }
        }
        return kept;
    }

    @SuppressWarnings("unchecked")
    private static boolean hasGeometricEffect(BlockState baseState, EnumProperty<?> prop,
                                              SingleBlockOverrideGetter overrideGetter,
                                              double srcVolume, double volTol,
                                              @Nullable ShapeBoxes baseBoxes, boolean baseSurvives) {
        Comparable<?> current = baseState.getValue(prop);
        LevelReader survivalLevel = overrideGetter.delegate instanceof LevelReader lr ? lr : null;
        for (Comparable<?> val : prop.getPossibleValues()) {
            if (val.equals(current)) continue;
            BlockState cand = setPropertyUnchecked(baseState, prop, val);
            overrideGetter.setCandidate(cand);
            ShapeBoxes candBoxes = extractShapeBoxes(overrideGetter, overrideGetter.targetPos, cand);
            if (candBoxes == null || Math.abs(candBoxes.volume() - srcVolume) > volTol) {
                continue;
            }
            if (!shapesSimilar(baseBoxes, candBoxes)) {
                return true;
            }
            if (survivalLevel != null && safeCanSurvive(cand, survivalLevel, overrideGetter.targetPos) != baseSurvives) {
                return true;
            }
        }
        return false;
    }

    private static boolean shapesSimilar(@Nullable ShapeBoxes a, @Nullable ShapeBoxes b) {
        if (a == null && b == null) return true;
        if (a == null || b == null) return false;
        double extDiff = Math.abs((a.maxX() - a.minX()) - (b.maxX() - b.minX()))
                + Math.abs((a.maxY() - a.minY()) - (b.maxY() - b.minY()))
                + Math.abs((a.maxZ() - a.minZ()) - (b.maxZ() - b.minZ()));
        if (extDiff > 0.01) return false;
        double dx = a.cx() - b.cx();
        double dy = a.cy() - b.cy();
        double dz = a.cz() - b.cz();
        if (Math.sqrt(dx * dx + dy * dy + dz * dz) > 0.01) return false;
        double inter = intersectionVolume(a, b);
        double union = a.volume() + b.volume() - inter;
        double iou = union > EPS ? inter / union : 0.0;
        return iou >= 0.99;
    }

    private static SearchResult runSearchPass(BlockState startState, BlockState refBaseState,
                                              List<Property<?>> props, ShapeBoxes desiredBoxes,
                                              double srcVolume, double volTol,
                                              SingleBlockOverrideGetter overrideGetter,
                                              @Nullable LevelReader destLevel, BlockPos dstPos,
                                              boolean allowSurvivalBonus) {
        SearchState best = new SearchState();
        EvalResult startEval = evaluateCandidate(desiredBoxes, srcVolume, startState, overrideGetter, destLevel, dstPos, allowSurvivalBonus);
        if (startEval.boxes != null && Math.abs(startEval.boxes.volume() - srcVolume) <= volTol) {
            best.consider(startState, startEval, countDifferences(startState, refBaseState, props));
        }

        if (props.isEmpty()) {
            return best.toResult();
        }

        long totalCombinations = 1L;
        boolean overflow = false;
        for (Property<?> p : props) {
            int size = Math.max(1, p.getPossibleValues().size());
            if (totalCombinations > MAX_CANDIDATES / size) {
                overflow = true;
                break;
            }
            totalCombinations *= size;
        }

        if (!overflow) {
            int[] tested = new int[]{0};
            dfsSearch(0, startState, refBaseState, props, desiredBoxes, srcVolume, volTol,
                    overrideGetter, destLevel, dstPos, allowSurvivalBonus, best, tested);
        } else {
            BlockState current = startState;
            for (int round = 0; round < 2; round++) {
                boolean improved = false;
                for (Property<?> prop : props) {
                    BlockState roundBestState = current;
                    double roundBestScore = best.bestScore;
                    int roundBestDiff = best.bestDiff;
                    double roundBestExtent = best.bestExtentError;
                    for (Comparable<?> val : prop.getPossibleValues()) {
                        BlockState cand = setPropertyUnchecked(current, prop, val);
                        EvalResult ev = evaluateCandidate(desiredBoxes, srcVolume, cand, overrideGetter, destLevel, dstPos, allowSurvivalBonus);
                        if (ev.boxes == null || Math.abs(ev.boxes.volume() - srcVolume) > volTol) continue;
                        int diff = countDifferences(cand, refBaseState, props);
                        if (best.consider(cand, ev, diff)) {
                            improved = true;
                        }
                        if (isBetter(ev.score, diff, roundBestScore, roundBestDiff)) {
                            roundBestState = cand;
                            roundBestScore = ev.score;
                            roundBestDiff = diff;
                            roundBestExtent = ev.extentError;
                        }
                    }
                    current = roundBestState;
                }
                if (!improved) break;
            }
        }

        return best.toResult();
    }

    private static void dfsSearch(int idx, BlockState current, BlockState refBaseState,
                                  List<Property<?>> props, ShapeBoxes desiredBoxes,
                                  double srcVolume, double volTol,
                                  SingleBlockOverrideGetter overrideGetter,
                                  @Nullable LevelReader destLevel, BlockPos dstPos,
                                  boolean allowSurvivalBonus, SearchState best, int[] tested) {
        if (tested[0] >= MAX_CANDIDATES) return;
        if (idx == props.size()) {
            tested[0]++;
            EvalResult ev = evaluateCandidate(desiredBoxes, srcVolume, current, overrideGetter, destLevel, dstPos, allowSurvivalBonus);
            if (ev.boxes != null && Math.abs(ev.boxes.volume() - srcVolume) <= volTol) {
                best.consider(current, ev, countDifferences(current, refBaseState, props));
            }
            return;
        }
        Property<?> prop = props.get(idx);
        for (Comparable<?> val : prop.getPossibleValues()) {
            if (tested[0] >= MAX_CANDIDATES) return;
            BlockState next = setPropertyUnchecked(current, prop, val);
            dfsSearch(idx + 1, next, refBaseState, props, desiredBoxes, srcVolume, volTol,
                    overrideGetter, destLevel, dstPos, allowSurvivalBonus, best, tested);
        }
    }

    private static EvalResult evaluateCandidate(ShapeBoxes desiredBoxes, double srcVolume, BlockState candidate,
                                                SingleBlockOverrideGetter overrideGetter,
                                                @Nullable LevelReader destLevel, BlockPos dstPos,
                                                boolean allowSurvivalBonus) {
        overrideGetter.setCandidate(candidate);
        ShapeBoxes candBoxes = extractShapeBoxes(overrideGetter, dstPos, candidate);
        boolean survives = allowSurvivalBonus && destLevel != null && safeCanSurvive(candidate, destLevel, dstPos);
        if (candBoxes == null) {
            return new EvalResult(null, 0.0, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, survives, Double.NEGATIVE_INFINITY);
        }
        double inter = intersectionVolume(desiredBoxes, candBoxes);
        double union = desiredBoxes.volume() + candBoxes.volume() - inter;
        double iou = union > EPS ? inter / union : 0.0;
        double extentError = Math.abs((desiredBoxes.maxX() - desiredBoxes.minX()) - (candBoxes.maxX() - candBoxes.minX()))
                + Math.abs((desiredBoxes.maxY() - desiredBoxes.minY()) - (candBoxes.maxY() - candBoxes.minY()))
                + Math.abs((desiredBoxes.maxZ() - desiredBoxes.minZ()) - (candBoxes.maxZ() - candBoxes.minZ()));
        double dx = desiredBoxes.cx() - candBoxes.cx();
        double dy = desiredBoxes.cy() - candBoxes.cy();
        double dz = desiredBoxes.cz() - candBoxes.cz();
        double centerDist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double score = (iou * 2.0) - (extentError * 2.5) - (centerDist * 1.5) + (allowSurvivalBonus && survives ? SURVIVAL_BONUS : 0.0);
        return new EvalResult(candBoxes, iou, extentError, centerDist, survives, score);
    }

    private static boolean safeCanSurvive(BlockState state, LevelReader level, BlockPos pos) {
        try {
            return state.canSurvive(level, pos);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static int countDifferences(BlockState a, BlockState b, List<Property<?>> props) {
        int diff = 0;
        for (Property<?> p : props) {
            if (!a.getValue(p).equals(b.getValue(p))) {
                diff++;
            }
        }
        if (a.hasProperty(BlockStateProperties.OPEN) && b.hasProperty(BlockStateProperties.OPEN)
                && !a.getValue(BlockStateProperties.OPEN).equals(b.getValue(BlockStateProperties.OPEN))) {
            diff++;
        }
        return diff;
    }

    private static boolean isBetter(double candScore, int candDiff, double curScore, int curDiff) {
        if (candScore > curScore + SCORE_TIE_EPS) return true;
        if (Math.abs(candScore - curScore) <= SCORE_TIE_EPS && candDiff < curDiff) return true;
        return false;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static BlockState setPropertyUnchecked(BlockState state, Property prop, Comparable value) {
        return state.setValue(prop, value);
    }

    private static ShapeBoxes rotateShapeBoxes(ShapeBoxes src, OrthoRotation ortho) {
        double[] sb = src.boxes();
        double[] out = new double[sb.length];
        double minX = Double.POSITIVE_INFINITY, minY = Double.POSITIVE_INFINITY, minZ = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY, maxZ = Double.NEGATIVE_INFINITY;
        double volSum = 0.0, cxSum = 0.0, cySum = 0.0, czSum = 0.0;

        for (int i = 0; i < sb.length; i += 6) {
            double ax = sb[i] - 0.5, ay = sb[i + 1] - 0.5, az = sb[i + 2] - 0.5;
            double bx = sb[i + 3] - 0.5, by = sb[i + 4] - 0.5, bz = sb[i + 5] - 0.5;

            double rax = ortho.rotX(ax, ay, az) + 0.5;
            double ray = ortho.rotY(ax, ay, az) + 0.5;
            double raz = ortho.rotZ(ax, ay, az) + 0.5;
            double rbx = ortho.rotX(bx, by, bz) + 0.5;
            double rby = ortho.rotY(bx, by, bz) + 0.5;
            double rbz = ortho.rotZ(bx, by, bz) + 0.5;

            double x0 = Math.min(rax, rbx), x1 = Math.max(rax, rbx);
            double y0 = Math.min(ray, rby), y1 = Math.max(ray, rby);
            double z0 = Math.min(raz, rbz), z1 = Math.max(raz, rbz);

            out[i] = x0;
            out[i + 1] = y0;
            out[i + 2] = z0;
            out[i + 3] = x1;
            out[i + 4] = y1;
            out[i + 5] = z1;

            if (x0 < minX) minX = x0;
            if (y0 < minY) minY = y0;
            if (z0 < minZ) minZ = z0;
            if (x1 > maxX) maxX = x1;
            if (y1 > maxY) maxY = y1;
            if (z1 > maxZ) maxZ = z1;

            double v = (x1 - x0) * (y1 - y0) * (z1 - z0);
            volSum += v;
            cxSum += v * (x0 + x1) * 0.5;
            cySum += v * (y0 + y1) * 0.5;
            czSum += v * (z0 + z1) * 0.5;
        }

        double denom = volSum > EPS ? volSum : 1.0;
        return new ShapeBoxes(out, minX, minY, minZ, maxX, maxY, maxZ, volSum, cxSum / denom, cySum / denom, czSum / denom);
    }

    private static ShapeBoxes shiftShapeBoxes(ShapeBoxes src, double sx, double sy, double sz) {
        double[] sb = src.boxes();
        double[] out = new double[sb.length];
        for (int i = 0; i < sb.length; i += 6) {
            out[i] = sb[i] + sx;
            out[i + 1] = sb[i + 1] + sy;
            out[i + 2] = sb[i + 2] + sz;
            out[i + 3] = sb[i + 3] + sx;
            out[i + 4] = sb[i + 4] + sy;
            out[i + 5] = sb[i + 5] + sz;
        }
        return new ShapeBoxes(
                out,
                src.minX() + sx, src.minY() + sy, src.minZ() + sz,
                src.maxX() + sx, src.maxY() + sy, src.maxZ() + sz,
                src.volume(),
                src.cx() + sx, src.cy() + sy, src.cz() + sz
        );
    }

    private static double intersectionVolume(ShapeBoxes a, ShapeBoxes b) {
        double[] ab = a.boxes();
        double[] bb = b.boxes();
        double inter = 0.0;
        for (int i = 0; i < ab.length; i += 6) {
            double ax0 = ab[i], ay0 = ab[i + 1], az0 = ab[i + 2];
            double ax1 = ab[i + 3], ay1 = ab[i + 4], az1 = ab[i + 5];
            for (int j = 0; j < bb.length; j += 6) {
                double ix = Math.min(ax1, bb[j + 3]) - Math.max(ax0, bb[j]);
                if (ix <= 0.0) continue;
                double iy = Math.min(ay1, bb[j + 4]) - Math.max(ay0, bb[j + 1]);
                if (iy <= 0.0) continue;
                double iz = Math.min(az1, bb[j + 5]) - Math.max(az0, bb[j + 2]);
                if (iz <= 0.0) continue;
                inter += ix * iy * iz;
            }
        }
        return inter;
    }

    private static double clamp(double value, double min, double max) {
        if (!Double.isFinite(value)) return min;
        if (max < min) return min;
        return Math.max(min, Math.min(max, value));
    }

    private static boolean isFinite(Vector3d v) {
        return v != null && Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z);
    }

    private record EvalResult(@Nullable ShapeBoxes boxes, double iou, double extentError,
                              double centerDist, boolean survives, double score) {}

    private record SearchResult(@Nullable BlockState bestState, double bestScore,
                                int bestDiff, double bestExtentError) {}

    private static final class SearchState {
        BlockState bestState = null;
        double bestScore = Double.NEGATIVE_INFINITY;
        int bestDiff = Integer.MAX_VALUE;
        double bestExtentError = Double.POSITIVE_INFINITY;

        boolean consider(BlockState state, EvalResult ev, int diff) {
            if (isBetter(ev.score, diff, bestScore, bestDiff)) {
                bestState = state;
                bestScore = ev.score;
                bestDiff = diff;
                bestExtentError = ev.extentError;
                return true;
            }
            return false;
        }

        SearchResult toResult() {
            return new SearchResult(bestState, bestScore, bestDiff, bestExtentError);
        }
    }

    private static final class SingleBlockOverrideGetter implements BlockGetter {
        final BlockGetter delegate;
        final BlockPos targetPos;
        @Nullable
        final BlockEntity targetBE;
        BlockState candidate;

        SingleBlockOverrideGetter(BlockGetter delegate, BlockPos targetPos, @Nullable BlockEntity targetBE) {
            this.delegate = delegate;
            this.targetPos = targetPos;
            this.targetBE = targetBE;
        }

        void setCandidate(BlockState candidate) {
            this.candidate = candidate;
        }

        @Override
        @Nullable
        public BlockEntity getBlockEntity(BlockPos pos) {
            if (targetPos.equals(pos)) return targetBE;
            return delegate.getBlockEntity(pos);
        }

        @Override
        public BlockState getBlockState(BlockPos pos) {
            if (targetPos.equals(pos) && candidate != null) return candidate;
            return delegate.getBlockState(pos);
        }

        @Override
        public FluidState getFluidState(BlockPos pos) {
            if (targetPos.equals(pos) && candidate != null) return candidate.getFluidState();
            return delegate.getFluidState(pos);
        }

        @Override
        public int getHeight() {
            return delegate.getHeight();
        }

        @Override
        public int getMinBuildHeight() {
            return delegate.getMinBuildHeight();
        }
    }
}
