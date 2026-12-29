package dev.juaanp.barehanded.client.handler;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.juaanp.barehanded.client.ClientGrabSession;
import dev.juaanp.barehanded.config.ClientConfig;
import dev.juaanp.barehanded.config.ServerConfig;
import dev.juaanp.barehanded.util.DisassemblePlacementHelper;
import dev.juaanp.barehanded.util.DisassemblePlacementHelper.OrthoRotation;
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
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniondc;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class DisassembleGhostRenderer {
private static final int MAX_PREVIEW_BLOCKS = 256;



private record GhostBlockEntry(BlockPos srcPos, BlockState srcState) {}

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

    Vector3d localCenter = DisassemblePlacementHelper.getLocalAnchorPoint(plotLevel, plotAnchor);
    Vector3d worldCenter = subLevel.logicalPose().transformPosition(localCenter);
    if (!Double.isFinite(worldCenter.x) || !Double.isFinite(worldCenter.y) || !Double.isFinite(worldCenter.z)) {
        return;
    }
    BlockPos disassemblyGoal = BlockPos.containing(worldCenter.x, worldCenter.y, worldCenter.z);

    Quaterniondc rawOrient = subLevel.logicalPose().orientation();
    OrthoRotation ortho = DisassemblePlacementHelper.getNearestOrthoRotation(rawOrient);
    double minAngleDeg = DisassemblePlacementHelper.getMinCardinalAngleDegrees(rawOrient);

    boolean angleOk = minAngleDeg <= ServerConfig.INSTANCE.keybindRotationTolerance;
    double posTol = ServerConfig.INSTANCE.keybindPositionTolerance;
    boolean posOk = DisassemblePlacementHelper.isPositionAligned(plotLevel, plotAnchor, worldCenter, ortho, posTol);

    List<BlockPos> dstPositions = new ArrayList<>(entries.size());
    Set<BlockPos> dstPosSet = new HashSet<>(entries.size() * 2);
    for (GhostBlockEntry entry : entries) {
        BlockPos dstPos = ortho.applyPos(entry.srcPos(), plotAnchor, disassemblyGoal);
        dstPositions.add(dstPos);
        dstPosSet.add(dstPos);
    }
    boolean[] allowShift = DisassemblePlacementHelper.computeAllowShiftAxes(dstPositions);

    boolean spaceOk = true;
    boolean hasSupport = false;
    for (int i = 0; i < entries.size(); i++) {
        BlockPos dstPos = dstPositions.get(i);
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
        for (int i = 0; i < entries.size(); i++) {
            GhostBlockEntry entry = entries.get(i);
            BlockPos dstPos = dstPositions.get(i);
            boolean hasAdjacentPlanned = false;
            for (Direction dir : Direction.values()) {
                if (dstPosSet.contains(dstPos.relative(dir))) {
                    hasAdjacentPlanned = true;
                    break;
                }
            }
            Vector3d actualLocalCenter = DisassemblePlacementHelper.computeActualLocalCenter(
                    subLevel, null, plotLevel, entry.srcPos(), dstPos, null, ortho
            );
            BlockState dstState = DisassemblePlacementHelper.resolveBestState(
                    plotLevel, entry.srcPos(), entry.srcState(), mc.level, dstPos, ortho, actualLocalCenter, allowShift, !hasAdjacentPlanned
            );
            if (dstState == null || dstState.getRenderShape() != RenderShape.MODEL) continue;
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