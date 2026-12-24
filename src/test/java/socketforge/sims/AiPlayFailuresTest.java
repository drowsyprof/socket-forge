package socketforge.sims;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AiPlayFailuresTest {
    @Test
    void countsForgesLineByDeckAndCard() {
        AiPlayFailures f = new AiPlayFailures();
        f.line("[3: Legion of the Dusk Rose] AI failed to play Captivating Vampire (5) [3: Legion of the Dusk Rose's Battlefield]");
        f.line("[3: Legion of the Dusk Rose] AI failed to play Captivating Vampire (77) [3: Legion of the Dusk Rose's Hand]");
        f.line("[12: Hop, Skip and a Flicker] AI failed to play Dour Port-Mage (70) [12: Hop, Skip and a Flicker's Battlefield]");
        f.line("[2: Deck] AI failed to play Borrowing 100,000 Arrows (9) [2: Deck's Hand]");
        f.line("Some other line (5) [x]");
        assertEquals(Map.of("Captivating Vampire", 2), f.of(3));
        assertEquals(Map.of("Dour Port-Mage", 1), f.of(12));
        assertEquals(Map.of("Borrowing 100,000 Arrows", 1), f.of(2));
        assertEquals(Map.of(), f.of(0));
    }

    @Test
    void teePassesEverythingOnAndReadsLines() {
        AiPlayFailures f = new AiPlayFailures();
        ByteArrayOutputStream sink = new ByteArrayOutputStream();
        PrintStream ps = new PrintStream(f.tee(sink), true, StandardCharsets.UTF_8);
        ps.println("hello");
        ps.print("[1: A] AI failed to play Lótus (3) [1: A's Hand]\r\n");
        assertEquals("hello" + System.lineSeparator() + "[1: A] AI failed to play Lótus (3) [1: A's Hand]\r\n", sink.toString(StandardCharsets.UTF_8));
        assertEquals(Map.of("Lótus", 1), f.of(1));
    }
}
