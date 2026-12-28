package dev.juaanp.barehanded.client.handler;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.juaanp.barehanded.client.ClientGrabSession;
import dev.juaanp.barehanded.config.ClientConfig;
import dev.juaanp.barehanded.config.ServerConfig;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.FrontAndTop;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;

public final class DisassembleGhostRenderer {
private static final int MAX_PREVIEW_BLOCKS = 256;



private record GhostBlockEntry(BlockPos srcPos, BlockState srcState) {}

private record OrthoRot(
        int m00, int m01, int m02,
        int m10, int m11, int m12,
        int m20, int m21, int m22,
        Quaterniond quat
) {
    int rotX(int x, int y, int z) { return m00 * x + m01 * y + m02 * z; }
    int rotY(int x, int y, int z) { return m10 * x + m11 * y + m12 * z; }
    int rotZ(int x, int y, int z) { return m20 * x + m21 * y + m22 * z; }

    BlockPos applyPos(BlockPos pos, BlockPos srcAnchor, BlockPos dstAnchor) {
        int dx = pos.getX() - srcAnchor.getX();
        int dy = pos.getY() - srcAnchor.getY();
        int dz = pos.getZ() - srcAnchor.getZ();
        return new BlockPos(
                dstAnchor.getX() + rotX(dx, dy, dz),
                dstAnchor.getY() + rotY(dx, dy, dz),
                dstAnchor.getZ() + rotZ(dx, dy, dz)
        );
    }

    Direction rotateDirection(Direction dir) {
        Direction mapped = Direction.fromDelta(
                rotX(dir.getStepX(), dir.getStepY(), dir.getStepZ()),
                rotY(dir.getStepX(), dir.getStepY(), dir.getStepZ()),
                rotZ(dir.getStepX(), dir.getStepY(), dir.getStepZ())
        );
        return mapped != null ? mapped : dir;
    }

    Direction.Axis rotateAxis(Direction.Axis axis) {
        int dx = axis == Direction.Axis.X ? 1 : 0;
        int dy = axis == Direction.Axis.Y ? 1 : 0;
        int dz = axis == Direction.Axis.Z ? 1 : 0;
        if (rotX(dx, dy, dz) != 0) return Direction.Axis.X;
        if (rotY(dx, dy, dz) != 0) return Direction.Axis.Y;
        return Direction.Axis.Z;
    }

    @SuppressWarnings("unchecked")
    BlockState applyState(BlockState state) {
        if (state == null || state.isAir()) return state;
        BlockState result = state;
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
                    FrontAndTop next = FrontAndTop.fromFrontAndTop(rotateDirection(oldOri.front()), rotateDirection(oldOri.top()));
                    if (oriProp.getPossibleValues().contains(next)) {
                        result = result.setValue(oriProp, next);
                    }
                }
            }
        }
        return result;
    }
}

private static final OrthoRot IDENTITY = new OrthoRot(1, 0, 0, 0, 1, 0, 0, 0, 1, new Quaterniond());
private static final OrthoRot[] CARDINALS = buildCardinals();

private static OrthoRot[] buildCardinals() {
    List<OrthoRot> list = new ArrayList<>(24);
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
                    list.add(new OrthoRot(c0x, c1x, c2x, c0y, c1y, c2y, c0z, c1z, c2z, q));
                }
            }
        }
    }
    return list.toArray(new OrthoRot[0]);
}

private static final class GhostVertexConsumer implements VertexConsumer {
    private final VertexConsumer delegate;
    private final float tintR;
    private final float tintG;
    private final float tintB;
    private final float alphaScale;

    GhostVertexConsumer(VertexConsumer delegate, float tintR, float tintG, float tintB, float alphaScale) {
        this.delegate = delegate;
        this.tintR = tintR;
        this.tintG = tintG;
        this.tintB = tintB;
        this.alphaScale = alphaScale;
    }

    @Override
    public VertexConsumer addVertex(float x, float y, float z) {
        delegate.addVertex(x, y, z);
        return this;
    }

