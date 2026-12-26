/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.gui.menu;

import meteordevelopment.meteorclient.gui.menu.ModuleCollections.Result;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;

import java.util.List;
import java.util.Set;

public final class ModuleCollectionsTest {
    public static void main(String[] args) {
        editsStayLocal();
        persistentMembership();
        capacityAndInvalidNames();
    }

    private static void editsStayLocal() {
        ModuleCollections groups = new ModuleCollections();
        check(groups.create("  Exploring  ") == Result.Saved, "Create a trimmed display name");
        check(groups.create("EXPLORING") == Result.NameTaken, "Names are unique regardless of case");
        check(groups.toggleMember("exploring", "storage-esp") == Result.Added, "Save an exact module ID");
        check(groups.duplicate("Exploring", "Night trip") == Result.Saved, "Duplicate the current membership");
        check(groups.toggleMember("Night trip", "storage-esp") == Result.Removed, "Remove from duplicate");
        check(groups.get("Exploring").modules().contains("storage-esp"), "Copies cannot modify their source");
        check(groups.rename("Exploring", "Night trip") == Result.NameTaken, "Rename never overwrites another collection");
        check(groups.rename("Exploring", "Explore") == Result.Saved, "Rename preserves members");
        check(groups.names().equals(List.of("Explore", "Night trip")), "Rename preserves picker order");
        check(groups.delete("Night trip") == Result.Deleted && groups.get("Explore").modules().size() == 1,
            "Deleting one collection leaves the others intact");
    }

    private static void persistentMembership() {
        ModuleCollections source = new ModuleCollections();
        source.create("My tools");
        source.toggleMember("My tools", "storage-esp");
        source.toggleMember("My tools", "uninstalled-addon-module");
        ListTag saved = source.toTag();
        saved.add(saved.getFirst().copy());
        CompoundTag invalid = new CompoundTag();
        invalid.putString("name", "\u202EHidden direction");
        saved.add(invalid);
        ModuleCollections loaded = new ModuleCollections();
        loaded.fromTag(saved);
        check(loaded.names().equals(List.of("My tools")), "Skip duplicate and malformed names during load");
        check(loaded.get("My tools").modules().equals(Set.of("storage-esp", "uninstalled-addon-module")),
            "Round trip keeps saved modules from an unavailable addon");
        CompoundTag group = new CompoundTag();
        group.putString("name", "Malformed members");
        ListTag members = new ListTag();
        members.add(StringTag.valueOf("white space"));
        members.add(StringTag.valueOf("valid-module"));
        members.add(StringTag.valueOf("valid-module"));
        group.put("modules", members);
        ListTag corrupted = new ListTag();
        corrupted.add(group);
        loaded.fromTag(corrupted);
        check(loaded.names().equals(List.of("Malformed members"))
            && loaded.get("Malformed members").modules().equals(Set.of("valid-module")),
            "Reload replaces old state and ignores invalid or repeated IDs");
    }

    private static void capacityAndInvalidNames() {
        ModuleCollections groups = new ModuleCollections();
        check(groups.create("x".repeat(29)) == Result.InvalidName, "Reject overlong names");
        check(groups.create("Bad\nname") == Result.InvalidName, "Reject control characters");
        for (int i = 0; i < ModuleCollections.MAX_COLLECTIONS; i++) {
            check(groups.create("Group " + i) == Result.Saved, "Accept entries up to the collection limit");
        }
        check(groups.create("Overflow") == Result.LibraryFull, "Reject overflow without evicting any user groups");
        for (int i = 0; i < ModuleCollections.MAX_MEMBERS; i++) {
            check(groups.toggleMember("Group 0", "module-" + i) == Result.Added, "Accept up to the member limit");
        }
        check(groups.toggleMember("Group 0", "extra") == Result.CollectionFull, "Reject overflow without evicting members");
        check(groups.toggleMember("Group 0", "module-0") == Result.Removed, "Removing is possible at capacity");
        check(groups.toggleMember("Group 0", "extra") == Result.Added, "Removing frees a slot");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
