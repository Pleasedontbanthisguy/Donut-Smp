/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

/** Recognizes narrow passages using only available terrain. */
final class FreecamTunnelShape {
    static final int AIR = 1, SOLID = 2;
    private static final int[] DX = { 1, 0, -1, 0 };
    private static final int[] DZ = { 0, 1, 0, -1 };

    interface Terrain {
        int block(int x, int y, int z);
    }

    static boolean matches(Terrain terrain, int x, int y, int z) {
        if (terrain.block(x, y, z) != AIR || terrain.block(x, y + 1, z) != AIR
            || terrain.block(x, y - 1, z) != SOLID) return false;

        int height = terrain.block(x, y + 2, z) == AIR ? 3 : 2;
        if (terrain.block(x, y + height, z) != SOLID) return false;

        for (int direction = 0; direction < 2; direction++) {
            if (!walls(terrain, x, y, z, height, direction)) continue;
            // Two matching neighbors can be on one side, so short dead ends stay visible.
            int opposite = direction + 2;
            if (run(terrain, x, y, z, height, direction, 2)
                || run(terrain, x, y, z, height, opposite, 2)
                || run(terrain, x, y, z, height, direction, 1)
                    && run(terrain, x, y, z, height, opposite, 1)) return true;
        }
        for (int a = 0; a < 4; a++) {
            int b = (a + 1) & 3;
            // A turn has two walled arms, with the two other sides closed.
            if (wall(terrain, x, y, z, height, (a + 2) & 3)
                && wall(terrain, x, y, z, height, (b + 2) & 3)
                && arm(terrain, x, y, z, height, a, b)
                && arm(terrain, x, y, z, height, b, a)) return true;
        }
        return false;
    }

    private static boolean run(Terrain terrain, int x, int y, int z, int height, int dir, int length) {
        for (int step = 1; step <= length; step++) {
            int xx = x + DX[dir] * step, zz = z + DZ[dir] * step;
            if (!opening(terrain, xx, y, zz, height) || !walls(terrain, xx, y, zz, height, dir)) return false;
        }
        return true;
    }

    private static boolean arm(Terrain terrain, int x, int y, int z, int height, int dir, int inside) {
        int xx = x + DX[dir], zz = z + DZ[dir];
        // The inside corner wall is shared by both arms.
        return opening(terrain, xx, y, zz, height)
            && wall(terrain, xx, y, zz, height, inside)
            && wall(terrain, xx, y, zz, height, (inside + 2) & 3);
    }

    private static boolean opening(Terrain terrain, int x, int y, int z, int height) {
        if (terrain.block(x, y - 1, z) != SOLID || terrain.block(x, y + height, z) != SOLID) return false;
        for (int dy = 0; dy < height; dy++) {
            if (terrain.block(x, y + dy, z) != AIR) return false;
        }
        return true;
    }

    private static boolean walls(Terrain terrain, int x, int y, int z, int height, int direction) {
        return wall(terrain, x, y, z, height, (direction + 1) & 3)
            && wall(terrain, x, y, z, height, (direction + 3) & 3);
    }

    private static boolean wall(Terrain terrain, int x, int y, int z, int height, int direction) {
        for (int dy = 0; dy < height; dy++) {
            if (terrain.block(x + DX[direction], y + dy, z + DZ[direction]) != SOLID) return false;
        }
        return true;
    }

    private FreecamTunnelShape() {}
}
