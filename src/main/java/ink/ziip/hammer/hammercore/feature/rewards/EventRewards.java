package ink.ziip.hammer.hammercore.feature.rewards;

import emanondev.itemedit.ItemEdit;
import ink.ziip.hammer.hammercore.HammerCore;
import ink.ziip.hammer.hammercore.api.listener.BaseListener;
import ink.ziip.hammer.hammercore.api.util.OptionalPlugins;
import ink.ziip.hammer.hammercore.api.util.Scheduler;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.node.Node;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataType;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

public final class EventRewards extends BaseListener {
    private static final String STAR = "幸运星（代币）";
    private static final String TAG = "deluxetags.tag.activity_koikoi";
    private final HammerCore core;
    private final Reward koikoi;
    private final Reward lavender;
    private final Set<UUID> savingTag = ConcurrentHashMap.newKeySet();
    private final NamespacedKey tag;

    private record Reward(Set<UUID> players, NamespacedKey receipt, String reason) {
        static Reward load(HammerCore core, String event, String reason) {
            Path roster = core.getDataFolder().toPath().resolve(event + "-2026.txt");
            Set<UUID> ids = new HashSet<>();
            if (!Files.notExists(roster)) {
                try {
                    for (String line : Files.readAllLines(roster)) {
                        UUID id = UUID.fromString(line);
                        if (!id.toString().equals(line) || !ids.add(id)) throw new IllegalArgumentException(line);
                    }
                } catch (IOException | IllegalArgumentException e) {
                    core.getLogger().log(Level.SEVERE, "Invalid reward roster " + roster, e);
                    ids.clear();
                }
                core.getLogger().info(event + " rewards enabled for " + ids.size() + " players");
            }
            return new Reward(Set.copyOf(ids), new NamespacedKey(core, event + "_2026_stars"), reason);
        }
    }

    private EventRewards(HammerCore core) {
        this.core = core;
        koikoi = Reward.load(core, "koikoi", "参与鱼来活动");
        lavender = Reward.load(core, "lavender", "参与冒险速通活动");
        tag = new NamespacedKey(core, "koikoi_2026_tag");
    }

    public static EventRewards start(HammerCore core) {
        EventRewards rewards = new EventRewards(core);
        if (rewards.koikoi.players.isEmpty() && rewards.lavender.players.isEmpty()) return null;
        rewards.register();
        core.getServer().getOnlinePlayers().forEach(rewards::schedule);
        return rewards;
    }

