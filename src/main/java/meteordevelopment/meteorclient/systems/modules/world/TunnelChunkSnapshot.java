package meteordevelopment.meteorclient.systems.modules.world;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import org.jspecify.annotations.Nullable;

/** Reuses chunk lookups only during one synchronous route search or preview. */
final class TunnelChunkSnapshot<C> {
    @FunctionalInterface
    interface Lookup<C> {
        @Nullable C get(int x, int z);
    }

    private record Entry<C>(@Nullable C chunk) {}

    private final Lookup<C> lookup;
    private final Long2ObjectOpenHashMap<Entry<C>> chunks = new Long2ObjectOpenHashMap<>();
    private long lastKey;
    private @Nullable Entry<C> last;

    TunnelChunkSnapshot(Lookup<C> lookup) {
        this.lookup = lookup;
    }

    @Nullable C get(BlockPos pos) {
        int x = pos.getX() >> 4, z = pos.getZ() >> 4;
        long key = ChunkPos.pack(x, z);
        var entry = key == lastKey ? last : null;
        if (entry != null) return entry.chunk();

        entry = chunks.get(key);
        if (entry == null) {
            // Cache a miss for this pass too. A later pass can observe the chunk arriving.
            entry = new Entry<>(lookup.get(x, z));
            chunks.put(key, entry);
        }
        lastKey = key;
        last = entry;
        return entry.chunk();
    }
}
