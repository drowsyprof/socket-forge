package socketforge.lobby;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import socketforge.extensions.BanList;
import socketforge.extensions.ExtensionMode;
import socketforge.extensions.Extensions;
import socketforge.lobby.Lobby.For;
import socketforge.lobby.Lobby.Seat;
import socketforge.players.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * What a lobby does differently in an extension's mode: its options and seats, and who can join. Forge
 * never hears of such a mode: it is given the setup of the mode of its own that it is played as.
 */
public final class LobbyModes {
    /** What Forge adds to a game that an extension's mode doesn't go with. */
    private static final List<String> NOT_WITH = List.of("twoHeadedGiant", "sharedTeamTurns", "variants", "archenemy");
    private static final Map<String, String> NEEDS = Map.of("notes", "private notes", "questions", "a mode's own questions", "status", "a mode's status line");

    private final Extensions extensions;

    LobbyModes(Extensions extensions) { this.extensions = extensions; }

    /** The extension's mode a setup is for, or null for one of Forge's. */
    ExtensionMode of(JsonObject setup) { return extensions.mode(setup.get("mode").getAsString()); }

    /** A setup as Forge knows it. */
    JsonObject forges(JsonObject setup) {
        ExtensionMode mode = of(setup);
        if (mode == null) return setup;
        JsonObject out = setup.deepCopy();
        out.addProperty("mode", mode.base());
        out.remove("options");
        if (mode.ownDeckRules()) out.addProperty("allowIllegal", true);
        return out;
    }

    /**
     * A setup checked by its mode and by Forge, with every option and rule given.
     *
     * @param savedDecks whether whoever changes it may use the decks saved on this computer
     */
    JsonObject checked(JsonObject setup, LobbyGames games, boolean savedDecks) {
        ExtensionMode mode = of(setup);
        if (mode == null) {
            if (setup.has("options")) throw new LobbyProblem("setupFailed", "This mode has no options.");
            return games.checkedSetup(setup);
        }
        String kind = setup.get("kind").getAsString();
        if (!kind.equals("game") && !(kind.equals("tournament") && mode.tournaments())) throw new LobbyProblem("setupFailed", mode.name() + " can't be played as a " + kind + ".");
        for (String f : NOT_WITH) setup.remove(f);
        if (mode.oneGame()) setup.addProperty("games", 1);
        JsonObject options = mode.options(setup.getAsJsonObject("options"));
        for (var e : options.entrySet()) if (mode.isDeck(e.getKey()) && games.cards(e.getValue(), savedDecks) == null) throw new LobbyProblem("setupFailed", "Choose a deck with cards.");
        for (String o : mode.banLists()) if (extensions.unknown(options.get(o))) throw new LobbyProblem("setupFailed", "This server has no ban list " + options.get(o).getAsString() + ".");
        JsonObject out = games.checkedSetup(forges(setup));
        if (setup.has("allowIllegal")) out.add("allowIllegal", setup.get("allowIllegal"));
        else out.remove("allowIllegal");
        out.addProperty("mode", mode.id());
        out.add("options", options);
        return out;
    }

    /** Whether a setup bans cards. */
    boolean bans(JsonObject setup) {
        ExtensionMode mode = of(setup);
        return mode != null && !(setup.has("allowIllegal") && setup.get("allowIllegal").getAsBoolean())
            && mode.banLists().stream().anyMatch(o -> !setup.getAsJsonObject("options").get(o).getAsString().isEmpty());
    }

    /**
     * Refuses a deck with a card that a setup bans.
     *
     * @param whose whose deck it is, for the message
     * @param cards its cards (`decklist`), or null while it is a random one
     */
    void checkBans(JsonObject setup, String whose, JsonObject cards) {
        if (cards == null || !bans(setup)) return;
        List<String> names = new ArrayList<>();
        for (var section : cards.getAsJsonObject("sections").entrySet())
            for (JsonElement line : section.getValue().getAsJsonArray()) names.add(line.getAsJsonObject().get("name").getAsString());
        for (String o : of(setup).banLists()) {
            BanList list = extensions.banList(setup.getAsJsonObject("options").get(o).getAsString());
            List<String> banned = list == null ? List.of() : list.among(names);
            if (!banned.isEmpty()) throw new LobbyProblem("illegalDeck", whose + " has cards that " + list.name() + " bans: " + String.join(", ", banned) + ".");
        }
    }

