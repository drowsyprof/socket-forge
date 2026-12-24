package socketforge.media;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The token pictures that a deck's tags choose. */
class TokenArtTest {
    @Test
    void tagsNameAPrintingForEachToken() {
        var tags = List.of("mine", "token:b_2_2_zombie=ISD|7", "token:r_1_1_goblin=GONE|1", "token:nothing");
        assertEquals(Map.of("b_2_2_zombie", "key ISD|7"), TokenArt.chosen(tags, (script, p) -> p.startsWith("ISD") ? "key " + p : null));
    }

    @Test
    void onlyTheChosenTokensPicturesChange() {
        var chosen = Map.of("b_2_2_zombie", "t:b_2_2_zombie|ISD|7|1");
        assertEquals("t:b_2_2_zombie|ISD|7|1", TokenArt.instead("t:b_2_2_zombie|M11|1", chosen));
        assertEquals("t:r_1_1_goblin|M11|1", TokenArt.instead("t:r_1_1_goblin|M11|1", chosen));
        assertEquals("t:b_2_2_zombie|M11|1", TokenArt.instead("t:b_2_2_zombie|M11|1", Map.of()));
        assertEquals("c:Grave Titan|M11|1", TokenArt.instead("c:Grave Titan|M11|1", chosen));
    }
}
