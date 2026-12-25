package dev.juaanp.barehanded.api;

import dev.juaanp.barehanded.Constants;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;

/**
 * Event registry for Barehanded grab, assembly, and disassembly lifecycle hooks.
 *
 * All {@code fire*} dispatchers isolate listener failures by catching {@link Throwable}
 * and logging via {@link Constants#LOG} so faulty third-party listeners cannot crash server ticks.
 */
public class BarehandedEvents {

    /**
     * Listener invoked before a set of world blocks is assembled into a sub-level.
     */
    @FunctionalInterface
    public interface BeforeAssemble {

        /**
         * Evaluates whether the assembly should be allowed to proceed.
         *
         * @param player          the player triggering the assembly
         * @param targetPos       the origin block position of the assembly
         * @param assembledBlocks the list of block positions selected for assembly
         * @return {@code true} to allow the assembly, or {@code false} to cancel it
         */
        boolean test(@NotNull Player player, @NotNull BlockPos targetPos, @NotNull List<BlockPos> assembledBlocks);
    }

    /**
     * Listener invoked after blocks have been assembled into a sub-level.
     */
    @FunctionalInterface
    public interface OnAssemble {

        /**
         * Handles completion of a block-to-sub-level assembly.
         *
         * @param player          the player who triggered the assembly
         * @param subLevel        the newly created or populated sub-level
         * @param assembledBlocks the list of block positions that were assembled
         */
        void accept(@NotNull Player player, @NotNull ServerSubLevel subLevel, @NotNull List<BlockPos> assembledBlocks);
    }

    private static final List<BiPredicate<Player, ServerSubLevel>> BEFORE_GRAB_LISTENERS = new CopyOnWriteArrayList<>();
    private static final List<BiConsumer<Player, ServerSubLevel>> ON_GRAB_LISTENERS = new CopyOnWriteArrayList<>();
    private static final List<BiConsumer<Player, ServerSubLevel>> ON_RELEASE_LISTENERS = new CopyOnWriteArrayList<>();
    private static final List<BeforeAssemble> BEFORE_ASSEMBLE_LISTENERS = new CopyOnWriteArrayList<>();
    private static final List<OnAssemble> ON_ASSEMBLE_LISTENERS = new CopyOnWriteArrayList<>();
    private static final List<BiPredicate<Player, ServerSubLevel>> BEFORE_DISASSEMBLE_LISTENERS = new CopyOnWriteArrayList<>();
    private static final List<BiConsumer<Player, ServerSubLevel>> ON_DISASSEMBLE_LISTENERS = new CopyOnWriteArrayList<>();

    /**
     * Registers a listener that can veto a grab before it starts.
     *
     * @param listener predicate returning {@code true} to allow the grab or {@code false} to cancel it
     */
    public static void onBeforeGrab(@NotNull BiPredicate<Player, ServerSubLevel> listener) {
        BEFORE_GRAB_LISTENERS.add(listener);
    }

    /**
     * Registers a listener notified when a player starts grabbing a sub-level.
     *
     * @param listener callback invoked with the grabbing player and sub-level
     */
    public static void onGrab(@NotNull BiConsumer<Player, ServerSubLevel> listener) {
        ON_GRAB_LISTENERS.add(listener);
    }

    /**
     * Registers a listener notified when a player releases a grabbed sub-level.
     *
     * @param listener callback invoked with the releasing player and sub-level
     */
    public static void onRelease(@NotNull BiConsumer<Player, ServerSubLevel> listener) {
        ON_RELEASE_LISTENERS.add(listener);
    }

    /**
     * Registers a listener that can veto an assembly before blocks are converted into a sub-level.
     *
     * @param listener predicate returning {@code true} to allow the assembly or {@code false} to cancel it
     */
    public static void onBeforeAssemble(@NotNull BeforeAssemble listener) {
        BEFORE_ASSEMBLE_LISTENERS.add(listener);
    }

    /**
     * Registers a listener notified after blocks have been assembled into a sub-level.
     *
     * @param listener callback invoked with the player, resulting sub-level, and assembled block positions
     */
    public static void onAssemble(@NotNull OnAssemble listener) {
        ON_ASSEMBLE_LISTENERS.add(listener);
    }

