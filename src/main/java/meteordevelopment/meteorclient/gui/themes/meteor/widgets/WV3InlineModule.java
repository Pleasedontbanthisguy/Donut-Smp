/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.gui.themes.meteor.widgets;

import meteordevelopment.meteorclient.gui.widgets.WLabel;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.screens.settings.ColorSettingScreen;
import meteordevelopment.meteorclient.gui.themes.meteor.MeteorWidget;
import meteordevelopment.meteorclient.gui.widgets.containers.WHorizontalList;
import meteordevelopment.meteorclient.gui.widgets.containers.WVerticalList;
import meteordevelopment.meteorclient.gui.widgets.input.WSlider;
import meteordevelopment.meteorclient.gui.widgets.pressable.WCheckbox;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.ColorSetting;
import meteordevelopment.meteorclient.settings.DoubleSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.render.color.Color;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import net.minecraft.client.input.MouseButtonEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import static meteordevelopment.meteorclient.MeteorClient.mc;
import static com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT;

/** Compact controls for common settings; the full module screen remains available. */
public final class WV3InlineModule extends WVerticalList {
    private static final int MAX_CONTROLS = 8;
    private final Module module;
    private boolean expanded;
    private boolean rebuildPending;
    private int page;
    private record QuickControl(Setting<?> first, Setting<?> second) {}
    private record ControlValue(Object first, Object second) {}
    private List<QuickControl> displayed = List.of();
    private List<Object> values = List.of();

    public WV3InlineModule(Module module) {
        this.module = module;
        spacing = 0;
    }

    @Override
    public void init() {
        rebuild();
    }

    public void refreshIfNeeded() {
        if (isFocused()) return;
        if (rebuildPending) {
            rebuild();
            return;
        }
        if (!expanded) return;
        List<QuickControl> current = quickSettings();
        if (!current.equals(displayed)) {
            rebuild();
            return;
        }
        for (int i = 0; i < current.size(); i++) {
            if (!Objects.equals(snapshot(current.get(i)), values.get(i))) {
                rebuild();
                return;
            }
        }
    }

    private void rebuild() {
        rebuildPending = false;
        clear();
        WMeteorModule row = (WMeteorModule) theme.module(module);
        row.setInlineAction(() -> {
            expanded = !expanded;
            rebuildPending = true;
        }, () -> expanded);
        add(row).expandX();
        if (!expanded) {
            displayed = List.of();
            values = List.of();
            return;
        }

        displayed = quickSettings();
        values = displayed.stream().map(WV3InlineModule::snapshot).toList();
        int pages = Math.max(1, (displayed.size() + MAX_CONTROLS - 1) / MAX_CONTROLS);
        page = Math.min(page, pages - 1);
        WVerticalList controls = add(theme.verticalList()).expandX().padHorizontal(4).widget();
        controls.spacing = 1;
        for (QuickControl control : displayed.subList(page * MAX_CONTROLS, Math.min(displayed.size(), (page + 1) * MAX_CONTROLS))) {
            Setting<?> setting = control.first();
            if (control.second() != null) {
                addRange(controls, setting, control.second());
                continue;
            }
            if (setting instanceof BoolSetting bool) addBoolean(controls, bool);
            else if (setting instanceof IntSetting integer) addInteger(controls, integer);
            else if (setting instanceof DoubleSetting decimal) addDecimal(controls, decimal);
            else if (setting instanceof ColorSetting color) addColor(controls, color);
        }
        if (pages > 1) {
            WHorizontalList navigation = controls.add(theme.horizontalList()).expandX().widget();
            var previous = navigation.add(theme.button("<")).widget();
            previous.action = () -> { page = Math.max(0, page - 1); rebuildPending = true; };
            navigation.add(theme.label((page + 1) + "/" + pages)).expandCellX().center();
            var next = navigation.add(theme.button(">")).widget();
            next.action = () -> { page = Math.min(pages - 1, page + 1); rebuildPending = true; };
        }
        var more = controls.add(theme.button("All settings...")).expandX().widget();
        more.tooltip = "Open all settings and module tools.";
        more.action = () -> mc.gui.setScreen(theme.moduleScreen(module));
    }

    private List<QuickControl> quickSettings() {
        List<QuickControl> result = new ArrayList<>(MAX_CONTROLS);
        for (var group : module.settings) {
            List<Setting<?>> visible = new ArrayList<>();
            for (Setting<?> setting : group) {
                if (setting.isVisible() && supported(setting)) visible.add(setting);
            }
            for (int i = 0; i < visible.size(); i++) {
                Setting<?> first = visible.get(i);
                if (i + 1 < visible.size() && isRange(first, visible.get(i + 1))) {
                    result.add(new QuickControl(first, visible.get(++i)));
                } else {
                    result.add(new QuickControl(first, null));
                }
            }
        }
        return result;
    }

