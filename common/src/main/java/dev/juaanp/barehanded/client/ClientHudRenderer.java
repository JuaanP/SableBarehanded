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


int nextBadgeY = renderPlaceToggle(graphics, mc);
boolean isActivelyRotating = ClientGrabSession.isHoldingGrab
        && !ClientGrabSession.isWaitingForGrabSync
        && mc.screen == null
        && ServerConfig.INSTANCE.enableRotation
        && KeyBindings.ROTATE_KEY != null
        && ClientTickOrchestrator.isActionDown(KeyBindings.ROTATE_KEY);
if (!isActivelyRotating) {
    renderPivotToggleBadge(graphics, mc, nextBadgeY);
}
if (ClientGrabSession.isHoldingGrab && !ClientGrabSession.isWaitingForGrabSync) {
renderFirstGrabHint(mc);
renderDiegeticWeightCue(graphics, mc);
renderThrowChargeBar(graphics, mc);
}

if (!ClientGrabSession.isHoldingGrab || ClientGrabSession.isWaitingForGrabSync) return;
if (mc.screen != null) return;

int screenWidth = mc.getWindow().getGuiScaledWidth();
int screenHeight = mc.getWindow().getGuiScaledHeight();

int nextY = Math.max(TOP_MARGIN + PIVOT_BOX_PADDING_Y, screenHeight - BASE_BOTTOM_OFFSET);

if (ServerConfig.INSTANCE.enableRotation) {
    String rotateKey = getKeyLabel(KeyBindings.ROTATE_KEY);
    String pivotKey = getKeyLabel(KeyBindings.PIVOT_KEY);
    boolean isRotating = ClientTickOrchestrator.isActionDown(KeyBindings.ROTATE_KEY);

    if (!isRotating) {
        if (ClientConfig.INSTANCE.showRotateHint) {
            Component hintComp = Component.translatable("hud.barehanded.hold_to_rotate", rotateKey);
            drawCenteredHint(graphics, mc, hintComp, screenWidth, nextY, COLOR_HINT);
            nextY -= LINE_SPACING;
        }
        if (ClientConfig.INSTANCE.showSnapHint && ServerConfig.INSTANCE.enableSnapRotation && ClientInputTracker.isSnapRotationActive()) {
            nextY = renderSnapHint(graphics, mc, screenWidth, nextY);
        }
    } else {
        boolean isKeyDown = ClientTickOrchestrator.isActionDown(KeyBindings.PIVOT_KEY);
        boolean isCenter = ClientGrabSession.isEffectiveCenterPivot(isKeyDown);

        if (ClientConfig.INSTANCE.showRotationPivotBox) {
            Component pivotTarget = Component.translatable(isCenter ? "hud.barehanded.pivot.center_of_mass" : "hud.barehanded.pivot.grab_point");
            Component textComp = Component.translatable("hud.barehanded.rotation_pivot", pivotTarget);
            int color = isCenter ? COLOR_PIVOT_CENTER : COLOR_PIVOT_GRAB;

            int textWidth = mc.font.width(textComp);
            int textX = Math.max(2, (screenWidth - textWidth) / 2);

            int boxLeft = Math.max(0, textX - PIVOT_BOX_PADDING_X);
            int boxRight = Math.min(screenWidth, textX + textWidth + PIVOT_BOX_PADDING_X);
            int boxTop = Math.max(0, nextY - PIVOT_BOX_PADDING_Y);
            int boxBottom = Math.min(screenHeight, nextY + mc.font.lineHeight + PIVOT_BOX_PADDING_Y);

            graphics.fill(boxLeft, boxTop, boxRight, boxBottom, COLOR_BG_PIVOT);
            graphics.drawString(mc.font, textComp, textX, nextY, color, true);
            nextY = boxTop - LINE_SPACING;
        }

        if (ClientConfig.INSTANCE.showPivotHint) {
            Component targetComp = Component.translatable(isCenter ? "hud.barehanded.pivot.grab_point_short" : "hud.barehanded.pivot.center_mass_short");
            Component hintComp = ClientConfig.INSTANCE.toggleRotationPivot
                    ? Component.translatable("hud.barehanded.hint.toggle", pivotKey, targetComp)
                    : Component.translatable(isKeyDown ? "hud.barehanded.hint.release" : "hud.barehanded.hint.hold", pivotKey, targetComp);
            drawCenteredHint(graphics, mc, hintComp, screenWidth, nextY, COLOR_HINT);
            nextY -= LINE_SPACING;
        }
        if (ClientConfig.INSTANCE.showSnapHint && ServerConfig.INSTANCE.enableSnapRotation) {
            nextY = renderSnapHint(graphics, mc, screenWidth, nextY);
        }
    }
}