    @Override
    public VertexConsumer setColor(int r, int g, int b, int a) {
        int nr = Mth.clamp((int) (r * tintR), 0, 255);
        int ng = Mth.clamp((int) (g * tintG), 0, 255);
        int nb = Mth.clamp((int) (b * tintB), 0, 255);
        int na = Mth.clamp((int) (a * alphaScale), 0, 255);
        delegate.setColor(nr, ng, nb, na);
        return this;
    }

    @Override
    public VertexConsumer setUv(float u, float v) {
        delegate.setUv(u, v);
        return this;
    }

    @Override
    public VertexConsumer setUv1(int u, int v) {
        delegate.setUv1(u, v);
        return this;
    }

    @Override
    public VertexConsumer setUv2(int u, int v) {
        delegate.setUv2(u, v);
        return this;
    }

    @Override
    public VertexConsumer setNormal(float x, float y, float z) {
        delegate.setNormal(x, y, z);
        return this;
    }
}

private DisassembleGhostRenderer() {}

public static void render(PoseStack poseStack, MultiBufferSource bufferSource, Camera camera) {
    if (poseStack == null || bufferSource == null || camera == null) return;
    if (ClientConfig.INSTANCE.immersiveMode || !ClientConfig.INSTANCE.showDisassembleGhostPreview) return;
    if (!ClientConfig.INSTANCE.enableClientDisassembly || !ServerConfig.INSTANCE.enableKeybindDisassemble) return;
    if (!ClientGrabSession.isHoldingGrab || ClientGrabSession.isWaitingForGrabSync) return;
    if (ClientGrabSession.grabbedSubLevelId == null) return;

    Minecraft mc = Minecraft.getInstance();
    if (mc == null || mc.level == null || mc.player == null) return;

    SubLevelContainer container = SubLevelContainer.getContainer(mc.level);
    if (container == null) return;
    SubLevel subLevel = container.getSubLevel(ClientGrabSession.grabbedSubLevelId);
    if (subLevel == null || subLevel.isRemoved() || subLevel.logicalPose() == null) return;

    Level plotLevel = subLevel.getLevel();
    LevelPlot plot = subLevel.getPlot();
    if (plotLevel == null || plot == null) return;

    List<GhostBlockEntry> entries = new ArrayList<>();
    BlockPos plotAnchor = null;
    BlockPos fallbackAnchor = null;

    outerCollect:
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
                    if (!state.isAir()) {
                        entries.add(new GhostBlockEntry(pos, state));
                        if (plotAnchor == null && state.isCollisionShapeFullBlock(plotLevel, pos)) {
                            plotAnchor = pos;
                        }
                        if (fallbackAnchor == null) {
                            fallbackAnchor = pos;
                        }
                        if (entries.size() >= MAX_PREVIEW_BLOCKS) {
                            break outerCollect;
                        }
                    }
                }
            }
        }
    }

    if (entries.isEmpty()) return;
    if (plotAnchor == null) plotAnchor = fallbackAnchor;

    Vector3d localCenter = new Vector3d(plotAnchor.getX() + 0.5, plotAnchor.getY() + 0.5, plotAnchor.getZ() + 0.5);
    Vector3d worldCenter = subLevel.logicalPose().transformPosition(localCenter);
    if (!Double.isFinite(worldCenter.x) || !Double.isFinite(worldCenter.y) || !Double.isFinite(worldCenter.z)) {
        return;
    }
    BlockPos disassemblyGoal = BlockPos.containing(worldCenter.x, worldCenter.y, worldCenter.z);

    Quaterniondc rawOrient = subLevel.logicalPose().orientation();
    OrthoRot ortho = IDENTITY;
    double minAngleDeg = 0.0;
    if (rawOrient != null && Double.isFinite(rawOrient.lengthSquared()) && rawOrient.lengthSquared() >= 1e-12) {
        Quaterniond q = new Quaterniond(rawOrient).normalize();
        double bestDot = -1.0;
        for (OrthoRot c : CARDINALS) {
            double d = Math.abs(q.dot(c.quat()));
            if (d > bestDot) {
                bestDot = d;
                ortho = c;
            }
        }
        minAngleDeg = Math.toDegrees(2.0 * Math.acos(Mth.clamp(bestDot, 0.0, 1.0)));
    }

    boolean angleOk = minAngleDeg <= ServerConfig.INSTANCE.keybindRotationTolerance;
    boolean posOk = true;
    double posTol = ServerConfig.INSTANCE.keybindPositionTolerance;
    if (posTol < 1.0) {
        double errX = Math.abs(Math.abs(worldCenter.x - Math.floor(worldCenter.x)) - 0.5);
        double errY = Math.abs(Math.abs(worldCenter.y - Math.floor(worldCenter.y)) - 0.5);
        double errZ = Math.abs(Math.abs(worldCenter.z - Math.floor(worldCenter.z)) - 0.5);
        int goodCoords = (errX <= posTol ? 1 : 0) + (errY <= posTol ? 1 : 0) + (errZ <= posTol ? 1 : 0);
        posOk = goodCoords >= 2;
    }

    boolean spaceOk = true;
    boolean hasSupport = false;
    for (GhostBlockEntry entry : entries) {
        BlockPos dstPos = ortho.applyPos(entry.srcPos(), plotAnchor, disassemblyGoal);
        if (!mc.level.isInWorldBounds(dstPos)) {
            spaceOk = false;
            break;
        }
        BlockState existing = mc.level.getBlockState(dstPos);
        if (!existing.isAir() && !existing.canBeReplaced()) {
            spaceOk = false;
            break;
        }
        if (!hasSupport) {
            for (Direction dir : Direction.values()) {
                BlockPos adj = dstPos.relative(dir);
                BlockState adjState = mc.level.getBlockState(adj);
                if (!adjState.isAir() && !adjState.canBeReplaced() && adjState.getFluidState().isEmpty()) {
                    hasSupport = true;
                    break;
                }
            }
        }
    }

    boolean valid = angleOk && posOk && spaceOk && hasSupport;
    float tintR = valid ? 0.80F : 1.00F;
    float tintG = valid ? 1.00F : 0.42F;
    float tintB = valid ? 0.88F : 0.42F;
    float alpha = valid ? 0.46F : 0.34F;

    Vec3 camPos = camera.getPosition();
    BlockRenderDispatcher blockRenderer = mc.getBlockRenderer();
    VertexConsumer rawBuffer = bufferSource.getBuffer(RenderType.translucent());
    VertexConsumer ghostConsumer = new GhostVertexConsumer(rawBuffer, tintR, tintG, tintB, alpha);

    poseStack.pushPose();
    try {
        for (GhostBlockEntry entry : entries) {
            BlockState dstState = ortho.applyState(entry.srcState());
            if (dstState == null || dstState.getRenderShape() != RenderShape.MODEL) continue;
            BlockPos dstPos = ortho.applyPos(entry.srcPos(), plotAnchor, disassemblyGoal);
            BakedModel model = blockRenderer.getBlockModel(dstState);
            if (model == null) continue;

            int blockColor = mc.getBlockColors().getColor(dstState, mc.level, dstPos, 0);
            float r = blockColor != -1 ? ((blockColor >> 16) & 0xFF) / 255.0F : 1.0F;
            float g = blockColor != -1 ? ((blockColor >> 8) & 0xFF) / 255.0F : 1.0F;
            float b = blockColor != -1 ? (blockColor & 0xFF) / 255.0F : 1.0F;

            poseStack.pushPose();
            poseStack.translate(
                    dstPos.getX() - camPos.x + 0.5,
                    dstPos.getY() - camPos.y + 0.5,
                    dstPos.getZ() - camPos.z + 0.5
            );
            poseStack.scale(0.998F, 0.998F, 0.998F);
            poseStack.translate(-0.5, -0.5, -0.5);
            blockRenderer.getModelRenderer().renderModel(
                    poseStack.last(),
                    ghostConsumer,
                    dstState,
                    model,
                    r, g, b,
                    LightTexture.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY
            );
            poseStack.popPose();
        }
    } finally {
        poseStack.popPose();
    }

    if (bufferSource instanceof MultiBufferSource.BufferSource bs) {
        bs.endBatch(RenderType.translucent());
    }
}

}