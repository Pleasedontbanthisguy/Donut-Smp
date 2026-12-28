/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;

import java.util.HashSet;
import java.util.Set;

public final class FreecamTunnelShapeTest {
    private static final int Y = -34;

    private static final class Fixture implements FreecamTunnelShape.Terrain {
        final Set<BlockPos> air = new HashSet<>();
        final Set<BlockPos> unavailable = new HashSet<>();

        void opening(int x, int z, int height) {
            for (int i = 0; i < height; i++) air.add(new BlockPos(x, Y + i, z));
        }

        @Override
        public int block(int x, int y, int z) {
            var pos = new BlockPos(x, y, z);
            if (unavailable.contains(pos)) return 0;
            return air.contains(pos) ? FreecamTunnelShape.AIR : FreecamTunnelShape.SOLID;
        }

        boolean tunnelsAt(int x, int z) { return FreecamTunnelShape.matches(this, x, Y, z); }
    }

    public static void main(String[] args) {
        var distant = new ChunkPos(-22, 10);
        check(!FreecamTunnelOverlay.includesColumn(distant, -1, 0, 6)
            && FreecamTunnelOverlay.includesColumn(distant, -1, 0, 32),
            "the wider radius reaches loaded columns beyond the old limit");
        check(FreecamTunnelOverlay.includesColumn(distant, 100, 100, 0),
            "all-loaded mode does not restrict camera distance");

        for (int height : new int[] { 2, 3 }) {
            Fixture straight = new Fixture();
            for (int x = -17; x <= -15; x++) straight.opening(x, 0, height);
            check(straight.tunnelsAt(-16, 0), "a tunnel crosses a negative chunk border");
            check(straight.tunnelsAt(-17, 0) && straight.tunnelsAt(-15, 0), "the end of an enclosed passage stays visible");
            straight.unavailable.add(new BlockPos(-17, Y, 1));
            check(!straight.tunnelsAt(-16, 0), "unavailable terrain cannot supply a tunnel wall");
        }

        Fixture corner = new Fixture();
        corner.opening(0, 0, 2);
        corner.opening(1, 0, 2);
        corner.opening(0, -1, 2);
        check(corner.tunnelsAt(0, 0), "an enclosed turn is recognized");
        corner.opening(1, -1, 2);
        check(!corner.tunnelsAt(0, 0), "a square room does not count as a turn");

        Fixture cave = new Fixture();
        for (int z = -4; z <= 4; z++) for (int x = -4; x <= 4; x++) cave.opening(x, z, 3);
        check(!cave.tunnelsAt(0, 0), "a wide cave does not get filled with tunnel markers");
        Fixture hole = new Fixture();
        hole.opening(0, 0, 2);
        hole.opening(1, 0, 2);
        check(!hole.tunnelsAt(0, 0), "a short pocket does not count");
    }

    private static void check(boolean passed, String message) {
        if (!passed) throw new AssertionError(message);
    }
}
