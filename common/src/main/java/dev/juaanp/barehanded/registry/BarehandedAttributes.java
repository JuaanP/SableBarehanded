package dev.juaanp.barehanded.registry;

import dev.juaanp.barehanded.Constants;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.entity.player.Player;

public final class BarehandedAttributes {
public static final ResourceLocation GRAB_STRENGTH_ID = ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "grab_strength");
public static final ResourceLocation GRAB_REACH_ID = ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "grab_reach");
public static final ResourceLocation MAX_DISASSEMBLE_BLOCKS_ID = ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "max_disassemble_blocks");



public static volatile Holder<Attribute> GRAB_STRENGTH;
public static volatile Holder<Attribute> GRAB_REACH;
public static volatile Holder<Attribute> MAX_DISASSEMBLE_BLOCKS;

private BarehandedAttributes() {}

public static Attribute createGrabStrengthAttribute() {
    return new RangedAttribute("attribute.barehanded.grab_strength", 1.0, 0.0, 1024.0).setSyncable(true);
}

public static Attribute createGrabReachAttribute() {
    return new RangedAttribute("attribute.barehanded.grab_reach", 0.0, -8.0, 64.0).setSyncable(true);
}

public static Attribute createMaxDisassembleBlocksAttribute() {
    return new RangedAttribute("attribute.barehanded.max_disassemble_blocks", 0.0, 0.0, 512.0).setSyncable(true);
}

public static double getGrabStrengthMultiplier(Player player) {
    if (player == null || GRAB_STRENGTH == null) return 1.0;
    AttributeInstance inst = player.getAttribute(GRAB_STRENGTH);
    if (inst == null) return 1.0;
    double val = inst.getValue();
    return Double.isFinite(val) && val >= 0.0 ? val : 1.0;
}

public static double getGrabReachBonus(Player player) {
    if (player == null || GRAB_REACH == null) return 0.0;
    AttributeInstance inst = player.getAttribute(GRAB_REACH);
    if (inst == null) return 0.0;
    double val = inst.getValue();
    return Double.isFinite(val) ? val : 0.0;
}

public static int getExtraDisassembleBlocks(Player player) {
    if (player == null || MAX_DISASSEMBLE_BLOCKS == null) return 0;
    AttributeInstance inst = player.getAttribute(MAX_DISASSEMBLE_BLOCKS);
    if (inst == null) return 0;
    double val = inst.getValue();
    return Double.isFinite(val) && val > 0.0 ? (int) Math.floor(val) : 0;
}

}