if (ClientConfig.INSTANCE.showDistanceHint) {
    nextY = renderDistanceHint(graphics, mc, screenWidth, nextY);
}
if (ClientConfig.INSTANCE.showDisassembleHint && ClientConfig.INSTANCE.enableClientDisassembly) {
    nextY = renderDisassembleHint(graphics, mc, screenWidth, nextY);
}
if (ClientConfig.INSTANCE.showInteractHint) {
    renderHeldInteractHint(graphics, mc, screenWidth, nextY);
}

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

private static int renderDistanceHint(GuiGraphics graphics, Minecraft mc, int screenWidth, int y) {
String pullKey = getKeyLabel(KeyBindings.PULL_KEY);
String pushKey = getKeyLabel(KeyBindings.PUSH_KEY);
Component distComp = Component.translatable("hud.barehanded.hint.distance", pullKey, pushKey);
drawCenteredHint(graphics, mc, distComp, screenWidth, y, COLOR_HINT);
return y - LINE_SPACING;
}

private static int renderDisassembleHint(GuiGraphics graphics, Minecraft mc, int screenWidth, int y) {
String disassembleKey = getKeyLabel(KeyBindings.DISASSEMBLE_KEY);
Component disComp = Component.translatable("hud.barehanded.hint.disassemble", disassembleKey);
drawCenteredHint(graphics, mc, disComp, screenWidth, y, COLOR_HINT);
return y - LINE_SPACING;
}

private static void renderHeldInteractHint(GuiGraphics graphics, Minecraft mc, int screenWidth, int y) {
if (ClientInputTracker.suppressUseUntilRelease) return;
if (!ClientInteractionHandler.canInteractWithHeldSubLevel(mc, mc.hitResult)) return;


String useKey = getKeyLabel(mc.options.keyUse);
Component interactComp = Component.translatable("hud.barehanded.interact_held", useKey);
drawCenteredHint(graphics, mc, interactComp, screenWidth, y, COLOR_INTERACT);

}

private static int renderPlaceToggle(GuiGraphics graphics, Minecraft mc) {
if (!ClientInputTracker.isPlaceToggleActive()) return TOP_MARGIN;
if (!ClientConfig.INSTANCE.showPhysicsPlacementOverlay) return TOP_MARGIN;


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

return boxBottom + BADGE_PADDING_Y + 2;
}

private static void renderPivotToggleBadge(GuiGraphics graphics, Minecraft mc, int y) {
if (!ClientInputTracker.isPivotToggleActive()) return;
if (!ServerConfig.INSTANCE.enableRotation) return;
if (!ClientConfig.INSTANCE.showRotationPivotBox) return;

boolean isCenter = ClientGrabSession.isEffectiveCenterPivot(false);
Component pivotTarget = Component.translatable(isCenter ? "hud.barehanded.pivot.center_of_mass" : "hud.barehanded.pivot.grab_point")
        .withStyle(isCenter ? ChatFormatting.GREEN : ChatFormatting.GOLD);
Component textComp = Component.translatable("hud.barehanded.rotation_pivot", pivotTarget);
int width = mc.font.width(textComp);
int screenWidth = mc.getWindow().getGuiScaledWidth();
int screenHeight = mc.getWindow().getGuiScaledHeight();
int x = Math.max(BADGE_PADDING_X, screenWidth - width - BADGE_RIGHT_MARGIN);

int boxLeft = Math.max(0, x - BADGE_PADDING_X);
int boxRight = Math.min(screenWidth, x + width + BADGE_PADDING_X);
int boxTop = Math.max(0, y - BADGE_PADDING_Y);
int boxBottom = Math.min(screenHeight, y + mc.font.lineHeight + BADGE_PADDING_Y);

graphics.fill(boxLeft, boxTop, boxRight, boxBottom, COLOR_BG_BADGE);
graphics.drawString(mc.font, textComp, x, y, 0xFFFFFFFF, true);
}
private static void drawCenteredHint(GuiGraphics graphics, Minecraft mc, Component text, int screenWidth, int y, int color) {
    if (y < TOP_MARGIN) return;
    int width = mc.font.width(text);
    int x = Math.max(2, (screenWidth - width) / 2);
    graphics.drawString(mc.font, text, x, y, color, true);
}

