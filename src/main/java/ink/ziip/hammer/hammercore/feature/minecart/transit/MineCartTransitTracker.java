package ink.ziip.hammer.hammercore.feature.minecart.transit;

import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks each player's active metro ride from origin turnstile (or boarding
 * platform) to destination turnstile (or alighting platform), filtering out
 * accidental same-station gate clicks and rapid spam.
 */
public final class MineCartTransitTracker {

    public record ActiveTrip(
            MineCartStation origin,
            String originWorld,
            double originX,
            double originY,
            double originZ,
            long startedAt,
            boolean boarded,
            @Nullable MineCartStation candidateDest,
            @Nullable String destWorld,
            double destX,
            double destY,
            double destZ,
            long alightedAt
    ) {
        ActiveTrip markBoarded() {
            return boarded ? this : new ActiveTrip(
                    origin, originWorld, originX, originY, originZ, startedAt,
                    true, candidateDest, destWorld, destX, destY, destZ, alightedAt);
        }

        ActiveTrip withCandidateDest(MineCartStation station, String world, double x, double y, double z, long now) {
            return new ActiveTrip(
                    origin, originWorld, originX, originY, originZ, startedAt,
                    true, station, world, x, y, destZOr(z), now);
        }

        private static double destZOr(double z) {
            return z;
        }
    }

    private final MineCartStatsStore store;
    private final Map<UUID, ActiveTrip> activeTrips = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastRecordedTripAt = new ConcurrentHashMap<>();
    private volatile double minTripDistance = 32.0D;
    private volatile long tripCooldownMillis = 15_000L;

    public MineCartTransitTracker(MineCartStatsStore store) {
        this.store = store;
    }

    public void configure(double minTripDistance, long tripCooldownMillis) {
        this.minTripDistance = Math.max(0.0D, minTripDistance);
        this.tripCooldownMillis = Math.max(0L, tripCooldownMillis);
    }

    public MineCartStatsStore store() {
        return store;
    }

    @Nullable
    public ActiveTrip activeTripOf(UUID playerUuid) {
        return activeTrips.get(playerUuid);
    }

    /** Called when a player claims an issued cart (either at a gate or near a station). */
    public void onClaim(
            UUID playerUuid,
            @Nullable String gateKey,
            @Nullable MineCartStation originStation,
            String world,
            double x,
            double y,
            double z,
            long nowMillis
    ) {
        if (gateKey != null) {
            store.recordGateTap(gateKey, originStation == null ? null : originStation.stationName(), true, nowMillis);
        }
        if (originStation != null) {
            activeTrips.put(playerUuid, new ActiveTrip(
                    originStation, world, x, y, z, nowMillis,
                    false, null, null, 0, 0, 0, 0L));
        } else {
            activeTrips.remove(playerUuid);
        }
    }

    /** Called when a player enters an issued minecart. */
    public void onBoard(
            UUID playerUuid,
            @Nullable MineCartStation nearbyStation,
            String world,
            double x,
            double y,
            double z,
            long nowMillis
    ) {
        ActiveTrip current = activeTrips.get(playerUuid);
        if (current != null) {
            activeTrips.put(playerUuid, current.markBoarded());
            return;
        }
        if (nearbyStation != null) {
            activeTrips.put(playerUuid, new ActiveTrip(
                    nearbyStation, world, x, y, z, nowMillis,
                    true, null, null, 0, 0, 0, 0L));
        }
    }

    /** Called when a player dismounts an issued minecart. */
    public void onDismount(
            UUID playerUuid,
            @Nullable MineCartStation nearbyStation,
            String world,
            double x,
            double y,
            double z,
            long nowMillis
    ) {
        ActiveTrip current = activeTrips.get(playerUuid);
        if (current == null || !current.boarded() || nearbyStation == null) {
            return;
        }
        if (current.origin().stationName().equalsIgnoreCase(nearbyStation.stationName())) {
            return;
        }
        if (current.originWorld().equals(world)
                && distance(current.originX(), current.originY(), current.originZ(), x, y, z) < minTripDistance) {
            return;
        }
        activeTrips.put(playerUuid, current.withCandidateDest(nearbyStation, world, x, y, z, nowMillis));
    }

