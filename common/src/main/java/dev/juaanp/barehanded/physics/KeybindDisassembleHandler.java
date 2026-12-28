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

// Handles player-triggered keybind disassembly requests (world placement or sub-level merging).
public class KeybindDisassembleHandler {
// Attempts to disassemble or merge the held subLevel on behalf of player.
// When isAltDown is true, only merging into a nearby sub-level is attempted.
public static void attemptDisassemble(ServerPlayer player, ServerSubLevel subLevel, boolean isAltDown) {
if (player == null || subLevel == null || subLevel.isRemoved()) return;
if (!ServerConfig.INSTANCE.enableKeybindDisassemble || !ServerGrabManager.isClientDisassemblyEnabled(player)) return;
if (!(player.level() instanceof ServerLevel level)) return;

var ragdollCompat = RagdollCompatService.get();
if (ragdollCompat != null && ragdollCompat.isAnyRagdollSubLevel(subLevel)) {
boolean released = ragdollCompat.releaseRagdoll(level, subLevel);
if (released) {
ServerGrabManager.stopGrabbing(player.getUUID());
}
return;
}

int limit = ServerGrabManager.getDisassembleBlockLimit(player);
if (limit > 0 && DisassembleHandler.getBlockCount(subLevel) > limit) {
sendFailureMessage(player, "message.barehanded.disassemble.structure_too_large", limit);
return;
}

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
sendFailureMessage(player, "message.barehanded.disassemble.merge_failed_no_support_alt");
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

if (alignedToWorld) {
sendFailureMessage(player, "message.barehanded.disassemble.cannot_place_here");
} else if (!targetShips.isEmpty()) {
DisassembleHandler.disassembleIntoSubLevel(level, subLevel, targetShips.get(0), player, rotTol, posTol, true);
} else {
sendFailureMessage(player, "message.barehanded.disassemble.not_aligned");
}
}

private static void sendFailureMessage(ServerPlayer player, String key, Object... args) {
if (!ServerConfig.INSTANCE.showDisassembleMessages) return;
player.displayClientMessage(Component.translatable(key, args).withStyle(ChatFormatting.RED), true);
}
}