    private boolean isRange(Setting<?> first, Setting<?> second) {
        // These pairs are explicitly documented as ranges by TriggerBot's consumers.
        if (!module.name.equals("triggerbot")) return false;
        boolean known = (first.name.equals("extra-delay-min") && second.name.equals("extra-delay-max"))
            || (first.name.equals("mouse-over-delay-min") && second.name.equals("mouse-over-delay-max"));
        if (!known) return false;
        if (first instanceof IntSetting a && second instanceof IntSetting b) {
            return a.get() >= a.sliderMin && a.get() <= b.get() && b.get() <= b.sliderMax
                && a.min == b.min && a.max == b.max && a.sliderMin == b.sliderMin && a.sliderMax == b.sliderMax;
        }
        if (first instanceof DoubleSetting a && second instanceof DoubleSetting b) {
            return a.get() >= a.sliderMin && a.get() <= b.get() && b.get() <= b.sliderMax
                && a.min == b.min && a.max == b.max && a.sliderMin == b.sliderMin && a.sliderMax == b.sliderMax
                && a.onSliderRelease == b.onSliderRelease && a.decimalPlaces == b.decimalPlaces;
        }
        return false;
    }

    private static boolean supported(Setting<?> setting) {
        if (setting instanceof BoolSetting) return true;
        if (setting instanceof ColorSetting) return true;
        if (setting instanceof IntSetting s) return !s.noSlider && Math.max(s.min, s.sliderMin) < Math.min(s.max, s.sliderMax);
        if (setting instanceof DoubleSetting s) {
            double min = Math.max(s.min, s.sliderMin), max = Math.min(s.max, s.sliderMax);
            return !s.noSlider && Double.isFinite(min) && Double.isFinite(max) && Double.isFinite(max - min) && min < max;
        }
        return false;
    }

    private static Object snapshot(Setting<?> setting) {
        if (setting.get() instanceof SettingColor color) {
            // Rainbow colors change every frame; only rebuild if that mode changes.
            return color.rainbow ? Boolean.TRUE : new SettingColor(color);
        }
        return setting.get();
    }

    private static Object snapshot(QuickControl control) {
        return new ControlValue(snapshot(control.first()), control.second() == null ? null : snapshot(control.second()));
    }

    private void addRange(WVerticalList controls, Setting<?> minimum, Setting<?> maximum) {
        WLabel label = controls.add(theme.label(rangeLabel(minimum, maximum))).widget();
        label.tooltip = minimum.description + " " + maximum.description;
        QuickRange range = controls.add(new QuickRange(minimum, maximum, () -> label.set(rangeLabel(minimum, maximum))))
            .minWidth(90).expandX().widget();
        range.tooltip = "Drag either end to change the corresponding value.";
    }

    private String rangeLabel(Setting<?> minimum, Setting<?> maximum) {
        String values = minimum.get() + " - " + maximum.get();
        return numericLabel(minimum.title.replaceFirst(" Min$", ""), values);
    }

    private void addColor(WVerticalList controls, ColorSetting setting) {
        WHorizontalList line = controls.add(theme.horizontalList()).expandX().widget();
        line.spacing = 2;
        line.add(theme.label(fit(setting.title, 75))).expandCellX().widget().tooltip = setting.description;
        var edit = line.add(theme.button("Edit")).widget();
        edit.tooltip = "Edit brightness, transparency and rainbow mode.";
        edit.action = () -> mc.gui.setScreen(new ColorSettingScreen(theme, setting));
        if (setting.get().rainbow) {
            controls.add(theme.label("Rainbow active")).widget().tooltip = "Open Edit to change rainbow mode.";
        } else {
            QuickHueSlider slider = controls.add(new QuickHueSlider(setting)).minWidth(90).expandX().widget();
            slider.tooltip = "Choose a hue. Open Edit for brightness and transparency.";
        }
    }

    private void addBoolean(WVerticalList controls, BoolSetting setting) {
        WHorizontalList line = controls.add(theme.horizontalList()).expandX().widget();
        line.spacing = 2;
        WCheckbox box = line.add(new QuickCheckbox(setting.get())).widget();
        box.tooltip = setting.description;
        box.action = () -> {
            if (!setting.set(box.checked)) box.checked = setting.get();
        };
        line.add(theme.label(fit(setting.title, 95))).centerY().widget().tooltip = setting.title + ": " + setting.description;
    }

    private void addInteger(WVerticalList controls, IntSetting setting) {
        WLabel label = controls.add(theme.label(numericLabel(setting.title, setting.get().toString()))).widget();
        label.tooltip = setting.title + ": " + setting.description;
        WSlider slider = controls.add(new QuickSlider(setting.get(), Math.max(setting.min, setting.sliderMin), Math.min(setting.max, setting.sliderMax))).minWidth(90).expandX().widget();
        slider.action = () -> {
            int value = (int) Math.round(slider.get());
            if (!setting.set(value)) slider.set(setting.get());
            label.set(numericLabel(setting.title, setting.get().toString()));
        };
    }