    private boolean eligible(Player player) {
        return koikoi.players.contains(player.getUniqueId()) || lavender.players.contains(player.getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void join(PlayerJoinEvent event) {
        schedule(event.getPlayer());
    }

    private void schedule(Player player) {
        if (eligible(player)) {
            Scheduler.runEntityLater(core, player, () -> {
                if (core.getFeatureManager().rewards() == this) claim(player, false);
            }, 60);
        }
    }

    // Both command and automatic claims run on the player's entity thread.
    public void claim(Player player, boolean manual) {
        if (!player.isOnline()) return;
        if (!eligible(player)) {
            if (manual) player.sendMessage("§e[活动奖励] 你的账号不在本次活动奖励名单中。");
            return;
        }
        if (koikoi.players.contains(player.getUniqueId())) {
            if (!player.getPersistentDataContainer().has(tag)) grantTag(player);
            giveStars(player, koikoi, manual);
        }
        if (lavender.players.contains(player.getUniqueId())) giveStars(player, lavender, manual);
    }

    private void giveStars(Player player, Reward reward, boolean manual) {
        var data = player.getPersistentDataContainer();
        String prefix = "§a[" + reward.reason + "] ";
        if (data.has(reward.receipt)) {
            if (manual) player.sendMessage(prefix + "8 颗幸运星已领取。");
            return;
        }
        try {
            ItemStack template = Items.get(core);
            if (template == null || template.getType().isAir()) throw new IllegalStateException(STAR);
            if (!deposit(player.getInventory(), template)) {
                player.sendMessage(prefix + "§e背包装不下 8 颗幸运星。请腾出一格后输入 /hammercore rewards 领取，下次登录也会自动重试。");
                return;
            }
            // The receipt and the inventory persist together in the same player data.
            data.set(reward.receipt, PersistentDataType.BYTE, (byte) 1);
            core.getLogger().info(reward.reason + " stars x8 delivered to " + player.getUniqueId());
            player.sendMessage(prefix + "8 颗幸运星已放入你的背包。");
        } catch (RuntimeException | LinkageError e) {
            failed(player, reward.reason + "的幸运星", e);
        }
    }

    static boolean deposit(PlayerInventory inventory, ItemStack template) {
        // Storage only. Never mutate live stack references until the whole reward fits.
        ItemStack[] slots = inventory.getStorageContents().clone();
        int limit = Math.min(template.getMaxStackSize(), inventory.getMaxStackSize());
        int remaining = 8;
        for (int i = 0; i < slots.length && remaining > 0; i++) {
            ItemStack stack = slots[i];
            if (stack == null || !stack.isSimilar(template) || stack.getAmount() >= limit) continue;
            int add = Math.min(remaining, limit - stack.getAmount());
            slots[i] = stack.clone();
            slots[i].setAmount(stack.getAmount() + add);
            remaining -= add;
        }
        for (int i = 0; i < slots.length && remaining > 0; i++) {
            if (slots[i] != null && !slots[i].getType().isAir()) continue;
            int add = Math.min(remaining, limit);
            slots[i] = template.clone();
            slots[i].setAmount(add);
            remaining -= add;
        }
        if (remaining != 0) return false;
        inventory.setStorageContents(slots);
        return true;
    }

    private void grantTag(Player player) {
        UUID id = player.getUniqueId();
        if (!savingTag.add(id)) return;
        try {
            Tags.grant(id).whenComplete((ignored, error) -> {
                savingTag.remove(id);
                if (!core.isEnabled()) return;
                Scheduler.runEntity(core, player, () -> {
                    if (!player.isOnline() || player.getPersistentDataContainer().has(tag)) return;
                    if (error != null) {
                        failed(player, "鱼来称号", error);
                        return;
                    }
                    player.getPersistentDataContainer().set(tag, PersistentDataType.BYTE, (byte) 1);
                    core.getLogger().info("Koikoi tag granted to " + id);
                    player.sendMessage("§a[鱼来] 你已解锁「鱼来」活动称号，输入 /tags 即可佩戴。");
                });
            });
        } catch (RuntimeException | LinkageError e) {
            savingTag.remove(id);
            failed(player, "鱼来称号", e);
        }
    }

    private void failed(Player player, String part, Throwable error) {
        core.getLogger().log(Level.WARNING, "Reward " + part + " pending for " + player.getUniqueId(), error);
        player.sendMessage("§e[活动奖励] " + part + "暂时无法发放，请稍后输入 /hammercore rewards 重试。");
    }

    // Keep optional plugin types out of the listener's signatures.
    private static final class Items {
        static ItemStack get(HammerCore core) {
            if (!OptionalPlugins.enabled("ItemEdit")) return null;
            var edit = (ItemEdit) core.getServer().getPluginManager().getPlugin("ItemEdit");
            return edit.getServerStorage().getItem(STAR);
        }
    }

    private static final class Tags {
        static CompletableFuture<Void> grant(UUID id) {
            if (!OptionalPlugins.enabled("LuckPerms") || !OptionalPlugins.enabled("DeluxeTags")) {
                throw new IllegalStateException("LuckPerms or DeluxeTags unavailable");
            }
            var users = LuckPermsProvider.get().getUserManager();
            var user = users.getUser(id);
            if (user == null) throw new IllegalStateException("LuckPerms user not loaded");
            user.data().add(Node.builder(TAG).build());
            return users.saveUser(user);
        }
    }
}
