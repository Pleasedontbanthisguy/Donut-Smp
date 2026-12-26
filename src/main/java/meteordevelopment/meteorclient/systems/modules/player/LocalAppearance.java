/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.player;

import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.WidgetScreen;
import meteordevelopment.meteorclient.gui.menu.ModuleCatalog;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.containers.WTable;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.FileSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.StringSetting;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.ClientAsset;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Consumer;

public final class LocalAppearance extends Module {
    private static final int PAGE_SIZE = 8;
    private static final PlayerSkin STEVE = preset("wide/steve", PlayerModelType.WIDE);
    private static final PlayerSkin ALEX = preset("slim/alex", PlayerModelType.SLIM);
    private static final ClientAsset.ResourceTexture CUSTOM_TEXTURE =
        new ClientAsset.ResourceTexture(MeteorClient.identifier("skin-preview/local-png"));
    private static final PlayerSkin CUSTOM_WIDE = body(CUSTOM_TEXTURE, PlayerModelType.WIDE);
    private static final PlayerSkin CUSTOM_SLIM = body(CUSTOM_TEXTURE, PlayerModelType.SLIM);

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<String> alias = sgGeneral.add(new StringSetting.Builder()
        .name("display-name")
        .description("Your display name on this client. Leave blank for your normal name.")
        .defaultValue("")
        .placeholder("Normal name")
        .build());

    private final Setting<PreviewSkin> skin = sgGeneral.add(new EnumSetting.Builder<PreviewSkin>()
        .name("preview-skin")
        .description("Change how your own skin looks on this client.")
        .defaultValue(PreviewSkin.Original)
        .onChanged(ignored -> reloadCustomSkin())
        .build());

    private final Setting<File> customSkinFile = sgGeneral.add(new FileSetting.Builder()
        .name("custom-skin-file")
        .description("Choose a 64×64 PNG from your computer. Select it again to reload edits to the file.")
        .filter("png")
        .onChanged(ignored -> reloadCustomSkin())
        .visible(() -> skin.get() == PreviewSkin.CustomPng)
        .build());

    private final Setting<ArmStyle> customArms = sgGeneral.add(new EnumSetting.Builder<ArmStyle>()
        .name("custom-arm-style")
        .description("Match the arm layout used by your PNG. Steve uses wide arms; Alex uses slim.")
        .defaultValue(ArmStyle.Wide)
        .visible(() -> skin.get() == PreviewSkin.CustomPng)
        .build());

    private record Source(ClientPacketListener connection, UUID id, String name) {}

    private Source source;
    private PlayerSkin previousOriginal, previousPreview, combinedSkin;
    private String lastNameSetting, displayAlias = "";
    private long customRequest;
    private boolean customLoading, customReady, customFailed;

    public LocalAppearance() {
        super(Categories.Player, "local-appearance", "Preview a different name and skin on your client.",
            "name changer", "skin changer", "disguise");
    }

    public static LocalAppearance get() {
        var modules = Modules.get();
        return modules == null ? null : modules.get(LocalAppearance.class);
    }

    @Override
    public void onActivate() {
        reloadCustomSkin();
    }

    @Override
    public void onDeactivate() {
        clearPlayer();
        clearCustomSkin();
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent ignored) {
        clearPlayer();
    }

    private void clearPlayer() {
        source = null;
        previousOriginal = previousPreview = combinedSkin = null;
    }

    public Component previewName(UUID id, String account, Component original) {
        if (!isLocalPreview(id)) return original;
        NameProtect privacy = Modules.get().get(NameProtect.class);
        if (privacy != null && privacy.isActive()) return original;

        return AppearancePreview.replaceName(original, account, displayAlias());
    }

    private String displayAlias() {
        String value = alias.get();
        if (!value.equals(lastNameSetting)) {
            lastNameSetting = value;
            displayAlias = AppearancePreview.alias(value);
        }
        return displayAlias;
    }

    /** Only changes the displayed sidebar text; scoreboard data and account identity remain untouched. */
    public static Component previewScoreboardText(Component original) {
        var modules = Modules.get();
        if (original == null || modules == null || MeteorClient.mc.player == null) return original;
        String account = MeteorClient.mc.getUser().getName();
        NameProtect privacy = modules.get(NameProtect.class);
        if (privacy != null && privacy.isActive()) {
            return AppearancePreview.replaceEmbeddedNames(original, account, privacy.getName(account));
        }
        LocalAppearance appearance = modules.get(LocalAppearance.class);
        if (appearance == null || !appearance.isActive()) return original;
        return AppearancePreview.replaceEmbeddedNames(original, account, appearance.displayAlias());
    }

