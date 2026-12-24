package dev.juaanp.barehanded.physics;

import dev.juaanp.barehanded.compat.RagdollCompatService;
import dev.juaanp.barehanded.config.ServerConfig;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

public class KeybindDisassembleHandler {
    public static void attemptDisassemble(ServerPlayer player, ServerSubLevel subLevel, boolean isAltDown) {
        if (!ServerConfig.INSTANCE.enableKeybindDisassemble || !ServerGrabManager.isClientDisassemblyEnabled(player)) return;

        var ragdollCompat = RagdollCompatService.get();
        if (ragdollCompat != null && ragdollCompat.isAnyRagdollSubLevel(subLevel)) {
            ServerLevel level = (ServerLevel) player.level();
            boolean released = ragdollCompat.releaseRagdoll(level, subLevel);
            if (released) {
                ServerGrabManager.stopGrabbing(player.getUUID());
            }
            return;
        }

        int limit = ServerConfig.INSTANCE.disassembleBlockLimit;
        if (limit > 0 && DisassembleHandler.getBlockCount(subLevel) > limit) {
            if (ServerConfig.INSTANCE.showDisassembleMessages) {
                player.displayClientMessage(
                        Component.translatable("message.barehanded.disassemble.structure_too_large", limit)
                                .withStyle(ChatFormatting.RED), true);
            }
            return;
        }

        ServerLevel level = (ServerLevel) player.level();
        double rotTol = ServerConfig.INSTANCE.keybindRotationTolerance;
        double posTol = ServerConfig.INSTANCE.keybindPositionTolerance;
        List<ServerSubLevel> targetShips = DisassembleHandler.findTargetSubLevels(level, subLevel);

        if (isAltDown) {
            for (ServerSubLevel targetShip : targetShips) {
                if (DisassembleHandler.disassembleIntoSubLevel(level, subLevel, targetShip, player, rotTol, posTol, false)) {
                    ServerGrabManager.stopGrabbing(player.getUUID());
                    return;
                }
            }
            if (targetShips.isEmpty()) {
                if (ServerConfig.INSTANCE.showDisassembleMessages) {
                    player.displayClientMessage(Component.translatable("message.barehanded.disassemble.merge_failed_no_support_alt").withStyle(ChatFormatting.RED), true);
                }
            } else {
                DisassembleHandler.disassembleIntoSubLevel(level, subLevel, targetShips.get(0), player, rotTol, posTol, true);
            }
            return;
        }

        boolean alignedToWorld = DisassembleHandler.isAlignedToGrid(subLevel, rotTol, posTol);
        if (alignedToWorld) {
            DisassembleHandler.PlacementResult placement = DisassembleHandler.computePlacementAtCurrentPosition(subLevel);
            BlockState placedBlockState = DisassembleHandler.getFirstBlockState(subLevel);

            boolean success = DisassembleHandler.disassemble(
                    level, subLevel,
                    placement.plotAnchor(), placement.disassemblyGoal(), placement.rotation(),
                    null, null, placedBlockState
            );

            if (success) {
                ServerGrabManager.stopGrabbing(player.getUUID());
                return;
            }
        }

        for (ServerSubLevel targetShip : targetShips) {
            if (DisassembleHandler.disassembleIntoSubLevel(level, subLevel, targetShip, player, rotTol, posTol, false)) {
                ServerGrabManager.stopGrabbing(player.getUUID());
                return;
            }
        }

        if (ServerConfig.INSTANCE.showDisassembleMessages) {
            if (alignedToWorld) {
                player.displayClientMessage(
                        Component.translatable("message.barehanded.disassemble.cannot_place_here")
                                .withStyle(ChatFormatting.RED), true);
            } else {
                player.displayClientMessage(
                        Component.translatable("message.barehanded.disassemble.not_aligned")
                                .withStyle(ChatFormatting.RED), true);
            }
        }
    }
}