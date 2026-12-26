/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.gui.menu;

public final class V3PanelLayout {
    private V3PanelLayout() {}

    /** Fairly share vertical space while letting short panels keep their natural height. */
    public static double[] contentLimits(double[] frames, double[] content, double height, double gap) {
        if (frames.length != content.length || !Double.isFinite(height) || !Double.isFinite(gap) || height < 0 || gap < 0) throw new IllegalArgumentException();
        int n = frames.length;
        double available = height - gap * Math.max(0, n - 1);
        double[] result = new double[n];
        boolean[] pending = new boolean[n];
        int remaining = 0;
        for (int i = 0; i < n; i++) {
            if (!Double.isFinite(frames[i]) || !Double.isFinite(content[i]) || frames[i] < 0 || content[i] < 0) throw new IllegalArgumentException();
            double minimum = Math.min(1, content[i]);
            available -= frames[i] + minimum;
            result[i] = minimum;
            if (content[i] > minimum) {
                pending[i] = true;
                remaining++;
            }
        }
        if (available < 0) return null;
        while (remaining > 0) {
            double share = available / remaining;
            boolean settled = false;
            for (int i = 0; i < n; i++) {
                if (!pending[i]) continue;
                double need = content[i] - result[i];
                if (need <= share) {
                    result[i] += need;
                    available -= need;
                    pending[i] = false;
                    remaining--;
                    settled = true;
                }
            }
            if (!settled) {
                for (int i = 0; i < n; i++) if (pending[i]) result[i] += share;
                break;
            }
        }
        return result;
    }
}
