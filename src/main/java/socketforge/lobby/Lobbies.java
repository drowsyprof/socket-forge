package socketforge.lobby;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import socketforge.config.Config;
import socketforge.config.Secrets;
import socketforge.config.Settings;
import socketforge.extensions.ExtensionMode;
import socketforge.extensions.Extensions;
import socketforge.extensions.Manifest;
import socketforge.extensions.Programs;
import socketforge.game.Table;
import socketforge.game.Tables;
import socketforge.lobby.Lobby.For;
import socketforge.lobby.Lobby.Member;
import socketforge.lobby.Lobby.Seat;
import socketforge.lobby.Lobby.State;
import socketforge.players.Connection;
import socketforge.players.Player;
import socketforge.players.Players;
import socketforge.tournaments.SavedTournaments;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.LongSupplier;

/**
 * The server's lobbies: who may join, change and start them, and what happens to them when people
 * lose their connection. `protocol/lobbies.json` has the rules as players see them. LobbyMessages
 * takes the messages, a Lobby holds one lobby's state, an Activity is what a lobby does while it plays, and
 * LobbyGames plays the games.
 *
 * <p>One lock guards all of it. Whoever holds it may take the locks of Tables and Players, never the
 * other way round, and never waits for a game: Forge says when one is over (`over`).
 */
public final class Lobbies {
    /** How long a seat is kept, and a leader leads, without a connection. */
    static final long AWAY = 2 * 60_000;
    /** How long a game goes on with nobody there. */
    static final long EMPTY = 30 * 60_000;
    private static final int CODE_GROUPS = 2;

    private final Settings settings;
    private final Players players;
    final Tables tables;
    final LobbyGames games;
    private final LobbyModes modes;
    private final Extensions extensions;
    /** The extensions' programs, and what they do here. */
    final Programs programs;
    private final LobbyPrograms lobbyPrograms;
    final SavedTournaments tournaments;
    /** The time, in milliseconds. */
    final LongSupplier clock;
    /** By id, the oldest first. */
    private final Map<String, Lobby> lobbies = new LinkedHashMap<>();
    private int count;
    /** The list as players and the admin last got it, so that it is sent only when it has changed. */
    private JsonObject listed = list(false), listedForAdmin = list(true);

    public Lobbies(Settings settings, Players players, Tables tables, LobbyGames games, Extensions extensions, Programs programs,
                   SavedTournaments tournaments, LongSupplier clock) {
        modes = new LobbyModes(extensions);
        this.extensions = extensions;
        this.programs = programs;
        lobbyPrograms = new LobbyPrograms(this, extensions, programs);
        this.settings = settings;
        this.players = players;
        this.tables = tables;
        this.games = games;
        this.tournaments = tournaments;
        this.clock = clock;
    }

    public LobbyPrograms programs() { return lobbyPrograms; }

    /** Every lobby. Hold the lock while you use it. */
    Iterable<Lobby> all() { return lobbies.values(); }

    /** A lobby by its id, or null. */
    Lobby get(String id) { return lobbies.get(id); }

    // ---------- Who is where ----------

    private Lobby of(Player p) {
        for (Lobby l : lobbies.values()) if (l.member(p) != null) return l;
        return null;
    }

    Lobby need(Player p) {
        Lobby l = of(p);
        if (l == null) throw new LobbyProblem("noLobby", "You aren't in a lobby.");
        return l;
    }

    /** The player's lobby, when it isn't in a match: most things can only change then. */
    private Lobby needSetup(Player p) {
        Lobby l = need(p);
        if (l.state != State.SETUP) throw new LobbyProblem("lobbyPlaying", "That can't change until the match is over.");
        return l;
    }

    public synchronized boolean in(Player p) { return of(p) != null; }

    /** Whether a table is a lobby's. */
    public synchronized boolean playsAt(Table t) { return lobbies.values().stream().anyMatch(l -> l.tables.contains(t)); }

    /** Whether a player's lobby is in a match, a draft or a tournament. */
    public synchronized boolean plays(Player p) {
        Lobby l = of(p);
        return l != null && l.activity != null;
    }

    /** Whether a player may do what a leader can, in the lobby they are in. */
    public synchronized boolean leads(Player p) {
        Lobby l = of(p);
        return l != null && (p.admin || l.leader.player == p);
    }

    public boolean mayCreate(Player p) { return p.extension == null && (p.admin || settings.now().playersCanCreateLobbies()); }

    // ---------- Creating, joining and leaving ----------

