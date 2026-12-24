package socketforge.game;

import forge.deck.Deck;
import socketforge.adventure.saves.Campaign;
import socketforge.media.Portraits;
import socketforge.media.TokenArt;

import java.util.ArrayList;
import java.util.List;

/**
 * The name and picture each seat plays under, and its tokens' pictures, once its deck is known.
 */
final class SeatLooks {
    private SeatLooks() { }

    /**
     * The seats with a name for each, and their pictures at the table. A picked-at-random deck is
     * known only as the game starts, so this waits until then.
     *
     * @param campaign the player's Adventure characters, or null
     */
    static SeatPlan apply(Table t, SeatPlan unnamed, List<Deck> decks, MatchSetup how, Campaign campaign) {
        // Names and avatars wait for the decks, which may have been picked at random: a seat without
        // a given name takes its commander's (SeatPlan.named), and its avatar is that card's art.
        List<forge.item.PaperCard> commanders = new ArrayList<>();
        for (Deck d : decks) commanders.add(d.getCommanders().isEmpty() ? null : d.getCommanders().get(0));
        // A seat playing a campaign deck takes its Adventure character's name and portrait (Campaign).
        List<Campaign.Slot> characters = new ArrayList<>();
        for (int i = 0; i < unnamed.size(); i++) {
            Campaign.Key k = Campaign.key(unnamed.get(i).deck());
            Campaign.Slot cs = null;
            if (k != null && campaign != null) cs = campaign.slots().get(k.slot());
            characters.add(cs);
        }
        SeatPlan seats = unnamed.named(commanders.stream().map(c -> c == null ? null : c.getName()).toList(),
            characters.stream().map(c -> c == null ? null : c.character()).toList());
        java.util.Map<String, String> avatars = new java.util.HashMap<>();
        java.util.Set<String> pixel = new java.util.HashSet<>();
        for (int i = 0; i < seats.size(); i++) {
            if (characters.get(i) != null) {
                avatars.put(seats.get(i).name(), Campaign.portraitUrl(characters.get(i)));
                pixel.add(seats.get(i).name());
                continue;
            }
            // A person's own portrait (a Forge avatar, Portraits) where the seat has no commander to show.
            Integer portrait = how.portrait(i);
            if (portrait != null && commanders.get(i) == null && seats.get(i).connected()) {
                avatars.put(seats.get(i).name(), Portraits.url(portrait));
                continue;
            }
            String url = avatarUrl(commanders.get(i) != null ? commanders.get(i) : cardNamed(seats.artCard(i)));
            if (url != null) avatars.put(seats.get(i).name(), url);
        }
        t.art.setPlayers(avatars, pixel);
        java.util.Map<String, java.util.Map<String, String>> tokens = new java.util.HashMap<>();
        for (int i = 0; i < seats.size(); i++) tokens.put(seats.get(i).name(), TokenArt.of(decks.get(i)));
        t.art.setTokens(tokens);
        return seats;
    }

    /** A card by name from Forge's card database, any printing, or null. */
    private static forge.item.PaperCard cardNamed(String name) {
        return name == null ? null : forge.StaticData.instance().getCommonCards().getCard(name);
    }

    /** The URL of a card's art (GET /img with crop), for a player's avatar; null for no card. */
    private static String avatarUrl(forge.item.PaperCard card) {
        if (card == null) return null;
        return "/img?key=" + java.net.URLEncoder.encode(card.getImageKey(false), java.nio.charset.StandardCharsets.UTF_8) + "&crop=1";
    }
}
