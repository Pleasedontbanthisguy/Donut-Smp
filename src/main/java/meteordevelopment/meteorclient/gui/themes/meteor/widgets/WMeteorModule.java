/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.gui.themes.meteor.widgets;

import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.themes.meteor.MeteorGuiTheme;
import meteordevelopment.meteorclient.gui.themes.meteor.MeteorWidget;
import meteordevelopment.meteorclient.gui.utils.AlignmentX;
import meteordevelopment.meteorclient.gui.widgets.pressable.WPressable;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.render.color.Color;
import net.minecraft.util.Mth;
import net.minecraft.client.input.MouseButtonEvent;

import java.util.function.BooleanSupplier;

import static com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT;
import static com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT;
import static meteordevelopment.meteorclient.MeteorClient.mc;

public class WMeteorModule extends WPressable implements MeteorWidget {
    private static final String ELLIPSIS = "...";
    private static final double V3_MAX_ROW_WIDTH = 145;
    private final Module module;
    private final String title;
    private final Runnable openSetting;
    private final boolean workspace;
    private final ModuleRowMotion motion;
    private final Color top = new Color();
    private final Color bottom = new Color();
    private final Color detail = new Color();

    private double titleWidth;
    private double fittedForWidth = -1;
    private double fittedWidth;
    private String fittedTitle;
    private Runnable inlineAction;
    private BooleanSupplier inlineExpanded;
    private boolean inlinePress;
    private boolean inlineRelease;

    public WMeteorModule(Module module, String title) {
        this(module, title, null);
    }

    public WMeteorModule(Module module, String title, Runnable openSetting) {
        this(module, title, openSetting, false);
    }

    public static WMeteorModule workspace(Module module) {
        return new WMeteorModule(module, module.title, null, true);
    }

    public static WMeteorModule workspaceSetting(Module module, String title, Runnable openSetting) {
        return new WMeteorModule(module, title, openSetting, true);
    }

    public void setInlineAction(Runnable action, BooleanSupplier expanded) {
        inlineAction = action;
        inlineExpanded = expanded;
        tooltip = tooltip();
    }

    private boolean overInlineControl(double mouseX, double mouseY) {
        return inlineAction != null && v3Row() && containsVisiblePoint(mouseX, mouseY)
            && mouseX >= x + width - theme.scale(16);
    }

    @Override
    public boolean onMouseClicked(MouseButtonEvent click, boolean doubled) {
        boolean accepted = super.onMouseClicked(click, doubled);
        if (accepted && click.button() == MOUSE_BUTTON_LEFT) inlinePress = overInlineControl(click.x(), click.y());
        return accepted;
    }

    @Override
    public boolean onMouseReleased(MouseButtonEvent click) {
        if (click.button() != MOUSE_BUTTON_LEFT) return super.onMouseReleased(click);
        inlineRelease = inlinePress && overInlineControl(click.x(), click.y());
        try {
            return super.onMouseReleased(click);
        } finally {
            inlinePress = false;
            inlineRelease = false;
        }
    }

    private WMeteorModule(Module module, String title, Runnable openSetting, boolean workspace) {
        this.module = module;
        this.title = title;
        this.openSetting = openSetting;
        this.workspace = workspace;
        motion = new ModuleRowMotion(module.isActive());
        tooltip = tooltip();
    }

    @Override
    public double pad() {
        return theme.scale(1.5);
    }

    @Override
    protected void onCalculateSize() {
        titleWidth = theme.textWidth(title);
        // A layout pass can follow a change to font or scale even when actual row width stays the same.
        fittedForWidth = -1;
        boolean v3 = v3Row();
        width = workspace ? theme.scale(60) : v3
            ? Math.min(theme.scale(V3_MAX_ROW_WIDTH), theme.scale(24) + titleWidth)
            : 2 * pad() + titleWidth;
        height = theme.textHeight() + (workspace ? theme.scale(8) : 2 * pad());
    }

    @Override
    protected void onPressed(int button) {
        if (openSetting != null) openSetting.run();
        else if (button == MOUSE_BUTTON_LEFT && inlinePress) {
            if (inlineRelease) inlineAction.run();
        }
        else if (button == MOUSE_BUTTON_LEFT) module.toggle();
        else if (button == MOUSE_BUTTON_RIGHT) mc.gui.setScreen(theme.moduleScreen(module));
    }

    @Override
    protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
        MeteorGuiTheme theme = theme();
        // Scrolling can move a row under a stationary cursor without a mouse move event.
        boolean hovered = !theme.disableHoverColor && containsVisiblePoint(mouseX, mouseY);
        motion.update(delta, theme.moduleRowAnimations.get(), hovered, module.isActive(), pressed && hovered);
        drawSurface(renderer, theme);

