package ink.ziip.hammer.hammercore.listener;

import ink.ziip.hammer.hammercore.HammerCore;
import ink.ziip.hammer.hammercore.api.listener.BaseListener;
import ink.ziip.hammer.hammercore.api.object.user.HammerUser;
import ink.ziip.hammer.hammercore.feature.minecart.MineCartClaim;
import ink.ziip.hammer.hammercore.feature.minecart.MineCartClaims;
import ink.ziip.hammer.hammercore.feature.minecart.SpecialMineCart;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.vehicle.VehicleEntityCollisionEvent;
import org.bukkit.event.vehicle.VehicleMoveEvent;
import org.bukkit.inventory.ItemStack;

import java.util.Map;
import java.util.UUID;

public class MineCartListener extends BaseListener {

    @EventHandler(priority = EventPriority.LOWEST)
    public void onVehicleLeave(EntityDismountEvent event) {
        Entity dismounted = event.getDismounted();
        Entity entity = event.getEntity();
        // Only the normal rideable minecart is auto-recovered. Special carts
        // (chest, hopper, powered, TNT, command-block, spawner, etc.) are left
        // untouched here.
        if (entity instanceof Player player
                && dismounted instanceof Minecart minecart
                && minecart.getType() == EntityType.MINECART
                && minecart.getPassengers().size() == 1) {
            HammerUser hammerUser = HammerUser.getUser(entity);
            if (hammerUser.isRemoveMineCartOnLeaving() && ink.ziip.hammer.hammercore.manager.ConfigManager.MINECART_REMOVE_ON_LEAVE) {
                if (SpecialMineCart.isDestroyed(minecart)) {
                    // The cart was destroyed or recovered under the player and the
                    // other handler already settled the claim: pay nothing back.
                    entity.teleport(entity.getLocation().add(0, 1, 0));
                    return;
                }
                // An issued cart keeps its marker: the item handed back is the same
                // cart, so the claim follows it instead of being released here.
                String cartId = ink.ziip.hammer.hammercore.manager.ConfigManager.MINECART_SPECIAL_ENABLED
                        ? SpecialMineCart.cartIdOf(minecart) : null;
                UUID owner = cartId == null ? null : SpecialMineCart.ownerOf(minecart);
                // A marker only counts while its owner still holds the claim; an
                // abandoned cart must come back as an ordinary minecart.
                MineCartClaim claim = owner == null ? null
                        : MineCartClaims.claimOf(Bukkit.getOfflinePlayer(owner));
                boolean live = claim != null && claim.owns(cartId);
                Location cartLocation = minecart.getLocation().clone();

                minecart.remove();
                entity.teleport(entity.getLocation().add(0, 1, 0));

                if (!live) {
                    entity.getWorld().dropItem(entity.getLocation(), new ItemStack(Material.MINECART));
                } else if (owner.equals(player.getUniqueId())) {
                    boolean dropped = SpecialMineCart.giveOrDrop(player, cartId, owner);
                    MineCartClaims.markItem(player, claim);
                    if (dropped) {
                        // At speed the cart lands behind the rider, so say it out loud.
                        HammerCore.getInstance().getMessageManager()
                                .send(player, "minecart.inventory-full-dropped", Map.of());
                    }
                } else {
                    // Somebody else rode it: leave the cart bound to its owner.
                    SpecialMineCart.dropAt(cartLocation, cartId, owner);
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onVehicleLeave(VehicleEntityCollisionEvent event) {
        if (event.getEntity() instanceof Minecart minecart) {
            for (Entity entity : minecart.getPassengers()) {
                if (entity instanceof Player) {
                    event.setCollisionCancelled(true);
                    event.setCancelled(true);
                    return;
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onVehicleMove(VehicleMoveEvent event) {
        if (!ink.ziip.hammer.hammercore.manager.ConfigManager.MINECART_ACCELERATOR_ENABLED) return;
        if (event.getVehicle() instanceof Minecart cart && !event.getVehicle().isEmpty()) {

            for (Entity entity : event.getVehicle().getPassengers()) {
                if (entity instanceof LivingEntity) {
                    int required = ink.ziip.hammer.hammercore.manager.ConfigManager.MINECART_ACCELERATOR_RAILS_REQUIRED;
                    boolean boosted = true;
                    for (int i = 1; i <= required; i++) {
                        if (event.getFrom().add(cart.getFacing().getDirection().multiply(i)).getBlock().getType() != Material.POWERED_RAIL) {
                            boosted = false;
                            break;
                        }
                    }
                    if (boosted && cart.getLocation().getBlock().getType() != Material.RAIL
                            && event.getFrom().getBlock().getType() != Material.RAIL
                            && event.getTo().getBlock().getType() != Material.RAIL) {
                        cart.setMaxSpeed(ink.ziip.hammer.hammercore.manager.ConfigManager.MINECART_BOOSTED_MAX_SPEED);
                    } else {
                        double cap = ink.ziip.hammer.hammercore.manager.ConfigManager.MINECART_SPEED_CAP;
                        if (cart.getVelocity().length() > cap) {
                            cart.setVelocity(cart.getVelocity().multiply(cap / cart.getVelocity().length()));
                        }
                        cart.setMaxSpeed(ink.ziip.hammer.hammercore.manager.ConfigManager.MINECART_NORMAL_MAX_SPEED);
                    }
                    return;
                }
            }
        }
    }
}
