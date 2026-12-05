package ink.ziip.hammer.hammercore.feature.minecart;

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

    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacySection();

    private SpecialMineCart() {
    }

    private static final class Keys {
        private static final NamespacedKey CART_ID = new NamespacedKey(HammerCore.getInstance(), "cart_id");
        private static final NamespacedKey CART_OWNER = new NamespacedKey(HammerCore.getInstance(), "cart_owner");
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

    /** Adds the marked cart to the player's inventory, dropping whatever does not fit. */
    public static void giveOrDrop(Player player, String cartId, UUID owner) {
        Map<Integer, ItemStack> leftovers = player.getInventory().addItem(createItem(cartId, owner));
        for (ItemStack leftover : leftovers.values()) {
            dropAt(player.getLocation(), leftover);
        }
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

    private static void decorate(ItemMeta meta, UUID owner) {
        MessageManager messages = HammerCore.getInstance().getMessageManager();
        String name = messages.text("minecart.item-name");
        if (!name.isBlank()) {
            meta.displayName(LEGACY.deserialize(name));
        }
        List<String> lore = messages.lines("minecart.item-lore");
        if (lore.isEmpty()) {
            return;
        }
        String ownerName = ownerName(owner);
        List<Component> lines = new ArrayList<>(lore.size());
        for (String line : lore) {
            lines.add(LEGACY.deserialize(line.replace("%player%", ownerName)));
        }
        meta.lore(lines);
    }

    private static String ownerName(UUID owner) {
        String name = Bukkit.getOfflinePlayer(owner).getName();
        return name == null || name.isBlank() ? owner.toString().substring(0, 8) : name;
    }
}
