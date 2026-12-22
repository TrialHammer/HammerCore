package ink.ziip.hammer.hammercore.manager;

import ink.ziip.hammer.hammercore.HammerCore;
import ink.ziip.hammer.hammercore.api.manager.BaseManager;
import ink.ziip.hammer.hammercore.command.FeatureCommand;
import ink.ziip.hammer.hammercore.command.MainCommand;
import ink.ziip.hammer.hammercore.command.MenuCommand;
import ink.ziip.hammer.hammercore.command.sub.AdminCommand;
import ink.ziip.hammer.hammercore.command.sub.MineCartCommand;
import ink.ziip.hammer.hammercore.command.sub.RewardsCommand;
import ink.ziip.hammer.hammercore.command.sub.RideCommand;
import ink.ziip.hammer.hammercore.command.sub.SayCommand;
import ink.ziip.hammer.hammercore.command.sub.ToggleCommand;
import ink.ziip.hammer.hammercore.command.sub.RestoreVillagersCommand;
import ink.ziip.hammer.hammercore.command.sub.ReloadSubCommand;
import ink.ziip.hammer.hammercore.command.sub.StatusSubCommand;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandMap;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.SimpleCommandMap;

import java.lang.reflect.Field;
import java.util.logging.Level;

public class CommandManager extends BaseManager {

    private MainCommand mainCommand;
    private final MenuCommand menuCommand;
    private final PluginCommand corePluginCommand;
    private final PluginCommand menuPluginCommand;

    public CommandManager() {
        this.mainCommand = new MainCommand();
        this.menuCommand = new MenuCommand();

        var core = HammerCore.getInstance();
        this.corePluginCommand = core.getCommand("hammercore");
        this.menuPluginCommand = core.getCommand("menu");
    }

    @Override
    public void load() {
        this.mainCommand = new MainCommand();

        // Sub commands adding
        this.mainCommand.addSubCommand(new AdminCommand());
        this.mainCommand.addSubCommand(new RideCommand());
        this.mainCommand.addSubCommand(new SayCommand());
        this.mainCommand.addSubCommand(new ToggleCommand());
        this.mainCommand.addSubCommand(new MineCartCommand());
        this.mainCommand.addSubCommand(new RewardsCommand());
        this.mainCommand.addSubCommand(new RestoreVillagersCommand());
        this.mainCommand.addSubCommand(new ReloadSubCommand());
        this.mainCommand.addSubCommand(new StatusSubCommand());

        if (this.corePluginCommand != null) {
            this.corePluginCommand.setExecutor(this.mainCommand);
            this.corePluginCommand.setTabCompleter(this.mainCommand);
        }

        if (this.menuPluginCommand != null) {
            this.menuPluginCommand.setExecutor(this.menuCommand);
            this.menuPluginCommand.setTabCompleter(this.menuCommand);
        }

        registerFeatureCommand("cauldroninteract", "cauldron-interact");
        registerFeatureCommand("elementtemp", "element-temperature");
    }

    private void registerFeatureCommand(String name, String feature) {
        var core = HammerCore.getInstance();
        PluginCommand command = core.getCommand(name);
        if (command != null) {
            FeatureCommand executor = new FeatureCommand(core, feature);
            command.setExecutor(executor);
            command.setTabCompleter(executor);
        }
    }

    @Override
    public void unload() {
        Field commandMapField;
        try {
            commandMapField = Bukkit.getServer().getClass().getDeclaredField("commandMap");
            commandMapField.setAccessible(true);
            CommandMap commandMap = (SimpleCommandMap) commandMapField.get(Bukkit.getServer());

            if (corePluginCommand != null) corePluginCommand.unregister(commandMap);
            if (menuPluginCommand != null) menuPluginCommand.unregister(commandMap);
            for (String name : new String[]{"cauldroninteract", "elementtemp"}) {
                PluginCommand command = HammerCore.getInstance().getCommand(name);
                if (command != null) command.unregister(commandMap);
            }
        } catch (Exception e) {
            HammerCore.getInstance().getLogger().log(Level.WARNING, "Unregister commands failed.");
        }
    }

    @Override
    public void reload() {
        load();
    }
}
