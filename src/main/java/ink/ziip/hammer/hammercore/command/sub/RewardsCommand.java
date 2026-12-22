package ink.ziip.hammer.hammercore.command.sub;

import ink.ziip.hammer.hammercore.HammerCore;
import ink.ziip.hammer.hammercore.api.command.BaseSubCommand;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.List;

public final class RewardsCommand extends BaseSubCommand {
    public RewardsCommand() {
        super("rewards");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        var rewards = HammerCore.getInstance().getFeatureManager().rewards();
        if (!(sender instanceof Player player) || args.length != 0) {
            sender.sendMessage("请在游戏中输入 /hammercore rewards 领取自己的奖励。");
        } else if (rewards == null) {
            player.sendMessage("活动奖励暂未开放。");
        } else {
            rewards.claim(player, true);
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        return List.of();
    }
}
