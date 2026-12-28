package meteordevelopment.meteorclient.systems.modules.render;

import net.minecraft.core.BlockPos;

import java.util.List;

public final class StorageLiveLabelsTest {
    public static void main(String[] args) {
        StorageLiveLabels labels = new StorageLiveLabels();
        labels.offer("Far chest", 9, 0, 0, 81, 1, 3);
        labels.offer("Furnace", 3, 0, 0, 9, 2, 3);
        labels.offer("Barrel", 2, 0, 0, 4, 3, 3);
        labels.offer("Nearby chest", 1, 0, 0, 1, 4, 3);
        List<StorageLiveLabels.Entry> nearest = labels.nearestFirst();
        check(nearest.size() == 3, "label count is bounded");
        check(nearest.get(0).name().equals("Nearby chest") && nearest.get(1).name().equals("Barrel")
            && nearest.get(2).name().equals("Furnace"), "nearest candidates replace farther ones");
        check(StorageLiveLabels.text(nearest.get(0)).equals("Nearby chest · 1 block"), "singular distance");
        check(StorageLiveLabels.text(nearest.get(1)).equals("Barrel · 2 blocks"), "plural distance");
        labels.offer("Invalid", 0, 0, 0, Double.NaN, 0, 3);
        labels.offer("Invalid", Double.POSITIVE_INFINITY, 0, 0, 0, 0, 3);
        labels.offer(" ", 0, 0, 0, 0, 0, 3);
        check(labels.nearestFirst().equals(nearest), "invalid labels are ignored");
        labels.clear();
        labels.offer("Second", 2, 0, 0, 4, 1, 1);
        labels.offer("First", -2, 0, 0, 4, 1, 1);
        check(labels.nearestFirst().getFirst().name().equals("First"), "equal distances use stable position ordering");
        labels.clear();
        check(labels.nearestFirst().isEmpty(), "labels do not persist across frames");
        int[] calls = {0};
        labels.offer("Shelf", () -> { calls[0]++; return "Received: Diamond ×2"; }, 0, 0, 0, 4, 1, 1);
        labels.offer("Far", () -> { calls[0]++; return "unused"; }, 5, 0, 0, 25, 1, 1);
        check(calls[0] == 0, "detail reads wait until selection finishes");
        labels.materialize();
        check(calls[0] == 1, "only selected candidates read item details");
        check(StorageLiveLabels.text(labels.nearestFirst().getFirst()).equals("Shelf · 2 blocks · Received: Diamond ×2"),
            "distance remains visible before item details");
        check(StorageLiveLabels.compactText(labels.nearestFirst().getFirst()).equals("Shelf · 2 blocks"),
            "compact fallback preserves storage type and distance");
        check(calls[0] == 1, "details are captured once even if the results are read again");
        labels.clear();
        labels.offer("Displaced", () -> { calls[0]++; return "old"; }, 9, 0, 0, 81, 1, 1);
        String[] current = {"before"};
        labels.offer("Nearest", () -> { calls[0]++; return current[0]; }, 1, 0, 0, 1, 1, 1);
        labels.materialize();
        current[0] = "after";
        check(calls[0] == 2 && labels.nearestFirst().getFirst().detail().equals("before"),
            "displaced candidates are not read and results retain the render-frame snapshot");
        labels.clear();
        labels.offer("Cleared", () -> { calls[0]++; return "unused"; }, 1, 0, 0, 1, 1, 1);
        labels.clear();
        labels.materialize();
        check(calls[0] == 2 && labels.nearestFirst().isEmpty(), "clearing discards pending detail reads");
        check(StorageLiveLabels.inRange(128 * 128, 128), "range includes its boundary");
        check(!StorageLiveLabels.inRange(128 * 128 + 1, 128), "range excludes farther storage");
        check(StorageLiveLabels.inRange(1_000_000, 0), "zero range allows all distances");
        check(!StorageLiveLabels.inRange(Double.NaN, 0), "unlimited range rejects invalid distance");
        labels.clear();
        var mutable = new BlockPos.MutableBlockPos(1, 2, 3);
        labels.offer("Shelf", null, 1, 2, 3, 1, 1, 1, mutable, ReceivedItemFinder.Source.Shelf);
        mutable.set(9, 9, 9);
        check(labels.nearestFirst().getFirst().blockPos().equals(new BlockPos(1, 2, 3)),
            "block provenance remains stable for duplicate-label suppression");
        check(labels.nearestFirst().getFirst().itemSource() == ReceivedItemFinder.Source.Shelf,
            "source identity is retained for duplicate-label suppression");
        var shelfLabel = labels.nearestFirst().getFirst();
        check(StorageLiveLabels.compactText(shelfLabel, 64).equals("Shelf · 1 block · 62 below"),
            "depth uses the storage block level rather than the label anchor");
        check(StorageLiveLabels.verticalOffset(0, -4).equals("4 above")
            && StorageLiveLabels.verticalOffset(-30, -30).equals("same level"), "above and same level stay correct below Y zero");
        check(StorageLiveLabels.compactText(nearest.getFirst(), 64).equals(StorageLiveLabels.compactText(nearest.getFirst())),
            "positions without a storage block level do not claim a depth");
        check(StorageLiveLabels.sameSource(shelfLabel, ReceivedItemFinder.Source.Shelf), "same-source match can replace the live label");
        check(!StorageLiveLabels.sameSource(shelfLabel, ReceivedItemFinder.Source.ShulkerItem), "shulker item does not hide a block label");
        check(!StorageLiveLabels.sameSource(shelfLabel, null), "no placed marker leaves the live label visible");
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
