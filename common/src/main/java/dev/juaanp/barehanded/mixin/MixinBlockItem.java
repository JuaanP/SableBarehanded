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
        if (context.getLevel().isClientSide()) return;
        if (!cir.getReturnValue().consumesAction()) return;

        Player player = context.getPlayer();
        if (player == null || !ServerConfig.INSTANCE.enablePhysicsBlockPlacement) return;

        if (ServerGrabManager.hasPendingPhysicsPlacement(player)) {
            ServerLevel level = (ServerLevel) context.getLevel();
            BlockPos targetPos = context.getClickedPos();

            if (Sable.HELPER.getContaining(level, targetPos) != null || level.getBlockState(targetPos).isAir()) {
                return;
            }

            List<BlockPos> blocks = new ArrayList<>();
            for (BlockPos p : AssemblyBehaviorHelper.getPlacedMultiblockBlocks(level, targetPos)) {
                if (Sable.HELPER.getContaining(level, p) == null && !level.getBlockState(p).isAir()) {
                    blocks.add(p);
                }
            }
            if (blocks.isEmpty()) return;

            BoundingBox3i bounds = BoundingBox3i.from(blocks);
            ServerSubLevel subLevel = SubLevelAssemblyHelper.assembleBlocks(level, targetPos, blocks, bounds);

            if (subLevel != null) {
                ServerSubLevelContainer container = (ServerSubLevelContainer) SubLevelContainer.getContainer(level);
                if (container != null) {
                    container.physicsSystem().getPipeline().wakeUp(subLevel);
                }

                BlockPos localPos = subLevel.getPlot().getCenterBlock();
                if (subLevel.getLevel().getBlockState(localPos).isAir()) {
                    BlockPos fallback = DisassembleHandler.getFirstSolidBlockPos(subLevel);
                    if (fallback != null) {
                        localPos = fallback;
                    }
                }
                GrabActionHandler.forceGrab(player, subLevel, localPos);
            }
        }
    }
}