    /**
     * Registers a listener that can veto a sub-level disassembly before it executes.
     *
     * @param listener predicate returning {@code true} to allow the disassembly or {@code false} to cancel it
     */
    public static void onBeforeDisassemble(@NotNull BiPredicate<Player, ServerSubLevel> listener) {
        BEFORE_DISASSEMBLE_LISTENERS.add(listener);
    }

    /**
     * Registers a listener notified after a sub-level has been disassembled.
     *
     * @param listener callback invoked with the player and disassembled sub-level
     */
    public static void onDisassemble(@NotNull BiConsumer<Player, ServerSubLevel> listener) {
        ON_DISASSEMBLE_LISTENERS.add(listener);
    }

    /**
     * Removes a previously registered before-grab listener.
     *
     * @param listener the listener instance to remove
     * @return {@code true} if the listener was present and removed
     */
    public static boolean removeBeforeGrabListener(@NotNull BiPredicate<Player, ServerSubLevel> listener) {
        return BEFORE_GRAB_LISTENERS.remove(listener);
    }

    /**
     * Removes a previously registered on-grab listener.
     *
     * @param listener the listener instance to remove
     * @return {@code true} if the listener was present and removed
     */
    public static boolean removeOnGrabListener(@NotNull BiConsumer<Player, ServerSubLevel> listener) {
        return ON_GRAB_LISTENERS.remove(listener);
    }

    /**
     * Removes a previously registered on-release listener.
     *
     * @param listener the listener instance to remove
     * @return {@code true} if the listener was present and removed
     */
    public static boolean removeOnReleaseListener(@NotNull BiConsumer<Player, ServerSubLevel> listener) {
        return ON_RELEASE_LISTENERS.remove(listener);
    }

    /**
     * Removes a previously registered before-assemble listener.
     *
     * @param listener the listener instance to remove
     * @return {@code true} if the listener was present and removed
     */
    public static boolean removeBeforeAssembleListener(@NotNull BeforeAssemble listener) {
        return BEFORE_ASSEMBLE_LISTENERS.remove(listener);
    }

    /**
     * Removes a previously registered on-assemble listener.
     *
     * @param listener the listener instance to remove
     * @return {@code true} if the listener was present and removed
     */
    public static boolean removeOnAssembleListener(@NotNull OnAssemble listener) {
        return ON_ASSEMBLE_LISTENERS.remove(listener);
    }

    /**
     * Removes a previously registered before-disassemble listener.
     *
     * @param listener the listener instance to remove
     * @return {@code true} if the listener was present and removed
     */
    public static boolean removeBeforeDisassembleListener(@NotNull BiPredicate<Player, ServerSubLevel> listener) {
        return BEFORE_DISASSEMBLE_LISTENERS.remove(listener);
    }

    /**
     * Removes a previously registered on-disassemble listener.
     *
     * @param listener the listener instance to remove
     * @return {@code true} if the listener was present and removed
     */
    public static boolean removeOnDisassembleListener(@NotNull BiConsumer<Player, ServerSubLevel> listener) {
        return ON_DISASSEMBLE_LISTENERS.remove(listener);
    }

    /**
     * Fires all registered before-grab listeners.
     * Exceptions thrown by individual listeners are logged and ignored so remaining listeners still run.
     *
     * @param player   the player attempting to grab
     * @param subLevel the target sub-level
     * @return {@code true} if all listeners allowed the grab, or {@code false} if any listener vetoed it
     */
    public static boolean fireBeforeGrab(@NotNull Player player, @NotNull ServerSubLevel subLevel) {
        for (BiPredicate<Player, ServerSubLevel> listener : BEFORE_GRAB_LISTENERS) {
            try {
                if (!listener.test(player, subLevel)) {
                    return false;
                }
            } catch (Throwable t) {
                Constants.LOG.error("[Barehanded] Exception in beforeGrab listener {}", listener.getClass().getName(), t);
            }
        }
        return true;
    }