    /**
     * Called when a player returns their cart at a gate. Finalizes and stores an
     * OD trip when the player actually rode between two distinct stations.
     */
    public Optional<MineCartStatsStore.CompletedTrip> onGateRecover(
            UUID playerUuid,
            String playerName,
            @Nullable String gateKey,
            @Nullable MineCartStation exitStation,
            String world,
            double x,
            double y,
            double z,
            long nowMillis
    ) {
        ActiveTrip trip = activeTrips.remove(playerUuid);
        MineCartStation resolvedExit = exitStation != null ? exitStation : (trip != null ? trip.candidateDest() : null);
        if (gateKey != null) {
            store.recordGateTap(gateKey, resolvedExit == null ? null : resolvedExit.stationName(), false, nowMillis);
        }
        if (trip == null || !trip.boarded() || resolvedExit == null) {
            return Optional.empty();
        }
        return finalizeTrip(playerUuid, playerName, trip, resolvedExit, world, x, y, z, nowMillis, "GATE");
    }

    /**
     * Called when a claim ends outside a gate (command recover, destruction,
     * idle timeout, or logout). Settles any pending station arrival captured on
     * dismount so genuine platform-to-platform rides are still counted.
     */
    public Optional<MineCartStatsStore.CompletedTrip> onNonGateRelease(
            UUID playerUuid,
            String playerName,
            long nowMillis
    ) {
        ActiveTrip trip = activeTrips.remove(playerUuid);
        if (trip == null || !trip.boarded() || trip.candidateDest() == null) {
            return Optional.empty();
        }
        long endMillis = trip.alightedAt() > 0 ? trip.alightedAt() : nowMillis;
        String endWorld = trip.destWorld() != null ? trip.destWorld() : trip.candidateDest().world();
        return finalizeTrip(playerUuid, playerName, trip, trip.candidateDest(),
                endWorld, trip.destX(), trip.destY(), trip.destZ(), endMillis, "AUTO");
    }

    private Optional<MineCartStatsStore.CompletedTrip> finalizeTrip(
            UUID playerUuid,
            String playerName,
            ActiveTrip trip,
            MineCartStation dest,
            String endWorld,
            double endX,
            double endY,
            double endZ,
            long endedAt,
            String closeType
    ) {
        if (trip.origin().stationName().equalsIgnoreCase(dest.stationName())) {
            return Optional.empty();
        }
        if (trip.originWorld().equals(endWorld)
                && distance(trip.originX(), trip.originY(), trip.originZ(), endX, endY, endZ) < minTripDistance) {
            return Optional.empty();
        }
        Long prev = lastRecordedTripAt.get(playerUuid);
        if (prev != null && endedAt - prev < tripCooldownMillis) {
            return Optional.empty();
        }
        lastRecordedTripAt.put(playerUuid, endedAt);
        pruneCooldowns(endedAt);

        MineCartStatsStore.CompletedTrip completed = new MineCartStatsStore.CompletedTrip(
                playerUuid,
                playerName == null || playerName.isBlank() ? playerUuid.toString() : playerName,
                trip.origin().stationKey(),
                trip.origin().stationName(),
                trip.origin().lineLabel(),
                dest.stationKey(),
                dest.stationName(),
                dest.lineLabel(),
                trip.startedAt(),
                Math.max(trip.startedAt(), endedAt),
                closeType
        );
        store.recordTrip(completed);
        return Optional.of(completed);
    }

    private void pruneCooldowns(long now) {
        if (lastRecordedTripAt.size() < 512) {
            return;
        }
        lastRecordedTripAt.entrySet().removeIf(entry -> now - entry.getValue() > 300_000L);
    }

    private static double distance(double x1, double y1, double z1, double x2, double y2, double z2) {
        double dx = x1 - x2;
        double dy = y1 - y2;
        double dz = z1 - z2;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
