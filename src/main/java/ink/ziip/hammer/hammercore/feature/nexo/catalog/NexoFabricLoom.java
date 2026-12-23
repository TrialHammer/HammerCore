package ink.ziip.hammer.hammercore.feature.nexo.catalog;

import com.nexomc.nexo.api.NexoBlocks;
import com.nexomc.nexo.api.NexoItems;
import com.nexomc.nexo.api.events.custom_block.NexoBlockInteractEvent;
import com.nexomc.nexo.recipes.CustomRecipe;
import com.nexomc.nexo.recipes.RecipeType;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MerchantRecipe;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/** The placed loom's merchant offers and their read-only catalogue previews share these rules. */
public final class NexoFabricLoom implements Listener {
    static final String MACHINE = "fabric_machine_plus";
    private static final String TITLE = "超级织布机";

    private static final List<Rule> RULES = List.of(
            new Rule("whitefabric", Material.WHITE_DYE),
            new Rule("redfabric", Material.RED_DYE),
            new Rule("yellowfabric", Material.YELLOW_DYE),
            new Rule("greenfabric", Material.GREEN_DYE),
            new Rule("bluefabric", Material.BLUE_DYE),
            new Rule("cyansummerfabric", Material.CYAN_DYE),
            new Rule("pinkfabric", Material.PINK_DYE),
            new Rule("magentafabric", Material.MAGENTA_DYE),
            new Rule("purplefabric", Material.PURPLE_DYE),
            new Rule("amethystfabric", Material.PURPLE_DYE),
            new Rule("brownfabric", Material.BROWN_DYE),
            new Rule("acaciagrayfabric", Material.LIGHT_GRAY_DYE),
            new Rule("grayfabric", Material.GRAY_DYE),
            new Rule("blackfabric", Material.BLACK_DYE)
    );

    private final JavaPlugin core;

    public NexoFabricLoom(JavaPlugin core) {
        this.core = core;
    }

    static List<Trade> trades() {
        if (!NexoBlocks.isNexoNoteBlock(MACHINE)) return List.of();
        return RULES.stream().filter(rule -> NexoItems.itemFromId(rule.output()) != null)
                .map(rule -> new Trade(rule, NexoItems.itemFromId(rule.output()).build()))
                .toList();
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGHEST)
    @SuppressWarnings("deprecation") // The named virtual merchant API works on Spigot and Paper.
    public void openMachine(NexoBlockInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || event.getAction() != Action.RIGHT_CLICK_BLOCK
                || event.getPlayer().isSneaking() || !MACHINE.equals(event.getMechanic().getItemID())) return;
        var offers = trades().stream().map(Trade::merchantOffer).toList();
        if (offers.isEmpty()) return;
        event.setCancelled(true);
        var player = event.getPlayer();
        var block = event.getBlock();
        core.getServer().getScheduler().runTask(core, () -> {
            if (!player.isOnline() || !player.getWorld().equals(block.getWorld())
                    || !player.getLocation().toVector().isInSphere(block.getLocation().toVector(), 8)
                    || !isMachine(block)) return;
            var merchant = Bukkit.createMerchant(TITLE);
            merchant.setRecipes(offers);
            player.openMerchant(merchant, true);
        });
    }

    private static boolean isMachine(org.bukkit.block.Block block) {
        var mechanic = NexoBlocks.noteBlockMechanic(block);
        return mechanic != null && MACHINE.equals(mechanic.getItemID());
    }

    private record Rule(String output, Material dye) {
        List<ItemStack> inputs() {
            return List.of(new ItemStack(Material.STRING, 8), new ItemStack(dye));
        }
    }

    /** A preview only. This synthetic recipe is never registered in Nexo or the crafting table. */
    static final class Trade extends CustomRecipe {
        private final Rule rule;

        private Trade(Rule rule, ItemStack result) {
            super("innova_loom_" + rule.output(), "innova_loom", one(result), List.of(), null);
            this.rule = rule;
        }

        private static ItemStack one(ItemStack result) {
            var copy = result.clone();
            copy.setAmount(1);
            return copy;
        }

        List<ItemStack> tradeInputs() {
            return rule.inputs();
        }

        MerchantRecipe merchantOffer() {
            var offer = new MerchantRecipe(getResult().clone(), Integer.MAX_VALUE);
            offer.setExperienceReward(false);
            offer.setIngredients(tradeInputs());
            return offer;
        }

        @Override public RecipeType getRecipeType() { return RecipeType.SHAPELESS; }
        @Override public boolean isOrdered() { return false; }
    }
}