    /**
     * Fires all registered on-grab listeners.
     * Exceptions thrown by individual listeners are logged and ignored so remaining listeners still run.
     *
     * @param player   the player who grabbed the sub-level
     * @param subLevel the grabbed sub-level
     */
    public static void fireOnGrab(@NotNull Player player, @NotNull ServerSubLevel subLevel) {
        for (BiConsumer<Player, ServerSubLevel> listener : ON_GRAB_LISTENERS) {
            try {
                listener.accept(player, subLevel);
            } catch (Throwable t) {
                Constants.LOG.error("[Barehanded] Exception in onGrab listener {}", listener.getClass().getName(), t);
            }
        }
    }

    /**
     * Fires all registered on-release listeners.
     * Exceptions thrown by individual listeners are logged and ignored so remaining listeners still run.
     *
     * @param player   the player who released the sub-level
     * @param subLevel the released sub-level
     */
    public static void fireOnRelease(@NotNull Player player, @NotNull ServerSubLevel subLevel) {
        for (BiConsumer<Player, ServerSubLevel> listener : ON_RELEASE_LISTENERS) {
            try {
                listener.accept(player, subLevel);
            } catch (Throwable t) {
                Constants.LOG.error("[Barehanded] Exception in onRelease listener {}", listener.getClass().getName(), t);
            }
        }
    }

    /**
     * Fires all registered before-assemble listeners.
     * Exceptions thrown by individual listeners are logged and ignored so remaining listeners still run.
     *
     * @param player    the player attempting the assembly
     * @param targetPos the origin block position of the assembly
     * @param blocks    the list of block positions selected for assembly
     * @return {@code true} if all listeners allowed the assembly, or {@code false} if any listener vetoed it
     */
    public static boolean fireBeforeAssemble(@NotNull Player player, @NotNull BlockPos targetPos, @NotNull List<BlockPos> blocks) {
        for (BeforeAssemble listener : BEFORE_ASSEMBLE_LISTENERS) {
            try {
                if (!listener.test(player, targetPos, blocks)) {
                    return false;
                }
            } catch (Throwable t) {
                Constants.LOG.error("[Barehanded] Exception in beforeAssemble listener {}", listener.getClass().getName(), t);
            }
        }
        return true;
    }

    /**
     * Fires all registered on-assemble listeners.
     * Exceptions thrown by individual listeners are logged and ignored so remaining listeners still run.
     *
     * @param player   the player who completed the assembly
     * @param subLevel the resulting sub-level
     * @param blocks   the list of block positions that were assembled
     */
    public static void fireOnAssemble(@NotNull Player player, @NotNull ServerSubLevel subLevel, @NotNull List<BlockPos> blocks) {
        for (OnAssemble listener : ON_ASSEMBLE_LISTENERS) {
            try {
                listener.accept(player, subLevel, blocks);
            } catch (Throwable t) {
                Constants.LOG.error("[Barehanded] Exception in onAssemble listener {}", listener.getClass().getName(), t);
            }
        }
    }

    /**
     * Fires all registered before-disassemble listeners.
     * Exceptions thrown by individual listeners are logged and ignored so remaining listeners still run.
     *
     * @param player   the player attempting to disassemble the sub-level
     * @param subLevel the target sub-level
     * @return {@code true} if all listeners allowed the disassembly, or {@code false} if any listener vetoed it
     */
    public static boolean fireBeforeDisassemble(@NotNull Player player, @NotNull ServerSubLevel subLevel) {
        for (BiPredicate<Player, ServerSubLevel> listener : BEFORE_DISASSEMBLE_LISTENERS) {
            try {
                if (!listener.test(player, subLevel)) {
                    return false;
                }
            } catch (Throwable t) {
                Constants.LOG.error("[Barehanded] Exception in beforeDisassemble listener {}", listener.getClass().getName(), t);
            }
        }
        return true;
    }

    /**
     * Fires all registered on-disassemble listeners.
     * Exceptions thrown by individual listeners are logged and ignored so remaining listeners still run.
     *
     * @param player   the player who disassembled the sub-level
     * @param subLevel the disassembled sub-level
     */
    public static void fireOnDisassemble(@NotNull Player player, @NotNull ServerSubLevel subLevel) {
        for (BiConsumer<Player, ServerSubLevel> listener : ON_DISASSEMBLE_LISTENERS) {
            try {
                listener.accept(player, subLevel);
            } catch (Throwable t) {
                Constants.LOG.error("[Barehanded] Exception in onDisassemble listener {}", listener.getClass().getName(), t);
            }
        }
    }
}
