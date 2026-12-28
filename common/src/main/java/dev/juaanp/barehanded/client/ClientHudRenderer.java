package dev.juaanp.barehanded.client;

import dev.juaanp.barehanded.client.handler.ClientInteractionHandler;
import dev.juaanp.barehanded.config.ClientConfig;
import dev.juaanp.barehanded.config.ServerConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.Locale;

public class ClientHudRenderer {


private static final int BASE_BOTTOM_OFFSET = 82;

private static final int LINE_SPACING = 12;
private static final int TOP_MARGIN = 4;
private static final int PIVOT_BOX_PADDING_X = 10;
private static final int PIVOT_BOX_PADDING_Y = 4;
private static final int BADGE_PADDING_X = 4;
private static final int BADGE_PADDING_Y = 2;
private static final int BADGE_RIGHT_MARGIN = 8;

private static final int COLOR_PIVOT_CENTER = 0xFF55FF55;
private static final int COLOR_PIVOT_GRAB = 0xFFFFAA00;
private static final int COLOR_SNAP_ACTIVE = 0xFF55FFFF;
private static final int COLOR_HINT = 0xFFAAAAAA;
private static final int COLOR_INTERACT = 0xFFCCCCCC;
private static final int COLOR_BG_PIVOT = 0x88000000;
private static final int COLOR_BG_BADGE = 0xAA000000;

public static void renderOverlay(GuiGraphics graphics) {
if (graphics == null) return;
if (ClientConfig.INSTANCE.immersiveMode) return;
Minecraft mc = Minecraft.getInstance();
if (mc == null || mc.player == null || mc.options == null || mc.options.hideGui) return;
if (mc.font == null || mc.getWindow() == null) return;
renderPlaceToggle(graphics, mc);
    if (ClientConfig.INSTANCE.hideGrabHud) return;
    if (!ClientGrabSession.isHoldingGrab || ClientGrabSession.isWaitingForGrabSync) return;
    if (mc.screen != null) return;

    int screenWidth = mc.getWindow().getGuiScaledWidth();
    int screenHeight = mc.getWindow().getGuiScaledHeight();

    int textY = Math.max(TOP_MARGIN + PIVOT_BOX_PADDING_Y, screenHeight - BASE_BOTTOM_OFFSET);

    if (!ServerConfig.INSTANCE.enableRotation) {
        renderHeldInteractHint(graphics, mc, screenWidth, textY);
        return;
    }

    String rotateKey = getKeyLabel(KeyBindings.ROTATE_KEY);
    String pivotKey = getKeyLabel(KeyBindings.PIVOT_KEY);
    boolean isRotating = KeyBindings.ROTATE_KEY != null && KeyBindings.ROTATE_KEY.isDown();

    if (!isRotating) {
        Component hintComp = Component.translatable("hud.barehanded.hold_to_rotate", rotateKey);
        drawCenteredHint(graphics, mc, hintComp, screenWidth, textY, COLOR_HINT);
        int nextY = textY - LINE_SPACING;
        if (ServerConfig.INSTANCE.enableSnapRotation && ClientInputTracker.isSnapRotationActive()) {
            nextY = renderSnapHint(graphics, mc, screenWidth, nextY);
        }
        renderHeldInteractHint(graphics, mc, screenWidth, nextY);
        return;
    }

    boolean isKeyDown = KeyBindings.PIVOT_KEY != null && KeyBindings.PIVOT_KEY.isDown();
    boolean isCenter = ClientConfig.INSTANCE.rotateAroundCenter ^ isKeyDown;

    Component pivotTarget = Component.translatable(isCenter ? "hud.barehanded.pivot.center_of_mass" : "hud.barehanded.pivot.grab_point");
    Component textComp = Component.translatable("hud.barehanded.rotation_pivot", pivotTarget);
    int color = isCenter ? COLOR_PIVOT_CENTER : COLOR_PIVOT_GRAB;

    int textWidth = mc.font.width(textComp);
    int textX = Math.max(2, (screenWidth - textWidth) / 2);

    int boxLeft = Math.max(0, textX - PIVOT_BOX_PADDING_X);
    int boxRight = Math.min(screenWidth, textX + textWidth + PIVOT_BOX_PADDING_X);
    int boxTop = Math.max(0, textY - PIVOT_BOX_PADDING_Y);
    int boxBottom = Math.min(screenHeight, textY + mc.font.lineHeight + PIVOT_BOX_PADDING_Y);

    graphics.fill(boxLeft, boxTop, boxRight, boxBottom, COLOR_BG_PIVOT);
    graphics.drawString(mc.font, textComp, textX, textY, color, true);

    Component targetComp = Component.translatable(isCenter ? "hud.barehanded.pivot.grab_point_short" : "hud.barehanded.pivot.center_mass_short");
    Component hintComp = Component.translatable(isKeyDown ? "hud.barehanded.hint.release" : "hud.barehanded.hint.hold", pivotKey, targetComp);

    int hintY = boxTop - LINE_SPACING;
    drawCenteredHint(graphics, mc, hintComp, screenWidth, hintY, COLOR_HINT);
    int nextHintY = hintY - LINE_SPACING;
    if (ServerConfig.INSTANCE.enableSnapRotation) {
        nextHintY = renderSnapHint(graphics, mc, screenWidth, nextHintY);
    }
    renderHeldInteractHint(graphics, mc, screenWidth, nextHintY);
}

private static int renderSnapHint(GuiGraphics graphics, Minecraft mc, int screenWidth, int y) {
    String snapKey = getKeyLabel(KeyBindings.SNAP_TOGGLE_KEY);
    float activeSnap = ClientInputTracker.getActiveSnapAngleDegrees();
    boolean isSnapping = Float.isFinite(activeSnap) && activeSnap > 0.0F;
    Component snapComp = isSnapping
            ? Component.translatable("hud.barehanded.snap_active", Math.round(activeSnap), snapKey)
            : Component.translatable("hud.barehanded.hint.snap", snapKey);
    int snapColor = isSnapping ? COLOR_SNAP_ACTIVE : COLOR_HINT;
    drawCenteredHint(graphics, mc, snapComp, screenWidth, y, snapColor);
    return y - LINE_SPACING;
}

private static void renderHeldInteractHint(GuiGraphics graphics, Minecraft mc, int screenWidth, int y) {
    if (ClientInputTracker.suppressUseUntilRelease) return;
    if (!ClientInteractionHandler.canInteractWithHeldSubLevel(mc, mc.hitResult)) return;

    String useKey = getKeyLabel(mc.options.keyUse);
    Component interactComp = Component.translatable("hud.barehanded.interact_held", useKey);
    drawCenteredHint(graphics, mc, interactComp, screenWidth, y, COLOR_INTERACT);
}

private static void renderPlaceToggle(GuiGraphics graphics, Minecraft mc) {
    if (!ClientInputTracker.isPlaceToggleActive()) return;
    if (ClientConfig.INSTANCE.hidePhysicsPlacementOverlay) return;

    Component textComp = Component.translatable("hud.barehanded.physics_placement");
    int width = mc.font.width(textComp);
    int screenWidth = mc.getWindow().getGuiScaledWidth();
    int screenHeight = mc.getWindow().getGuiScaledHeight();
    int x = Math.max(BADGE_PADDING_X, screenWidth - width - BADGE_RIGHT_MARGIN);
    int y = TOP_MARGIN;

    int boxLeft = Math.max(0, x - BADGE_PADDING_X);
    int boxRight = Math.min(screenWidth, x + width + BADGE_PADDING_X);
    int boxTop = Math.max(0, y - BADGE_PADDING_Y);
    int boxBottom = Math.min(screenHeight, y + mc.font.lineHeight + BADGE_PADDING_Y);

    graphics.fill(boxLeft, boxTop, boxRight, boxBottom, COLOR_BG_BADGE);
    graphics.drawString(mc.font,
            textComp.copy().withStyle(ChatFormatting.AQUA),
            x, y, 0xFFFFFFFF, true);
}

private static void drawCenteredHint(GuiGraphics graphics, Minecraft mc, Component text, int screenWidth, int y, int color) {
    if (y < TOP_MARGIN) return;
    int width = mc.font.width(text);
    int x = Math.max(2, (screenWidth - width) / 2);
    graphics.drawString(mc.font, text, x, y, color, true);
}

private static String getKeyLabel(KeyMapping mapping) {
    if (mapping == null) return "?";
    return mapping.getTranslatedKeyMessage().getString().toUpperCase(Locale.ROOT);
}

}