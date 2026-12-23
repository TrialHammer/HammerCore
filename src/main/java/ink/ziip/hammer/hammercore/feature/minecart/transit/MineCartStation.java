package ink.ziip.hammer.hammercore.feature.minecart.transit;

import org.jetbrains.annotations.Nullable;

import java.util.Collection;

/**
 * A metro station resolved either from a Dynmap marker set (such as {@code line-9:Fanxiang})
 * or from an explicit custom binding on a gate block.
 */
public record MineCartStation(
        String stationKey,
        String stationName,
        String lineId,
        String lineLabel,
        String world,
        double x,
        double y,
        double z
) {

    public MineCartStation {
        if (stationKey == null || stationKey.isBlank()) {
            throw new IllegalArgumentException("stationKey must not be blank");
        }
        if (stationName == null || stationName.isBlank()) {
            throw new IllegalArgumentException("stationName must not be blank");
        }
        lineId = lineId == null ? "" : lineId;
        lineLabel = lineLabel == null ? "" : lineLabel;
        world = world == null ? "" : world;
    }

    public static MineCartStation custom(String name, String world, double x, double y, double z) {
        String trimmed = name.trim();
        return new MineCartStation("custom:" + trimmed, trimmed, "custom", "自定义站点", world, x, y, z);
    }

    public double distanceTo(double ox, double oy, double oz) {
        double dx = x - ox;
        double dy = y - oy;
        double dz = z - oz;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    public double weightedDistanceTo(double ox, double oy, double oz, double yWeight) {
        double dx = x - ox;
        double dy = (y - oy) * yWeight;
        double dz = z - oz;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /**
     * Finds the closest station within {@code maxRadius} (3D Euclidean blocks),
     * ranking candidates by vertical-weighted distance so stacked transfer
     * platforms at different Y levels bind to the right floor's line.
     */
    @Nullable
    public static MineCartStation findNearest(
            Collection<MineCartStation> candidates,
            String world,
            double x,
            double y,
            double z,
            double maxRadius,
            double yWeight
    ) {
        if (candidates == null || candidates.isEmpty() || world == null || maxRadius <= 0) {
            return null;
        }
        MineCartStation best = null;
        double bestWeighted = Double.MAX_VALUE;
        for (MineCartStation station : candidates) {
            if (!world.equals(station.world())) {
                continue;
            }
            double actual = station.distanceTo(x, y, z);
            if (actual > maxRadius) {
                continue;
            }
            double weighted = station.weightedDistanceTo(x, y, z, yWeight);
            if (weighted < bestWeighted
                    || (Double.compare(weighted, bestWeighted) == 0
                    && best != null
                    && station.stationKey().compareTo(best.stationKey()) < 0)) {
                best = station;
                bestWeighted = weighted;
            }
        }
        return best;
    }
}
