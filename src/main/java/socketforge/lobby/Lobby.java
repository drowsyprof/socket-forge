package socketforge.lobby;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import socketforge.drafts.DraftedDeck;
import socketforge.extensions.ExtensionMode;
import socketforge.game.SeatPlan;
import socketforge.game.Table;
import socketforge.players.Player;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * One lobby as it is now: who is in it, its seats, and what it plays. Lobbies decides what may
 * change, and guards every use of this with its lock.
 */
final class Lobby {
    enum State {
        SETUP, PLAYING, BETWEEN;
        String code() { return name().toLowerCase(Locale.ROOT); }
    }

    /** Someone in the lobby. */
    static final class Member {
        final Player player;
        boolean ready;
        /** The deck they chose, as they sent it, and what others see of it. Null until they do. */
        JsonElement deck;
        JsonObject deckLook;
        String vanguard;
        /** What they drafted here, or null. Their deck is made of it. */
        DraftedDeck drafted;
        /** When they lost their connection, or 0 while they are here. */
        long awaySince;
        /** The number of the last thing said before they came: they get only what came after. */
        final int joinedAt;

        Member(Player player, int joinedAt) { this.player = player; this.joinedAt = joinedAt; }

        boolean here() { return awaySince == 0; }

        void draft(DraftedDeck d) { drafted = d; deck = d.decklist(); deckLook = d.look(); }
    }

    enum For {
        PLAYER, AI, CLOSED;
        String code() { return name().toLowerCase(Locale.ROOT); }
        static For of(String code) { return valueOf(code.toUpperCase(Locale.ROOT)); }
    }

    static final class Seat {
        For who = For.PLAYER;
        Member member;
        Integer team;
        // For Forge's AI. Without a deck it plays a random one.
        String name, aiProfile;
        JsonElement deck;
        JsonObject deckLook;
        /** What was drafted here for this seat, when no player has it, or null. */
        DraftedDeck drafted;
        /** During a match, its number there, or null. */
        Integer gameSeat;
        /** Whether Forge's AI plays this player's seat for the rest of the game. */
        boolean handedToAi;
        /** During a draft, how many packs wait here, or null. */
        Integer packs;

        /** Forge's AI plays on with what someone who left drafted, so their deck is still there. */
        void playDrafted(Member m) {
            if (m.drafted == null) return;
            who = For.AI;
            drafted = m.drafted;
            deck = m.drafted.decklist();
            deckLook = m.drafted.look();
        }
    }

    final String id, code;
    String name;
    boolean open = true, bots = true, llms = true;
    JsonObject setup;
    /** The extension's mode it plays, or null for one of Forge's. */
    ExtensionMode mode;
    State state = State.SETUP;
    Member leader;
    /** The one who has been here longest first. */
    final List<Member> members = new ArrayList<>();
    final List<Seat> seats = new ArrayList<>();
    /** Whoever the leader removed. They can't come back. */
    final Set<Player> removed = new HashSet<>();

    /** What it is doing, or null in `setup`. */
    Activity activity;
    /** The tables of its latest match or tournament round. They stay open after it, so that people can look at how it ended. */
    final List<Table> tables = new ArrayList<>();
    /** The id of its latest game, or null. */
    String game;
    /** Whether the decks were drafted here. */
    boolean drafted;
    /** The latest tournament, as `lobby` has it, or null. */
    JsonObject tournament;
    /** The saved tournament that this lobby goes on with once it is started, and its id. Null otherwise. */
    JsonObject resumes;
    String resumesId;
    /** What the extension's mode tells its players and asks them. */
    final ModeNotes notes = new ModeNotes();
    /** What the mode says about how things stand (`lobby.status`), or null. */
    JsonObject status;
    /** What everyone waits for, in place of the status, or null. */
    String waitsFor;
    /** What the mode's program keeps here, or null. */
    JsonObject kept;
    /** What the mode's program was last asked to set the options for, and what it wants back with the next such question, or null. */
    String optionsFor;
    JsonObject optionsData;
    /** The question about the options that it hasn't answered, or null. */
    CompletableFuture<JsonObject> optionsAsked;
    /** Since when nobody has been here, or 0. */
    long emptySince;

    /** The latest things said, as `chat` messages, and the number of the last one. */
    private final Deque<JsonObject> chat = new ArrayDeque<>();
    private static final int CHAT_KEPT = 100;
    private static final int MOST_IN_A_GAME = SeatPlan.MAX_SEATS;
    int said;

    Lobby(String id, String code) { this.id = id; this.code = code; }

    Member member(Player p) {
        for (Member m : members) if (m.player == p) return m;
        return null;
    }

    Seat seatOf(Member m) {
        for (Seat s : seats) if (m != null && s.member == m) return s;
        return null;
    }

    Seat freeSeat() {
        for (Seat s : seats) if (s.who == For.PLAYER && s.member == null) return s;
        return null;
    }

