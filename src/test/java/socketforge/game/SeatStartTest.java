package socketforge.game;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SeatStartTest {
    private static JsonObject json(String s) { return JsonParser.parseString(s).getAsJsonObject(); }

    @Test
    void aSeatWithNoStartFieldsStartsAsForgeStartsIt() {
        assertSame(SeatStart.NONE, SeatStart.of(json("{\"deck\":\"a\"}")));
        assertTrue(SeatStart.NONE.checked());
        assertFalse(SeatStart.NONE.any());
    }

    @Test
    void aSeatsStartFieldsAreRead() {
        SeatStart s = SeatStart.of(json("{\"deck\":\"none\",\"startingHand\":0,\"startingLife\":30,\"commandCards\":[\"Power Play\"],"
            + "\"battlefieldCards\":[\"Ajani Goldmane|M10\"],"
            + "\"checked\":false}"));
        assertEquals(0, s.startingHand());
        assertEquals(30, s.startingLife());
        assertEquals(List.of("Power Play"), s.commandCards());
        assertEquals(List.of("Ajani Goldmane|M10"), s.battlefieldCards());
        assertFalse(s.checked());
        assertArrayEquals(new String[]{"Ajani Goldmane", "M10"}, SeatStart.nameAndSet("Ajani Goldmane|M10"));
        assertArrayEquals(new String[]{"Power Play", null}, SeatStart.nameAndSet("Power Play"));
    }

    @Test
    void badStartFieldsAreRefused() {
        assertThrows(IllegalArgumentException.class, () -> SeatStart.of(json("{\"startingHand\":-1}")));
        assertThrows(IllegalArgumentException.class, () -> SeatStart.of(json("{\"startingLife\":2.5}")));
        assertThrows(IllegalArgumentException.class, () -> SeatStart.of(json("{\"commandCards\":\"Power Play\"}")));
        assertThrows(IllegalArgumentException.class, () -> SeatStart.of(json("{\"commandCards\":[\"\"]}")));
    }

    @Test
    void aSeatHandedToForgesAiKeepsItsStart() {
        SeatPlan p = SeatPlan.from(json("{\"seats\":[{\"deck\":\"a\",\"player\":\"human\",\"startingLife\":30},{\"deck\":\"b\"}]}"));
        assertEquals(30, p.get(0).start().startingLife());
        assertEquals(30, p.handedToAi(0).get(0).start().startingLife());
    }
}
