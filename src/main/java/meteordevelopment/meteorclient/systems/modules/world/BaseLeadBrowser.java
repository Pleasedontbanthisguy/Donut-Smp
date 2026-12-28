/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.world;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Sorts and filters candidates without changing the scanner or its automated surveys. */
final class BaseLeadBrowser {
    enum Order { Strongest, Nearest, Farthest }

    private BaseLeadBrowser() {}

    static List<BaseLeadClusters.Lead> select(List<BaseLeadClusters.Lead> leads, Order order, int minimum,
                                              boolean includeGenerated, double x, double y, double z) {
        List<BaseLeadClusters.Lead> selected = new ArrayList<>();
        for (var lead : leads) {
            if (lead.score() >= minimum && (includeGenerated || !lead.generatedNearby())) selected.add(lead);
        }
        Comparator<BaseLeadClusters.Lead> comparator = BaseLeadClusters.STRONGEST;
        if (order != Order.Strongest && Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z)) {
            var distance = Comparator.comparingDouble((BaseLeadClusters.Lead lead) -> distanceSquared(lead, x, y, z));
            if (order == Order.Farthest) distance = distance.reversed();
            comparator = distance.thenComparing(BaseLeadClusters.STRONGEST);
        }
        selected.sort(comparator);
        return List.copyOf(selected);
    }

    static List<BaseLeadClusters.Lead> visible(List<BaseLeadClusters.Lead> candidates, Order order, int minimum,
                                               boolean includeGenerated, double x, double y, double z, int limit) {
        return BaseLeadClusters.distinct(select(candidates, order, minimum, includeGenerated, x, y, z), limit);
    }

    static double distanceSquared(BaseLeadClusters.Lead lead, double x, double y, double z) {
        double dx = lead.anchor().getX() + 0.5 - x, dy = lead.anchor().getY() + 0.5 - y, dz = lead.anchor().getZ() + 0.5 - z;
        return dx * dx + dy * dy + dz * dz;
    }
}
