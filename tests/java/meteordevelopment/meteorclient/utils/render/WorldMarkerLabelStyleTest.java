/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.utils.render;

import meteordevelopment.meteorclient.utils.render.color.Color;
import meteordevelopment.meteorclient.renderer.text.TextRenderer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import java.util.ArrayList;
import java.util.List;

public final class WorldMarkerLabelStyleTest {
    public static void main(String[] args) {
        Color dark = new Color(20, 30, 120, 127);
        Color text = WorldMarkerLabel.textColor(dark);
        check(text.r == 245 && text.g == 245 && text.b == 245 && text.a == 127, "dark text should be light and retain alpha");
        check(dark.r == 20 && dark.g == 30 && dark.b == 120 && dark.a == 127, "marker color must not change");
        Color bright = new Color(255, 220, 80, 215);
        check(WorldMarkerLabel.textColor(bright) == bright, "bright text should retain its category color");
        Color white = WorldMarkerLabel.textColor(new Color(0, 0, 0, 0));
        check(white.r == 245 && white.a == 0, "transparent marker must stay transparent");
        check(WorldMarkerLabel.textColor(new Color(149, 149, 149, 255)).r == 245, "dark threshold");
        check(WorldMarkerLabel.textColor(new Color(150, 150, 150, 255)).r == 150, "light threshold");
        Color readable = WorldMarkerLabel.textColor(bright, true);
        check(readable.r == 255 && readable.g == 255 && readable.b == 255 && readable.a == bright.a,
            "high contrast uses white text without changing the marker alpha");
        check(bright.r == 255 && bright.g == 220 && bright.b == 80, "high contrast keeps the source accent");
        check(WorldMarkerLabel.backgroundAlpha(255, true) == 255 && WorldMarkerLabel.backgroundAlpha(255, false) == 210,
            "only the high contrast style uses an opaque backdrop for an opaque marker");
        check(WorldMarkerLabel.backgroundAlpha(0, true) == 0 && WorldMarkerLabel.backgroundAlpha(127, true) == 127,
            "the high contrast background preserves user visibility and fading");

        var renderer = new RecordingText();
        WorldMarkerLabel.renderText(renderer, "Chest", 10, 20, bright, false);
        check(renderer.calls.equals(List.of("9.0,20.0,0,215,false", "11.0,20.0,0,215,false",
            "10.0,19.0,0,215,false", "10.0,21.0,0,215,false", "10.0,20.0,255,215,true")),
            "panel-free labels use an alpha-matched outline and the original text");
        renderer.calls.clear();
        WorldMarkerLabel.renderText(renderer, "Chest", 10, 20, bright, true);
        check(renderer.calls.equals(List.of("10.0,20.0,255,215,true")),
            "panel labels render the original text once");

        check(WorldMarkerLabel.centeredTextX(90, 150, 120, 2, 10) == -5,
            "visible text stays centered even when the layout reserved space for a future count");
        check(WorldMarkerLabel.centeredTextX(90, 150, 120, 2, 20) == -10,
            "a wider grouped label remains centered");
        renderer.measurements = 0;
        for (int i = 0; i < 64; i++) {
            String label = "Chest " + i;
            var fitted = WorldMarkerLabel.fit(label, renderer, 100);
            check(fitted.text().equals(label) && fitted.width() == label.length(), "unclipped labels retain their text and width");
        }
        check(renderer.measurements == 64, "64 unclipped labels need only 64 width measurements");
        var shortened = WorldMarkerLabel.fit("A😀BCDE", renderer, 5);
        check(shortened.text().equals("A😀...") && shortened.width() == 5, "truncation preserves complete Unicode characters");
        check(WorldMarkerLabel.fit("abc", renderer, 2).text().isEmpty(), "too little room produces an empty label");
    }

    private static final class RecordingText implements TextRenderer {
        final List<String> calls = new ArrayList<>();
        int measurements;
        public void setAlpha(double a) {}
        public void begin(GuiGraphicsExtractor graphics, double scale, boolean scaleOnly, boolean big) {}
        public double getWidth(String text, int length, boolean shadow) {
            measurements++;
            return text.substring(0, length).codePointCount(0, length);
        }
        public double getHeight(boolean shadow) { return 0; }
        public double render(String text, double x, double y, Color color, boolean shadow) {
            calls.add(x + "," + y + "," + color.r + "," + color.a + "," + shadow);
            return 0;
        }
        public boolean isBuilding() { return true; }
        public void end() {}
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
