package ink.ziip.hammer.hammercore.command.sub;

import ink.ziip.hammer.hammercore.HammerCore;
import ink.ziip.hammer.hammercore.api.command.BaseSubCommand;
import ink.ziip.hammer.hammercore.feature.minecart.transit.MineCartDynmapBridge;
import ink.ziip.hammer.hammercore.feature.minecart.gate.MineCartGates;
import ink.ziip.hammer.hammercore.feature.minecart.cart.MineCartService;
import ink.ziip.hammer.hammercore.feature.minecart.transit.MineCartStation;
import ink.ziip.hammer.hammercore.feature.minecart.transit.MineCartStatsStore;
import ink.ziip.hammer.hammercore.feature.minecart.transit.MineCartTransitManager;
import ink.ziip.hammer.hammercore.manager.ConfigManager;
import ink.ziip.hammer.hammercore.manager.MessageManager;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * {@code /hammercore minecart [claim|recover|use|status|stats|gate|admin]}.
 */
public class MineCartCommand extends BaseSubCommand {

    private static final String PERMISSION_ADMIN = "hammercore.minecart.admin";
    private static final List<String> ACTIONS = List.of("claim", "recover", "use", "status", "stats", "gate", "admin");
    private static final List<String> GATE_ACTIONS = List.of("add", "remove", "list", "clear", "bind", "unbind", "auto-bind", "info");
    private static final List<String> STATS_ACTIONS = List.of("top", "routes", "station", "refresh");
    private static final int GATE_PAGE_SIZE = 10;
    private static final int STATS_TOP_LIMIT = 10;

    public MineCartCommand() {
        super("minecart");
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        MessageManager messages = messages();
        String action = args.length == 0 ? "claim" : args[0].toLowerCase(Locale.ROOT);

        if (action.equals("admin")) {
            admin(sender, args, messages);
            return true;
        }
        if (action.equals("stats")) {
            stats(sender, args, messages);
            return true;
        }
        if (!(sender instanceof Player player)) {
            messages.send(sender, "minecart.only-player", Map.of());
            return true;
        }

        switch (action) {
            case "claim" -> MineCartService.claim(player);
            case "recover" -> MineCartService.recover(player);
            case "use" -> MineCartService.use(player);
            case "status" -> MineCartService.status(player);
            case "gate" -> gate(player, args, messages);
            default -> messages.send(player, "command.invalid-subcommand", Map.of());
        }
        return true;
    }

    /** {@code gate add|remove|list|clear|bind|unbind|auto-bind|info}. */
    private void gate(Player player, String[] args, MessageManager messages) {
        if (!player.hasPermission(PERMISSION_ADMIN)) {
            player.sendMessage(MessageManager.NO_PERMISSION);
            return;
        }
        if (!Boolean.TRUE.equals(ConfigManager.SETTINGS_ENABLED)
                || !ConfigManager.MINECART_ENABLED
                || !ConfigManager.MINECART_SPECIAL_ENABLED) {
            messages.send(player, "minecart.disabled", Map.of());
            return;
        }

        String action = args.length < 2 ? "" : args[1].toLowerCase(Locale.ROOT);
        switch (action) {
            case "list" -> listGates(player, args, messages);
            case "add" -> addGate(player, args, messages);
            case "remove" -> removeGate(player, args, messages);
            case "clear" -> clearGates(player, args, messages);
            case "bind" -> bindGate(player, args, messages);
            case "unbind" -> unbindGate(player, messages);
            case "auto-bind" -> autoBindGates(player, messages);
            case "info" -> gateInfo(player, messages);
            default -> messages.send(player, "minecart.gate-usage", Map.of());
        }
    }