    /** Whether no seat is a player's, so everyone here watches Forge's AI. */
    boolean onlyAis() { return seats.stream().noneMatch(s -> s.who == For.PLAYER); }

    /** What the leader's `startGame` starts: `game`, `draft` or `tournament`. */
    String kind() { return setup.get("kind").getAsString(); }

    /** The seats that aren't closed. */
    List<Seat> openSeats() { return seats.stream().filter(s -> s.who != For.CLOSED).toList(); }

    /** Forgets what the seats had to do with a game or a draft that is over. */
    void clearSeats() { for (Seat s : seats) { s.gameSeat = null; s.handedToAi = false; s.packs = null; } }

    /** Forgets what was drafted here, and the decks made of it. */
    void forgetDraft() {
        drafted = false;
        for (Member m : members) if (m.drafted != null) { m.drafted = null; m.deck = null; m.deckLook = null; }
        for (Seat s : seats) if (s.drafted != null) { s.drafted = null; s.deck = null; s.deckLook = null; }
    }

    /** What a seat of a mode with fixed seats starts with, or null. */
    private JsonObject modeSeat(int seat) { return mode == null || mode.seats().isEmpty() ? null : mode.seats().get(seat); }

    /** Whether whoever has this seat chooses a deck. In a saved tournament each place has its deck. */
    boolean choosesDeck(Seat s) {
        if (resumes != null) return false;
        JsonObject fixed = s == null ? null : modeSeat(seats.indexOf(s));
        return (mode == null || !mode.dealsDecks()) && (fixed == null || !fixed.has("deck"));
    }

    int ais() { return (int) seats.stream().filter(s -> s.who == For.AI).count(); }

    void nobodyReady() { for (Member m : members) m.ready = false; }

    /** Keeps something said, and returns it as everyone gets it. */
    JsonObject say(JsonObject from, String text, long at) {
        JsonObject m = new JsonObject();
        m.addProperty("type", "chat");
        m.addProperty("lobby", id);
        m.addProperty("id", ++said);
        m.add("from", from);
        m.addProperty("text", text);
        m.addProperty("at", at);
        chat.add(m);
        if (chat.size() > CHAT_KEPT) chat.remove();
        return m;
    }

    /** What was said since this member came. */
    List<JsonObject> chatFor(Member m) { return chat.stream().filter(c -> c.get("id").getAsInt() > m.joinedAt).toList(); }

    /** The `lobby` message. */
    JsonObject toJson() {
        JsonObject o = new JsonObject();
        o.addProperty("type", "lobby");
        o.addProperty("id", id);
        o.addProperty("name", name);
        o.addProperty("open", open);
        o.addProperty("code", code);
        o.addProperty("leader", leader.player.id);
        o.addProperty("state", state.code());
        if (game != null) o.addProperty("game", game);
        if (drafted) o.addProperty("drafted", true);
        if (tournament != null) o.add("tournament", tournament.deepCopy());
        if (resumes != null) o.addProperty("resumes", true);
        if (statusJson() != null) o.add("status", statusJson());
        JsonObject allow = new JsonObject();
        allow.addProperty("bots", bots);
        allow.addProperty("llms", llms);
        o.add("allow", allow);
        o.add("setup", setup.deepCopy());
        JsonArray people = new JsonArray();
        for (Member m : members) {
            JsonObject p = m.player.toJson();
            p.addProperty("here", m.here());
            p.addProperty("ready", m.ready);
            if (m.deckLook != null) p.add("deck", m.deckLook.deepCopy());
            people.add(p);
        }
        o.add("players", people);
        JsonArray list = new JsonArray();
        for (int i = 0; i < seats.size(); i++) list.add(seatJson(i));
        o.add("seats", list);
        return o;
    }

    private JsonObject statusJson() {
        if (waitsFor == null) return status == null ? null : status.deepCopy();
        JsonObject s = new JsonObject();
        s.addProperty("text", waitsFor);
        return s;
    }

    private JsonObject seatJson(int number) {
        Seat s = seats.get(number);
        For who = s.handedToAi ? For.AI : s.who;
        JsonObject o = new JsonObject();
        o.addProperty("seat", number);
        o.addProperty("for", who.code());
        if (who == For.PLAYER && s.member != null) o.addProperty("player", s.member.player.id);
        if (s.team != null) o.addProperty("team", s.team);
        if (s.who == For.AI) {
            if (s.name != null) o.addProperty("name", s.name);
            if (s.aiProfile != null) o.addProperty("aiProfile", s.aiProfile);
            if (s.deckLook != null) o.add("deck", s.deckLook.deepCopy());
        }
        if (s.gameSeat != null) o.addProperty("gameSeat", s.gameSeat);
        if (s.packs != null) o.addProperty("packs", s.packs);
        return o;
    }

