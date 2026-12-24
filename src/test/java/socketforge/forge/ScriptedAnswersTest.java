package socketforge.forge;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScriptedAnswersTest {
    @Test void eachQuestionTakesTheNextAnswer() {
        ScriptedAnswers a = new ScriptedAnswers(List.of("Innistrad", "AVR/DKA/ISD", "cube-id"));
        assertEquals(List.of("Innistrad (block)"), a.getChoices("Choose Block", 0, 1, List.of("Bloomburrow (set)", "Innistrad (block)"), null, null), "matched without Forge's suffix");
        assertEquals(List.of("AVR/DKA/ISD"), a.getChoices("Choose set combination", 0, 1, List.of("AVR/AVR/AVR", "AVR/DKA/ISD"), null, null));
        assertEquals("cube-id", a.input("CubeCobra id:", "", null, false));
        assertNull(a.problem());
        assertEquals(List.of(), a.getChoices("Choose a set for pack 1", 0, 1, List.of("A"), null, null));
        assertTrue(a.problem().contains("Choose a set for pack 1"));
    }

    @Test void anAnswerForgeDoesntOfferIsAProblem() {
        ScriptedAnswers a = new ScriptedAnswers(List.of("Nowhere"));
        assertEquals(List.of(), a.getChoices("Choose Block", 0, 1, List.of("Bloomburrow (set)"), null, null));
        assertTrue(a.problem().contains("Nowhere"));
    }

    @Test void forgesMessageSaysWhyItStopped() {
        ScriptedAnswers a = new ScriptedAnswers(List.of());
        assertEquals(0, a.option("No custom draft files found.", List.of("OK"), 0));
        assertEquals("No custom draft files found.", a.problem());
    }
}
