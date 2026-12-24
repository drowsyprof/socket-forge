package socketforge.game;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import forge.game.zone.ZoneType;
import socketforge.play.ViewJson;
import socketforge.play.WebGuiGame;
import socketforge.protocol.Json;
import socketforge.protocol.Request;

import java.util.EnumSet;

/** What an extension's program does to a game of its modes: looking in a zone, moving a card, marking one, setting a hand size. */
public final class GameTools {
    private GameTools() { }

    /** The messages `run` takes. */
    public static final java.util.Set<String> MESSAGES = java.util.Set.of("zoneCards", "setSVar", "moveCard", "setHandSize");

    /** Takes one of the messages, for the game at this table. IllegalArgumentException says what is wrong with it. */
    public static void run(Table t, Request r) {
        forge.game.Game g = t.match == null ? null : t.match.getGame();
        if (g == null || g.isGameOver()) r.error("That game is over.", "noGame");
        else run(t, g, r);
    }

    /**
     * As Forge's own Dev Mode changes a game (PlayerControllerHuman.DevModeCheats): run in Forge's game thread
     * (GameAction.invoke), then every seat at the table is sent the game again.
     * zoneCards: a player's cards in a zone, every card's face shown, hidden zones included.
     * setSVar: sets a script variable on a card (Card.setSVar), which card scripts can test
     * (Card.HasSVar) or use. moveCard: moves a card to a zone (GameAction.moveTo; the top of a
     * library). setHandSize: a player's maximum hand size and the size Forge resets it to
     * (Player.setMaxHandSize, setStartingHandSize).
     */
    private static void run(Table at, forge.game.Game g, Request r) {
        String t = r.type;
        JsonObject m = r.message;
        switch (t) {
            case "zoneCards" -> {
                forge.game.player.Player p = gamePlayer(at, g, m);
                forge.game.zone.ZoneType z = gameZone(m);
                JsonObject o = new JsonObject();
                o.addProperty("type", t);
                o.add("game", m.get("game"));
                JsonArray cards = new JsonArray();
                for (forge.game.card.Card c : p.getCardsIn(z)) cards.add(ViewJson.card(c.getView(), ViewJson.Viewer.ALL));
                o.add("seat", m.get("seat"));
                o.addProperty("zone", z.name());
                o.add("cards", cards);
                r.reply(o);
                return;
            }
            case "setSVar" -> {
                forge.game.card.Card c = gameCard(g, m);
                String name = Json.text(m, "svar"), value = m.has("value") && !m.get("value").isJsonNull() ? m.get("value").getAsString() : "True";
                if (name == null || !name.matches("[A-Za-z][A-Za-z0-9]{0,39}")) throw new IllegalArgumentException("Not an SVar name: " + name + ".");
                if (value.length() > 1000) throw new IllegalArgumentException("An SVar's value is at most 1000 characters.");
                inGame(at, g, r, () -> c.setSVar(name, value));
            }
            case "moveCard" -> {
                forge.game.card.Card c = gameCard(g, m);
                forge.game.zone.ZoneType z = gameZone(m);
                inGame(at, g, r, () -> g.getAction().moveTo(z, c, 0, null, null));
            }
            case "setHandSize" -> {
                forge.game.player.Player p = gamePlayer(at, g, m);
                Integer max = m.has("max") && !m.get("max").isJsonNull() ? m.get("max").getAsInt() : null;
                Integer starting = m.has("starting") && !m.get("starting").isJsonNull() ? m.get("starting").getAsInt() : null;
                if (max != null && (max < 0 || max > 1000) || starting != null && (starting < 0 || starting > 1000)) throw new IllegalArgumentException("A hand size is a whole number from 0 to 1000.");
                inGame(at, g, r, () -> {
                    if (starting != null) p.setStartingHandSize(starting);
                    if (max != null) p.setMaxHandSize(max);
                });
            }
            default -> throw new IllegalArgumentException("Not a game tool: " + t);
        }
    }

    /** Changes the game on its own thread, and then has each seat's state sent again. */
    private static void inGame(Table at, forge.game.Game g, Request r, Runnable change) {
        r.on(g.getAction()::invoke, () -> {
            change.run();
            for (WebGuiGame w : at.games) if (w != null) w.markDirty();
        });
    }

    private static forge.game.player.Player gamePlayer(Table at, forge.game.Game g, JsonObject m) {
        int seat = m.get("seat").getAsInt();
        for (forge.game.player.Player p : g.getPlayers()) if (seat < at.registered.length && p.getRegisteredPlayer() == at.registered[seat]) return p;
        throw new IllegalArgumentException("Nobody plays seat " + seat + " of this game.");
    }

    private static forge.game.card.Card gameCard(forge.game.Game g, JsonObject m) {
        if (!m.has("card") || !m.get("card").isJsonPrimitive()) throw new IllegalArgumentException("Name a card by id.");
        forge.game.card.Card c = g.findById(m.get("card").getAsInt());
        if (c == null) throw new IllegalArgumentException("No card " + m.get("card").getAsInt() + " in this game.");
        return c;
    }

    /** The zones the tools take: a player's own. */
    private static final java.util.Set<forge.game.zone.ZoneType> TOOL_ZONES = java.util.EnumSet.of(forge.game.zone.ZoneType.Library,
        forge.game.zone.ZoneType.Hand, forge.game.zone.ZoneType.Battlefield, forge.game.zone.ZoneType.Graveyard,
        forge.game.zone.ZoneType.Exile, forge.game.zone.ZoneType.Command);

    private static forge.game.zone.ZoneType gameZone(JsonObject m) {
        String z = Json.text(m, "zone");
        for (forge.game.zone.ZoneType t : TOOL_ZONES) if (t.name().equals(z)) return t;
        throw new IllegalArgumentException("Not a zone: " + z + ". Use Library, Hand, Battlefield, Graveyard, Exile or Command.");
    }
}
