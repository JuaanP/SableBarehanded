package dev.juaanp.barehanded.command;

import com.google.gson.Gson;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import dev.juaanp.barehanded.api.BarehandedAPI;
import dev.juaanp.barehanded.config.ServerConfig;
import dev.juaanp.barehanded.physics.GrabPhysicsController;
import dev.juaanp.barehanded.physics.GrabSession;
import dev.juaanp.barehanded.physics.ServerGrabManager;
import dev.juaanp.barehanded.platform.Services;
import dev.juaanp.barehanded.util.EncumbranceHelper;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.Collection;
import java.util.Locale;

public final class BarehandedCommands {
private static final Gson GSON = new Gson();



private BarehandedCommands() {}

public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
    dispatcher.register(Commands.literal("barehanded")
            .then(Commands.literal("reload")
                    .requires(src -> src.hasPermission(2))
                    .executes(ctx -> {
                        ServerConfig.load();
                        if (ctx.getSource().getServer() != null) {
                            Services.NETWORK.broadcastSyncConfig(ctx.getSource().getServer(), GSON.toJson(ServerConfig.INSTANCE));
                        }
                        ctx.getSource().sendSuccess(() -> Component.translatable("command.barehanded.reload.success"), true);
                        return 1;
                    }))
            .then(Commands.literal("drop")
                    .requires(src -> src.hasPermission(2))
                    .then(Commands.argument("targets", EntityArgument.players())
                            .executes(ctx -> {
                                Collection<ServerPlayer> targets = EntityArgument.getPlayers(ctx, "targets");
                                int dropped = 0;
                                for (ServerPlayer player : targets) {
                                    if (BarehandedAPI.isPlayerGrabbing(player)) {
                                        BarehandedAPI.forceDrop(player);
                                        dropped++;
                                    }
                                }
                                final int count = dropped;
                                ctx.getSource().sendSuccess(() -> Component.translatable("command.barehanded.drop.success", count), true);
                                return count;
                            })))
            .then(Commands.literal("superstrength")
                    .requires(src -> src.hasPermission(2))
                    .then(Commands.argument("targets", EntityArgument.players())
                            .executes(ctx -> toggleSuperStrength(ctx.getSource(), EntityArgument.getPlayers(ctx, "targets"), null))
                            .then(Commands.argument("enabled", BoolArgumentType.bool())
                                    .executes(ctx -> toggleSuperStrength(ctx.getSource(), EntityArgument.getPlayers(ctx, "targets"), BoolArgumentType.getBool(ctx, "enabled"))))))
            .then(Commands.literal("inspect")
                    .executes(ctx -> {
                        ServerPlayer self = ctx.getSource().getPlayerOrException();
                        return inspectPlayer(ctx.getSource(), self);
                    })
                    .then(Commands.argument("target", EntityArgument.player())
                            .requires(src -> src.hasPermission(2))
                            .executes(ctx -> inspectPlayer(ctx.getSource(), EntityArgument.getPlayer(ctx, "target"))))));
}

private static int toggleSuperStrength(CommandSourceStack source, Collection<ServerPlayer> targets, Boolean explicit) {
    int updated = 0;
    for (ServerPlayer player : targets) {
        boolean next = explicit != null ? explicit : !ServerGrabManager.hasSuperStrengthOverride(player);
        ServerGrabManager.setSuperStrengthOverride(player, next);
        updated++;
    }
    final int count = updated;
    if (explicit != null) {
        source.sendSuccess(() -> Component.translatable(
                explicit ? "command.barehanded.superstrength.enabled" : "command.barehanded.superstrength.disabled", count), true);
    } else {
        source.sendSuccess(() -> Component.translatable("command.barehanded.superstrength.toggled", count), true);
    }
    return count;
}

private static int inspectPlayer(CommandSourceStack source, ServerPlayer target) {
    GrabSession session = ServerGrabManager.getGrabSession(target);
    double reach = GrabPhysicsController.getGrabReach(target);
    double capacity = EncumbranceHelper.getMaxCapacity(target);
    if (session == null || session.subLevel == null || session.subLevel.isRemoved()) {
        source.sendSuccess(() -> Component.translatable(
                "command.barehanded.inspect.not_grabbing",
                target.getDisplayName(),
                String.format(Locale.ROOT, "%.1f", capacity),
                String.format(Locale.ROOT, "%.1f", reach)), false);
        return 0;
    }
    double mass = session.subLevel.getMassTracker().getMass();
    int lifters = ServerGrabManager.getLifterCount(session.subLevel.getUniqueId());
    double effectiveMass = (ServerConfig.INSTANCE.enableCooperativeLifting && lifters > 1) ? mass / lifters : mass;
    double encumbrancePct = EncumbranceHelper.getEncumbranceRatio(effectiveMass, target) * 100.0;
    source.sendSuccess(() -> Component.translatable(
            "command.barehanded.inspect.grabbing",
            target.getDisplayName(),
            String.format(Locale.ROOT, "%.1f", mass),
            String.format(Locale.ROOT, "%.1f", capacity),
            String.format(Locale.ROOT, "%.0f", encumbrancePct),
            lifters,
            String.format(Locale.ROOT, "%.1f", reach)), false);
    return 1;
}

}