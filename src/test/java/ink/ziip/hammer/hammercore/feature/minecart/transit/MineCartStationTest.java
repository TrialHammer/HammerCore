package ink.ziip.hammer.hammercore.feature.minecart.transit;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class MineCartStationTest {

    @Test
    void verticalWeightPicksMatchingPlatformFloorOnStackedTransferStations() {
        // Mirrors Innova's Yingzhoufu transfer station (Line 3 at Y=44, Line 4 at Y=56).
        MineCartStation line3 = new MineCartStation(
                "line-3:Yingzhoufu", "应州府", "line-3", "地铁三号线", "world", 1696.0, 44.0, -1332.0);
        MineCartStation line4 = new MineCartStation(
                "line-4:Yingzhoufu-1", "应州府", "line-4", "地铁四号线", "world", 1695.0, 56.0, -1330.0);
        List<MineCartStation> candidates = List.of(line3, line4);

        // A gate standing on the lower concourse (Y=45, slightly closer in X/Z to Line 4) must still bind to Line 3.
        MineCartStation lowerMatch = MineCartStation.findNearest(candidates, "world", 1695.0, 45.0, -1330.0, 128.0, 2.5);
        assertNotNull(lowerMatch);
        assertEquals("line-3:Yingzhoufu", lowerMatch.stationKey());

        // A gate on the upper platform (Y=56) binds to Line 4.
        MineCartStation upperMatch = MineCartStation.findNearest(candidates, "world", 1696.0, 56.0, -1331.0, 128.0, 2.5);
        assertNotNull(upperMatch);
        assertEquals("line-4:Yingzhoufu-1", upperMatch.stationKey());
    }

    @Test
    void ignoresStationsOutsideWorldOrRadius() {
        MineCartStation station = new MineCartStation(
                "line-1:Cen", "梣", "line-1", "地铁一号线", "world", 189.0, 24.0, 186.0);

        assertNull(MineCartStation.findNearest(List.of(station), "world_nether", 189.0, 24.0, 186.0, 128.0, 2.5));
        assertNull(MineCartStation.findNearest(List.of(station), "world", 400.0, 24.0, 186.0, 128.0, 2.5));
    }
}