    public PlayerSkin previewSkin(UUID id, PlayerSkin original) {
        if (!isLocalPreview(id)) return original;
        NameProtect privacy = Modules.get().get(NameProtect.class);
        if (privacy != null && privacy.skinProtect()) return original;

        PlayerSkin preview = switch (skin.get()) {
            case Original -> null;
            case Steve -> STEVE;
            case Alex -> ALEX;
            case CustomPng -> customReady ? (customArms.get() == ArmStyle.Slim ? CUSTOM_SLIM : CUSTOM_WIDE) : null;
            case CurrentPlayer -> {
                PlayerInfo player = selectedPlayer(mc.getConnection());
                yield player == null ? null : player.getSkin();
            }
        };
        if (preview == null) return original;

        if (original != previousOriginal || preview != previousPreview) {
            previousOriginal = original;
            previousPreview = preview;
            combinedSkin = AppearancePreview.withBody(original, preview);
        }
        return combinedSkin;
    }

    private void reloadCustomSkin() {
        clearCustomSkin();
        startCustomLoad();
    }

    private void clearCustomSkin() {
        customRequest++;
        customFailed = false;
        if (customReady) {
            customReady = false;
            mc.getTextureManager().release(CUSTOM_TEXTURE.texturePath());
        }
    }

    private void startCustomLoad() {
        if (customLoading || !isActive() || mc.level == null || skin.get() != PreviewSkin.CustomPng) return;
        File file = customSkinFile.get();
        if (file == null) return;

        // One decode at a time; a new selection replaces the requested file without creating a queue.
        long request = customRequest;
        customLoading = true;
        Util.ioPool().execute(() -> {
            LocalSkinImage image;
            try {
                image = LocalSkinImage.load(file.toPath());
            } catch (IOException | RuntimeException exception) {
                image = null;
            }
            LocalSkinImage loaded = image;
            mc.execute(() -> finishCustomLoad(request, loaded));
        });
    }

    private void finishCustomLoad(long request, LocalSkinImage image) {
        customLoading = false;
        if (request != customRequest) {
            startCustomLoad();
            return;
        }
        if (image == null) {
            customFailed = true;
            warning("Could not load the custom skin. Choose a readable 64×64 PNG up to 128 KiB.");
            return;
        }

        mc.getTextureManager().registerProvider(CUSTOM_TEXTURE.texturePath(), image);
        customReady = true;
    }

    private boolean isLocalPreview(UUID id) {
        return isActive() && mc.player != null && AppearancePreview.isLocal(mc.player.getUUID(), id);
    }

    private PlayerInfo selectedPlayer(ClientPacketListener connection) {
        if (source == null || connection == null || source.connection() != connection || mc.player == null
            || AppearancePreview.isLocal(mc.player.getUUID(), source.id())) return null;
        PlayerInfo player = connection.getPlayerInfo(source.id());
        return player != null && connection.getListedOnlinePlayers().contains(player) ? player : null;
    }

    @Override
    public WWidget getWidget(GuiTheme theme) {
        var list = theme.verticalList();
        list.add(theme.label("Preview only. Your Minecraft account and what other players see stay the same.", 340));
        var search = list.add(theme.textBox("", "Find a player in the current tab list…")).minWidth(190).expandX().widget();
        var status = list.add(theme.label("", 340)).expandX().widget();
        var rows = list.add(theme.table()).expandX().widget();
        var actions = list.add(theme.horizontalList()).expandX().widget();
        var previous = actions.add(theme.button("Previous")).widget();
        var next = actions.add(theme.button("Next")).widget();
        actions.add(theme.button("Refresh")).widget().action = () -> search.action.run();
        var clear = actions.add(theme.button("Clear preview")).widget();
        int[] page = {0};
        Runnable populate = () -> {
            var matches = players(search.get());
            var visible = ModuleCatalog.page(matches, page[0], PAGE_SIZE);
            page[0] = visible.index();
            previous.visible = visible.index() > 0;
            next.visible = visible.index() + 1 < visible.pages();
            status.set(status());
            renderPlayers(theme, rows, visible.entries(), status::set);
        };
        search.action = () -> {
            page[0] = 0;
            populate.run();
        };
        previous.action = () -> {
            page[0] = Math.max(0, page[0] - 1);
            populate.run();
        };
        next.action = () -> {
            page[0]++;
            populate.run();
        };
        clear.action = () -> {
            clearPlayer();
            alias.set("");
            skin.set(PreviewSkin.Original);
            // Refresh module settings as well as this browser, since two setting values have changed.
            reloadSettings();
        };
        populate.run();
        return list;
    }