private static void renderFirstGrabHint(Minecraft mc) {
if (!ClientConfig.INSTANCE.showFirstGrabHint || ClientConfig.INSTANCE.hasSeenFirstGrabHint) return;
if (mc.player == null) return;
ClientConfig.INSTANCE.hasSeenFirstGrabHint = true;
ClientConfig.save();
String rotateKey = getKeyLabel(KeyBindings.ROTATE_KEY);
String snapKey = getKeyLabel(KeyBindings.SNAP_TOGGLE_KEY);
String disKey = getKeyLabel(KeyBindings.DISASSEMBLE_KEY);
String shoveKey = getKeyLabel(KeyBindings.SHOVE_KEY);
mc.player.displayClientMessage(
Component.translatable("hud.barehanded.first_grab_tip", rotateKey, snapKey, disKey, shoveKey),
false);
}

private static void renderDiegeticWeightCue(GuiGraphics graphics, Minecraft mc) {
if (!ClientConfig.INSTANCE.showDiegeticWeightCue || mc.player == null) return;
if (mc.player.isCreative() || mc.player.isSpectator()) return;
double ratio = ClientGrabSession.getEncumbranceRatio(mc.player);
double strain = ClientGrabSession.currentTetherStrain;
double load = Math.max(ratio, strain);
if (load < 0.15) return;



int cx = mc.getWindow().getGuiScaledWidth() / 2;
int cy = mc.getWindow().getGuiScaledHeight() / 2 + 12;
int barW = 18;
int barH = 2;
int left = cx - barW / 2;
int fillW = Math.max(1, (int) Math.round(barW * Math.min(1.0, load)));
int fillMain = load >= 0.85 ? 0xFFC94A4A : (load >= 0.55 ? 0xFFD99E4E : 0xFFDCDCDC);
int fillShade = load >= 0.85 ? 0xFF8F3131 : (load >= 0.55 ? 0xFF9C6D2F : 0xFF9E9E9E);
graphics.fill(left - 1, cy - 1, left + barW + 1, cy + barH + 1, 0xCC000000);
graphics.fill(left, cy, left + barW, cy + barH, 0xFF2B2B2B);
graphics.fill(left, cy, left + fillW, cy + 1, fillMain);
graphics.fill(left, cy + 1, left + fillW, cy + barH, fillShade);

}

private static void renderThrowChargeBar(GuiGraphics graphics, Minecraft mc) {
if (!ClientConfig.INSTANCE.showThrowChargeBar || !ClientGrabSession.isChargingThrow || mc.player == null) return;
float charge = net.minecraft.util.Mth.clamp(ClientGrabSession.throwChargeProgress, 0.0f, 1.0f);
int cx = mc.getWindow().getGuiScaledWidth() / 2;
int cy = mc.getWindow().getGuiScaledHeight() / 2 + 17;
int barW = 18;
int barH = 2;
int left = cx - barW / 2;
int fillW = Math.max(1, (int) Math.round(barW * charge));
int fillMain = charge >= 0.99f ? 0xFFE6C875 : 0xFFE6E6E6;
int fillShade = charge >= 0.99f ? 0xFFA88E46 : 0xFFA8A8A8;
graphics.fill(left - 1, cy - 1, left + barW + 1, cy + barH + 1, 0xCC000000);
graphics.fill(left, cy, left + barW, cy + barH, 0xFF2B2B2B);
graphics.fill(left, cy, left + fillW, cy + 1, fillMain);
graphics.fill(left, cy + 1, left + fillW, cy + barH, fillShade);
}

private static String getKeyLabel(KeyMapping mapping) {
    if (mapping == null) return "?";
    return mapping.getTranslatedKeyMessage().getString().toUpperCase(Locale.ROOT);
}

}