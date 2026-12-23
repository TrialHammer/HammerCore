package ink.ziip.hammer.hammercore.feature.minecart.cart;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SpecialMineCartLoreTest {

    @Test
    void expandsPlaceholdersAndEmbeddedNewlinesAcrossLoreEntries() {
        List<String> raw = List.of(
                "§7仅限 §f%player% §7使用",
                "§8右键地铁闸机即可归还\\n§e/hammercore minecart recover"
        );

        List<String> expanded = SpecialMineCart.expandLoreLines(raw, "Alex");

        assertEquals(List.of(
                "§7仅限 §fAlex §7使用",
                "§8右键地铁闸机即可归还",
                "§e/hammercore minecart recover"
        ), expanded);
    }
}