    private void addDecimal(WVerticalList controls, DoubleSetting setting) {
        WLabel label = controls.add(theme.label(numericLabel(setting.title, format(setting.get(), setting.decimalPlaces)))).widget();
        label.tooltip = setting.title + ": " + setting.description;
        WSlider slider = controls.add(new QuickSlider(setting.get(), Math.max(setting.min, setting.sliderMin), Math.min(setting.max, setting.sliderMax))).minWidth(90).expandX().widget();
        Runnable apply = () -> {
            double factor = Math.pow(10, Math.clamp(setting.decimalPlaces, 0, 6));
            double scaled = slider.get() * factor;
            double value = Double.isFinite(scaled) && Math.abs(scaled) < Long.MAX_VALUE ? Math.round(scaled) / factor : slider.get();
            if (!setting.set(value)) slider.set(setting.get());
            label.set(numericLabel(setting.title, format(setting.get(), setting.decimalPlaces)));
        };
        if (setting.onSliderRelease) slider.actionOnRelease = apply;
        else slider.action = apply;
    }

    private String fit(String text, double maxWidth) {
        double limit = theme.scale(maxWidth);
        if (theme.textWidth(text) <= limit) return text;
        int end = text.length();
        while (end > 0 && theme.textWidth(text.substring(0, end) + "...") > limit) end = text.offsetByCodePoints(end, -1);
        return end == 0 ? "" : text.substring(0, end) + "...";
    }

    private String numericLabel(String title, String value) {
        String suffix = " " + value;
        double titleWidth = Math.max(0, 120 - theme.textWidth(suffix) / theme.scale(1));
        return fit(title, titleWidth) + suffix;
    }

    private static String format(double value, int places) {
        return String.format(java.util.Locale.ROOT, "%." + Math.clamp(places, 0, 6) + "f", value);
    }

    private static final class QuickCheckbox extends WCheckbox implements MeteorWidget {
        private final Color outline = new Color(65, 72, 70, 220);
        private final Color background = new Color(0, 0, 0, 170);

        private QuickCheckbox(boolean checked) { super(checked); }

        @Override
        protected void onCalculateSize() {
            width = height = theme.scale(12);
        }

