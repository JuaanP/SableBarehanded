package dev.juaanp.barehanded.handler;

import dev.juaanp.barehanded.physics.GrabCollisionHandler;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.world.entity.Entity;

import java.util.ArrayDeque;
import java.util.Deque;

public class CollisionFilterHandler {

    private static final ThreadLocal<Deque<Entity>> PROCESSING_ENTITY_STACK = ThreadLocal.withInitial(ArrayDeque::new);

    public static void pushProcessingEntity(Entity entity) {
        PROCESSING_ENTITY_STACK.get().push(entity);
    }

    public static void popProcessingEntity() {
        Deque<Entity> stack = PROCESSING_ENTITY_STACK.get();
        if (!stack.isEmpty()) {
            stack.pop();
        }
        if (stack.isEmpty()) {
            PROCESSING_ENTITY_STACK.remove();
        }
    }

    public static boolean hasProcessingEntity() {
        return !PROCESSING_ENTITY_STACK.get().isEmpty();
    }

    public static void setProcessingEntity(Entity entity) {
        pushProcessingEntity(entity);
    }

    public static void clearProcessingEntity() {
        popProcessingEntity();
    }

    public static boolean shouldFilterSubLevel(SubLevel subLevel) {
        Entity entity = PROCESSING_ENTITY_STACK.get().peek();
        return entity != null && GrabCollisionHandler.shouldIgnoreEntityCollision(subLevel, entity);
    }
}