    private void listGates(Player player, String[] args, MessageManager messages) {
        List<MineCartGates.Gate> gates = MineCartGates.sorted();
        if (gates.isEmpty()) {
            messages.send(player, "minecart.gate-list-empty", Map.of());
            return;
        }
        int pages = (gates.size() + GATE_PAGE_SIZE - 1) / GATE_PAGE_SIZE;
        int page = 1;
        if (args.length >= 3) {
            try {
                page = Integer.parseInt(args[2]);
            } catch (NumberFormatException ignored) {
            }
        }
        page = Math.max(1, Math.min(page, pages));
        messages.send(player, "minecart.gate-list-header", Map.of(
                "total", String.valueOf(gates.size()),
                "page", String.valueOf(page),
                "pages", String.valueOf(pages)));
        int from = (page - 1) * GATE_PAGE_SIZE;
        int to = Math.min(from + GATE_PAGE_SIZE, gates.size());
        for (int index = from; index < to; index++) {
            MineCartGates.Gate gate = gates.get(index);
            String typeLabel = gate.nexoId() != null ? "NEXO:" + gate.nexoId() : gate.material();
            String stationSuffix = gate.hasStation() ? " &7-> &b" + gate.stationDisplay() : "";
            messages.send(player, "minecart.gate-list-entry", Map.of(
                    "index", String.valueOf(index + 1),
                    "world", gate.world(),
                    "x", String.valueOf(gate.x()),
                    "y", String.valueOf(gate.y()),
                    "z", String.valueOf(gate.z()),
                    "material", typeLabel,
                    "station", stationSuffix));
        }
        if (pages > 1) {
            messages.send(player, "minecart.gate-list-hint", Map.of("pages", String.valueOf(pages)));
        }
    }

    private void addGate(Player player, String[] args, MessageManager messages) {
        Block block = player.getTargetBlockExact(6);
        if (block == null) {
            messages.send(player, "minecart.gate-no-block", Map.of());
            return;
        }
        MineCartStation station;
        if (args.length >= 3) {
            String query = joinArgs(args, 2);
            station = resolveOrCustomStation(query, block);
        } else {
            station = MineCartTransitManager.findNearestStationForGate(block);
        }
        MineCartGates.Gate gate = MineCartGates.addOrUpdate(
                block.getWorld().getName(),
                block.getX(),
                block.getY(),
                block.getZ(),
                block.getType().name(),
                null,
                station);
        markStatsDirty();
        if (gate.hasStation()) {
            messages.send(player, "minecart.gate-added-bound", Map.of("station", gate.stationDisplay()));
        } else {
            messages.send(player, "minecart.gate-added", Map.of());
        }
    }

    private void bindGate(Player player, String[] args, MessageManager messages) {
        if (args.length < 3) {
            messages.send(player, "minecart.gate-bind-usage", Map.of());
            return;
        }
        Block block = player.getTargetBlockExact(6);
        if (block == null) {
            messages.send(player, "minecart.gate-no-block", Map.of());
            return;
        }
        MineCartGates.Gate existing = MineCartGates.gateAt(
                block.getWorld().getName(), block.getX(), block.getY(), block.getZ(), block.getType().name());
        if (existing == null) {
            messages.send(player, "minecart.gate-not-found", Map.of());
            return;
        }
        String query = joinArgs(args, 2);
        MineCartStation station = resolveOrCustomStation(query, block);
        MineCartGates.bindStation(existing.world(), existing.x(), existing.y(), existing.z(), station);
        markStatsDirty();
        MineCartGates.Gate updated = MineCartGates.get(existing.world(), existing.x(), existing.y(), existing.z());
        messages.send(player, "minecart.gate-bound",
                Map.of("station", updated != null && updated.hasStation() ? updated.stationDisplay() : station.stationName()));
    }

