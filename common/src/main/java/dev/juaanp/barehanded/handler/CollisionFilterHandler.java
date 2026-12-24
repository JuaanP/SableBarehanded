package dev.juaanp.barehanded.handler;

import dev.juaanp.barehanded.physics.GrabCollisionHandler;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.world.entity.Entity;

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

public static void pushProcessingEntity(Entity entity) {
    if (entity == null) {
        return;
    }
    PROCESSING_ENTITY_STACK.set(new EntityNode(entity, PROCESSING_ENTITY_STACK.get()));
}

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

public static boolean hasProcessingEntity() {
    return PROCESSING_ENTITY_STACK.get() != null;
}

public static void setProcessingEntity(Entity entity) {
    pushProcessingEntity(entity);
}

public static void clearProcessingEntity() {
    popProcessingEntity();
}

public static boolean shouldFilterSubLevel(SubLevel subLevel) {
    if (subLevel == null) {
        return false;
    }
    EntityNode top = PROCESSING_ENTITY_STACK.get();
    return top != null && top.entity != null && GrabCollisionHandler.shouldIgnoreEntityCollision(subLevel, top.entity);
}

}