    private void checkMayOpen(Player p) {
        if (!mayCreate(p)) throw new LobbyProblem("notAllowed", "Only the admin of this server can create lobbies.");
        if (in(p)) throw new LobbyProblem("inLobby", "You are in a lobby already. Leave it first.");
        if (lobbies.size() >= settings.now().limits().lobbies()) throw new LobbyProblem("tooManyLobbies", "This server has as many lobbies as it allows.");
    }

    public synchronized JsonObject create(Player p, JsonObject m) {
        checkMayOpen(p);
        Lobby l = new Lobby("L" + (count + 1), Secrets.code(CODE_GROUPS));
        l.name = m.has("name") ? line(m, "name") : p.name() + "'s lobby";
        JsonObject setup = new JsonObject();
        setup.addProperty("kind", "game");
        setup.addProperty("mode", "constructed");
        setup.addProperty("games", 1);
        l.setup = changed(p, setup, m.has("setup") ? m.getAsJsonObject("setup") : new JsonObject());
        if (m.has("open")) l.open = m.get("open").getAsBoolean();
        allow(l, m);
        l.mode = modes.of(l.setup);
        modes.checkShows(l.mode, p, true);
        if (m.has("seats")) modes.checkSeats(l.setup, m.get("seats").getAsInt());
        for (int i = m.has("seats") ? m.get("seats").getAsInt() : 2; i > 0; i--) l.seats.add(new Seat());
        LobbyModes.fitSeats(l);
        count++;
        lobbies.put(l.id, l);
        l.leader = enter(l, p);
        lobbyPrograms.askOptions(l);
        send(l);
        return l.toJson();
    }

    /** Opens a lobby that goes on with a saved tournament. Its seats are the places in it. */
    public synchronized JsonObject resume(Player p, String id) {
        checkMayOpen(p);
        JsonObject saved = tournaments.get(id);
        if (saved == null) throw new LobbyProblem("noTournament", "There is no such saved tournament.");
        checkNotOpen(id);
        Lobby l = new Lobby("L" + (count + 1), Secrets.code(CODE_GROUPS));
        l.name = saved.get("name").getAsString();
        l.open = false;
        // An extension it needs can be gone since.
        l.setup = modes.checked(saved.getAsJsonObject("setup"), games, true);
        l.mode = modes.of(l.setup);
        TournamentActivity.places(saved, l);
        l.resumes = saved;
        l.resumesId = id;
        l.tournament = saved.getAsJsonObject("tournament");
        count++;
        lobbies.put(l.id, l);
        l.leader = enter(l, p);
        send(l);
        return l.toJson();
    }

    private void checkNotOpen(String tournament) {
        for (Lobby l : lobbies.values())
            if (tournament.equals(l.resumesId) || l.activity instanceof TournamentActivity a && a.id.equals(tournament)) throw new LobbyProblem("inLobby", "The lobby " + l.name + " has that tournament open.");
    }

    public synchronized void deleteTournament(String id) {
        if (tournaments.get(id) == null) throw new LobbyProblem("noTournament", "There is no such saved tournament.");
        checkNotOpen(id);
        tournaments.delete(id);
    }

    private static void notWhileResuming(Lobby l, String what) {
        if (l.resumes != null) throw new LobbyProblem("setupFailed", what + " can't change: this lobby goes on with a saved tournament.");
    }

    public synchronized JsonObject join(Player p, JsonObject m) {
        if (p.extension != null) throw new LobbyProblem("notAllowed", "An extension's program can't join a lobby.");
        if (in(p)) throw new LobbyProblem("inLobby", "You are in a lobby already. Leave it first.");
        Lobby l = find(p, m);
        if (l == null) throw new LobbyProblem("noLobby", m.has("code") ? "No lobby has that code." : "There is no such lobby.");
        if (!p.admin) {
            if (l.removed.contains(p)) throw new LobbyProblem("notAllowed", "The leader of this lobby has removed you.");
            if (p.llm() && !l.llms) throw new LobbyProblem("notWelcome", "This lobby is closed to LLMs.");
            if (p.bot() && !l.bots) throw new LobbyProblem("notWelcome", "This lobby is closed to Bots.");
        }
        if (!l.onlyAis()) {
            if (l.activity != null && !l.activity.takesNewcomers()) throw new LobbyProblem("lobbyPlaying", "They are playing. Try again after their draft or tournament.");
            if (l.activity == null && l.freeSeat() == null) throw new LobbyProblem("lobbyFull", "This lobby has no free seat.");
        }
        modes.checkShows(l.mode, p, true);
        Member me = enter(l, p);
        if (l.activity != null) l.activity.joined(me);
        send(l);
        return l.toJson();
    }

