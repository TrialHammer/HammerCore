package ink.ziip.hammer.hammercore.feature.minecart.cart;

import ink.ziip.hammer.hammercore.HammerCore;
import ink.ziip.hammer.hammercore.manager.MessageManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Creates and reads the marker carried by the server-issued minecart.
 *
 * <p>The same two keys are written to the item and, when that item is placed,
 * copied onto the minecart entity. Keeping the marker on both forms means a
 * cart can be verified as "issued by the server" at any point of its life
 * without trusting whatever the player is holding.</p>
 */
public final class SpecialMineCart {

    private static final class LegacyHolder {
        private static final LegacyComponentSerializer INSTANCE = LegacyComponentSerializer.legacySection();
    }

    private SpecialMineCart() {
    }

    private static final class Keys {
        private static final NamespacedKey CART_ID = new NamespacedKey(HammerCore.getInstance(), "cart_id");
        private static final NamespacedKey CART_OWNER = new NamespacedKey(HammerCore.getInstance(), "cart_owner");
        private static final NamespacedKey CART_DESTROYED = new NamespacedKey(HammerCore.getInstance(), "cart_destroyed");
    }

    public static boolean isIssued(@Nullable ItemStack item) {
        return cartIdOf(item) != null;
    }

    public static boolean isIssued(Entity entity) {
        return cartIdOf(entity) != null;
    }

    @Nullable
    public static String cartIdOf(@Nullable ItemStack item) {
        if (item == null || item.getType() != Material.MINECART || !item.hasItemMeta()) {
            return null;
        }
        ItemMeta meta = item.getItemMeta();
        return meta == null ? null : meta.getPersistentDataContainer().get(Keys.CART_ID, PersistentDataType.STRING);
    }

    @Nullable
    public static String cartIdOf(Entity entity) {
        return entity.getPersistentDataContainer().get(Keys.CART_ID, PersistentDataType.STRING);
    }

    @Nullable
    public static UUID ownerOf(@Nullable ItemStack item) {
        if (item == null || item.getType() != Material.MINECART || !item.hasItemMeta()) {
            return null;
        }
        ItemMeta meta = item.getItemMeta();
        return meta == null ? null
                : MineCartClaim.uuid(meta.getPersistentDataContainer().get(Keys.CART_OWNER, PersistentDataType.STRING));
    }

    @Nullable
    public static UUID ownerOf(Entity entity) {
        return MineCartClaim.uuid(entity.getPersistentDataContainer().get(Keys.CART_OWNER, PersistentDataType.STRING));
    }

    /** Builds the marked item handed out by the claim command and the dismount hook. */
    public static ItemStack createItem(String cartId, UUID owner) {
        ItemStack item = new ItemStack(Material.MINECART);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        PersistentDataContainer data = meta.getPersistentDataContainer();
        data.set(Keys.CART_ID, PersistentDataType.STRING, cartId);
        data.set(Keys.CART_OWNER, PersistentDataType.STRING, owner.toString());
        decorate(meta, owner);
        item.setItemMeta(meta);
        return item;
    }

    /** Copies the item marker onto the freshly placed minecart entity. */
    public static void stamp(Entity entity, String cartId, UUID owner) {
        PersistentDataContainer data = entity.getPersistentDataContainer();
        data.set(Keys.CART_ID, PersistentDataType.STRING, cartId);
        data.set(Keys.CART_OWNER, PersistentDataType.STRING, owner.toString());
    }

    /**
     * Flags a cart that is being removed on purpose. Removing a cart ejects its
     * rider, and the dismount hook would otherwise hand the cart back a second
     * time while the destroy handler is settling the claim.
     */
    public static void markDestroyed(Entity entity) {
        entity.getPersistentDataContainer().set(Keys.CART_DESTROYED, PersistentDataType.BYTE, (byte) 1);
    }

    public static boolean isDestroyed(Entity entity) {
        return entity.getPersistentDataContainer().has(Keys.CART_DESTROYED, PersistentDataType.BYTE);
    }

    /** True when the marked cart sits anywhere in the player's inventory or cursor. */
    public static boolean holds(Player player, String cartId) {
        for (ItemStack item : player.getInventory().getContents()) {
            if (cartId.equals(cartIdOf(item))) {
                return true;
            }
        }
        return cartId.equals(cartIdOf(player.getItemOnCursor()));
    }

    /** Takes the marked cart out of the player's inventory or cursor; returns whether one was found. */
    public static boolean take(Player player, String cartId) {
        PlayerInventory inventory = player.getInventory();
        ItemStack[] contents = inventory.getContents();
        boolean removed = false;
        for (int slot = 0; slot < contents.length; slot++) {
            ItemStack item = contents[slot];
            if (cartId.equals(cartIdOf(item))) {
                if (!removed && item.getAmount() > 1) {
                    item.setAmount(item.getAmount() - 1);
                } else {
                    inventory.setItem(slot, null);
                }
                removed = true;
            }
        }
        ItemStack cursor = player.getItemOnCursor();
        if (cartId.equals(cartIdOf(cursor))) {
            player.setItemOnCursor(null);
            removed = true;
        }
        return removed;
    }

