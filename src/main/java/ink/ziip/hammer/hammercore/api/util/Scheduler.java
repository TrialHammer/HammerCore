package ink.ziip.hammer.hammercore.api.util;

import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;

/**
 * Paper/Folia aware task scheduling.
 * <p>
 * The global-region and region schedulers are implemented by Paper as well, so
 * the same call sites work on Paper and Folia. Tasks that touch an entity must
 * run through that entity's scheduler so they follow it across regions.
 */
public final class Scheduler {

    private Scheduler() {
    }

    public static ScheduledTask runGlobal(Plugin plugin, Runnable task) {
        return Bukkit.getGlobalRegionScheduler().run(plugin, scheduled -> task.run());
    }

    public static ScheduledTask runGlobalLater(Plugin plugin, Runnable task, long delayTicks) {
        return Bukkit.getGlobalRegionScheduler().runDelayed(plugin, scheduled -> task.run(), Math.max(1L, delayTicks));
    }

    public static ScheduledTask runGlobalTimer(Plugin plugin, Runnable task, long initialDelayTicks, long periodTicks) {
        return Bukkit.getGlobalRegionScheduler().runAtFixedRate(plugin,
                scheduled -> task.run(), Math.max(1L, initialDelayTicks), Math.max(1L, periodTicks));
    }

    public static ScheduledTask runEntity(Plugin plugin, Entity entity, Runnable task) {
        return entity.getScheduler().run(plugin, scheduled -> task.run(), null);
    }

    public static ScheduledTask runEntityLater(Plugin plugin, Entity entity, Runnable task, long delayTicks) {
        return entity.getScheduler().runDelayed(plugin, scheduled -> task.run(), null, Math.max(1L, delayTicks));
    }

    public static ScheduledTask runEntityTimer(Plugin plugin, Entity entity, Runnable task, long initialDelayTicks, long periodTicks) {
        return entity.getScheduler().runAtFixedRate(plugin, scheduled -> task.run(), null,
                Math.max(1L, initialDelayTicks), Math.max(1L, periodTicks));
    }

    public static ScheduledTask runAt(Plugin plugin, Location location, Runnable task) {
        return Bukkit.getRegionScheduler().run(plugin, location, scheduled -> task.run());
    }

    public static ScheduledTask runAtLater(Plugin plugin, Location location, Runnable task, long delayTicks) {
        return Bukkit.getRegionScheduler().runDelayed(plugin, location, scheduled -> task.run(), Math.max(1L, delayTicks));
    }

    public static void cancel(ScheduledTask task) {
        if (task != null) {
            task.cancel();
        }
    }
}