    /** The lobby a joinLobby means: by its code, or by its id when it is open or for the admin. Null when there is none. */
    private Lobby find(Player p, JsonObject m) {
        if (m.has("code")) {
            String code = Secrets.plainCode(m.get("code").getAsString());
            for (Lobby l : lobbies.values()) if (Secrets.same(Secrets.plainCode(l.code), code)) return l;
            return null;
        }
        Lobby l = m.has("lobby") ? lobbies.get(m.get("lobby").getAsString()) : null;
        return l != null && (l.open || p.admin) ? l : null;
    }

    private Member enter(Lobby l, Player p) {
        Member m = new Member(p, l.said);
        l.members.add(m);
        l.emptySince = 0;
        Seat free = l.state == State.SETUP ? l.freeSeat() : null;
        // Whoever comes back to a saved tournament gets their own place, if their name still says which it is.
        if (free != null && l.resumes != null) for (Seat s : l.seats) if (s.who == For.PLAYER && s.member == null && p.name().equals(s.name)) free = s;
        if (free != null) free.member = m;
        return m;
    }

    public synchronized void leave(Player p) {
        Lobby l = need(p);
        out(l, l.member(p), "left");
    }

    public synchronized void removePlayer(Player by, String id) {
        Lobby l = need(by);
        Member m = member(l, id);
        if (m.player == by) throw new LobbyProblem("badMessage", "To go yourself, leave the lobby.");
        if (m.player.admin) throw new LobbyProblem("notAllowed", "The admin of this server can't be removed.");
        l.removed.add(m.player);
        out(l, m, "removed");
    }

    /** The admin has sent a player away. */
    public synchronized void gone(Player p) {
        Lobby l = of(p);
        if (l != null) out(l, l.member(p), "removed");
    }

    public synchronized void closeLobby(String id) {
        Lobby l = lobbies.get(id);
        if (l == null) throw new LobbyProblem("noLobby", "There is no such lobby.");
        close(l);
    }

    private static Member member(Lobby l, String id) {
        for (Member m : l.members) if (m.player.id.equals(id)) return m;
        throw new LobbyProblem("noPlayer", "There is no such player in this lobby.");
    }

    /** Takes someone out of a lobby. If they are in its game, they concede. */
    private void out(Lobby l, Member m, String reason) {
        Seat s = l.seatOf(m);
        if (s != null) s.member = null;
        l.members.remove(m);
        lobbyPrograms.left(l, m.player);
        stand(l, m.player);
        sayLeft(l, m.player, reason);
        if (l.members.isEmpty()) { close(l); return; }
        if (l.leader == m) l.leader = l.members.stream().filter(Member::here).findFirst().orElse(l.members.get(0));
        if (s != null && l.activity != null) l.activity.left(s);
        else if (s != null) s.playDrafted(m);
        send(l);
    }

    private void close(Lobby l) {
        lobbies.remove(l.id);
        Activity a = l.activity;
        l.activity = null;
        if (a != null) a.stopped();
        for (Member m : l.members) { stand(l, m.player); sayLeft(l, m.player, "closed"); }
        l.tables.forEach(games::close);
        sendList();
        for (Member m : l.members) sendList(m.player);
    }

    /** Takes a player from a table of the lobby's to where they sit without one: the admin at the main table, the others nowhere. */
    void stand(Lobby l, Player p) {
        if (p.at != null && l.tables.contains(p.at.table)) tables.sit(p, p.admin ? tables.main.session(0) : null);
    }

    private void sayLeft(Lobby l, Player p, String reason) {
        JsonObject m = new JsonObject();
        m.addProperty("type", "leftLobby");
        m.addProperty("lobby", l.id);
        m.addProperty("reason", reason);
        players.send(p, m);
        if (!reason.equals("closed")) sendList(p);
    }

    // ---------- What players change ----------

    public synchronized void takeSeat(Player p, Integer seat) {
        Lobby l = needSetup(p);
        Member m = l.member(p);
        Seat to = seat == null ? null : seat(l, seat), from = l.seatOf(m);
        if (to != null && to != from && (to.who != For.PLAYER || to.member != null)) throw new LobbyProblem("seatTaken", "That seat isn't free.");
        if (from != null) from.member = null;
        if (to != null) to.member = m;
        else m.ready = false;
        send(l);
    }

    private static Seat seat(Lobby l, int number) {
        if (number >= l.seats.size()) throw new LobbyProblem("badMessage", "This lobby's seats are numbered from 0 to " + (l.seats.size() - 1) + ".");
        return l.seats.get(number);
    }

