package ink.ziip.hammer.hammercore.feature.nexo.gate;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NexoMineCartGateTest {

    @TempDir
    Path itemsDir;

    @Test
    void detectsExistingMinecartGateDefinitionInNestedNexoItemFiles() throws IOException {
        assertFalse(NexoMineCartGate.hasPresetDefinedOnDisk(itemsDir));

        Path roadFile = itemsDir.resolve("kaleidoscope/road.yml");
        Files.createDirectories(roadFile.getParent());
        Files.writeString(roadFile, """
                road_block:
                  itemname: 路障
                minecart_gate:
                  itemname: <gold>地铁闸机</gold>
                """);

        assertTrue(NexoMineCartGate.hasPresetDefinedOnDisk(itemsDir));
    }

    @Test
    void ignoresIndentedCommentsOrUnrelatedKeys() throws IOException {
        Path otherFile = itemsDir.resolve("props/materials.yml");
        Files.createDirectories(otherFile.getParent());
        Files.writeString(otherFile, """
                other_item:
                  # minecart_gate: comment
                  minecart_gate: nested_property
                """);

        assertFalse(NexoMineCartGate.hasPresetDefinedOnDisk(itemsDir));
    }
}
