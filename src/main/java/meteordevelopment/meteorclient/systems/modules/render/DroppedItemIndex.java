/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.render;

import it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap;

import java.util.Iterator;
import java.util.function.ToIntFunction;

/** One world's loaded drops. Updates use the client entity lifecycle, with periodic reconciliation. */
final class DroppedItemIndex<T> implements Iterable<T> {
    private static final int RECONCILE_TICKS = 120;

    private final Class<T> type;
    private final ToIntFunction<T> id;
    private final Int2ObjectLinkedOpenHashMap<T> drops = new Int2ObjectLinkedOpenHashMap<>();
    private long nextReconcileAt;

    DroppedItemIndex(Class<T> type, ToIntFunction<T> id) {
        this.type = type;
        this.id = id;
    }

    void added(T drop) {
        drops.put(id.applyAsInt(drop), drop);
    }

    void removed(T drop) {
        int key = id.applyAsInt(drop);
        if (drops.get(key) == drop) drops.remove(key);
    }

    boolean reconciliationDue(long tick) {
        return tick >= nextReconcileAt;
    }

    void reconcile(long tick, Iterable<?> loadedEntities) {
        drops.clear();
        for (Object entity : loadedEntities) {
            if (type.isInstance(entity)) added(type.cast(entity));
        }
        nextReconcileAt = tick + RECONCILE_TICKS;
    }

    void clear() {
        drops.clear();
        nextReconcileAt = 0;
    }

    @Override
    public Iterator<T> iterator() {
        return drops.values().iterator();
    }
}
