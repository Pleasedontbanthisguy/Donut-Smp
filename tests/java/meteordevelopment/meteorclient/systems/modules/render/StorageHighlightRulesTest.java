package meteordevelopment.meteorclient.systems.modules.render;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;

public final class StorageHighlightRulesTest {
    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();

        BlockPos pos = new BlockPos(-17, -23, 35);
        AABB full = new AABB(pos);
        var stand = Blocks.BREWING_STAND.defaultBlockState();
        AABB fitted = StorageHighlightRules.outlineBounds(pos, stand.getShape(EmptyBlockGetter.INSTANCE, pos), full);
        check(fitted.minX >= full.minX && fitted.maxX <= full.maxX && fitted.minY >= full.minY
            && fitted.maxY <= full.maxY && fitted.minZ >= full.minZ && fitted.maxZ <= full.maxZ,
            "outline is translated to the block's world coordinates");
        check(fitted.getXsize() * fitted.getYsize() * fitted.getZsize() < 1, "brewing stand isn't a full cube");
        check(StorageHighlightRules.outlineBounds(pos, Shapes.empty(), full) == full,
            "a block with no outline still has a marker");

        Vec3 camera = new Vec3(-13.5, -22.5, 35.5);
        check(StorageHighlightRules.inRange(camera, -16.5, -18.5, 35.5, 5), "range includes its 3D boundary");
        check(!StorageHighlightRules.inRange(camera, -16.5, -17.5, 35.5, 5), "vertical distance can exceed the range");
        check(StorageHighlightRules.inRange(camera, 300, 64, -500, 0), "zero keeps unlimited markers");
        check(!StorageHighlightRules.isModdedContainer(new HopperBlockEntity(pos, Blocks.HOPPER.defaultBlockState())),
            "modded recognition does not override normal vanilla type selection");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
