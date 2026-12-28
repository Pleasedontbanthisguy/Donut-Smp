package meteordevelopment.meteorclient.systems.modules.render;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockEventPacket;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityTypes;

public class StoragePacketReportsTest {
    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var packet = new ClientboundBlockEventPacket(new BlockPos(1, 2, 3), Blocks.CHEST, 1, 2);
        assert StoragePacketReports.actionType(packet.getBlock(), packet.getB0(), packet.getB1()) == BlockEntityTypes.CHEST;
        assert StoragePacketReports.actionType(Blocks.TRAPPED_CHEST, 1, 0) == BlockEntityTypes.TRAPPED_CHEST;
        assert StoragePacketReports.actionType(Blocks.ENDER_CHEST, 1, 1) == BlockEntityTypes.ENDER_CHEST;
        assert StoragePacketReports.actionType(Blocks.DYED_SHULKER_BOX.red(), 1, 1) == BlockEntityTypes.SHULKER_BOX;
        assert StoragePacketReports.actionType(Blocks.PISTON, 1, 1) == null;
        assert StoragePacketReports.actionType(Blocks.CHEST, 2, 1) == null;
        assert StoragePacketReports.actionType(Blocks.CHEST, 1, -1) == null;
        assert StoragePacketReports.activityLabel("chest", 2).equals("chest: reported open (count 2)");
        assert StoragePacketReports.activityLabel("chest", 0).equals("chest: reported closed");

        StoragePacketReports reports = new StoragePacketReports();
        BlockPos.MutableBlockPos mutable = new BlockPos.MutableBlockPos(1, 2, 3);
        reports.add(mutable, BlockEntityTypes.CHEST, "first", 0);
        mutable.set(4, 5, 6);
        assert reports.reports().iterator().next().pos().equals(new BlockPos(1, 2, 3));
        reports.add(new BlockPos(2, 2, 3), BlockEntityTypes.CHEST, "other", 10);
        reports.add(new BlockPos(1, 2, 3), BlockEntityTypes.CHEST, "latest", 20);
        assert reports.newestFirst().iterator().next().label().equals("latest");
        assert reports.reports().iterator().next().label().equals("other");
        reports.expire(30, 15);
        assert reports.reports().size() == 1;
        assert reports.reports().iterator().next().label().equals("latest");
        reports.expire(35, 15);
        assert reports.reports().isEmpty();
        for (int i = 0; i <= StoragePacketReports.CAPACITY; i++) reports.add(new BlockPos(i, 0, 0), BlockEntityTypes.CHEST, "report", i);
        assert reports.reports().size() == StoragePacketReports.CAPACITY;
        assert reports.reports().iterator().next().pos().getX() == 1;
        reports.clear();
        assert reports.reports().isEmpty();
        var first = new BlockPos(-17, -10, 32);
        var second = new BlockPos(1, 2, 3);
        var chest = StorageBlockStates.type(Blocks.CHEST.defaultBlockState());
        var barrel = StorageBlockStates.type(Blocks.BARREL.defaultBlockState());
        reports.observeBlockState(first, chest, true, true, "unloaded state", 100);
        assert reports.reports().size() == 1 && reports.reports().iterator().next().blockState();
        reports.observeBlockState(first, null, false, true, "", 101);
        assert reports.reports().isEmpty() : "new non-storage update clears old report";
        reports.observeBlockState(first, chest, true, true, "state", 102);
        reports.observeBlockState(first, barrel, false, true, "filtered", 103);
        assert reports.reports().isEmpty() : "new filtered state clears old report";
        reports.add(first, chest, "lid event", 104);
        reports.observeBlockState(first, chest, true, false, "loaded state", 105);
        assert reports.reports().iterator().next().label().equals("lid event") : "loaded matching update preserves lid report";
        reports.observeBlockState(first, barrel, true, false, "loaded replacement", 106);
        assert reports.reports().isEmpty() : "loaded replacement removes stale report";
        reports.observeBlockState(first, chest, true, true, "state", 107);
        reports.add(second, chest, "lid event", 108);
        reports.clearBlockStates();
        assert reports.reports().size() == 1 && reports.reports().iterator().next().pos().equals(second)
            : "disabling unloaded updates preserves other packet reports";
        reports.observeBlockState(first, chest, true, true, "state", 109);
        reports.expire(119, 10);
        assert reports.reports().isEmpty() : "state reports expire with other packet reports";
        var stale = new BlockPos(-17, -10, 32);
        var matching = new BlockPos(-18, -10, 33);
        var stateOnly = new BlockPos(-19, -10, 34);
        var otherChunk = new BlockPos(-33, -10, 32);
        reports.add(stale, chest, "old event", 120);
        reports.add(matching, chest, "matching event", 121);
        reports.observeBlockState(stateOnly, chest, true, true, "unloaded state", 122);
        reports.add(otherChunk, chest, "other chunk event", 123);
        reports.reconcileChunk(new ChunkPos(-2, 2), pos -> pos.equals(stale) ? null : chest);
        assert reports.reports().size() == 2 : "chunk refresh clears contradicted and superseded state reports";
        assert reports.reports().stream().anyMatch(report -> report.pos().equals(matching))
            : "matching action is retained";
        assert reports.reports().stream().anyMatch(report -> report.pos().equals(otherChunk))
            : "reports from other chunks remain";
        reports.clear();
        var recent = new BlockPos(10, 20, 30);
        var older = new BlockPos(11, 20, 30);
        reports.add(recent, chest, "recent", 200);
        reports.add(older, chest, "older", 150);
        assert reports.newestFirst().iterator().next().pos().equals(recent)
            : "out-of-order observations remain ordered by their timestamps";
        reports.expire(220, 50);
        assert reports.reports().size() == 1 && reports.reports().iterator().next().pos().equals(recent)
            : "an out-of-order timestamp must not prevent expiry of an older report";
        reports.add(recent, chest, "stale replacement", 199);
        assert reports.reports().iterator().next().label().equals("recent")
            : "older timestamps must not replace newer evidence at the same position";
        reports.observeBlockState(recent, null, false, false, "", 198);
        assert reports.reports().size() == 1 : "older block updates must not clear newer evidence";
        reports.clear();
        for (int i = 1; i <= StoragePacketReports.CAPACITY; i++) {
            reports.add(new BlockPos(i, 0, 0), chest, "newer", i);
        }
        reports.add(BlockPos.ZERO, chest, "late oldest", 0);
        assert reports.reports().size() == StoragePacketReports.CAPACITY
            && reports.reports().stream().noneMatch(report -> report.pos().equals(BlockPos.ZERO))
            : "a late oldest observation cannot evict more recent evidence";
        reports.clear();
        reports.add(recent, chest, "future", Long.MAX_VALUE);
        reports.expire(0, 10);
        assert reports.reports().size() == 1 : "future timestamps do not expire on overflow";
        reports.clear();
        reports.add(recent, chest, "past", Long.MIN_VALUE);
        reports.expire(Long.MAX_VALUE, 10);
        assert reports.reports().isEmpty() : "elapsed-time overflow still expires old evidence";
        System.out.println("Storage packet report checks passed");
    }
}