    private void unbindGate(Player player, MessageManager messages) {
        Block block = player.getTargetBlockExact(6);
        if (block == null) {
            messages.send(player, "minecart.gate-no-block", Map.of());
            return;
        }
        if (!MineCartGates.isGate(block.getWorld().getName(), block.getX(), block.getY(), block.getZ(), block.getType().name())) {
            messages.send(player, "minecart.gate-not-found", Map.of());
            return;
        }
        MineCartGates.unbindStation(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        markStatsDirty();
        messages.send(player, "minecart.gate-unbound", Map.of());
    }

    private void autoBindGates(Player player, MessageManager messages) {
        int count = MineCartTransitManager.autoBindUnboundGates();
        messages.send(player, "minecart.gate-auto-bound", Map.of("count", String.valueOf(count)));
    }

    private void gateInfo(Player player, MessageManager messages) {
        Block block = player.getTargetBlockExact(6);
        if (block == null) {
            messages.send(player, "minecart.gate-no-block", Map.of());
            return;
        }
        MineCartGates.Gate gate = MineCartGates.gateAt(
                block.getWorld().getName(), block.getX(), block.getY(), block.getZ(), block.getType().name());
        if (gate == null) {
            messages.send(player, "minecart.gate-not-found", Map.of());
            return;
        }
        MineCartStatsStore stats = MineCartTransitManager.stats();
        MineCartStatsStore.GateTapSummary taps = stats != null
                ? stats.gateTapSummary(gate.positionKey())
                : new MineCartStatsStore.GateTapSummary(gate.positionKey(), 0, 0);
        String typeLabel = gate.nexoId() != null ? "NEXO:" + gate.nexoId() : gate.material();
        String stationText = gate.hasStation() ? gate.stationDisplay() : "未关联";
        messages.send(player, "minecart.gate-info", Map.of(
                "world", gate.world(),
                "x", String.valueOf(gate.x()),
                "y", String.valueOf(gate.y()),
                "z", String.valueOf(gate.z()),
                "type", typeLabel,
                "station", stationText,
                "tap_in", String.valueOf(taps.tapIns()),
                "tap_out", String.valueOf(taps.tapOuts())));
    }

    /** Removes the gate at the given list index, or the block the player is looking at. */
    private void removeGate(Player player, String[] args, MessageManager messages) {
        if (args.length >= 3) {
            List<MineCartGates.Gate> gates = MineCartGates.sorted();
            int index = -1;
            try {
                index = Integer.parseInt(args[2]);
            } catch (NumberFormatException ignored) {
            }
            if (index < 1 || index > gates.size()) {
                messages.send(player, "minecart.gate-index-invalid", Map.of());
                return;
            }
            MineCartGates.Gate gate = gates.get(index - 1);
            MineCartGates.remove(gate.world(), gate.x(), gate.y(), gate.z());
            markStatsDirty();
            messages.send(player, "minecart.gate-removed-index", Map.of(
                    "index", String.valueOf(index),
                    "world", gate.world(),
                    "x", String.valueOf(gate.x()),
                    "y", String.valueOf(gate.y()),
                    "z", String.valueOf(gate.z())));
            return;
        }

        Block block = player.getTargetBlockExact(6);
        if (block == null) {
            messages.send(player, "minecart.gate-no-block", Map.of());
            return;
        }
        if (MineCartGates.remove(block.getWorld().getName(), block.getX(), block.getY(), block.getZ())) {
            markStatsDirty();
            messages.send(player, "minecart.gate-removed", Map.of());
        } else {
            messages.send(player, "minecart.gate-not-found", Map.of());
        }
    }

    private void clearGates(Player player, String[] args, MessageManager messages) {
        if (args.length < 3 || !args[2].equalsIgnoreCase("confirm")) {
            messages.send(player, "minecart.gate-clear-usage", Map.of());
            return;
        }
        int cleared = MineCartGates.clear();
        markStatsDirty();
        messages.send(player, "minecart.gate-cleared", Map.of("count", String.valueOf(cleared)));
    }

    private void stats(CommandSender sender, String[] args, MessageManager messages) {
        MineCartStatsStore store = MineCartTransitManager.stats();
        if (store == null) {
            messages.send(sender, "minecart.disabled", Map.of());
            return;
        }
        String sub = args.length < 2 ? "top" : args[1].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "top" -> {
                List<MineCartStatsStore.StationSummary> top = store.topStations(STATS_TOP_LIMIT);
                if (top.isEmpty()) {
                    messages.send(sender, "minecart.stats-empty", Map.of());
                    return;
                }
                messages.send(sender, "minecart.stats-top-header", Map.of("count", String.valueOf(top.size())));
                for (int i = 0; i < top.size(); i++) {
                    MineCartStatsStore.StationSummary s = top.get(i);
                    messages.send(sender, "minecart.stats-top-entry", Map.of(
                            "rank", String.valueOf(i + 1),
                            "station", s.stationName(),
                            "traffic", String.valueOf(s.totalTraffic()),
                            "boardings", String.valueOf(s.boardings()),
                            "alightings", String.valueOf(s.alightings()),
                            "recent", String.valueOf(s.recent7dTraffic()),
                            "taps", String.valueOf(s.tapIns() + s.tapOuts())));
                }
            }
            case "routes" -> {
                List<MineCartStatsStore.RouteSummary> routes = store.topRoutes(STATS_TOP_LIMIT);
                if (routes.isEmpty()) {
                    messages.send(sender, "minecart.stats-empty", Map.of());
                    return;
                }
                messages.send(sender, "minecart.stats-routes-header", Map.of("count", String.valueOf(routes.size())));
                for (int i = 0; i < routes.size(); i++) {
                    MineCartStatsStore.RouteSummary r = routes.get(i);
                    messages.send(sender, "minecart.stats-routes-entry", Map.of(
                            "rank", String.valueOf(i + 1),
                            "origin", r.originName(),
                            "dest", r.destName(),
                            "trips", String.valueOf(r.trips()),
                            "recent", String.valueOf(r.recent7dTrips()),
                            "duration", formatDuration(r.avgDurationSeconds())));
                }
            }
            case "station" -> {
                if (args.length < 3) {
                    messages.send(sender, "minecart.stats-usage", Map.of());
                    return;
                }
                String queryName = joinArgs(args, 2);
                MineCartDynmapBridge dynmap = MineCartTransitManager.dynmap();
                MineCartStation resolved = dynmap != null
                        ? dynmap.resolveStation(ConfigManager.MINECART_DYNMAP_STATION_SET_PREFIXES, queryName, null, 0, 0, 0)
                        : null;
                String canonicalName = resolved != null ? resolved.stationName() : queryName;
                MineCartStatsStore.StationSummary summary = store.stationSummary(canonicalName);
                int gateCount = MineCartGates.countForStationName(canonicalName);
                messages.send(sender, "minecart.stats-station-header", Map.of(
                        "station", canonicalName,
                        "gates", String.valueOf(gateCount)));
                messages.send(sender, "minecart.stats-station-body", Map.of(
                        "traffic", String.valueOf(summary.totalTraffic()),
                        "recent", String.valueOf(summary.recent7dTraffic()),
                        "boardings", String.valueOf(summary.boardings()),
                        "alightings", String.valueOf(summary.alightings()),
                        "tap_in", String.valueOf(summary.tapIns()),
                        "tap_out", String.valueOf(summary.tapOuts())));
                List<MineCartStatsStore.RouteSummary> outbound = store.topOutboundFrom(canonicalName, 3);
                if (!outbound.isEmpty()) {
                    String text = outbound.stream()
                            .map(r -> r.destName() + "(" + r.trips() + ")")
                            .collect(Collectors.joining(", "));
                    messages.send(sender, "minecart.stats-station-outbound", Map.of("routes", text));
                }
                List<MineCartStatsStore.RouteSummary> inbound = store.topInboundTo(canonicalName, 3);
                if (!inbound.isEmpty()) {
                    String text = inbound.stream()
                            .map(r -> r.originName() + "(" + r.trips() + ")")
                            .collect(Collectors.joining(", "));
                    messages.send(sender, "minecart.stats-station-inbound", Map.of("routes", text));
                }
            }
            case "refresh" -> {
                if (!sender.hasPermission(PERMISSION_ADMIN)) {
                    sender.sendMessage(MessageManager.NO_PERMISSION);
                    return;
                }
                if (MineCartTransitManager.refreshHeatmap(true)) {
                    messages.send(sender, "minecart.stats-refreshed", Map.of());
                } else {
                    messages.send(sender, "minecart.stats-refresh-unavailable", Map.of());
                }
            }
            default -> messages.send(sender, "minecart.stats-usage", Map.of());
        }
    }