    public void chooseDeck(Player p, JsonElement deck, String vanguard) {
        JsonObject setup;
        synchronized (this) {
            Lobby l = needSetup(p);
            notWhileResuming(l, "Decks");
            setup = l.setup.deepCopy();
            if (l.drafted) { chooseDrafted(l, l.member(p), deck); return; }
        }
        // Without the lock, since Forge may take a while. The deck is checked again as the game starts.
        if (vanguard != null) games.checkVanguard(vanguard);
        JsonObject look = deckLook(p, deck, setup);
        synchronized (this) {
            Lobby l = needSetup(p);
            Member m = l.member(p);
            m.deck = deck;
            m.deckLook = look;
            m.vanguard = vanguard;
            m.ready = false;
            send(l);
        }
    }

    /** Checks a deck for a setup, and returns what others see of it. Can take a while, so not under the lock. */
    private JsonObject deckLook(Player p, JsonElement deck, JsonObject setup) {
        JsonObject look = games.deck(deck, modes.forges(setup), mayUseSaved(p));
        ExtensionMode mode = modes.of(setup);
        if (modes.bans(setup)) modes.checkBans(setup, "This deck", games.cards(deck, mayUseSaved(p)));
        if (lobbyPrograms.checksDecks(mode) == null || isTrue(setup, "allowIllegal")) return look;
        return lobbyPrograms.checked(mode, setup.getAsJsonObject("options"), games.cards(deck, mayUseSaved(p)), look);
    }

    /** The extension whose program has a part in a lobby's mode, or null. */
    Manifest programOf(Lobby l) {
        Manifest m = l.mode == null ? null : extensions.owner(l.mode.id());
        return m == null || m.uses().isEmpty() ? null : m;
    }

    /** The lobby's setup as Forge knows it. */
    JsonObject forges(Lobby l) { return modes.forges(l.setup).deepCopy(); }

    /** Refuses a match whose decks have cards that the lobby's setup bans. */
    void checkBans(Lobby l, JsonObject match) {
        if (!modes.bans(l.setup)) return;
        for (JsonElement e : match.getAsJsonArray("seats")) {
            JsonObject s = e.getAsJsonObject();
            if (s.has("deck")) modes.checkBans(l.setup, s.has("name") ? s.get("name").getAsString() + "'s deck" : "The deck of a Forge AI", games.cards(s.get("deck"), true));
        }
    }

    /** A setup with other options for its mode, checked as when the leader changes it. */
    JsonObject withOptions(JsonObject setup, JsonObject options) {
        JsonObject out = setup.deepCopy();
        options.entrySet().forEach(o -> out.getAsJsonObject("options").add(o.getKey(), o.getValue()));
        return modes.checked(out, games, true);
    }

    /** Whether an extension's program checks the decks of a player's lobby. */
    synchronized boolean hasDecksChecked(Player p) {
        Lobby l = of(p);
        return l != null && lobbyPrograms.checksDecks(l.mode) != null;
    }

    /** After a draft everyone plays with what they drafted. */
    private void chooseDrafted(Lobby l, Member m, JsonElement deck) {
        if (m.drafted == null) throw new LobbyProblem("deckFailed", "You didn't draft here. Wait for the next draft, or for the leader to change the mode.");
        if (!deck.isJsonObject()) throw new LobbyProblem("deckFailed", "Make a deck from the cards you drafted.");
        m.draft(m.drafted.with(deck.getAsJsonObject()));
        m.ready = false;
        send(l);
        showDraftedDeck(l, m);
    }

    void showDraftedDeck(Lobby l, Member m) {
        if (m.drafted == null) return;
        JsonObject o = m.drafted.details();
        o.addProperty("type", "draftedDeck");
        o.addProperty("lobby", l.id);
        tell(m.player, o);
    }

    /** The decks that were drafted for Forge's AIs, for whoever wants to keep them. During a game they are secret. */
    synchronized JsonObject draftedDecks(Player p) {
        Lobby l = needSetup(p);
        JsonArray decks = new JsonArray();
        for (int i = 0; i < l.seats.size(); i++) {
            Seat s = l.seats.get(i);
            if (s.drafted == null) continue;
            JsonObject of = s.drafted.details(), o = new JsonObject();
            o.addProperty("seat", i);
            o.add("name", of.get("name"));
            o.add("sections", of.get("sections"));
            decks.add(o);
        }
        JsonObject m = new JsonObject();
        m.addProperty("type", "draftedDecks");
        m.addProperty("lobby", l.id);
        m.add("decks", decks);
        return m;
    }

    private boolean mayUseSaved(Player p) { return p.admin || settings.now().shareSavedDecks(); }

