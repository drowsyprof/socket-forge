package socketforge.game;

import org.junit.jupiter.api.Test;
import socketforge.extensions.AddedCard;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Cards that a program makes for one game. */
class AddedCardsTest {
    private static final String ZOMBIE = "Name:Walking Dead\nManaCost:no cost\nTypes:Creature Zombie\nPT:2/2\nOracle:";

    @Test
    void aCardIsFoundByItsNameAndHasThePictureItWasGiven() {
        AddedCards cards = new AddedCards(List.of(new AddedCard("Walking Dead", ZOMBIE, "t:b_2_2_zombie|M11|5|1")));
        assertEquals("Walking Dead", cards.get("walking dead").getName());
        assertEquals("t:b_2_2_zombie|M11|5|1", cards.get("Walking Dead").getImageKey(false));
        assertEquals("2", cards.get("Walking Dead").getRules().getPower());
        assertNull(cards.get("Grave Titan"));
        assertNull(AddedCards.NONE.get("Walking Dead"));
    }

    @Test
    void aScriptNeedsANameAndTypes() {
        assertThrows(IllegalArgumentException.class, () -> AddedCards.nameOf("Types:Creature Zombie\nPT:2/2"));
        assertThrows(IllegalArgumentException.class, () -> AddedCards.nameOf("Name:Walking Dead\nTypes:"));
        assertThrows(IllegalArgumentException.class, () -> AddedCards.nameOf("Name:Walking Dead\nTypes:Creature\nPT:2"));
    }
}
