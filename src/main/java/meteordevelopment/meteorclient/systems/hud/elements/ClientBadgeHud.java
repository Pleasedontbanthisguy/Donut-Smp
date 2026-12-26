/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.hud.elements;

import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.hud.Hud;
import meteordevelopment.meteorclient.systems.hud.HudElement;
import meteordevelopment.meteorclient.systems.hud.HudElementInfo;
import meteordevelopment.meteorclient.systems.hud.HudRenderer;
import meteordevelopment.meteorclient.utils.render.color.Color;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;

/** A self-contained client mark; its text comes from the loaded mod metadata. */
public final class ClientBadgeHud extends HudElement {
    public static final HudElementInfo<ClientBadgeHud> INFO = new HudElementInfo<>(Hud.GROUP, "client-badge",
        "Displays the client name and version as a compact badge.", ClientBadgeHud::new);
    private static final Color GLYPH = new Color(9, 25, 23, 255);
    private final SettingGroup general = settings.getDefaultGroup();
    private final Setting<Boolean> version = general.add(new BoolSetting.Builder().name("show-version")
        .description("Show the version from the installed client metadata.").defaultValue(true).build());
    private final Setting<Double> scale = general.add(new DoubleSetting.Builder().name("scale")
        .description("Badge scale, relative to the HUD text scale.").defaultValue(1).range(0.5, 3).sliderRange(0.5, 2).build());
    private final Setting<SettingColor> accent = general.add(new ColorSetting.Builder().name("accent")
        .description("Color of the mark and version.").defaultValue(new SettingColor(0, 215, 160)).build());
    private final Setting<SettingColor> text = general.add(new ColorSetting.Builder().name("text")
        .description("Color of the client name.").defaultValue(new SettingColor(255, 255, 255)).build());
    private final Setting<SettingColor> background = general.add(new ColorSetting.Builder().name("background")
        .description("Badge background color.").defaultValue(new SettingColor(10, 17, 20, 205)).build());

    public ClientBadgeHud() {
        super(INFO);
        setSize(165, 40);
    }

    @Override
    public void render(HudRenderer renderer) {
        double textScale = Hud.get().getTextScale() * scale.get();
        double line = renderer.textHeight(true, textScale);
        double padding = 4 * textScale;
        double side = line * (version.get() ? 2 : 1);
        String title = MeteorClient.NAME;
        String versionText = "v " + MeteorClient.VERSION;
        double textWidth = renderer.textWidth(title, true, textScale);
        if (version.get()) textWidth = Math.max(textWidth, renderer.textWidth(versionText, true, textScale));
        double width = padding * 3 + side + textWidth;
        double height = padding * 2 + side;
        setSize(width, height);

        renderer.quad(x, y, width, height, background.get());
        renderer.quad(x, y, width, Math.max(1, textScale), accent.get());
        double markX = x + padding, markY = y + padding;
        renderer.quad(markX, markY, side, side, accent.get());

        // A simple P monogram stays legible without a texture or external font.
        double u = side / 7;
        renderer.quad(markX + 2 * u, markY + u, u, 5 * u, GLYPH);
        renderer.quad(markX + 3 * u, markY + u, 2 * u, u, GLYPH);
        renderer.quad(markX + 5 * u, markY + 2 * u, u, u, GLYPH);
        renderer.quad(markX + 3 * u, markY + 3 * u, 2 * u, u, GLYPH);

        double textX = markX + side + padding;
        renderer.text(title, textX, markY, text.get(), true, textScale);
        if (version.get()) renderer.text(versionText, textX, markY + line, accent.get(), true, textScale);
    }
}