    public synchronized void ready(Player p, boolean ready) {
        Lobby l = need(p);
        Member m = l.member(p);
        if (l.activity != null) { l.activity.ready(m, ready); return; }
        if (ready && l.seatOf(m) == null) throw new LobbyProblem("notReady", "Take a seat first.");
        if (ready && m.deck == null && l.choosesDeck(l.seatOf(m)) && !l.kind().equals("draft") && !dealsDecks(l)) throw new LobbyProblem("notReady", "Choose a deck first.");
        m.ready = ready;
        send(l);
    }

    /** Whether Forge deals everyone in the lobby a deck. */
    boolean dealsDecks(Lobby l) { return l.mode != null && l.mode.dealsDecks() || games.dealsDecks(modes.forges(l.setup)); }

    public synchronized void chat(Player p, String text) {
        Lobby l = need(p);
        if (oneLine(text).isEmpty()) throw new LobbyProblem("badMessage", "There is nothing to say.");
        if (!p.mayChat(clock.getAsLong())) throw new LobbyProblem("chatTooFast", "You are saying a lot. Wait a moment.");
        say(l, p.toJson(), text);
    }

    /** Says something to everyone in a lobby. */
    void say(Lobby l, JsonObject from, String text) {
        JsonObject m = l.say(from, oneLine(text), clock.getAsLong());
        for (Member x : l.members) players.send(x.player, m);
    }

    private static String oneLine(String s) { return s.replaceAll("\\p{Cntrl}+", " ").trim(); }

    private static String line(JsonObject m, String field) {
        String s = oneLine(m.get(field).getAsString());
        if (s.isEmpty()) throw new LobbyProblem("badMessage", "`" + field + "` is empty.");
        return s;
    }

    // ---------- What the leader changes ----------

    public synchronized void change(Player p, JsonObject m) {
        Lobby l = m.has("setup") || m.has("seats") ? needSetup(p) : need(p);
        if (m.has("setup") || m.has("seats")) notWhileResuming(l, "The setup");
        if (m.has("seats") && !m.has("setup")) modes.checkSeats(l.setup, m.get("seats").getAsInt());
        // Everything that can be refused comes first, so a refused message changes nothing.
        String name = m.has("name") ? line(m, "name") : l.name;
        Member leader = m.has("leader") ? member(l, m.get("leader").getAsString()) : l.leader;
        if (m.has("setup")) {
            JsonObject before = l.setup, after = changed(p, before, m.getAsJsonObject("setup"));
            ExtensionMode mode = modes.of(after);
            if (mode != l.mode) for (Member x : l.members) modes.checkShows(mode, x.player, x.player == p);
            if (m.has("seats")) modes.checkSeats(after, m.get("seats").getAsInt());
            l.setup = after;
            boolean other = mode != l.mode;
            l.mode = mode;
            if (other) clearMode(l);
            if (other || !before.get("kind").equals(after.get("kind"))) LobbyModes.fitSeats(l);
            if (l.drafted && !before.get("mode").equals(l.setup.get("mode"))) l.forgetDraft();
            if (!before.get("kind").equals(l.setup.get("kind"))) l.tournament = null;
            // With the decks they drafted, being ready says that a deck is finished, whatever is played with it.
            if (!l.drafted || l.kind().equals("draft")) l.nobodyReady();
        }
        l.name = name;
        l.leader = leader;
        if (m.has("open")) l.open = m.get("open").getAsBoolean();
        allow(l, m);
        if (m.has("seats")) {
            int seats = m.get("seats").getAsInt();
            while (l.seats.size() < seats) l.seats.add(new Seat());
            while (l.seats.size() > seats) free(l.seats.remove(l.seats.size() - 1));
        }
        lobbyPrograms.askOptions(l);
        send(l);
    }

    /** Takes away what the last extension's mode showed. */
    private void clearMode(Lobby l) {
        for (Member m : l.members) {
            if (!l.notes.any(m.player)) continue;
            l.notes.forget(m.player);
            tell(m.player, l.notes.toJson(l.id, m.player));
        }
        l.notes.clear();
        l.status = null;
        l.kept = null;
        l.optionsData = null;
    }

    private static void allow(Lobby l, JsonObject m) {
        if (!m.has("allow")) return;
        JsonObject a = m.getAsJsonObject("allow");
        if (a.has("bots")) l.bots = a.get("bots").getAsBoolean();
        if (a.has("llms")) l.llms = a.get("llms").getAsBoolean();
    }

