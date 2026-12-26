/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.player;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.MipmapStrategy;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.client.renderer.texture.TextureProvider2d;
import net.minecraft.client.resources.metadata.texture.TextureMetadataSection;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;

final class LocalSkinImage extends TextureProvider2d {
    static final int MAX_BYTES = 128 * 1024;
    private static final long PNG_SIGNATURE = 0x89504E470D0A1A0AL;
    private static final int IHDR = 0x49484452;
    private static final int SIZE = 64;
    private static final TextureMetadataSection TEXTURE = new TextureMetadataSection(false, true, MipmapStrategy.AUTO, 0);

    private final byte[] png;

    private LocalSkinImage(byte[] png) {
        this.png = png;
    }

    static LocalSkinImage load(Path path) throws IOException {
        byte[] bytes = readPng(path);
        // Check the compressed image on the I/O worker before making it available to the renderer.
        try (NativeImage image = NativeImage.read(bytes)) {
            if (image.getWidth() != SIZE || image.getHeight() != SIZE) throw new IOException("Expected a 64×64 skin.");
        }
        return new LocalSkinImage(bytes);
    }

    static byte[] readPng(Path path) throws IOException {
        if (!Files.isRegularFile(path)) throw new IOException("Select an existing PNG file.");
        byte[] bytes;
        try (var stream = Files.newInputStream(path)) {
            bytes = stream.readNBytes(MAX_BYTES + 1);
        }
        if (bytes.length > MAX_BYTES) throw new IOException("Skin PNG must be no larger than 128 KiB.");
        // Verify the header before decoding so even a small file cannot request a huge native allocation.
        var header = ByteBuffer.wrap(bytes);
        if (header.remaining() < 33 || header.getLong() != PNG_SIGNATURE || header.getInt() != 13 || header.getInt() != IHDR) {
            throw new IOException("The selected file is not a PNG.");
        }
        if (header.getInt() != SIZE || header.getInt() != SIZE) throw new IOException("Select a 64×64 PNG skin.");
        return bytes;
    }

    @Override
    public TextureContents prepareState(ResourceManager resources, Identifier id) throws IOException {
        // Retain only the bounded file bytes. Resource reloads recreate the texture without touching the disk.
        NativeImage image = NativeImage.read(png);
        try {
            // Minecraft's base layer must be opaque. Preserve transparency in outer layers.
            makeOpaque(image, 0, 0, 32, 16);
            makeOpaque(image, 0, 16, 64, 32);
            makeOpaque(image, 16, 48, 48, 64);
            return new TextureContents(image, TEXTURE);
        } catch (RuntimeException exception) {
            image.close();
            throw exception;
        }
    }

    private static void makeOpaque(NativeImage image, int left, int top, int right, int bottom) {
        for (int y = top; y < bottom; y++) {
            for (int x = left; x < right; x++) image.setPixel(x, y, image.getPixel(x, y) | 0xFF000000);
        }
    }
}