    /** As the list of lobbies has it. */
    JsonObject listed() {
        JsonObject o = new JsonObject();
        o.addProperty("id", id);
        o.addProperty("name", name);
        o.addProperty("open", open);
        o.addProperty("kind", kind());
        o.add("mode", setup.get("mode"));
        o.addProperty("state", state.code());
        o.addProperty("leader", leader.player.name());
        o.addProperty("players", members.size());
        o.addProperty("seats", seats.stream().filter(s -> s.who != For.CLOSED).count());
        o.addProperty("free", seats.stream().filter(s -> s.who == For.PLAYER && s.member == null).count());
        o.addProperty("bots", members.stream().filter(m -> m.player.bot()).count());
        o.addProperty("llms", members.stream().filter(m -> m.player.llm()).count());
        o.addProperty("ais", ais());
        return o;
    }

    /**
     * Everyone on a seat that isn't closed, as `gameSetup` has its seats. LobbyProblem says who isn't ready.
     *
     * @param starter whoever starts it, who is ready by that
     */
    List<JsonObject> contestants(Member starter, boolean needDecks) {
        List<JsonObject> out = new ArrayList<>();
        Set<String> names = new HashSet<>();
        for (Seat s : seats) if (s.who == For.AI && s.name != null) names.add(s.name);
        for (int i = 0; i < seats.size(); i++) {
            Seat s = seats.get(i);
            if (s.who == For.CLOSED) continue;
            JsonObject o = s.who == For.AI ? aiToStart(s) : playerToStart(i, s.member, starter, needDecks && choosesDeck(s), names);
            if (modeSeat(i) != null) LobbyModes.addStart(modeSeat(i), o);
            out.add(o);
        }
        return out;
    }

    /**
     * The match to start, as `gameSetup` in the protocol. Each seat that isn't closed gets its number
     * in it (`gameSeat`). LobbyProblem says what is missing.
     */
    JsonObject toStart(Member starter, boolean dealsDecks) {
        JsonObject o = setup.deepCopy();
        for (String field : List.of("kind", "draft", "tournament", "options")) o.remove(field);
        if (mode != null) o.addProperty("mode", mode.base());
        if (mode != null && mode.ownDeckRules()) o.addProperty("allowIllegal", true);
        JsonArray list = new JsonArray(), teams = new JsonArray(), avatars = new JsonArray();
        contestants(starter, !dealsDecks).forEach(list::add);
        // An extension's program can add a seat of its own.
        if (list.size() < (mode == null ? 2 : mode.min())) throw new LobbyProblem("notReady", mode == null ? "A game needs at least two players." : mode.name() + " needs more players.");
        if (list.size() > MOST_IN_A_GAME) throw new LobbyProblem("notReady", "A game has at most " + MOST_IN_A_GAME + " players. Close some seats, or play a tournament.");
        List<Seat> open = openSeats();
        for (int i = 0; i < open.size(); i++) {
            Seat s = open.get(i);
            s.gameSeat = i;
            // A seat without a team is a team of its own, with a number that no seat can be given.
            teams.add(s.team != null ? s.team : 100 + i);
            avatars.add(s.member == null || s.member.vanguard == null ? "" : s.member.vanguard);
        }
        o.add("seats", list);
        if (open.stream().anyMatch(s -> s.team != null)) o.add("teams", teams);
        o.add("avatars", avatars);
        if (o.has("archenemy")) {
            int a = o.get("archenemy").getAsInt();
            Integer seat = a < seats.size() ? seats.get(a).gameSeat : null;
            if (seat == null) throw new LobbyProblem("notReady", "The archenemy's seat is closed. Choose another seat.");
            o.addProperty("archenemy", seat);
        }
        return o;
    }

    private static JsonObject aiToStart(Seat s) {
        JsonObject o = new JsonObject();
        o.addProperty("player", "ai");
        if (s.name != null) o.addProperty("name", s.name);
        if (s.aiProfile != null) o.addProperty("aiProfile", s.aiProfile);
        o.add("deck", s.deck != null ? s.deck : new JsonPrimitive("random"));
        return o;
    }

    /** @param names the names taken so far. Two players may have the same one, but not two seats of a game. */
    private static JsonObject playerToStart(int number, Member m, Member starter, boolean needsDeck, Set<String> names) {
        if (m == null) throw new LobbyProblem("notReady", "Seat " + (number + 1) + " is free. Wait for a player, give it to Forge's AI or close it.");
        String who = m.player.name(), name = who;
        if (!m.here()) throw new LobbyProblem("notReady", who + " isn't connected.");
        if (m.deck == null && needsDeck) throw new LobbyProblem("notReady", (m == starter ? "You haven't" : who + " hasn't") + " chosen a deck.");
        if (!m.ready && m != starter) throw new LobbyProblem("notReady", who + " isn't ready.");
        for (int n = 2; !names.add(name); n++) name = who + " " + n;
        JsonObject o = new JsonObject();
        o.addProperty("player", "human");
        o.addProperty("name", name);
        o.addProperty("sideboarding", m.player.sideboards());
        if (m.player.portrait() != null) o.addProperty("portrait", m.player.portrait());
        o.add("deck", m.deck != null ? m.deck : new JsonPrimitive("random"));
        return o;
    }
}