    /** Refuses a player whose client can't show what a mode's players need to see. */
    void checkShows(ExtensionMode mode, Player p, boolean themself) {
        if (mode == null) return;
        for (String n : mode.needs()) if (!p.supports(n)) throw new LobbyProblem("cannotShow",
            themself ? "This game needs an app that can show " + NEEDS.get(n) + "." : p.name() + "'s app can't show " + NEEDS.get(n) + ", which " + mode.name() + " needs.");
    }

    /** Gives a lobby the seats its mode has. Whoever is on a seat that goes stands up. */
    static void fitSeats(Lobby l) {
        ExtensionMode mode = l.mode;
        for (Seat s : l.seats) s.team = mode == null ? s.team : null;
        if (mode == null) return;
        // In a tournament the mode is for the two who meet, not for the whole lobby.
        if (!l.kind().equals("tournament")) {
            while (l.seats.size() < mode.min()) l.seats.add(new Seat());
            while (l.seats.size() > mode.max()) Lobbies.free(l.seats.remove(l.seats.size() - 1));
        }
        for (int i = 0; i < l.seats.size(); i++) {
            Seat s = l.seats.get(i);
            if (s.who != For.PLAYER && refusal(mode, i, s.who) != null) s.who = For.PLAYER;
        }
    }

    /** Refuses a number of seats that a setup's mode doesn't allow. */
    void checkSeats(JsonObject setup, int seats) {
        ExtensionMode mode = of(setup);
        if (mode == null || setup.get("kind").getAsString().equals("tournament") || seats >= mode.min() && seats <= mode.max()) return;
        throw new LobbyProblem("setupFailed", mode.name() + " has " + (mode.min() == mode.max() ? "exactly " + mode.min() : mode.min() + " to " + mode.max()) + " seats.");
    }

    /** Why a seat can't be for this kind of player, or null. */
    static String refusal(ExtensionMode mode, int seat, For who) {
        if (mode == null || who == For.PLAYER) return null;
        if (who == For.CLOSED) return mode.seats().isEmpty() ? null : mode.name() + " needs all its seats.";
        if (!mode.forgeAi()) return "Forge's AI can't play " + mode.name() + ".";
        return mode.seats().isEmpty() || mode.seats().get(seat).get("for").getAsString().equals("any") ? null : "That seat of " + mode.name() + " is for a player.";
    }

    /** What a fixed seat starts with, in a match's seat. */
    static void addStart(JsonObject modeSeat, JsonObject seat) {
        for (String f : List.of("name", "deck", "startingHand", "startingLife", "battlefieldCards", "commandCards")) if (modeSeat.has(f)) seat.add(f, modeSeat.get(f).deepCopy());
        if (modeSeat.has("deck")) seat.addProperty("checked", false);
    }

    /** The extensions' ban lists, for `welcome`. */
    public static JsonArray banLists(Extensions extensions) {
        JsonArray a = new JsonArray();
        for (BanList b : extensions.banLists()) {
            JsonObject o = new JsonObject();
            o.addProperty("id", b.id());
            o.addProperty("name", b.name());
            o.addProperty("from", b.from());
            JsonArray cards = new JsonArray();
            b.cards().forEach(cards::add);
            o.add("cards", cards);
            a.add(o);
        }
        return a;
    }

    /** The extensions' modes, for `welcome`. */
    public static JsonArray toJson(Extensions extensions) {
        JsonArray a = new JsonArray();
        extensions.all().forEach(m -> m.modes().forEach(mode -> {
            JsonObject o = mode.json().deepCopy();
            o.addProperty("from", m.id());
            a.add(o);
        }));
        return a;
    }
}