    /** A setup with changes made, checked by Forge and with every rule given. */
    private JsonObject changed(Player by, JsonObject setup, JsonObject changes) {
        JsonObject out = setup.deepCopy();
        // Another mode has options of its own.
        if (changes.has("mode") && !changes.get("mode").equals(setup.get("mode"))) out.remove("options");
        for (var e : changes.entrySet()) {
            if (e.getKey().equals("rules") && out.has("rules")) e.getValue().getAsJsonObject().entrySet().forEach(r -> out.getAsJsonObject("rules").add(r.getKey(), r.getValue()));
            else if (e.getKey().equals("options") && out.has("options")) e.getValue().getAsJsonObject().entrySet().forEach(o -> out.getAsJsonObject("options").add(o.getKey(), o.getValue()));
            else out.add(e.getKey(), e.getValue());
        }
        if (out.has("variants") && out.getAsJsonArray("variants").isEmpty()) out.remove("variants");
        if (out.has("timers") && out.getAsJsonObject("timers").isEmpty()) out.remove("timers");
        String kind = out.get("kind").getAsString();
        if (kind.equals("draft") && !out.has("draft")) out.add("draft", one("pool", "Full"));
        if (kind.equals("tournament")) {
            if (!out.has("tournament")) out.add("tournament", new JsonObject());
            if (!out.getAsJsonObject("tournament").has("system")) out.getAsJsonObject("tournament").addProperty("system", "swiss");
            if (isTrue(out, "twoHeadedGiant") || isTrue(out, "sharedTeamTurns") || out.has("variants") && out.getAsJsonArray("variants").contains(new JsonPrimitive("archenemy")))
                throw new LobbyProblem("setupFailed", "In a tournament one player meets another. Turn off Two-Headed Giant, team turns and Archenemy first.");
        }
        return modes.checked(out, games, mayUseSaved(by));
    }

    private static JsonObject one(String field, String value) {
        JsonObject o = new JsonObject();
        o.addProperty(field, value);
        return o;
    }

    private static boolean isTrue(JsonObject o, String field) { return o.has(field) && o.get(field).getAsBoolean(); }

    /** Whoever has the seat stands up. */
    static void free(Seat s) {
        if (s.member != null) s.member.ready = false;
        s.member = null;
    }

    public void changeSeat(Player p, JsonObject m) {
        JsonObject setup = null;
        if (m.has("deck")) synchronized (this) { setup = needSetup(p).setup.deepCopy(); }
        // As in chooseDeck, without the lock.
        changeSeat(p, m, setup == null ? null : deckLook(p, m.get("deck"), setup));
    }

    private synchronized void changeSeat(Player p, JsonObject m, JsonObject look) {
        Lobby l = need(p);
        Seat s = seat(l, m.get("seat").getAsInt());
        For who = m.has("for") ? For.of(m.get("for").getAsString()) : s.who;
        if (l.activity != null && who == For.AI && s.who == For.PLAYER) {
            l.activity.handToAi(s);
            send(l);
            return;
        }
        if (l.activity != null && m.has("player") && !m.get("player").isJsonNull()) {
            Member to = member(l, m.get("player").getAsString());
            if (l.seatOf(to) != null) throw new LobbyProblem("seatTaken", to.player.name() + " has a seat in the game already.");
            nobodyPlaysAlone(to);
            l.activity.handTo(s, to);
            send(l);
            return;
        }
        needSetup(p);
        if (s.who == For.CLOSED || who == For.CLOSED || m.has("deck")) notWhileResuming(l, "That");
        String refusal = LobbyModes.refusal(l.mode, m.get("seat").getAsInt(), who);
        if (refusal != null) throw new LobbyProblem("setupFailed", refusal);
        if (l.mode != null && m.has("team") && !m.get("team").isJsonNull()) throw new LobbyProblem("setupFailed", l.mode.name() + " makes its own teams.");
        for (String field : new String[]{"deck", "name", "aiProfile"})
            if (m.has(field) && who != For.AI) throw new LobbyProblem("badMessage", "`" + field + "` is for a seat of Forge's AI.");
        String player = m.has("player") && !m.get("player").isJsonNull() ? m.get("player").getAsString() : null;
        Member sitter = player == null ? null : member(l, player);
        if (sitter != null && who != For.PLAYER) throw new LobbyProblem("seatTaken", "That seat isn't for a player.");
        String profile = m.has("aiProfile") && !m.get("aiProfile").isJsonNull() ? m.get("aiProfile").getAsString() : null;
        if (profile != null) games.checkAiProfile(profile);
        String name = m.has("name") && !m.get("name").isJsonNull() ? line(m, "name") : null;

        if (who != s.who) {
            free(s);
            s.who = who;
            // Forge's AI takes a place in a saved tournament under a name of its own.
            if (l.resumes != null) s.name = null;
        }
        if (m.has("player")) {
            Seat from = sitter == null ? null : l.seatOf(sitter);
            Member before = s.member;
            if (from != null) from.member = before;
            else free(s);
            s.member = sitter;
        }
        if (m.has("team")) s.team = m.get("team").isJsonNull() ? null : m.get("team").getAsInt();
        if (m.has("name")) s.name = name;
        if (m.has("aiProfile")) s.aiProfile = profile;
        if (m.has("deck")) { s.deck = m.get("deck"); s.deckLook = look; s.drafted = null; }
        lobbyPrograms.askOptions(l);
        send(l);
    }

