package ink.ziip.hammer.hammercore.listener.world;

import ink.ziip.hammer.hammercore.HammerCore;
import ink.ziip.hammer.hammercore.api.listener.BaseListener;
import ink.ziip.hammer.hammercore.api.object.user.HammerUser;
import ink.ziip.hammer.hammercore.feature.minecart.cart.MineCartClaim;
import ink.ziip.hammer.hammercore.feature.minecart.cart.MineCartClaims;
import ink.ziip.hammer.hammercore.feature.minecart.transit.MineCartStation;
import ink.ziip.hammer.hammercore.feature.minecart.transit.MineCartTransitManager;
import ink.ziip.hammer.hammercore.feature.minecart.transit.MineCartTransitTracker;
import ink.ziip.hammer.hammercore.feature.minecart.cart.SpecialMineCart;
import ink.ziip.hammer.hammercore.feature.minecart.cart.SpecialMineCartListener;
import ink.ziip.hammer.hammercore.manager.ConfigManager;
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
            if (SpecialMineCart.isDestroyed(minecart)) {
                // The cart was destroyed or recovered under the player and the
                // other handler already settled the claim: pay nothing back.
                entity.teleport(entity.getLocation().add(0, 1, 0));
                return;
            }

            String rawCartId = SpecialMineCart.cartIdOf(minecart);
            UUID owner = rawCartId == null ? null : SpecialMineCart.ownerOf(minecart);
            Location cartLocation = minecart.getLocation().clone();

            // Record candidate arrival station for metro OD analytics whenever the owner alights.
            if (rawCartId != null && owner != null && owner.equals(player.getUniqueId())
                    && cartLocation.getWorld() != null) {
                MineCartTransitTracker tracker = MineCartTransitManager.tracker();
                if (tracker != null) {
                    MineCartStation nearby = MineCartTransitManager.findNearbyPlatformStation(cartLocation);
                    tracker.onDismount(
                            player.getUniqueId(),
                            nearby,
                            cartLocation.getWorld().getName(),
                            cartLocation.getX(),
                            cartLocation.getY(),
                            cartLocation.getZ(),
                            System.currentTimeMillis()
                    );
                }
            }

            HammerUser hammerUser = HammerUser.getUser(entity);
            if (!hammerUser.isRemoveMineCartOnLeaving() || !ConfigManager.MINECART_REMOVE_ON_LEAVE) {
                if (rawCartId != null) {
                    SpecialMineCartListener.scheduleIdleRecovery(minecart);
                }
                return;
            }

            MineCartClaim claim = (rawCartId != null && ConfigManager.MINECART_SPECIAL_ENABLED && owner != null)
                    ? MineCartClaims.claimOf(Bukkit.getOfflinePlayer(owner))
                    : null;
            boolean live = claim != null && claim.owns(rawCartId);

            SpecialMineCart.markDestroyed(minecart);
            minecart.remove();
            entity.teleport(entity.getLocation().add(0, 1, 0));

            if (rawCartId == null) {
                // Genuine player-crafted ordinary minecart.
                entity.getWorld().dropItem(entity.getLocation(), new ItemStack(Material.MINECART));
            } else if (!live) {
                // Stale or revoked server-issued minecart: never drop an unmarked vanilla minecart.
            } else if (owner.equals(player.getUniqueId())) {
                boolean dropped = SpecialMineCart.giveOrDrop(player, rawCartId, owner);
                MineCartClaims.markItem(player, claim);
                if (dropped) {
                    HammerCore.getInstance().getMessageManager()
                            .send(player, "minecart.inventory-full-dropped", Map.of());
                }
            } else {
                // Admin rode somebody else's cart: return it as a bound item at the rail.
                SpecialMineCart.dropAt(cartLocation, rawCartId, owner);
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
        if (!ConfigManager.MINECART_ACCELERATOR_ENABLED) return;
        if (event.getVehicle() instanceof Minecart cart && !event.getVehicle().isEmpty()) {

            for (Entity entity : event.getVehicle().getPassengers()) {
                if (entity instanceof LivingEntity) {
                    int required = ConfigManager.MINECART_ACCELERATOR_RAILS_REQUIRED;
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
                        cart.setMaxSpeed(ConfigManager.MINECART_BOOSTED_MAX_SPEED);
                    } else {
                        double cap = ConfigManager.MINECART_SPEED_CAP;
                        if (cart.getVelocity().length() > cap) {
                            cart.setVelocity(cart.getVelocity().multiply(cap / cart.getVelocity().length()));
                        }
                        cart.setMaxSpeed(ConfigManager.MINECART_NORMAL_MAX_SPEED);
                    }
                    return;
                }
            }
        }
    }
}
