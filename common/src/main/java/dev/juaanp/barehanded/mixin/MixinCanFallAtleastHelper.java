package dev.juaanp.barehanded.mixin;

import dev.juaanp.barehanded.handler.CollisionFilterHandler;
import dev.ryanhcode.sable.mixinhelpers.CanFallAtleastHelper;
import dev.ryanhcode.sable.sublevel.SubLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;

@Mixin(value = CanFallAtleastHelper.class, remap = false)
public class MixinCanFallAtleastHelper {

@Redirect(
        method = "canFallAtleastWithSubLevels",
        at = @At(
                value = "INVOKE",
                target = "Ljava/lang/Iterable;iterator()Ljava/util/Iterator;",
                ordinal = 0
        )
)
private static Iterator<SubLevel> barehanded$filterSubLevels(Iterable<SubLevel> instance) {
    if (instance == null) {
        return Collections.emptyIterator();
    }
    if (!CollisionFilterHandler.hasProcessingEntity()) {
        return instance.iterator();
    }
    List<SubLevel> filtered = new ArrayList<>();
    for (SubLevel subLevel : instance) {
        if (subLevel != null && !CollisionFilterHandler.shouldFilterSubLevel(subLevel)) {
            filtered.add(subLevel);
        }
    }
    return filtered.iterator();
}

}