    // ---------- Playing ----------

    /**
     * Starts what the lobby plays. This checks what can be checked at once. The work it returns finds
     * the decks or the packs and begins, and is for the setup thread. Both throw what goes wrong.
     */
    public synchronized Runnable start(Player p) {
        Lobby l = needSetup(p);
        int seats = l.openSeats().size();
        int games = switch (l.kind()) { case "draft" -> 0; case "tournament" -> seats / 2; default -> 1; };
        int ais = l.kind().equals("draft") ? 0 : l.ais();
        Config.Limits limits = settings.now().limits();
        for (Lobby x : lobbies.values()) if (x.activity != null) { games += x.activity.games(); ais += x.activity.ais(); }
        if (games > limits.games()) throw new LobbyProblem("tooManyGames", "This server plays at most " + limits.games() + " games at once. Try again after one of them.");
        if (ais > limits.aiPlayers()) throw new LobbyProblem("tooManyAis", "This server allows " + limits.aiPlayers() + " Forge AI players at once.");
        nobodyPlaysAlone(l);
        if (l.optionsAsked != null) throw new LobbyProblem("notReady", l.mode.name() + " is still setting its options. Try again in a moment.");
        Member starter = l.member(p);
        Activity a;
        try {
            a = switch (l.kind()) {
                case "draft" -> new DraftActivity(this, l, starter);
                case "tournament" -> new TournamentActivity(this, l, starter);
                default -> matchOrMode(l, starter);
            };
        } catch (LobbyProblem e) { l.clearSeats(); throw e; }
        // From now on nobody can change it.
        l.activity = a;
        l.state = State.PLAYING;
        l.tournament = null;
        l.resumes = null;
        l.resumesId = null;
        return () -> run(l, a, a::begin);
    }

    private Activity matchOrMode(Lobby l, Member starter) {
        Manifest by = programOf(l);
        return by != null ? new ModeActivity(this, l, starter, by) : new MatchActivity(this, l, starter);
    }

    /** Goes on with what the lobby plays. As with `start`, the work it returns is for the setup thread. */
    public synchronized Runnable next(Player p) {
        Lobby l = need(p);
        if (l.activity == null) throw new LobbyProblem("noGame", "There is no next game.");
        Activity a = l.activity;
        Runnable work = a.next();
        return () -> run(l, a, work);
    }

    /** What goes wrong ends the activity. */
    private void run(Lobby l, Activity a, Runnable work) {
        try { work.run(); }
        catch (RuntimeException e) { a.now(() -> done(l)); throw e; }
    }

    public synchronized void end(Player p) {
        Lobby l = need(p);
        if (l.activity == null) throw new LobbyProblem("noGame", "No game is running.");
        l.activity.end();
    }

    public synchronized void pick(Player p, int round, int pick, int index) {
        Lobby l = need(p);
        if (!(l.activity instanceof DraftActivity d)) throw new LobbyProblem("noGame", "You aren't drafting.");
        d.pick(l.member(p), round, pick, index);
    }

    /** Whether a lobby is open and doing this. */
    boolean does(Lobby l, Activity a) { return l.activity == a && lobbies.get(l.id) == l; }

    /** What the lobby did is over: it goes back to `setup`. */
    void done(Lobby l) {
        Activity a = l.activity;
        l.activity = null;
        if (a != null) a.stopped();
        l.state = State.SETUP;
        l.nobodyReady();
        l.clearSeats();
        giveTimeToComeBack(l);
        send(l);
    }

    /** Whoever lost their connection during a game has as long to come back as anyone, from now on. */
    void giveTimeToComeBack(Lobby l) { for (Member m : l.members) if (!m.here()) m.awaySince = clock.getAsLong(); }

    void nobodyPlaysAlone(Lobby l) {
        for (Seat s : l.seats) if (s.member != null) nobodyPlaysAlone(s.member);
    }

