/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.misc;

import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.render.Render2DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.containers.WTable;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.player.LocalAppearance;
import meteordevelopment.meteorclient.systems.modules.player.NameProtect;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** Lists possible staff from rank labels the server has sent in the listed player roster. */
public final class StaffList extends Module {
    private static final int MAX_MATCHES = 256;
    private static final int REFRESH_TICKS = 20;
    public enum Corner { TopLeft, TopRight, BottomLeft, BottomRight }

    private final Setting<Corner> corner = settings.getDefaultGroup().add(new EnumSetting.Builder<Corner>()
        .name("panel-corner").description("Screen corner for the staff list.")
        .defaultValue(Corner.TopLeft).build());
    private final Setting<Integer> offsetX = settings.getDefaultGroup().add(new IntSetting.Builder()
        .name("panel-offset-x").description("Horizontal inset from the selected corner.")
        .defaultValue(4).min(0).sliderMax(400).build());
    private final Setting<Integer> offsetY = settings.getDefaultGroup().add(new IntSetting.Builder()
        .name("panel-offset-y").description("Vertical inset from the selected corner.")
        .defaultValue(80).min(0).sliderMax(400).build());
    private final Setting<Integer> maxRows = settings.getDefaultGroup().add(new IntSetting.Builder()
        .name("panel-rows").description("Maximum number of possible staff shown on the HUD.")
        .defaultValue(8).range(1, 20).sliderRange(1, 20).build());

    private record Entry(UUID id, String account, String role, StaffRankMatcher.Source source) {}
    private List<Entry> entries = List.of();
    private int total, ticks;
    private ClientLevel level;
    private ClientPacketListener connection;

    public StaffList() {
        super(Categories.Misc, "staff-list", "Lists possible staff from server-sent tab and team rank labels.");
    }

    @Override
    public void onActivate() { clear(); }

    @Override
    public void onDeactivate() { clear(); }

    @EventHandler
    private void onLeave(GameLeftEvent event) { clear(); }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.level == null || mc.player == null || mc.getConnection() == null) {
            clear();
            return;
        }
        if (level != mc.level || connection != mc.getConnection()) {
            clear();
            level = mc.level;
            connection = mc.getConnection();
        }
        if (ticks-- <= 0) {
            refresh();
            ticks = REFRESH_TICKS - 1;
        }
    }

    private void clear() {
        entries = List.of();
        total = ticks = 0;
        level = null;
        connection = null;
    }

    private void refresh() {
        if (connection == null || connection != mc.getConnection() || level != mc.level) return;
        var found = new ArrayList<Entry>();
        int count = 0;
        for (var info : connection.getListedOnlinePlayers()) {
            var profile = info.getProfile();
            if (profile == null || profile.id() == null || profile.name() == null) continue;
            var team = info.getTeam();
            var display = info.getTabListDisplayName();
            var match = StaffRankMatcher.detect(profile.name(),
                team == null ? null : team.getPlayerPrefix().getString(),
                team == null ? null : team.getPlayerSuffix().getString(),
                team == null ? null : team.getName(),
                team == null ? null : team.getDisplayName().getString(),
                display == null ? null : display.getString());
            if (match == null) continue;
            count++;
            if (found.size() < MAX_MATCHES) found.add(new Entry(profile.id(), profile.name(), match.role(), match.source()));
        }
        found.sort(Comparator.comparing(Entry::account, String.CASE_INSENSITIVE_ORDER).thenComparing(Entry::id));
        entries = List.copyOf(found);
        total = count;
    }

    private String displayName(Entry entry) {
        String name = entry.account();
        if (mc.player == null || !entry.id().equals(mc.player.getUUID())) return name;
        NameProtect protect = Modules.get().get(NameProtect.class);
        if (protect != null && protect.isActive()) return protect.getName(name);
        LocalAppearance appearance = LocalAppearance.get();
        return appearance == null ? name : appearance.previewName(entry.id(), name, Component.literal(name)).getString();
    }

    private String row(Entry entry) {
        return entry.role() + " " + displayName(entry) + " (" + entry.source().name().toLowerCase(java.util.Locale.ROOT) + ")";
    }

    @Override
    public String getInfoString() { return Integer.toString(total); }

    @Override
    public WWidget getWidget(GuiTheme theme) {
        var list = theme.verticalList();
        list.add(theme.label("Possible staff from tab/team labels; hidden or unlabeled staff are unknown."));
        WTable table = list.add(theme.table()).expandX().widget();
        Runnable update = () -> {
            table.clear();
            if (!isActive() || connection == null || connection != mc.getConnection() || level != mc.level) {
                table.add(theme.label("Enable Staff List in a world."));
            } else if (entries.isEmpty()) {
                table.add(theme.label("No matching rank labels in the listed players."));
            } else {
                for (Entry entry : entries) {
                    table.add(theme.label(row(entry)));
                    table.row();
                }
                if (total > entries.size()) table.add(theme.label("Additional matches omitted: " + (total - entries.size())));
            }
        };
        list.add(theme.button("Refresh staff list")).widget().action = () -> {
            if (isActive() && connection != null && connection == mc.getConnection() && level == mc.level) refresh();
            update.run();
        };
        update.run();
        return list;
    }

    @EventHandler
    private void onRender(Render2DEvent event) {
        if (mc.player == null || level != mc.level || connection != mc.getConnection()
            || mc.gui.screen() != null || mc.gui.hud.isHidden()) return;
        int lineHeight = mc.font.lineHeight + 2;
        int available = Math.max(0, (event.screenHeight - 8) / lineHeight);
        if (event.screenWidth < 40 || available == 0) return;
        List<String> lines = new ArrayList<>();
        lines.add("Possible staff: " + total);
        int shown = Math.min(entries.size(), Math.min(maxRows.get(), Math.max(0, available - 2)));
        for (int i = 0; i < shown; i++) lines.add(row(entries.get(i)));
        if (available > lines.size()) {
            if (total == 0) lines.add("No rank labels found");
            else if (total > shown) lines.add("+" + (total - shown) + " more");
        }
        int maxWidth = event.screenWidth - 16;
        int width = 0;
        for (int i = 0; i < lines.size(); i++) {
            String text = lines.get(i);
            if (mc.font.width(text) > maxWidth) {
                text = mc.font.plainSubstrByWidth(text, Math.max(0, maxWidth - mc.font.width("..."))) + "...";
                lines.set(i, text);
            }
            width = Math.max(width, mc.font.width(text));
        }
        int panelWidth = width + 8, panelHeight = lines.size() * lineHeight + 8;
        int maxX = Math.max(0, event.screenWidth - panelWidth), maxY = Math.max(0, event.screenHeight - panelHeight);
        boolean right = corner.get() == Corner.TopRight || corner.get() == Corner.BottomRight;
        boolean bottom = corner.get() == Corner.BottomLeft || corner.get() == Corner.BottomRight;
        int x = Math.clamp(offsetX.get(), 0, maxX), y = Math.clamp(offsetY.get(), 0, maxY);
        if (right) x = maxX - x;
        if (bottom) y = maxY - y;
        event.graphics.fill(x, y, x + panelWidth, y + panelHeight, 0xD0181B21);
        event.graphics.fill(x, y, x + 2, y + panelHeight, 0xFFFFCA69);
        for (int i = 0; i < lines.size(); i++) {
            event.graphics.text(mc.font, lines.get(i), x + 4, y + 4 + i * lineHeight, i == 0 ? 0xFFFFCA69 : 0xFFF0F2F5);
        }
    }
}
