/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.gui.themes.meteor.widgets;

import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.themes.meteor.MeteorWidget;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Category;

/** Monochrome symbols drawn from a compact pixel grid without an icon font. */
public final class V3HeaderSymbol extends WWidget implements MeteorWidget {
    public enum Kind {
        MOVEMENT(0b000010000, 0b000111000, 0b001111100, 0b011010110, 0b110010011, 0b000010000, 0b000010000, 0b000010000, 0b000010000),
        PLAYER(0b000111000, 0b001111100, 0b001111100, 0b000111000, 0b000010000, 0b011111110, 0b110010011, 0b100010001, 0b000101000),
        RENDER(0b000000000, 0b000111000, 0b011000110, 0b100111001, 0b101010101, 0b100111001, 0b011000110, 0b000111000, 0b000000000),
        WORLD(0b001111100, 0b010010010, 0b101010101, 0b101010101, 0b111111111, 0b101010101, 0b101010101, 0b010010010, 0b001111100),
        COMBAT(0b100000001, 0b110000011, 0b011000110, 0b001101100, 0b000111000, 0b001101100, 0b011000110, 0b110000011, 0b100000001),
        MISC(0b110000011, 0b110010011, 0b001111100, 0b001010100, 0b011101110, 0b001010100, 0b001111100, 0b110010011, 0b110000011),
        HUB(0b111111111, 0b000000000, 0b000000000, 0b111111111, 0b000000000, 0b000000000, 0b111111111, 0b000000000, 0b000000000),
        SEARCH(0b001111000, 0b010000100, 0b100000010, 0b100000010, 0b100000010, 0b010001100, 0b001111010, 0b000000011, 0b000000001),
        FAVORITES(0b000010000, 0b000111000, 0b111111111, 0b011111110, 0b001111100, 0b001111100, 0b011010110, 0b010000010, 0b000000000),
        FRIENDS(0b001110000, 0b011111000, 0b011111011, 0b001110110, 0b000100000, 0b011111011, 0b110101101, 0b100100001, 0b100100001),
        PROFILES(0b000000010, 0b001000110, 0b001010110, 0b101011110, 0b101011110, 0b101111110, 0b101111110, 0b111111110, 0b111111111),
        MACROS(0b111111111, 0b100000001, 0b101110101, 0b101010101, 0b101110101, 0b101010101, 0b101010101, 0b100000001, 0b111111111);

        private final int[] rows;

        Kind(int... rows) {
            this.rows = rows;
        }
    }

    private final Kind kind;

    public V3HeaderSymbol(Kind kind) {
        this.kind = kind;
    }

    public static Kind forCategory(Category category) {
        if (category == Categories.Movement) return Kind.MOVEMENT;
        if (category == Categories.Player) return Kind.PLAYER;
        if (category == Categories.Render) return Kind.RENDER;
        if (category == Categories.World) return Kind.WORLD;
        if (category == Categories.Combat) return Kind.COMBAT;
        return Kind.MISC;
    }

    @Override
    protected void onCalculateSize() {
        width = height = theme.scale(16);
    }

    @Override
    protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
        double pixel = theme.scale(1.5);
        double left = x + (width - 9 * pixel) / 2;
        double top = y + (height - 9 * pixel) / 2;
        for (int row = 0; row < kind.rows.length; row++) {
            for (int col = 0; col < 9; col++) {
                if ((kind.rows[row] & (1 << (8 - col))) != 0) {
                    renderer.quad(left + col * pixel, top + row * pixel, pixel, pixel, theme().textColor.get());
                }
            }
        }
    }
}