        @Override
        protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
            double s = theme.scale(1);
            renderer.quad(x, y, width, height, outline);
            renderer.quad(x + s, y + s, Math.max(0, width - 2 * s), Math.max(0, height - 2 * s), background);
            if (!checked) return;
            Color accent = theme().v3AccentColor.get();
            double left = x + theme.scale(2), mid = y + height / 2;
            renderer.quad(left, mid, s, s, accent);
            renderer.quad(left + s, mid + s, 2 * s, s, accent);
            renderer.quad(left + 3 * s, mid, s, 2 * s, accent);
            renderer.quad(left + 4 * s, mid - s, s, s, accent);
            renderer.quad(left + 5 * s, mid - 2 * s, s, s, accent);
        }
    }

    private static final class QuickSlider extends WSlider implements MeteorWidget {
        private final Color track = new Color(0, 0, 0, 190);

        private QuickSlider(double value, double min, double max) { super(value, min, max); }

        @Override
        protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
            double barHeight = Math.min(height, theme.scale(6));
            double top = y + (height - barHeight) / 2;
            double fill = Math.clamp(handleSize() / 2 + valueWidth(), 0, width);
            renderer.quad(x, top, width, barHeight, track);
            if (fill > 0) renderer.quad(x, top, fill, barHeight, theme().v3AccentColor.get());
        }
    }

    private static final class QuickRange extends WWidget implements MeteorWidget {
        private static final Color TRACK = new Color(0, 0, 0, 190);
        private static final Color HANDLE = new Color(255, 255, 255);
        private final Setting<?> lower, upper;
        private final Runnable changed;
        private final double min, max;
        private final boolean releaseOnly;
        private double low, high;
        private double valueAtDragStart;
        private int dragging = -1;

        private QuickRange(Setting<?> lower, Setting<?> upper, Runnable changed) {
            this.lower = lower;
            this.upper = upper;
            this.changed = changed;
            low = ((Number) lower.get()).doubleValue();
            high = ((Number) upper.get()).doubleValue();
            if (lower instanceof IntSetting setting) {
                min = setting.sliderMin;
                max = setting.sliderMax;
                releaseOnly = false;
            } else {
                DoubleSetting setting = (DoubleSetting) lower;
                min = setting.sliderMin;
                max = setting.sliderMax;
                releaseOnly = setting.onSliderRelease;
            }
        }

        @Override
        protected void onCalculateSize() {
            width = theme.scale(90);
            height = theme.textHeight();
        }

        private double position(double value) {
            return x + (value - min) / (max - min) * width;
        }

        private void moveHandle(double mouseX) {
            double value = min + Math.clamp((mouseX - x) / Math.max(1, width), 0, 1) * (max - min);
            if (lower instanceof IntSetting) value = Math.round(value);
            else {
                double factor = Math.pow(10, Math.clamp(((DoubleSetting) lower).decimalPlaces, 0, 6));
                if (Double.isFinite(value * factor) && Math.abs(value * factor) < Long.MAX_VALUE) value = Math.round(value * factor) / factor;
            }
            if (dragging == 0) low = Math.clamp(value, min, high);
            else high = Math.clamp(value, low, max);
            if (!releaseOnly) apply();
        }

        private void apply() {
            if (dragging == 0) {
                if (lower instanceof IntSetting setting) setting.set((int) low);
                else ((DoubleSetting) lower).set(low);
            } else {
                if (upper instanceof IntSetting setting) setting.set((int) high);
                else ((DoubleSetting) upper).set(high);
            }
            low = ((Number) lower.get()).doubleValue();
            high = ((Number) upper.get()).doubleValue();
            changed.run();
        }

        @Override
        public boolean onMouseClicked(MouseButtonEvent click, boolean doubled) {
            if (doubled || click.button() != MOUSE_BUTTON_LEFT || !mouseOver) return false;
            double left = position(low), right = position(high);
            if (left == right) dragging = click.x() < left ? 0 : 1;
            else dragging = Math.abs(click.x() - left) <= Math.abs(click.x() - right) ? 0 : 1;
            valueAtDragStart = dragging == 0 ? low : high;
            setFocused(true);
            moveHandle(click.x());
            return true;
        }

        @Override
        public void onMouseMoved(double mouseX, double mouseY, double lastMouseX, double lastMouseY) {
            if (dragging != -1) moveHandle(mouseX);
        }

        @Override
        public boolean onMouseReleased(MouseButtonEvent click) {
            if (dragging == -1 || click.button() != MOUSE_BUTTON_LEFT) return false;
            if (releaseOnly && (dragging == 0 ? low : high) != valueAtDragStart) apply();
            dragging = -1;
            setFocused(false);
            return true;
        }

        @Override
        protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
            double barHeight = Math.min(height, theme.scale(6));
            double top = y + (height - barHeight) / 2;
            double left = position(low), right = position(high);
            renderer.quad(x, top, width, barHeight, TRACK);
            renderer.quad(left, top, Math.max(0, right - left), barHeight, theme().v3AccentColor.get());
            double handleWidth = theme.scale(2);
            renderer.quad(Math.clamp(left - handleWidth / 2, x, x + width - handleWidth), top, handleWidth, barHeight, HANDLE);
            renderer.quad(Math.clamp(right - handleWidth / 2, x, x + width - handleWidth), top, handleWidth, barHeight, HANDLE);
        }
    }

    private static final class QuickHueSlider extends WSlider implements MeteorWidget {
        private static final Color[] HUES = {
            new Color(255, 0, 0), new Color(255, 255, 0), new Color(0, 255, 0),
            new Color(0, 255, 255), new Color(0, 0, 255), new Color(255, 0, 255), new Color(255, 0, 0)
        };
        private static final Color MARKER = new Color(255, 255, 255);

        private QuickHueSlider(ColorSetting setting) {
            super(hue(setting.get()), 0, 1);
            action = () -> {
                SettingColor color = setting.get();
                if (color.rainbow) return;
                float[] hsb = java.awt.Color.RGBtoHSB(color.r, color.g, color.b, null);
                // Black and gray have no visible hue, so make a selection visible.
                float saturation = hsb[1] == 0 ? 1 : hsb[1];
                float brightness = hsb[2] == 0 ? 1 : hsb[2];
                int rgb = java.awt.Color.HSBtoRGB((float) get(), saturation, brightness);
                color.set((rgb >>> 16) & 255, (rgb >>> 8) & 255, rgb & 255, color.a);
                setting.onChanged();
            };
        }

        private static double hue(SettingColor color) {
            return java.awt.Color.RGBtoHSB(color.r, color.g, color.b, null)[0];
        }

        @Override
        protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
            double barHeight = Math.min(height, theme.scale(8));
            double top = y + (height - barHeight) / 2;
            double section = width / (HUES.length - 1);
            for (int i = 0; i < HUES.length - 1; i++) {
                renderer.quad(x + i * section, top, section, barHeight, HUES[i], HUES[i + 1], HUES[i + 1], HUES[i]);
            }
            double markerX = x + handleSize() / 2 + valueWidth();
            double markerWidth = theme.scale(1);
            renderer.quad(markerX - markerWidth / 2, top, markerWidth, barHeight, MARKER);
        }
    }
}
