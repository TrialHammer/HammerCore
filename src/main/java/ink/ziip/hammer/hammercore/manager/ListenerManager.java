package ink.ziip.hammer.hammercore.manager;

import ink.ziip.hammer.hammercore.HammerCore;
import ink.ziip.hammer.hammercore.api.listener.BaseListener;
import ink.ziip.hammer.hammercore.api.manager.BaseManager;
import ink.ziip.hammer.hammercore.api.util.OptionalPlugins;
import ink.ziip.hammer.hammercore.feature.minecart.cart.SpecialMineCart;
import ink.ziip.hammer.hammercore.feature.minecart.cart.SpecialMineCartListener;
import ink.ziip.hammer.hammercore.feature.minecart.gate.MineCartGateListener;
import ink.ziip.hammer.hammercore.feature.minecart.gate.MineCartGates;
import ink.ziip.hammer.hammercore.feature.minecart.transit.MineCartTransitManager;
import ink.ziip.hammer.hammercore.listener.combat.AntiRaidFarmListener;
import ink.ziip.hammer.hammercore.listener.combat.SnowballListener;
import ink.ziip.hammer.hammercore.listener.integration.BreweryListener;
import ink.ziip.hammer.hammercore.listener.integration.ProjectKorraListener;
import ink.ziip.hammer.hammercore.listener.integration.SeasonListener;
import ink.ziip.hammer.hammercore.listener.player.BossBarTaskListener;
import ink.ziip.hammer.hammercore.listener.player.JoinQuitListener;
import ink.ziip.hammer.hammercore.listener.player.QuickActionListener;
import ink.ziip.hammer.hammercore.listener.world.LegacyFrameGuard;
import ink.ziip.hammer.hammercore.listener.world.MineCartListener;
import ink.ziip.hammer.hammercore.listener.world.PeelingRecoveryListener;
import ink.ziip.hammer.hammercore.listener.world.PortalListener;
import ink.ziip.hammer.hammercore.listener.world.ProtectionListener;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import java.util.logging.Level;

/**
 * Registers listeners based on switches and installed optional plugins.
 * Optional-plugin listener classes are only referenced inside guards so their
 * classes (and transitive plugin APIs) are never loaded when those plugins are absent.
 */
public class ListenerManager extends BaseManager {
    private final List<BaseListener> registered = new ArrayList<>();

    @Override
    public void load() {
        // Gate positions are data, not configuration; reload them with the listeners
        // so an edited file takes effect on /hammercore reload.
        MineCartGates.load(HammerCore.getInstance().getDataFolder().toPath());

        register(new JoinQuitListener());

        if (ConfigManager.INFO_BAR_ENABLED) {
            register(new BossBarTaskListener());
        }
        if (ConfigManager.MINECART_ENABLED) {
            register(new MineCartListener());
            if (ConfigManager.MINECART_SPECIAL_ENABLED) {
                MineCartTransitManager.load(HammerCore.getInstance().getDataFolder().toPath());
                register(new SpecialMineCartListener());
                register(new MineCartGateListener());
                SpecialMineCart.refreshOnlinePlayers();
            }
        }

        register(new ProtectionListener());
        register(new LegacyFrameGuard());

        if (ConfigManager.UTIL_RESTRICT_PORTAL_RANGE) {
            register(new PortalListener());
        }

        // The brewery listener only depends on BreweryX. Requiring ProjectKorra
        // here meant the Meng Po soup commands were never registered on servers
        // without it, and silently did nothing.
        if (ConfigManager.BREWERY_ENABLED) {
            registerOptional("BreweryX", () -> new BreweryListener());
        }

        if (ConfigManager.PROJECTKORRA_ENABLED
                && ConfigManager.PROJECTKORRA_ALL_EARTH_BINDER) {
            registerOptional("ProjectKorra", () -> new ProjectKorraListener());
        }

        if (ConfigManager.UTIL_PEELING_RECOVERY) {
            register(new PeelingRecoveryListener());
        }

        register(new QuickActionListener());

        if (ConfigManager.SNOWBALL_ENABLED) {
            register(new SnowballListener());
        }
        if (ConfigManager.ANTI_RAID_FARM_ENABLED) {
            register(new AntiRaidFarmListener());
        }
        if (ConfigManager.SEASONS_ENABLED
                && OptionalPlugins.enabled("Seasons")) {
            registerOptional("RealisticSeasons", () -> new SeasonListener());
        }
    }

    private void register(BaseListener listener) {
        registered.add(listener);
        listener.register();
    }

    private void registerOptional(String name, Supplier<BaseListener> factory) {
        if (!OptionalPlugins.enabled(name)) return;
        BaseListener listener = null;
        try {
            listener = factory.get();
            register(listener);
        } catch (RuntimeException | LinkageError exception) {
            if (listener != null) {
                listener.unRegister();
                registered.remove(listener);
            }
            HammerCore.getInstance().getLogger().log(Level.WARNING, "Could not enable the optional " + name + " listener", exception);
        }
    }

    @Override
    public void unload() {
        registered.forEach(BaseListener::unRegister);
        registered.clear();
        MineCartTransitManager.unload();
    }

    @Override
    public void reload() {
        unload();
        load();
    }
}
