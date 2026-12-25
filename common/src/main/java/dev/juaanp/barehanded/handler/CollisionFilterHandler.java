package dev.juaanp.barehanded.handler;

import dev.juaanp.barehanded.physics.GrabCollisionHandler;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.world.entity.Entity;

/**
 * Tracks the entity currently being processed for collisions on the active thread
 * so sub-level collision filters can ignore grabbed sub-levels safely across re-entrant calls.
 */
public class CollisionFilterHandler {

    private static final class EntityNode {
        final Entity entity;
        final EntityNode next;

        EntityNode(Entity entity, EntityNode next) {
            this.entity = entity;
            this.next = next;
        }
    }

    private static final ThreadLocal<EntityNode> PROCESSING_ENTITY_STACK = new ThreadLocal<>();

    /**
     * Pushes an entity onto the current thread collision-processing stack.
     */
    public static void pushProcessingEntity(Entity entity) {
        if (entity == null) {
            return;
        }
        PROCESSING_ENTITY_STACK.set(new EntityNode(entity, PROCESSING_ENTITY_STACK.get()));
    }

    /**
     * Pops the top entity from the current thread collision-processing stack,
     * removing the thread-local entry once empty to avoid leaking entity references.
     */
    public static void popProcessingEntity() {
        EntityNode top = PROCESSING_ENTITY_STACK.get();
        if (top == null) {
            return;
        }
        if (top.next == null) {
            PROCESSING_ENTITY_STACK.remove();
        } else {
            PROCESSING_ENTITY_STACK.set(top.next);
        }
    }

    /**
     * Clears all processing entities on the current thread.
     */
    public static void clearProcessingEntityStack() {
        PROCESSING_ENTITY_STACK.remove();
    }

    /**
     * Returns whether the current thread has an active entity on the collision stack.
     */
    public static boolean hasProcessingEntity() {
        return PROCESSING_ENTITY_STACK.get() != null;
    }

    /**
     * Alias for {@link #pushProcessingEntity(Entity)}.
     */
    public static void setProcessingEntity(Entity entity) {
        pushProcessingEntity(entity);
    }

    /**
     * Alias for {@link #popProcessingEntity()}.
     */
    public static void clearProcessingEntity() {
        popProcessingEntity();
    }

    /**
     * Returns true if collisions with the given sub-level should be ignored for the
     * entity currently on top of the thread processing stack.
     */
    public static boolean shouldFilterSubLevel(SubLevel subLevel) {
        if (subLevel == null) {
            return false;
        }
        EntityNode top = PROCESSING_ENTITY_STACK.get();
        return top != null && top.entity != null && GrabCollisionHandler.shouldIgnoreEntityCollision(subLevel, top.entity);
    }
}
