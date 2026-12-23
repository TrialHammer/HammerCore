package ink.ziip.hammer.hammercore.listener.integration;

import com.projectkorra.projectkorra.BendingPlayer;
import com.projectkorra.projectkorra.Element;
import ink.ziip.hammer.hammercore.HammerCore;
import ink.ziip.hammer.hammercore.api.listener.BaseListener;
import ink.ziip.hammer.hammercore.api.util.Scheduler;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.player.PlayerJoinEvent;

public class ProjectKorraListener extends BaseListener {

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        String playerName = player.getName();

        BendingPlayer bendingPlayer = BendingPlayer.getBendingPlayer(player);

        if (bendingPlayer != null) {
            if (!bendingPlayer.getElements().contains(Element.EARTH))
                Scheduler.runGlobalLater(HammerCore.getInstance(),
                        () -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(), ink.ziip.hammer.hammercore.manager.ConfigManager.PROJECTKORRA_ADD_EARTH_COMMAND.replace("%player%", playerName)),
                        ink.ziip.hammer.hammercore.manager.ConfigManager.PROJECTKORRA_ADD_EARTH_DELAY_TICKS);
        }
    }
}
