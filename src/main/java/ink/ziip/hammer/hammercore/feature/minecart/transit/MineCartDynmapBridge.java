package ink.ziip.hammer.hammercore.feature.minecart.transit;

import ink.ziip.hammer.hammercore.api.util.OptionalPlugins;
import ink.ziip.hammer.hammercore.feature.minecart.gate.MineCartGates;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;
import org.dynmap.DynmapCommonAPI;
import org.dynmap.DynmapCommonAPIListener;
import org.dynmap.markers.CircleMarker;
import org.dynmap.markers.Marker;
import org.dynmap.markers.MarkerAPI;
import org.dynmap.markers.MarkerSet;
import org.dynmap.markers.PolyLineMarker;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * Optional bridge to Dynmap's Marker API.
 *
 * <p>All {@code org.dynmap.*} references live inside {@link DynmapAccess} so the
 * outer class can be loaded safely on servers where Dynmap is not installed.</p>
 */
public final class MineCartDynmapBridge {

    private static final Pattern HTML_TAGS = Pattern.compile("<[^>]+>");

    public record RenderOptions(
            boolean enabled,
            String markerSetId,
            String markerSetLabel,
            boolean hideByDefault,
            List<String> stationSetPrefixes,
            double minCircleRadius,
            double maxCircleRadius,
            int maxFlowLines,
            long minRouteTrips
    ) {
    }

    private final Logger logger;
    private Object listenerHandle;

    public MineCartDynmapBridge(Logger logger) {
        this.logger = logger;
    }

    public void start(Runnable onReady) {
        if (!OptionalPlugins.enabled("dynmap")) {
            return;
        }
        try {
            listenerHandle = DynmapAccess.registerListener(onReady);
        } catch (RuntimeException | LinkageError exception) {
            logger.log(Level.WARNING, "Could not attach Dynmap API listener for minecart transit heatmap", exception);
        }
    }

    public void stop(String heatmapSetId) {
        if (listenerHandle != null) {
            try {
                DynmapAccess.unregisterListener(listenerHandle, heatmapSetId);
            } catch (RuntimeException | LinkageError exception) {
                logger.log(Level.WARNING, "Could not clean up Dynmap transit heatmap layer", exception);
            }
            listenerHandle = null;
        }
    }

    public boolean isAvailable() {
        if (!OptionalPlugins.enabled("dynmap")) {
            return false;
        }
        try {
            return DynmapAccess.markerApi() != null;
        } catch (RuntimeException | LinkageError exception) {
            return false;
        }
    }

    /** Reads all metro station markers from Dynmap sets matching {@code prefixes} (e.g. {@code line-}). */
    public List<MineCartStation> listStations(List<String> prefixes) {
        if (!OptionalPlugins.enabled("dynmap")) {
            return List.of();
        }
        try {
            return DynmapAccess.readStations(prefixes);
        } catch (RuntimeException | LinkageError exception) {
            logger.log(Level.WARNING, "Could not read metro station markers from Dynmap", exception);
            return List.of();
        }
    }

    /** Resolves a station by exact {@code setId:markerId} key or by station display name. */
    @Nullable
    public MineCartStation resolveStation(List<String> prefixes, String query, @Nullable String preferredWorld,
                                          double refX, double refY, double refZ) {
        if (query == null || query.isBlank()) {
            return null;
        }
        String trimmed = query.trim();
        List<MineCartStation> all = listStations(prefixes);
        for (MineCartStation station : all) {
            if (station.stationKey().equalsIgnoreCase(trimmed)) {
                return station;
            }
        }
        List<MineCartStation> byName = new ArrayList<>();
        for (MineCartStation station : all) {
            if (station.stationName().equalsIgnoreCase(trimmed)) {
                byName.add(station);
            }
        }
        if (byName.isEmpty()) {
            return null;
        }
        if (byName.size() == 1 || preferredWorld == null) {
            return byName.getFirst();
        }
        MineCartStation nearest = MineCartStation.findNearest(byName, preferredWorld, refX, refY, refZ, Double.MAX_VALUE, 2.5D);
        return nearest != null ? nearest : byName.getFirst();
    }

