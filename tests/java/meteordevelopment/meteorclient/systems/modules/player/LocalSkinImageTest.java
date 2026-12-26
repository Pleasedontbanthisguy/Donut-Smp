/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.player;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import javax.imageio.ImageIO;

public final class LocalSkinImageTest {
    public static void main(String[] args) throws IOException {
        Path file = Files.createTempFile("local-skin", ".png");
        try {
            var png = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
            png.setRGB(5, 5, 0x10203040);
            png.setRGB(40, 5, 0x50607080);
            ImageIO.write(png, "png", file.toFile());

            LocalSkinImage skin = LocalSkinImage.load(file);
            byte[] bytes = Files.readAllBytes(file);
            check(Arrays.equals(LocalSkinImage.readPng(file), bytes), "Keep the selected PNG bytes intact");
            // Changes to or deletion of the user's file must not break Minecraft resource reloads.
            Files.delete(file);
            try (var texture = skin.prepareState(null, null)) {
                check(texture.image().getPixel(5, 5) == 0xFF203040, "Make the base opaque without altering its color");
                check(texture.image().getPixel(40, 5) == 0x50607080, "Keep the overlay's alpha");
                check(!texture.blur() && texture.clamp(), "Sample the skin without blur or wrapping");
            }

            expectRejected(file, "A missing file should fail");
            Files.write(file, Arrays.copyOf(bytes, 33));
            expectRejected(file, "A valid header is insufficient when the pixels cannot be decoded");
            Files.writeString(file, "not a PNG");
            expectRejected(file, "A .png extension is insufficient");
            ImageIO.write(new BufferedImage(64, 32, BufferedImage.TYPE_INT_ARGB), "png", file.toFile());
            expectRejected(file, "Legacy half-height textures need conversion before import");
            Files.write(file, Arrays.copyOf(bytes, LocalSkinImage.MAX_BYTES + 1));
            expectRejected(file, "Reject oversized inputs before decoding");
        } finally {
            Files.deleteIfExists(file);
        }
    }

    private static void expectRejected(Path file, String message) throws IOException {
        try {
            LocalSkinImage.load(file);
        } catch (IOException expected) {
            return;
        }
        throw new AssertionError(message);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
