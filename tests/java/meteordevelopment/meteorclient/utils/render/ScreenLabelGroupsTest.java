/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.utils.render;

public final class ScreenLabelGroupsTest {
    public static void main(String[] args) {
        ScreenLabelGroups groups = new ScreenLabelGroups();
        groups.clear(32);
        groups.add(31, 31, "live-player", 3);
        check(groups.find(33, 33, "live-player") == 3, "nearby anchors across cells should group");
        check(groups.find(33, 33, "last-seen-player") == -1, "live and historical labels must stay distinct");
        check(groups.find(33, 33, "live-drop") == -1, "different types must not group");
        check(groups.find(64, 31, "live-player") == -1, "distant screen anchors should remain separate");
        groups.add(64, 31, "live-player", 4);
        check(groups.find(61, 31, "live-player") == 4, "the closest representative should win");
        groups.add(-1, -1, "last-seen-storage", 5);
        check(groups.find(1, 1, "last-seen-storage") == 5, "negative cell boundaries should work");
        check(groups.find(Double.NaN, 0, "live-player") == -1, "invalid coordinates must not group");
        check(groups.find(0, 0, null) == -1, "an ungrouped label must stay separate");
        check(ScreenLabelGroups.suffix(0).isEmpty(), "individual labels have no count");
        check(ScreenLabelGroups.suffix(2).equals(" (+2 labels)"), "count reports additional labels");
        check(ScreenLabelGroups.suffix(10000).equals(" (+9999+ labels)"), "large counts must not be understated");
        groups.clear(32);
        check(groups.find(31, 31, "live-player") == -1, "groups must not survive into another frame");
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