    /** Rebuilds the transient {@code metro-heatmap} CircleMarkers and PolyLineMarkers on Dynmap. */
    public boolean renderHeatmap(RenderOptions options, MineCartStatsStore statsStore) {
        if (!options.enabled() || !OptionalPlugins.enabled("dynmap")) {
            return false;
        }
        try {
            return DynmapAccess.render(options, statsStore);
        } catch (RuntimeException | LinkageError exception) {
            logger.log(Level.WARNING, "Could not render metro heatmap markers onto Dynmap", exception);
            return false;
        }
    }

    /**
     * Interpolates a 24-bit RGB color along a 3-stop thermal palette:
     * cool emerald ({@code #22C55E}) -> warm amber ({@code #F59E0B}) -> hot crimson ({@code #EF4444}).
     */
    static int interpolateHeatColor(double ratio) {
        double clamped = Math.max(0.0D, Math.min(1.0D, ratio));
        if (clamped <= 0.5D) {
            return lerpRgb(0x22C55E, 0xF59E0B, clamped * 2.0D);
        }
        return lerpRgb(0xF59E0B, 0xEF4444, (clamped - 0.5D) * 2.0D);
    }

    private static int lerpRgb(int c1, int c2, double t) {
        int r1 = (c1 >> 16) & 0xFF;
        int g1 = (c1 >> 8) & 0xFF;
        int b1 = c1 & 0xFF;
        int r2 = (c2 >> 16) & 0xFF;
        int g2 = (c2 >> 8) & 0xFF;
        int b2 = c2 & 0xFF;
        int r = (int) Math.round(r1 + (r2 - r1) * t);
        int g = (int) Math.round(g1 + (g2 - g1) * t);
        int b = (int) Math.round(b1 + (b2 - b1) * t);
        return (r << 16) | (g << 8) | b;
    }

    static String stripHtml(@Nullable String raw) {
        if (raw == null) {
            return "";
        }
        return HTML_TAGS.matcher(raw).replaceAll("").trim();
    }