    private void renderPlayers(GuiTheme theme, WTable rows, List<PlayerInfo> players, Consumer<String> feedback) {
        rows.clear();
        if (players.isEmpty()) {
            rows.add(theme.label("No matching players in the current tab list."));
            return;
        }
        ClientPacketListener connection = mc.getConnection();
        for (PlayerInfo info : players) {
            var profile = info.getProfile();
            rows.add(theme.label(profile.name())).expandCellX();
            rows.add(theme.button("Copy skin")).widget().action = () -> feedback.accept(select(connection, profile.id(), false));
            rows.add(theme.button("Copy both")).widget().action = () -> feedback.accept(select(connection, profile.id(), true));
            rows.row();
        }
    }

    private List<PlayerInfo> players(String query) {
        ClientPacketListener connection = mc.getConnection();
        if (connection == null || mc.player == null) return List.of();

        String needle = query.strip().toLowerCase(Locale.ROOT);
        var matches = new ArrayList<PlayerInfo>();
        for (PlayerInfo player : connection.getListedOnlinePlayers()) {
            var profile = player.getProfile();
            if (!AppearancePreview.isLocal(mc.player.getUUID(), profile.id())
                && profile.name().toLowerCase(Locale.ROOT).contains(needle)) matches.add(player);
        }
        matches.sort(Comparator.comparing(info -> info.getProfile().name(), String.CASE_INSENSITIVE_ORDER));
        return matches;
    }

    private String select(ClientPacketListener connection, UUID id, boolean copyName) {
        if (!isActive()) return "Enable Local Appearance before copying a skin.";
        if (connection == null || connection != mc.getConnection() || mc.player == null
            || AppearancePreview.isLocal(mc.player.getUUID(), id)) return "Reconnect and refresh the player list.";
        PlayerInfo selected = connection.getPlayerInfo(id);
        if (selected == null || !connection.getListedOnlinePlayers().contains(selected)) return "That player is no longer in the tab list.";

        source = new Source(connection, id, selected.getProfile().name());
        if (copyName) alias.set(source.name());
        skin.set(PreviewSkin.CurrentPlayer);
        reloadSettings();
        return status();
    }

    private void reloadSettings() {
        if (mc.gui.screen() instanceof WidgetScreen screen) screen.taskAfterRender = screen::reload;
    }

    private String status() {
        if (skin.get() == PreviewSkin.CustomPng) {
            if (!isActive()) return "Enable Local Appearance to preview your custom PNG.";
            if (customSkinFile.get() == null) return "Select a 64×64 PNG under Custom Skin File.";
            if (customReady) return "Custom PNG selected. Use third person to preview it.";
            if (customFailed) return "Could not load this PNG. Your original skin is still in use.";
            if (mc.level == null) return "Your custom skin will load when you enter a world.";
            return "Loading your custom PNG…";
        }
        if (source == null) return "Choose a built-in skin, a custom PNG, or copy one from this session.";
        if (skin.get() != PreviewSkin.CurrentPlayer) return "Choose Copied player to preview the selected skin.";
        if (selectedPlayer(mc.getConnection()) == null) return "Skin source unavailable; using your original skin.";
        return "Skin selected from " + source.name() + " for this session.";
    }

    private static PlayerSkin preset(String path, PlayerModelType model) {
        return body(new ClientAsset.ResourceTexture(Identifier.withDefaultNamespace("entity/player/" + path)), model);
    }

    private static PlayerSkin body(ClientAsset.ResourceTexture texture, PlayerModelType model) {
        return PlayerSkin.insecure(texture, null, null, model);
    }

    public enum PreviewSkin {
        Original, Steve, Alex, CurrentPlayer, CustomPng;

        @Override
        public String toString() {
            return switch (this) {
                case CurrentPlayer -> "Copied player";
                case CustomPng -> "Custom PNG";
                default -> name();
            };
        }
    }

    public enum ArmStyle {
        Wide, Slim
    }
}
