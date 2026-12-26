/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.player;

import net.minecraft.ChatFormatting;
import net.minecraft.core.ClientAsset;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;

import java.util.UUID;

public final class AppearancePreviewTest {
    public static void main(String[] args) {
        check(AppearancePreview.alias("  North\n\u202E Star§  ").equals("North Star"), "Control and formatting characters do not reach the preview");
        check(AppearancePreview.alias("🌟".repeat(30)).equals("🌟".repeat(24)), "Names cap at complete code points");
        check(AppearancePreview.alias(" \t\n ").isEmpty(), "Use the original name when the alias is empty");

        Component name = Component.empty().append(Component.literal("[Team] ").withStyle(ChatFormatting.BLUE))
            .append(Component.literal("Viewer").withStyle(ChatFormatting.GREEN)).append(" [Sp]");
        Component renamed = AppearancePreview.replaceName(name, "Viewer", "North Star");
        check(renamed.getString().equals("[Team] North Star [Sp]"), "Replace only the local display name");
        check(renamed.getSiblings().getFirst().getStyle().getColor().equals(name.getSiblings().getFirst().getStyle().getColor()),
            "Keep the original team's formatting");
        check(AppearancePreview.replaceName(name, "Viewer", "") == name, "No alias leaves the original component untouched");
        check(AppearancePreview.replaceName(Component.literal("ViewerTwo"), "Viewer", "North Star").getString()
            .equals("North Star · ViewerTwo"), "Preserve a different name supplied by the server");

        Component sidebar = Component.empty().append(Component.literal("Balance: View").withStyle(ChatFormatting.BLUE))
            .append(Component.literal("er").withStyle(ChatFormatting.GREEN)).append(" / Viewer / ViewerTwo");
        Component maskedSidebar = AppearancePreview.replaceEmbeddedNames(sidebar, "Viewer", "North Star");
        check(maskedSidebar.getString().equals("Balance: North Star / North Star / ViewerTwo"),
            "Replace complete names even when server formatting splits them");
        check(maskedSidebar.getSiblings().get(1).getStyle().getColor().equals(sidebar.getSiblings().getFirst().getStyle().getColor()),
            "Alias keeps the first matching style");
        Component unrelated = Component.literal("ViewerTwo and another player");
        check(AppearancePreview.replaceEmbeddedNames(unrelated, "Viewer", "Alias") == unrelated,
            "Unrelated names and text are not changed");
        check(AppearancePreview.replaceEmbeddedNames(sidebar, "Viewer", "") == sidebar,
            "Empty alias keeps the server text");

        UUID local = new UUID(1, 2);
        check(AppearancePreview.isLocal(local, new UUID(1, 2)), "UUID equality identifies the local display row");
        check(!AppearancePreview.isLocal(local, new UUID(1, 3)) && !AppearancePreview.isLocal(null, local),
            "Other rows and disconnected state don't receive a preview");

        PlayerSkin original = new PlayerSkin(texture("original"), texture("cape"), texture("elytra"), PlayerModelType.WIDE, true);
        PlayerSkin donor = new PlayerSkin(texture("source"), texture("source_cape"), texture("source_elytra"), PlayerModelType.SLIM, true);
        PlayerSkin preview = AppearancePreview.withBody(original, donor);
        check(preview.body().equals(donor.body()) && preview.model() == PlayerModelType.SLIM, "Use the chosen skin and arm shape");
        check(preview.cape().equals(original.cape()) && preview.elytra().equals(original.elytra()), "Do not copy another player's cape or elytra");
        check(!preview.secure(), "The rendered preview never asserts ownership of the copied skin");
    }

    private static ClientAsset.ResourceTexture texture(String name) {
        return new ClientAsset.ResourceTexture(Identifier.withDefaultNamespace(name));
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