    static String escapeHtml(@Nullable String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        return text.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    public static String formatDuration(long seconds) {
        if (seconds < 60) {
            return seconds + "秒";
        }
        long mins = seconds / 60;
        long secs = seconds % 60;
        return secs == 0 ? mins + "分" : mins + "分" + secs + "秒";
    }

    /** Merged geometry for transfer stations sharing the same station name across multiple lines. */
    private record MergedStation(String name, String world, double x, double y, double z, Set<String> lines) {
    }

    private static final class DynmapAccess {

        @Nullable
        static MarkerAPI markerApi() {
            Plugin plugin = Bukkit.getPluginManager().getPlugin("dynmap");
            if (plugin instanceof DynmapCommonAPI api && api.markerAPIInitialized()) {
                return api.getMarkerAPI();
            }
            return null;
        }

        static Object registerListener(Runnable onReady) {
            DynmapCommonAPIListener listener = new DynmapCommonAPIListener() {
                @Override
                public void apiEnabled(DynmapCommonAPI api) {
                    if (onReady != null) {
                        onReady.run();
                    }
                }
            };
            DynmapCommonAPIListener.register(listener);
            return listener;
        }

        static void unregisterListener(Object handle, String heatmapSetId) {
            MarkerAPI api = markerApi();
            if (api != null && heatmapSetId != null && !heatmapSetId.isBlank()) {
                MarkerSet set = api.getMarkerSet(heatmapSetId);
                if (set != null && !set.isMarkerSetPersistent()) {
                    set.deleteMarkerSet();
                }
            }
            if (handle instanceof DynmapCommonAPIListener listener) {
                DynmapCommonAPIListener.unregister(listener);
            }
        }

        static List<MineCartStation> readStations(List<String> prefixes) {
            MarkerAPI api = markerApi();
            if (api == null) {
                return List.of();
            }
            List<String> normalized = new ArrayList<>();
            if (prefixes != null) {
                for (String prefix : prefixes) {
                    if (prefix != null && !prefix.isBlank()) {
                        normalized.add(prefix.trim().toLowerCase(Locale.ROOT));
                    }
                }
            }
            List<MineCartStation> result = new ArrayList<>();
            for (MarkerSet set : api.getMarkerSets()) {
                String setId = set.getMarkerSetID();
                if (setId == null || !matchesPrefix(setId.toLowerCase(Locale.ROOT), normalized)) {
                    continue;
                }
                String lineLabel = stripHtml(set.getMarkerSetLabel());
                if (lineLabel.isBlank()) {
                    lineLabel = setId;
                }
                for (Marker marker : set.getMarkers()) {
                    String name = stripHtml(marker.getLabel());
                    if (name.isBlank()) {
                        name = marker.getMarkerID();
                    }
                    result.add(new MineCartStation(
                            setId + ":" + marker.getMarkerID(),
                            name,
                            setId,
                            lineLabel,
                            marker.getWorld(),
                            marker.getX(),
                            marker.getY(),
                            marker.getZ()
                    ));
                }
            }
            result.sort(Comparator.comparing(MineCartStation::stationName).thenComparing(MineCartStation::stationKey));
            return result;
        }

        static boolean render(RenderOptions options, MineCartStatsStore statsStore) {
            MarkerAPI api = markerApi();
            if (api == null) {
                return false;
            }
            String setId = options.markerSetId();
            MarkerSet set = api.getMarkerSet(setId);
            if (set == null) {
                // Non-persistent (false) so Dynmap never writes generated heatmap geometry into markers.yml!
                set = api.createMarkerSet(setId, options.markerSetLabel(), null, false);
                if (set == null) {
                    return false;
                }
                set.setHideByDefault(options.hideByDefault());
                set.setLayerPriority(15);
            } else {
                set.setMarkerSetLabel(options.markerSetLabel());
                set.setHideByDefault(options.hideByDefault());
            }

            // Clear previous transient shapes before redrawing updated metrics.
            for (CircleMarker old : new ArrayList<>(set.getCircleMarkers())) {
                old.deleteMarker();
            }
            for (PolyLineMarker old : new ArrayList<>(set.getPolyLineMarkers())) {
                old.deleteMarker();
            }

            Map<String, MergedStation> stationMap = buildMergedStations(readStations(options.stationSetPrefixes()));
            if (stationMap.isEmpty()) {
                return true;
            }

            long maxStationHeat = 1L;
            for (String stationName : stationMap.keySet()) {
                long heat = statsStore.stationSummary(stationName).heatScore();
                if (heat > maxStationHeat) {
                    maxStationHeat = heat;
                }
            }

            int idx = 0;
            for (MergedStation station : stationMap.values()) {
                MineCartStatsStore.StationSummary summary = statsStore.stationSummary(station.name());
                int gateCount = MineCartGates.countForStationName(station.name());
                if (summary.heatScore() <= 0 && gateCount <= 0) {
                    continue;
                }
                double ratio = summary.heatScore() <= 0 ? 0.0D
                        : Math.sqrt((double) summary.heatScore() / (double) maxStationHeat);
                double radius = options.minCircleRadius()
                        + ratio * Math.max(0.0D, options.maxCircleRadius() - options.minCircleRadius());
                int color = summary.heatScore() <= 0 ? 0x64748B : interpolateHeatColor(ratio);
                double fillOpacity = summary.heatScore() <= 0 ? 0.16D : (0.24D + 0.28D * ratio);

                String markerId = "heat_station_" + (++idx);
                String label = station.name() + " (热度 " + summary.heatScore() + ")";
                CircleMarker circle = set.createCircleMarker(
                        markerId, label, false, station.world(),
                        station.x(), station.y(), station.z(),
                        radius, radius, false);
                if (circle != null) {
                    circle.setLineStyle(2, 0.85D, color);
                    circle.setFillStyle(fillOpacity, color);
                    circle.setDescription(buildStationPopup(station, summary, gateCount, statsStore));
                }
            }

            List<MineCartStatsStore.CorridorSummary> corridors = statsStore.topCorridors(
                    options.maxFlowLines(), Math.max(1L, options.minRouteTrips()));
            long maxCorridorTrips = corridors.isEmpty() ? 1L : Math.max(1L, corridors.getFirst().totalTrips());
            int lineIdx = 0;
            for (MineCartStatsStore.CorridorSummary corridor : corridors) {
                MergedStation a = stationMap.get(corridor.stationA());
                MergedStation b = stationMap.get(corridor.stationB());
                if (a == null || b == null || !a.world().equals(b.world())) {
                    continue;
                }
                double ratio = Math.sqrt((double) corridor.totalTrips() / (double) maxCorridorTrips);
                int weight = 2 + (int) Math.round(ratio * 5.0D);
                double opacity = 0.45D + 0.43D * ratio;
                int color = interpolateHeatColor(ratio);

                String lineId = "heat_flow_" + (++lineIdx);
                String label = corridor.stationA() + " ↔ " + corridor.stationB() + " (" + corridor.totalTrips() + " 人次)";
                PolyLineMarker line = set.createPolyLineMarker(
                        lineId, label, false, a.world(),
                        new double[]{a.x(), b.x()},
                        new double[]{a.y(), b.y()},
                        new double[]{a.z(), b.z()},
                        false);
                if (line != null) {
                    line.setLineStyle(weight, opacity, color);
                    line.setDescription(buildCorridorPopup(corridor));
                }
            }
            return true;
        }

        private static Map<String, MergedStation> buildMergedStations(Collection<MineCartStation> rawStations) {
            Map<String, List<MineCartStation>> grouped = new LinkedHashMap<>();
            for (MineCartStation station : rawStations) {
                grouped.computeIfAbsent(station.stationName(), k -> new ArrayList<>()).add(station);
            }
            // Include custom gate-bound stations that do not yet exist in Dynmap markers.yml
            for (MineCartGates.Gate gate : MineCartGates.sorted()) {
                if (gate.hasStation() && !grouped.containsKey(gate.stationName())) {
                    grouped.computeIfAbsent(gate.stationName(), k -> new ArrayList<>()).add(
                            new MineCartStation(
                                    gate.stationKey() != null ? gate.stationKey() : "custom:" + gate.stationName(),
                                    gate.stationName(),
                                    "custom",
                                    gate.lineLabel() != null ? gate.lineLabel() : "自定义站点",
                                    gate.world(),
                                    gate.x() + 0.5D,
                                    gate.y(),
                                    gate.z() + 0.5D
                            ));
                }
            }
            Map<String, MergedStation> merged = new LinkedHashMap<>();
            for (Map.Entry<String, List<MineCartStation>> entry : grouped.entrySet()) {
                List<MineCartStation> list = entry.getValue();
                String world = list.getFirst().world();
                double sx = 0, sy = 0, sz = 0;
                int count = 0;
                Set<String> lines = new LinkedHashSet<>();
                for (MineCartStation s : list) {
                    if (!world.equals(s.world())) {
                        continue;
                    }
                    sx += s.x();
                    sy += s.y();
                    sz += s.z();
                    count++;
                    if (!s.lineLabel().isBlank()) {
                        lines.add(s.lineLabel());
                    }
                }
                if (count > 0) {
                    merged.put(entry.getKey(), new MergedStation(
                            entry.getKey(), world, sx / count, sy / count, sz / count, lines));
                }
            }
            return merged;
        }

        private static String buildStationPopup(
                MergedStation station,
                MineCartStatsStore.StationSummary summary,
                int gateCount,
                MineCartStatsStore statsStore
        ) {
            String lines = station.lines().isEmpty() ? "未分组线路" : String.join(" / ", station.lines());
            StringBuilder sb = new StringBuilder(512);
            sb.append("<div style=\"min-width:210px;font-family:sans-serif;line-height:1.5;\">");
            sb.append("<div style=\"font-size:14px;font-weight:bold;\">🚇 ")
                    .append(escapeHtml(station.name())).append("</div>");
            sb.append("<div style=\"font-size:12px;color:#64748b;margin-bottom:6px;\">")
                    .append(escapeHtml(lines)).append(" · 已绑闸机 ").append(gateCount).append(" 台</div>");
            sb.append("<hr style=\"border:none;border-top:1px solid #cbd5e1;margin:4px 0;\"/>");
            sb.append("<div style=\"font-size:12px;\">");
            sb.append("总行程客流：<b>").append(summary.totalTraffic()).append("</b> 人次")
                    .append("（近7日 <b>").append(summary.recent7dTraffic()).append("</b>）<br/>");
            sb.append("出发上车：<b>").append(summary.boardings()).append("</b> · 到达下车：<b>")
                    .append(summary.alightings()).append("</b><br/>");
            sb.append("闸机刷卡：进站 ").append(summary.tapIns()).append(" / 出站 ").append(summary.tapOuts());
            sb.append("</div>");

            List<MineCartStatsStore.RouteSummary> outbound = statsStore.topOutboundFrom(station.name(), 3);
            if (!outbound.isEmpty()) {
                sb.append("<div style=\"font-size:12px;margin-top:6px;\"><b>热门去向：</b><br/>");
                for (MineCartStatsStore.RouteSummary r : outbound) {
                    sb.append("→ ").append(escapeHtml(r.destName()))
                            .append(" (").append(r.trips()).append(" 次)<br/>");
                }
                sb.append("</div>");
            }
            List<MineCartStatsStore.RouteSummary> inbound = statsStore.topInboundTo(station.name(), 3);
            if (!inbound.isEmpty()) {
                sb.append("<div style=\"font-size:12px;margin-top:4px;\"><b>热门来源：</b><br/>");
                for (MineCartStatsStore.RouteSummary r : inbound) {
                    sb.append("← ").append(escapeHtml(r.originName()))
                            .append(" (").append(r.trips()).append(" 次)<br/>");
                }
                sb.append("</div>");
            }
            sb.append("</div>");
            return sb.toString();
        }

        private static String buildCorridorPopup(MineCartStatsStore.CorridorSummary corridor) {
            StringBuilder sb = new StringBuilder(256);
            sb.append("<div style=\"min-width:190px;font-family:sans-serif;line-height:1.5;\">");
            sb.append("<div style=\"font-size:14px;font-weight:bold;\">🛤 ")
                    .append(escapeHtml(corridor.stationA())).append(" ↔ ")
                    .append(escapeHtml(corridor.stationB())).append("</div>");
            sb.append("<hr style=\"border:none;border-top:1px solid #cbd5e1;margin:4px 0;\"/>");
            sb.append("<div style=\"font-size:12px;\">");
            sb.append("双向总客流：<b>").append(corridor.totalTrips()).append("</b> 人次")
                    .append("（近7日 <b>").append(corridor.recent7dTrips()).append("</b>）<br/>");
            sb.append(escapeHtml(corridor.stationA())).append(" → ").append(escapeHtml(corridor.stationB()))
                    .append("：<b>").append(corridor.aToB()).append("</b> 次<br/>");
            sb.append(escapeHtml(corridor.stationB())).append(" → ").append(escapeHtml(corridor.stationA()))
                    .append("：<b>").append(corridor.bToA()).append("</b> 次<br/>");
            if (corridor.avgDurationSeconds() > 0) {
                sb.append("平均耗时：").append(formatDuration(corridor.avgDurationSeconds()));
            }
            sb.append("</div></div>");
            return sb.toString();
        }

        private static boolean matchesPrefix(String setIdLower, List<String> prefixes) {
            if (prefixes.isEmpty()) {
                return setIdLower.startsWith("line-");
            }
            for (String prefix : prefixes) {
                if (setIdLower.startsWith(prefix)) {
                    return true;
                }
            }
            return false;
        }
    }
}