    private void admin(CommandSender sender, String[] args, MessageManager messages) {
        if (!sender.hasPermission(PERMISSION_ADMIN)) {
            sender.sendMessage(MessageManager.NO_PERMISSION);
            return;
        }
        if (args.length < 3 || !args[1].equalsIgnoreCase("reset")) {
            messages.send(sender, "minecart.admin-usage", Map.of());
            return;
        }
        Player target = Bukkit.getPlayerExact(args[2]);
        if (target == null) {
            messages.send(sender, "minecart.player-not-found", Map.of());
            return;
        }
        MineCartService.release(target);
        messages.send(sender, "minecart.admin-reset", Map.of("player", target.getName()));
    }

    @Nullable
    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        boolean admin = sender.hasPermission(PERMISSION_ADMIN);
        if (args.length == 1) {
            List<String> actions = new ArrayList<>();
            for (String action : ACTIONS) {
                if ((action.equals("admin") || action.equals("gate")) && !admin) {
                    continue;
                }
                if (action.startsWith(args[0].toLowerCase(Locale.ROOT))) {
                    actions.add(action);
                }
            }
            return actions;
        }
        if (args[0].equalsIgnoreCase("stats")) {
            if (args.length == 2) {
                List<String> candidates = admin ? STATS_ACTIONS : List.of("top", "routes", "station");
                return filter(candidates, args[1]);
            }
            if (args.length == 3 && args[1].equalsIgnoreCase("station")) {
                return filter(stationNameSuggestions(sender), args[2]);
            }
            return List.of();
        }
        if (!admin) {
            return List.of();
        }
        if (args[0].equalsIgnoreCase("gate")) {
            if (args.length == 2) {
                return filter(GATE_ACTIONS, args[1]);
            }
            if (args.length == 3 && (args[1].equalsIgnoreCase("bind") || args[1].equalsIgnoreCase("add"))) {
                return filter(stationBindSuggestions(sender), args[2]);
            }
            return List.of();
        }
        if (!args[0].equalsIgnoreCase("admin")) {
            return List.of();
        }
        if (args.length == 2) {
            return filter(List.of("reset"), args[1]);
        }
        if (args.length == 3 && args[1].equalsIgnoreCase("reset")) {
            List<String> names = new ArrayList<>();
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (player.getName().toLowerCase(Locale.ROOT).startsWith(args[2].toLowerCase(Locale.ROOT))) {
                    names.add(player.getName());
                }
            }
            return names;
        }
        return List.of();
    }

    private static MineCartStation resolveOrCustomStation(String query, Block block) {
        MineCartDynmapBridge dynmap = MineCartTransitManager.dynmap();
        if (dynmap != null) {
            MineCartStation found = dynmap.resolveStation(
                    ConfigManager.MINECART_DYNMAP_STATION_SET_PREFIXES,
                    query,
                    block.getWorld().getName(),
                    block.getX() + 0.5D,
                    block.getY(),
                    block.getZ() + 0.5D);
            if (found != null) {
                return found;
            }
        }
        return MineCartStation.custom(query, block.getWorld().getName(), block.getX() + 0.5D, block.getY(), block.getZ() + 0.5D);
    }

    private static List<String> stationBindSuggestions(CommandSender sender) {
        List<MineCartStation> stations = new ArrayList<>(MineCartTransitManager.allDynmapStations());
        if (sender instanceof Player player) {
            Location loc = player.getLocation();
            String world = loc.getWorld() != null ? loc.getWorld().getName() : "";
            stations.sort(Comparator
                    .comparing((MineCartStation s) -> !s.world().equals(world))
                    .thenComparingDouble(s -> s.distanceTo(loc.getX(), loc.getY(), loc.getZ())));
        }
        Set<String> result = new LinkedHashSet<>();
        for (MineCartStation station : stations) {
            result.add(station.stationName());
            result.add(station.stationKey());
        }
        return new ArrayList<>(result);
    }

    private static List<String> stationNameSuggestions(CommandSender sender) {
        Set<String> names = new LinkedHashSet<>();
        for (MineCartStation station : MineCartTransitManager.allDynmapStations()) {
            names.add(station.stationName());
        }
        for (MineCartGates.Gate gate : MineCartGates.sorted()) {
            if (gate.hasStation()) {
                names.add(gate.stationName());
            }
        }
        return new ArrayList<>(names);
    }

    private static void markStatsDirty() {
        MineCartStatsStore stats = MineCartTransitManager.stats();
        if (stats != null) {
            stats.markDirty();
        }
    }

    private static String joinArgs(String[] args, int start) {
        return String.join(" ", Arrays.copyOfRange(args, start, args.length)).trim();
    }

    private static String formatDuration(long seconds) {
        if (seconds < 60) {
            return seconds + "秒";
        }
        long mins = seconds / 60;
        long secs = seconds % 60;
        return secs == 0 ? mins + "分" : mins + "分" + secs + "秒";
    }

    private List<String> filter(List<String> candidates, String prefix) {
        String lower = prefix.toLowerCase(Locale.ROOT);
        List<String> result = new ArrayList<>();
        for (String candidate : candidates) {
            if (candidate.toLowerCase(Locale.ROOT).startsWith(lower)) {
                result.add(candidate);
            }
        }
        return result;
    }

    private MessageManager messages() {
        return HammerCore.getInstance().getMessageManager();
    }
}
