package dev.juaanp.barehanded.client;

import dev.juaanp.barehanded.client.handler.ClientInteractionHandler;
import dev.juaanp.barehanded.config.ClientConfig;
import dev.juaanp.barehanded.config.ServerConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

public class ClientHudRenderer {

    public static void renderOverlay(GuiGraphics graphics) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui) return;

        renderPlaceToggle(graphics, mc);

        if (ClientConfig.INSTANCE.hideGrabHud) return;
        if (!ClientGrabSession.isHoldingGrab || ClientGrabSession.isWaitingForGrabSync) return;
        if (mc.screen != null) return;

        int screenWidth = mc.getWindow().getGuiScaledWidth();
        int screenHeight = mc.getWindow().getGuiScaledHeight();

        int textY = screenHeight - 82;
        int hintY = textY - 16;

        if (!ServerConfig.INSTANCE.enableRotation) {
            renderHeldInteractHint(graphics, mc, screenWidth, textY);
            return;
        }

        String rotateKey = KeyBindings.ROTATE_KEY.getTranslatedKeyMessage().getString().toUpperCase();
        String pivotKey = KeyBindings.PIVOT_KEY.getTranslatedKeyMessage().getString().toUpperCase();
        boolean isRotating = KeyBindings.ROTATE_KEY.isDown();

        if (!isRotating) {
            Component hintComp = Component.translatable("hud.barehanded.hold_to_rotate", rotateKey);
            int width = mc.font.width(hintComp);
            graphics.drawString(mc.font, hintComp, (screenWidth - width) / 2, textY, 0xAAAAAA, true);
            int nextY = hintY;
            if (ServerConfig.INSTANCE.enableSnapRotation && ClientInputTracker.isSnapRotationActive()) {
                nextY = renderSnapHint(graphics, mc, screenWidth, nextY);
            }
            renderHeldInteractHint(graphics, mc, screenWidth, nextY);
            return;
        }

        boolean isKeyDown = KeyBindings.PIVOT_KEY.isDown();
        boolean isCenter = ClientConfig.INSTANCE.rotateAroundCenter ^ isKeyDown;

        Component pivotTarget = Component.translatable(isCenter ? "hud.barehanded.pivot.center_of_mass" : "hud.barehanded.pivot.grab_point");
        Component textComp = Component.translatable("hud.barehanded.rotation_pivot", pivotTarget);
        int color = isCenter ? 0x55FF55 : 0xFFAA00;

        int textWidth = mc.font.width(textComp);

        int boxLeft = (screenWidth - textWidth) / 2 - 10;
        int boxRight = (screenWidth + textWidth) / 2 + 10;
        int boxTop = textY - 4;
        int boxBottom = textY + mc.font.lineHeight + 4;

        graphics.fill(boxLeft, boxTop, boxRight, boxBottom, 0x88000000);
        graphics.drawString(mc.font, textComp, (screenWidth - textWidth) / 2, textY, color, true);

        Component targetComp = Component.translatable(isCenter ? "hud.barehanded.pivot.grab_point_short" : "hud.barehanded.pivot.center_mass_short");
        Component hintComp = Component.translatable(isKeyDown ? "hud.barehanded.hint.release" : "hud.barehanded.hint.hold", pivotKey, targetComp);

        int hintWidth = mc.font.width(hintComp);
        graphics.drawString(mc.font, hintComp, (screenWidth - hintWidth) / 2, hintY, 0xAAAAAA, true);
        int nextHintY = hintY - 12;
        if (ServerConfig.INSTANCE.enableSnapRotation) {
            nextHintY = renderSnapHint(graphics, mc, screenWidth, nextHintY);
        }
        renderHeldInteractHint(graphics, mc, screenWidth, nextHintY);
    }

    private static int renderSnapHint(GuiGraphics graphics, Minecraft mc, int screenWidth, int y) {
        String snapKey = KeyBindings.SNAP_TOGGLE_KEY.getTranslatedKeyMessage().getString().toUpperCase();
        float activeSnap = ClientInputTracker.getActiveSnapAngleDegrees();
        boolean isSnapping = activeSnap > 0.0F;
        Component snapComp = isSnapping
                ? Component.translatable("hud.barehanded.snap_active", Math.round(activeSnap), snapKey)
                : Component.translatable("hud.barehanded.hint.snap", snapKey);
        int snapWidth = mc.font.width(snapComp);
        int snapColor = isSnapping ? 0x55FFFF : 0xAAAAAA;
        graphics.drawString(mc.font, snapComp, (screenWidth - snapWidth) / 2, y, snapColor, true);
        return y - 12;
    }

    private static void renderHeldInteractHint(GuiGraphics graphics, Minecraft mc, int screenWidth, int y) {
        if (ClientInputTracker.suppressUseUntilRelease) return;
        if (!ClientInteractionHandler.canInteractWithHeldSubLevel(mc, mc.hitResult)) return;

        String useKey = mc.options.keyUse.getTranslatedKeyMessage().getString().toUpperCase();
        Component interactComp = Component.translatable("hud.barehanded.interact_held", useKey);
        int width = mc.font.width(interactComp);
        graphics.drawString(mc.font, interactComp, (screenWidth - width) / 2, y, 0xCCCCCC, true);
    }

    private static void renderPlaceToggle(GuiGraphics graphics, Minecraft mc) {
        if (!ClientInputTracker.isPlaceToggleActive()) return;
        if (ClientConfig.INSTANCE.hidePhysicsPlacementOverlay) return;

        Component textComp = Component.translatable("hud.barehanded.physics_placement");
        int width = mc.font.width(textComp);
        int screenWidth = mc.getWindow().getGuiScaledWidth();
        int x = screenWidth - width - 8;
        int y = 4;

        graphics.fill(x - 4, y - 2, x + width + 4, y + mc.font.lineHeight + 2, 0xAA000000);
        graphics.drawString(mc.font,
                textComp.copy().withStyle(ChatFormatting.AQUA),
                x, y, 0xFFFFFF, true);
    }
}