    private void nobodyPlaysAlone(Member m) {
        if (games.playsAlone(m.player)) throw new LobbyProblem("notReady", m.player.name() + " is still in a game of their own.");
    }

    /** Refuses someone whose client can't show what the lobby's mode sends its players. */
    void checkShows(Lobby l, Member m) { modes.checkShows(l.mode, m.player, false); }

    Table openTable(Lobby l) {
        Table t = games.open();
        l.tables.add(t);
        return t;
    }

    void closeTables(Lobby l) { List.copyOf(l.tables).forEach(t -> closeTable(l, t)); }

    void closeTable(Lobby l, Table t) {
        for (Member m : l.members) if (m.player.at != null && m.player.at.table == t) stand(l, m.player);
        l.tables.remove(t);
        games.close(t);
    }

    /**
     * Brings the admin back to the main table, for a game of their own there. Throws while their lobby
     * plays, as they can't be at both.
     */
    public synchronized void playAlone(Player p) {
        Lobby l = of(p);
        if (l != null && l.activity != null && l.activity.holds(l.member(p)))
            throw new LobbyProblem("lobbyPlaying", "Your lobby's game is still going. End it or leave the lobby first.");
        if (p.at == null || p.at.table != tables.main) tables.sit(p, tables.main.session(0));
    }

    // ---------- Connections coming and going ----------

    /** A connection came in, new or back: it gets its lobby, or the list of them. */
    public synchronized void arrived(Connection c) {
        Lobby l = of(c.player);
        if (l == null) { c.send(list(c.player.admin)); return; }
        Member m = l.member(c.player);
        boolean back = !m.here();
        m.awaySince = 0;
        l.emptySince = 0;
        if (back) send(l);
        else c.send(l.toJson());
        l.chatFor(m).forEach(c::send);
        if (l.notes.any(c.player)) c.send(l.notes.toJson(l.id, c.player));
        if (l.activity == null) { showDraftedDeck(l, m); return; }
        if (back) l.activity.back(m);
        l.activity.show(m);
    }

    public synchronized void closed(Connection c) {
        Lobby l = of(c.player);
        if (l == null || players.here(c.player)) return;
        Member m = l.member(c.player);
        m.awaySince = clock.getAsLong();
        if (l.members.stream().noneMatch(Member::here)) l.emptySince = clock.getAsLong();
        send(l);
        if (l.activity != null) l.activity.missed(m);
    }

    /** What a player says of themself has changed. */
    public synchronized void profileChanged(Player p) {
        Lobby l = of(p);
        if (l != null) send(l);
    }

    /** Lets go of people who have been away for too long, and whatever else happens with time. For a timer, about once a second. */
    public synchronized void tick() {
        long t = clock.getAsLong();
        for (Lobby l : java.util.List.copyOf(lobbies.values())) {
            if (l.activity != null) l.activity.tick();
            if (l.state == State.PLAYING) {
                if (l.emptySince != 0 && t - l.emptySince >= EMPTY) { close(l); continue; }
                if (l.leader.here() || t - l.leader.awaySince < AWAY) continue;
                l.members.stream().filter(Member::here).findFirst().ifPresent(m -> { l.leader = m; send(l); });
            } else {
                for (Member m : java.util.List.copyOf(l.members)) if (!m.here() && t - m.awaySince >= AWAY) out(l, m, "left");
            }
        }
    }

    // ---------- Telling people ----------

    void tell(Player p, JsonObject m) { players.send(p, m); }

    /** Sends a lobby to everyone in it, and the list to everyone without one when that changed. */
    void send(Lobby l) {
        JsonObject m = l.toJson();
        for (Member x : l.members) players.send(x.player, m);
        sendList();
    }

    /** The `lobbies` message: the open ones, or all of them for the admin. */
    public synchronized JsonObject list(boolean all) {
        JsonArray a = new JsonArray();
        for (Lobby l : lobbies.values()) if (l.open || all) a.add(l.listed());
        JsonObject m = new JsonObject();
        m.addProperty("type", "lobbies");
        m.add("lobbies", a);
        return m;
    }

    private void sendList(Player p) { players.send(p, list(p.admin)); }

    private void sendList() {
        JsonObject open = list(false), all = list(true);
        boolean changed = !Objects.equals(open, listed), changedForAdmin = !Objects.equals(all, listedForAdmin);
        listed = open;
        listedForAdmin = all;
        for (Connection c : players.connections())
            if ((c.player.admin ? changedForAdmin : changed) && c.player.extension == null && of(c.player) == null) c.send(c.player.admin ? all : open);
    }
}