        boolean v3 = v3Row();
        double start = workspace || v3 ? theme.scale(13) : pad();
        double end = workspace ? theme.scale(4) : v3 ? theme.scale(11) : pad();
        double available = Math.max(0, width - start - end);
        updateFittedLabel(available);
        double textX = x + start;
        if (v3) textX += (available - fittedWidth) / 2;
        if (!workspace && !v3) {
            AlignmentX alignment = theme.moduleAlignment.get();
            if (alignment == AlignmentX.Center) textX += (available - fittedWidth) / 2;
            else if (alignment == AlignmentX.Right) textX += available - fittedWidth;
        }
        renderer.text(fittedTitle, textX, y + (height - theme.textHeight()) / 2, theme.textColor.get(), false);
    }

    private void drawSurface(GuiRenderer renderer, MeteorGuiTheme theme) {
        double surfaceHeight = workspace ? height : Math.max(0, height - theme.scale(1));
        if (width <= 0 || surfaceHeight <= 0) return;
        double hover = motion.hover();
        double active = motion.active();
        double press = motion.press();

        if (v3Row()) {
            top.set(255, 255, 255, (int) Math.round(hover * 22 + press * 12));
            if (top.a > 0) renderer.quad(x, y, width, surfaceHeight, top);
            if (active > 0 && width >= theme.scale(12)) {
                Color accent = theme.v3AccentColor.get();
                // A quiet tint and rail make enabled rows easier to find without changing their hitboxes.
                detail.set(accent).a((int) Math.round(accent.a * active * 0.14));
                renderer.quad(x, y, width, surfaceHeight, detail);
                detail.set(accent).a((int) Math.round(accent.a * active));
                renderer.quad(x, y, Math.min(width, Math.max(1, theme.scale(1))), surfaceHeight, detail);
                mix(detail, accent, theme.textColor.get(), 0.5);
                detail.a((int) Math.round(accent.a * active));
                double s = Math.max(1, theme.scale(1)), left = x + theme.scale(3), middle = y + surfaceHeight / 2;
                // Pixel strokes use the GUI quad winding, which remains visible with face culling enabled.
                renderer.quad(left, middle, s, s, detail);
                renderer.quad(left + s, middle + s, 2 * s, s, detail);
                renderer.quad(left + 3 * s, middle, s, 2 * s, detail);
                renderer.quad(left + 4 * s, middle - s, s, s, detail);
                renderer.quad(left + 5 * s, middle - 2 * s, s, s, detail);
            }
            if (width >= theme.scale(20)) {
                detail.set(theme.textSecondaryColor.get());
                double s = Math.max(1, theme.scale(1)), right = x + width - theme.scale(6), middle = y + surfaceHeight / 2;
                renderer.quad(right - 2 * s, middle - s / 2, 4 * s, s, detail);
                if (inlineExpanded == null || !inlineExpanded.getAsBoolean()) {
                    renderer.quad(right - s / 2, middle - 2 * s, s, 4 * s, detail);
                }
            }
            return;
        }

        Color base = workspace ? theme.backgroundColor.get(false, false) : theme.moduleBackground.get();
        Color accent = theme.accentColor.get();
        mix(top, base, accent, active * 0.94);
        if (workspace) mix(top, top, theme.backgroundColor.get(false, true, true), hover * (1 - 0.7 * active));
        else shade(top, top, (int) Math.round(hover * 13));
        shade(top, top, -(int) Math.round(press * 14));

        // The gradient and one-pixel sheen add depth without moving the title or changing the hitbox.
        shade(bottom, top, -(int) Math.round(4 + active * 10 + hover * 4));
        renderer.quad(x, y, width, surfaceHeight, top, top, bottom, bottom);
        double rule = Math.min(surfaceHeight, Math.max(1, theme.scale(0.65)));
        int sheen = (int) Math.round(top.a * (0.10 * active + 0.09 * hover) * (1 - 0.5 * press));
        if (sheen > 0) {
            detail.set(theme.textColor.get()).a(sheen);
            renderer.quad(x, y, width, rule, detail);
        }

        if (workspace) {
            mix(detail, theme.textSecondaryColor.get(), theme.favoriteColor.get(), active);
            double size = theme.scale(4);
            if (width >= theme.scale(8) && height >= size) {
                renderer.quad(x + theme.scale(4), y + (height - size) / 2, size, size, detail);
            }
        } else if (active > 0 && width >= theme.scale(3)) {
            mix(detail, theme.textColor.get(), accent, 0.22);
            detail.a((int) Math.round(200 * active));
            double rail = Math.max(0, surfaceHeight - 2 * theme.scale(3)) * active;
            if (rail > 0) {
                renderer.quad(x + theme.scale(1), y + (surfaceHeight - rail) / 2, theme.scale(2), rail, detail);
            }
        }
    }

    private boolean v3Row() {
        return !workspace && openSetting == null && theme().usesV3Panels();
    }

    private void updateFittedLabel(double width) {
        if (width == fittedForWidth) return;
        fittedForWidth = width;
        fittedTitle = title;
        fittedWidth = titleWidth;
        if (titleWidth > width) {
            double suffixWidth = theme.textWidth(ELLIPSIS);
            if (suffixWidth > width) {
                fittedTitle = "";
                fittedWidth = 0;
            } else {
                int low = 0;
                int high = title.codePointCount(0, title.length());
                while (low < high) {
                    int middle = (low + high + 1) / 2;
                    int end = title.offsetByCodePoints(0, middle);
                    if (theme.textWidth(title, end, false) + suffixWidth <= width) low = middle;
                    else high = middle - 1;
                }
                fittedTitle = title.substring(0, title.offsetByCodePoints(0, low)) + ELLIPSIS;
                fittedWidth = theme.textWidth(fittedTitle);
            }
        }
    }

    private String tooltip() {
        if (openSetting != null) return "Open " + title;
        String description = workspace ? module.category.name + " · " + module.description : module.description;
        String controls = inlineAction == null ? "Left click: toggle · Right click: settings"
            : "Left click: toggle · +: quick settings\nRight click: all settings";
        return title + "\n" + description + "\n" + controls;
    }

    private static void mix(Color output, Color from, Color to, double amount) {
        output.set((int) Math.round(Mth.lerp(amount, from.r, to.r)), (int) Math.round(Mth.lerp(amount, from.g, to.g)),
            (int) Math.round(Mth.lerp(amount, from.b, to.b)), (int) Math.round(Mth.lerp(amount, from.a, to.a)));
    }

    private static void shade(Color output, Color source, int amount) {
        output.set(Math.clamp(source.r + amount, 0, 255), Math.clamp(source.g + amount, 0, 255),
            Math.clamp(source.b + amount, 0, 255), source.a);
    }
}
