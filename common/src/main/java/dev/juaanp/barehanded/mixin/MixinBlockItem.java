package dev.juaanp.barehanded.mixin;

import dev.juaanp.barehanded.config.ServerConfig;
import dev.juaanp.barehanded.physics.DisassembleHandler;
import dev.juaanp.barehanded.physics.GrabActionHandler;
import dev.juaanp.barehanded.physics.ServerGrabManager;
import dev.juaanp.barehanded.util.AssemblyBehaviorHelper;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;

@Mixin(BlockItem.class)
public class MixinBlockItem {

@Inject(method = "place", at = @At("RETURN"))
private void barehanded$onPlace(BlockPlaceContext context, CallbackInfoReturnable<InteractionResult> cir) {
    if (context == null || context.getLevel() == null || context.getLevel().isClientSide()) return;
    InteractionResult result = cir.getReturnValue();
    if (result == null || !result.consumesAction()) return;

    Player player = context.getPlayer();
    if (player == null || !ServerConfig.INSTANCE.enablePhysicsBlockPlacement) return;

    if (ServerGrabManager.hasPendingPhysicsPlacement(player) && !ServerGrabManager.isPlayerGrabbing(player)) {
        if (!(context.getLevel() instanceof ServerLevel level)) return;
        BlockPos targetPos = context.getClickedPos();
        if (targetPos == null) return;

        BlockState targetState = level.getBlockState(targetPos);
        if (Sable.HELPER.getContaining(level, targetPos) != null
                || targetState.isAir()
                || AssemblyBehaviorHelper.isIgnored(level, targetPos, targetState)) {
            return;
        }

        List<BlockPos> blocks = new ArrayList<>();
        for (BlockPos p : AssemblyBehaviorHelper.getPlacedMultiblockBlocks(level, targetPos)) {
            if (p == null) continue;
            BlockState state = level.getBlockState(p);
            if (Sable.HELPER.getContaining(level, p) == null
                    && !state.isAir()
                    && !AssemblyBehaviorHelper.isIgnored(level, p, state)) {
                blocks.add(p);
            }
        }
        if (blocks.isEmpty()) return;

        BoundingBox3i bounds = BoundingBox3i.from(blocks);
        ServerSubLevel subLevel = SubLevelAssemblyHelper.assembleBlocks(level, targetPos, blocks, bounds);

        if (subLevel != null) {
            GrabActionHandler.refreshAssembledSubLevelBlocks(subLevel);
            SubLevelContainer rawContainer = SubLevelContainer.getContainer(level);
            if (rawContainer instanceof ServerSubLevelContainer container) {
                container.physicsSystem().getPipeline().wakeUp(subLevel);
            }

            if (subLevel.getPlot() == null || subLevel.getLevel() == null) {
                return;
            }

            BlockPos localPos = subLevel.getPlot().getCenterBlock();
            if (localPos == null || subLevel.getLevel().getBlockState(localPos).isAir()) {
                BlockPos fallback = DisassembleHandler.getFirstSolidBlockPos(subLevel);
                if (fallback != null) {
                    localPos = fallback;
                }
            }
            if (localPos != null) {
                GrabActionHandler.forceGrab(player, subLevel, localPos);
            }
        }
    }
}

}