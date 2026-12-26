/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.gui.menu;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Menu shortcuts only. Collections never change a module's enabled state or settings. */
public final class ModuleCollections {
    public static final int MAX_COLLECTIONS = 24;
    public static final int MAX_MEMBERS = 256;
    private static final int MAX_NAME_LENGTH = 28;
    private static final int MAX_MODULE_ID_LENGTH = 128;

    private final LinkedHashMap<String, Entry> entries = new LinkedHashMap<>();

    public record Collection(String name, Set<String> modules) {}

    private record Entry(String name, LinkedHashSet<String> members) {}

    public enum Result {
        Saved("Collection saved."),
        Deleted("Collection deleted."),
        Added("Module added."),
        Removed("Module removed."),
        InvalidName("Use a name with 1–28 characters and no control characters."),
        NameTaken("A collection already has that name."),
        Missing("Select an existing collection first."),
        CollectionFull("This collection is full."),
        LibraryFull("You already have 24 collections."),
        InvalidModule("This module cannot be saved in a collection.");

        public final String message;

        Result(String message) {
            this.message = message;
        }
    }

    public List<String> names() {
        List<String> names = new ArrayList<>(entries.size());
        for (Entry entry : entries.values()) names.add(entry.name());
        return List.copyOf(names);
    }

    public Collection get(String name) {
        Entry entry = entries.get(key(name));
        return entry == null ? null : new Collection(entry.name(), Set.copyOf(entry.members()));
    }

    public Result create(String name) {
        return insert(name, Set.of());
    }

    public Result duplicate(String source, String name) {
        Entry entry = entries.get(key(source));
        return entry == null ? Result.Missing : insert(name, entry.members());
    }

    private Result insert(String name, Set<String> members) {
        if (!validName(name)) return Result.InvalidName;
        String normalized = key(name);
        if (entries.containsKey(normalized)) return Result.NameTaken;
        if (entries.size() == MAX_COLLECTIONS) return Result.LibraryFull;
        entries.put(normalized, new Entry(name.strip(), new LinkedHashSet<>(members)));
        return Result.Saved;
    }

    public Result rename(String oldName, String newName) {
        String source = key(oldName);
        Entry entry = entries.get(source);
        if (entry == null) return Result.Missing;
        if (!validName(newName)) return Result.InvalidName;
        String destination = key(newName);
        if (!destination.equals(source) && entries.containsKey(destination)) return Result.NameTaken;
        Entry renamed = new Entry(newName.strip(), entry.members());

        // Replace the key in order so a rename never moves the collection in the picker.
        var ordered = new LinkedHashMap<String, Entry>(entries.size());
        for (var pair : entries.entrySet()) {
            if (pair.getKey().equals(source)) ordered.put(destination, renamed);
            else ordered.put(pair.getKey(), pair.getValue());
        }
        entries.clear();
        entries.putAll(ordered);
        return Result.Saved;
    }

    public Result delete(String name) {
        return entries.remove(key(name)) == null ? Result.Missing : Result.Deleted;
    }

    public Result toggleMember(String collection, String moduleId) {
        Entry entry = entries.get(key(collection));
        if (entry == null) return Result.Missing;
        if (!validModuleId(moduleId)) return Result.InvalidModule;
        if (entry.members().remove(moduleId)) return Result.Removed;
        if (entry.members().size() == MAX_MEMBERS) return Result.CollectionFull;
        entry.members().add(moduleId);
        return Result.Added;
    }

    public ListTag toTag() {
        ListTag groups = new ListTag();
        for (Entry entry : entries.values()) {
            CompoundTag group = new CompoundTag();
            group.putString("name", entry.name());
            ListTag ids = new ListTag();
            for (String id : entry.members()) ids.add(StringTag.valueOf(id));
            group.put("modules", ids);
            groups.add(group);
        }
        return groups;
    }

    public void fromTag(ListTag groups) {
        entries.clear();
        int inspected = 0;
        for (Tag raw : groups) {
            if (entries.size() == MAX_COLLECTIONS || inspected++ >= MAX_COLLECTIONS * 4) break;
            if (!(raw instanceof CompoundTag group)) continue;
            String name = group.getStringOr("name", "");
            if (!validName(name) || entries.containsKey(key(name))) continue;
            Set<String> ids = new LinkedHashSet<>();
            int inspectedIds = 0;
            for (Tag value : group.getListOrEmpty("modules")) {
                if (ids.size() == MAX_MEMBERS || inspectedIds++ >= MAX_MEMBERS * 4) break;
                if (value instanceof StringTag text) {
                    String id = text.asString().orElse("");
                    // Keep IDs for currently missing addons so their entries can return on reinstall.
                    if (validModuleId(id)) ids.add(id);
                }
            }
            insert(name, ids);
        }
    }

    private static boolean validName(String name) {
        if (name == null || name.length() > MAX_NAME_LENGTH * 2 + 32) return false;
        String trimmed = name.strip();
        return !trimmed.isEmpty() && trimmed.codePointCount(0, trimmed.length()) <= MAX_NAME_LENGTH
            && trimmed.codePoints().noneMatch(cp -> Character.isISOControl(cp) || Character.getType(cp) == Character.FORMAT);
    }

    private static boolean validModuleId(String id) {
        return id != null && !id.isEmpty() && id.length() <= MAX_MODULE_ID_LENGTH
            && id.codePoints().noneMatch(cp -> Character.isWhitespace(cp) || Character.isISOControl(cp));
    }

    private static String key(String name) {
        return name == null ? "" : name.strip().toLowerCase(Locale.ROOT);
    }
}