    /**
     * Removes any server-issued minecart items in the player's inventory whose
     * {@code cartId} does not match {@code activeCartId}. Returns how many slots were purged.
     */
    public static int purgeStaleItems(Player player, @Nullable String activeCartId) {
        PlayerInventory inventory = player.getInventory();
        ItemStack[] contents = inventory.getContents();
        int purged = 0;
        for (int slot = 0; slot < contents.length; slot++) {
            String id = cartIdOf(contents[slot]);
            if (id != null && !id.equals(activeCartId)) {
                inventory.setItem(slot, null);
                purged++;
            }
        }
        String cursorId = cartIdOf(player.getItemOnCursor());
        if (cursorId != null && !cursorId.equals(activeCartId)) {
            player.setItemOnCursor(null);
            purged++;
        }
        return purged;
    }

    /**
     * Adds the marked cart to the player's inventory, dropping whatever does not
     * fit. Returns {@code true} when the cart ended up on the ground.
     */
    public static boolean giveOrDrop(Player player, String cartId, UUID owner) {
        Map<Integer, ItemStack> leftovers = player.getInventory().addItem(createItem(cartId, owner));
        for (ItemStack leftover : leftovers.values()) {
            dropAt(player.getLocation(), leftover);
        }
        return !leftovers.isEmpty();
    }

    /** Drops the marked cart so only its owner can pick it up. */
    public static void dropAt(Location location, String cartId, UUID owner) {
        dropAt(location, createItem(cartId, owner));
    }

    private static void dropAt(Location location, ItemStack item) {
        if (location.getWorld() == null) {
            return;
        }
        location.getWorld().dropItemNaturally(location, item);
    }

    public static String ownerName(@Nullable UUID owner) {
        if (owner == null) {
            return "未知玩家";
        }
        String name = Bukkit.getOfflinePlayer(owner).getName();
        return name == null || name.isBlank() ? owner.toString().substring(0, 8) : name;
    }

    /**
     * Re-applies the current {@code messages.yml} display name and lore onto an
     * existing issued minecart item stack in place. Returns {@code true} when updated.
     */
    public static boolean refreshItem(@Nullable ItemStack item) {
        if (cartIdOf(item) == null) {
            return false;
        }
        UUID owner = ownerOf(item);
        if (owner == null) {
            return false;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return false;
        }
        decorate(meta, owner);
        item.setItemMeta(meta);
        return true;
    }

    /** Refreshes every issued minecart in the player's inventory and cursor so client tooltips update immediately. */
    public static int refreshInventory(Player player) {
        PlayerInventory inventory = player.getInventory();
        ItemStack[] contents = inventory.getContents();
        int updated = 0;
        for (int slot = 0; slot < contents.length; slot++) {
            ItemStack item = contents[slot];
            if (refreshItem(item)) {
                inventory.setItem(slot, item);
                updated++;
            }
        }
        ItemStack cursor = player.getItemOnCursor();
        if (refreshItem(cursor)) {
            player.setItemOnCursor(cursor);
            updated++;
        }
        return updated;
    }

    /** Hot-reloads the name and lore of issued minecarts held by all currently online players. */
    public static void refreshOnlinePlayers() {
        HammerCore core = HammerCore.getInstance();
        if (core == null) {
            return;
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            ink.ziip.hammer.hammercore.api.util.Scheduler.runEntity(core, player, () -> {
                if (player.isOnline()) {
                    refreshInventory(player);
                }
            });
        }
    }

    static List<String> expandLoreLines(List<String> configuredLines, String ownerName) {
        if (configuredLines == null || configuredLines.isEmpty()) {
            return List.of();
        }
        List<String> expanded = new ArrayList<>(configuredLines.size() + 2);
        for (String raw : configuredLines) {
            if (raw == null) {
                continue;
            }
            String replaced = raw.replace("%player%", ownerName);
            for (String segment : replaced.split("\\r?\\n|\\\\n", -1)) {
                expanded.add(segment);
            }
        }
        return expanded;
    }

    private static void decorate(ItemMeta meta, UUID owner) {
        MessageManager messages = HammerCore.getInstance().getMessageManager();
        String name = messages.text("minecart.item-name");
        meta.displayName(name.isBlank() ? null : LegacyHolder.INSTANCE.deserialize(name));

        List<String> expanded = expandLoreLines(messages.lines("minecart.item-lore"), ownerName(owner));
        if (expanded.isEmpty()) {
            meta.lore(null);
            return;
        }
        List<Component> lines = new ArrayList<>(expanded.size());
        for (String line : expanded) {
            lines.add(LegacyHolder.INSTANCE.deserialize(line));
        }
        meta.lore(lines);
    }
}
