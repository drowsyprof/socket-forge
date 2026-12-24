package socketforge.lobby;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import socketforge.extensions.AddedCard;
import socketforge.extensions.Manifest;
import socketforge.game.Table;
import socketforge.lobby.Lobby.For;
import socketforge.lobby.Lobby.Member;
import socketforge.lobby.Lobby.Seat;
import socketforge.lobby.Lobby.State;
import socketforge.protocol.Json;
import socketforge.tournaments.TournamentPlan;
import socketforge.tournaments.TournamentPlan.Pairing;
import socketforge.tournaments.TournamentPlan.Row;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * A tournament. TournamentPlan pairs the rounds and keeps the score. This plays the matches of a
 * round, each at a table of its own, and starts the next round when everyone is ready.
 *
 * <p>It is saved as it starts and after every game, until it has been played to the end. So a lobby
 * can go on with it later, with other players in its places if need be ({@link #places}).
 *
 * <p>In an extension's mode, its program checks the decks and gets each match ready. Many matches can
 * be asked about at once.
 */
final class TournamentActivity extends Activity {
    /** Someone in the tournament. Their place in the list is their number in the plan. */
    private static final class Entrant {
        final Seat seat;
        /** Null for Forge's AI. */
        final Member member;
        /** The seat as `gameSetup` has it, with its deck's cards once those are settled. */
        final JsonObject json;
        JsonObject deckLook;
        boolean left;

        Entrant(Seat seat, JsonObject json) {
            this.seat = seat;
            this.member = seat.who == For.PLAYER ? seat.member : null;
            this.json = json;
            JsonObject look = member != null ? member.deckLook : seat.deckLook;
            deckLook = look != null ? look : new JsonObject();
            if (look == null) deckLook.addProperty("name", "Random deck");
        }
    }

    /** A match being played, or that was. */
    private static final class Play {
        Table table;
        String game;
        /** Whether it waits for its players to be ready for the next game. */
        boolean between;
    }

    /** How long a program may take to get a match ready. */
    private static final int PATIENCE = 30;

    /** Its id among the saved ones. */
    final String id;
    /** The saved tournament this goes on with, or null for a new one. */
    private final JsonObject saved;
    private final TournamentPlan plan;
    private final List<Entrant> entrants = new ArrayList<>();
    private final Map<Pairing, Play> plays = new LinkedHashMap<>();
    /** The setup of every match, without its seats. */
    private final JsonObject setup;
    /** The extension whose program has a part in it, or null, and the leader's choices with the cards of the decks among them. */
    private final Manifest by;
    private final JsonObject options;
    private final boolean checksDecks;
    /** Whether the first round has begun. Until then `goOn` tells the plan who has left. */
    private boolean begun;
    private boolean ended;

    /** @param starter whoever starts it, who is ready by that */
    TournamentActivity(Lobbies lobbies, Lobby lobby, Member starter) {
        super(lobbies, lobby);
        saved = lobby.resumes;
        id = saved != null ? lobby.resumesId : lobbies.tournaments.newId();
        List<JsonObject> seats = lobby.contestants(starter, !lobbies.dealsDecks(lobby));
        List<Seat> open = lobby.openSeats();
        if (open.stream().noneMatch(s -> s.who == For.PLAYER)) throw new LobbyProblem("notReady", "A tournament needs a player.");
        nameAis(seats);
        for (int i = 0; i < open.size(); i++) entrants.add(new Entrant(open.get(i), seats.get(i)));
        if (saved == null) {
            if (open.size() < TournamentPlan.MIN_PLAYERS) throw new LobbyProblem("notReady", "A tournament needs at least three players.");
            JsonObject how = lobby.setup.getAsJsonObject("tournament");
            plan = new TournamentPlan(TournamentPlan.System.of(how.get("system").getAsString()), open.size(), lobby.setup.get("games").getAsInt(),
                how.has("rounds") ? how.get("rounds").getAsInt() : 0, new Random());
        } else {
            plan = new TournamentPlan(saved.getAsJsonObject("plan"), new Random());
            takePlaces();
        }
        by = lobbies.programOf(lobby);
        checksDecks = saved == null && uses(by, "checkDeck") && !(lobby.setup.has("allowIllegal") && lobby.setup.get("allowIllegal").getAsBoolean());
        options = lobby.setup.has("options") ? lobby.setup.getAsJsonObject("options").deepCopy() : new JsonObject();
        setup = lobbies.forges(lobby);
        for (String field : List.of("kind", "draft", "tournament", "archenemy")) setup.remove(field);
    }

    private static boolean uses(Manifest by, String ability) { return by != null && by.uses().contains(ability); }

    private static void nameAis(List<JsonObject> seats) {
        Set<String> names = new HashSet<>();
        for (JsonObject s : seats) if (s.has("name")) names.add(s.get("name").getAsString());
        for (JsonObject s : seats) {
            if (s.has("name")) continue;
            String name = "Forge AI";
            for (int n = 2; !names.add(name); n++) name = "Forge AI " + n;
            s.addProperty("name", name);
        }
    }

    /** Settles everyone's deck, so that a random or a changed one stays the same to the end, and plays the first round. */
    @Override void begin() {
        if (saved == null) {
            lobbies.checkBans(lobby, seated(entrants));
            for (Entrant e : entrants) {
                LobbyGames.Settled deck = lobbies.games.settle(e.json.get("deck"), setup, e.member == null);
                synchronized (lobbies) { e.json.add("deck", deck.deck()); e.deckLook = deck.look(); }
            }
        }
        if (lobby.mode != null) for (var o : options.entrySet()) if (lobby.mode.isDeck(o.getKey())) o.setValue(lobbies.games.cards(o.getValue(), true));
        now(() -> {
            if (checksDecks) lobbies.send(lobby);
            checkDecks(0);
        });
    }

    /** Has the program check the decks, one after another, and then goes on. */
    private void checkDecks(int entrant) {
        if (!checksDecks || entrant == entrants.size()) { goOn(); return; }
        Entrant e = entrants.get(entrant);
        ask(LobbyPrograms.askDeck(lobby.mode, options, e.json.getAsJsonObject("deck")), a -> {
            if (a.get("ok").getAsBoolean()) checkDecks(entrant + 1);
            else throw new LobbyProblem("illegalDeck", e.json.get("name").getAsString() + "'s deck isn't legal for " + lobby.mode.name() + ". " + (a.has("message") ? a.get("message").getAsString() : ""));
        }, this::fail);
    }

    /** Asks the program something. What comes of it runs under the lock. */
    private void ask(JsonObject question, Consumer<JsonObject> then, Consumer<String> otherwise) {
        lobbies.programs.ask(by.id(), question).orTimeout(PATIENCE, TimeUnit.SECONDS).whenComplete((answer, e) -> now(() -> {
            try {
                if (answer == null) throw new LobbyProblem("setupFailed", "The extension " + by.name() + " doesn't answer.");
                then.accept(answer);
            } catch (LobbyProblem | IllegalArgumentException x) { otherwise.accept(x.getMessage()); }
        }));
    }

    private void goOn() {
        begun = true;
        for (int i = 0; i < entrants.size(); i++) if (entrants.get(i).left && !plan.left(i)) plan.leave(i);
        if (plan.roundDone() && !plan.over()) plan.nextRound();
        playRound();
    }

    // ---------- Rounds and matches ----------

    private void playRound() {
        lobby.state = State.PLAYING;
        lobbies.closeTables(lobby);
        save();
        for (Pairing p : plan.current()) {
            if (p.done()) continue;
            plays.put(p, new Play());
            play(p);
        }
        roundGoesOn();
    }

    /** Has a match's next game played, or its first. */
    private void play(Pairing p) {
        Play play = plays.get(p);
        play.between = false;
        for (Entrant e : List.of(entrants.get(p.a), entrants.get(p.b))) if (e.member != null) e.member.ready = false;
        if (play.table != null) start(p, null, List.of());
        else if (uses(by, "prepareGame")) prepare(p);
        else start(p, match(p), List.of());
    }

    private boolean onlyAis(Pairing p) { return entrants.get(p.a).member == null && entrants.get(p.b).member == null; }

    /** Has the program say how a match starts. */
    private void prepare(Pairing p) {
        JsonObject game = match(p), m = new JsonObject();
        JsonArray seats = new JsonArray(), decks = new JsonArray();
        for (int i = 0; i < 2; i++) {
            Entrant e = entrants.get(i == 0 ? p.a : p.b);
            JsonObject s = new JsonObject();
            s.addProperty("seat", i);
            s.addProperty("lobbySeat", lobby.seats.indexOf(e.seat));
            s.add("name", e.json.get("name"));
            if (e.member != null) s.addProperty("player", e.member.player.id);
            s.addProperty("playedBy", e.member != null ? "player" : "ai");
            seats.add(s);
            decks.add(e.json.get("deck"));
        }
        m.addProperty("type", "askPrepare");
        m.addProperty("lobby", lobby.id);
        m.addProperty("mode", lobby.mode.id());
        m.add("options", options.deepCopy());
        m.addProperty("number", p.winsA() + p.winsB() + p.draws() + 1);
        m.addProperty("match", plan.rounds().stream().flatMap(List::stream).toList().indexOf(p) + 1);
        m.add("seats", seats);
        m.add("decks", decks);
        ask(m, a -> {
            if (p.done()) return;
            PreparedGame ready = PreparedGame.of(game, seats, a, by);
            if (ready.seats().size() > 2) throw new LobbyProblem("setupFailed", "The extension " + by.name() + " added a seat to a tournament's match.");
            start(p, ready.game(), ready.cards());
        }, why -> {
            for (Entrant e : List.of(entrants.get(p.a), entrants.get(p.b))) if (e.member != null) lobbies.tell(e.member.player, Json.error(why, "setupFailed"));
            cantBePlayed(p, new LobbyProblem("setupFailed", why));
        });
    }

    /** A game that can't be played counts as drawn, so the others can go on. */
    private void cantBePlayed(Pairing p, RuntimeException why) {
        System.err.println("A tournament's game couldn't start:");
        why.printStackTrace();
        over(p).accept(new LobbyGames.Over(false, -1));
    }

    /**
     * @param game  a match to start, or null for the next game of the one at the table
     * @param cards cards that are only in that match
     */
    private void start(Pairing p, JsonObject game, List<AddedCard> cards) {
        Play play = plays.get(p);
        if (onlyAis(p)) { lobbies.games.playAis(game, cards, over(p)); return; }
        lobbies.games.onSetupThread(() -> {
            try {
                LobbyGames.Match first = game != null ? lobbies.games.match(game, cards) : null;
                now(() -> {
                    if (p.done()) return;
                    if (first != null) seat(p, play);
                    play.game = first != null ? first.start(play.table, over(p)) : lobbies.games.next(play.table, over(p));
                    tell();
                });
            } catch (RuntimeException e) { cantBePlayed(p, e); }
        });
    }

    private JsonObject match(Pairing p) {
        JsonObject o = setup.deepCopy();
        o.add("seats", seated(List.of(entrants.get(p.a), entrants.get(p.b))).get("seats"));
        return o;
    }

    private static JsonObject seated(List<Entrant> who) {
        JsonArray seats = new JsonArray();
        for (Entrant e : who) seats.add(e.json.deepCopy());
        JsonObject o = new JsonObject();
        o.add("seats", seats);
        return o;
    }

    /** Opens a match's table and brings its players to it. Earlier tables stay until the next round. */
    private void seat(Pairing p, Play play) {
        play.table = lobbies.openTable(lobby);
        for (int i = 0; i < 2; i++) {
            Entrant e = entrants.get(i == 0 ? p.a : p.b);
            if (e.member == null) continue;
            e.seat.gameSeat = i;
            lobbies.tables.sit(e.member.player, play.table.session(i));
        }
    }

    private Consumer<LobbyGames.Over> over(Pairing p) {
        return how -> now(() -> {
            if (ended || p.done()) return;
            plan.game(p, how.winner() < 0 ? -1 : how.winner() == 0 ? p.a : p.b);
            // Played to the end, there is nothing left to go on with.
            if (plan.over()) lobbies.tournaments.delete(id);
            else save();
            if (!p.done()) {
                if (onlyAis(p)) { play(p); tell(); return; }
                plays.get(p).between = true;
                // Forge's match is over, as when a game couldn't start or a single game was drawn: the next one is a new match to it.
                if (!how.goesOn()) plays.get(p).table = null;
            }
            roundGoesOn();
        });
    }

    /** Sees whether the round is over, and what comes then. */
    private void roundGoesOn() {
        if (!plan.roundDone()) { tell(); return; }
        if (plan.over()) { finish(); return; }
        lobby.state = State.BETWEEN;
        lobby.nobodyReady();
        lobbies.giveTimeToComeBack(lobby);
        tell();
        playRoundWhenReady();
    }

    private void playRoundWhenReady() {
        if (lobby.state != State.BETWEEN) return;
        for (int i = 0; i < entrants.size(); i++) if (waitsFor(i)) return;
        nextRound();
    }

    /** Whether the next round waits for someone to be ready. */
    private boolean waitsFor(int entrant) {
        Entrant e = entrants.get(entrant);
        return e.member != null && plan.stillPlays(entrant) && !e.member.ready;
    }

    private void nextRound() {
        for (Entrant e : entrants) e.seat.gameSeat = null;
        plan.nextRound();
        playRound();
    }

    private void finish() {
        lobby.tournament = toJson();
        lobbies.done(lobby);
    }

    // ---------- What players do ----------

    private int number(Seat s) {
        for (int i = 0; i < entrants.size(); i++) if (entrants.get(i).seat == s) return i;
        return -1;
    }

    /** The match of this round that someone plays, or null. */
    private Pairing pairing(int entrant) {
        for (Pairing p : plan.current()) if (p.has(entrant)) return p;
        return null;
    }

    @Override void ready(Member m, boolean ready) {
        int me = number(lobby.seatOf(m));
        if (me < 0 || !plan.stillPlays(me)) throw new LobbyProblem("notReady", "You don't play in this tournament any more.");
        Pairing p = pairing(me);
        boolean between = p != null && !p.done() && plays.get(p).between;
        if (!between && lobby.state != State.BETWEEN) throw new LobbyProblem("lobbyPlaying", "Wait until the others have played.");
        m.ready = ready;
        if (between) playWhenReady(p);
        tell();
        playRoundWhenReady();
    }

    private void playWhenReady(Pairing p) {
        for (int i : new int[]{p.a, p.b}) if (entrants.get(i).member != null && !entrants.get(i).member.ready) return;
        play(p);
    }

    @Override Runnable next() {
        List<Pairing> waiting = plan.current().stream().filter(p -> !p.done() && plays.get(p).between).toList();
        if (waiting.isEmpty() && lobby.state != State.BETWEEN) throw new LobbyProblem("noGame", "Everyone is still playing.");
        lobbies.nobodyPlaysAlone(lobby);
        return () -> now(() -> {
            for (Pairing p : waiting) if (!p.done() && plays.get(p).between) play(p);
            if (lobby.state == State.BETWEEN) nextRound();
            else tell();
        });
    }

    @Override void left(Seat s) {
        int who = number(s);
        if (who < 0) return;
        Entrant e = entrants.get(who);
        e.left = true;
        if (!begun) return;
        Pairing p = pairing(who);
        Play play = p == null || p.done() ? null : plays.get(p);
        if (play != null && play.table != null && !play.between) lobbies.games.concede(play.table, who == p.a ? 0 : 1);
        boolean between = lobby.state == State.BETWEEN;
        plan.leave(who);
        if (!between) roundGoesOn();
        else if (plan.over()) finish();
        else { tell(); playRoundWhenReady(); }
    }

    @Override void handToAi(Seat s) { throw new LobbyProblem("lobbyPlaying", "Forge's AI can't take over in a tournament. Remove the player, and they lose their matches."); }

    @Override void end() {
        ended = true;
        for (Play p : plays.values()) if (p.table != null) lobbies.games.end(p.table);
        finish();
    }

    @Override int games() { return entrants.size() / 2; }
    @Override int ais() { return (int) entrants.stream().filter(e -> e.member == null && !e.left).count(); }

    // ---------- Saving it and going on with it ----------

    private void save() {
        JsonObject o = new JsonObject(), look = toJson();
        // The ids are of this run of the server.
        for (JsonElement p : look.getAsJsonArray("players")) p.getAsJsonObject().remove("player");
        for (JsonElement round : look.getAsJsonArray("matches")) for (JsonElement m : round.getAsJsonArray()) m.getAsJsonObject().remove("game");
        JsonArray seats = new JsonArray();
        for (Entrant e : entrants) {
            JsonObject s = new JsonObject();
            for (String f : List.of("name", "aiProfile", "deck")) if (e.json.has(f)) s.add(f, e.json.get(f).deepCopy());
            s.addProperty("ai", e.seat.who == For.AI);
            seats.add(s);
        }
        o.addProperty("name", lobby.name);
        o.add("setup", lobby.setup.deepCopy());
        o.add("seats", seats);
        o.add("plan", plan.toJson());
        o.add("tournament", look);
        lobbies.tournaments.save(id, o);
    }

    /** What the list of saved tournaments has of one. */
    static JsonObject listed(String id, JsonObject saved) {
        JsonObject o = new JsonObject();
        o.addProperty("id", id);
        for (String f : List.of("name", "saved", "tournament")) o.add(f, saved.get(f));
        o.add("mode", saved.getAsJsonObject("setup").get("mode"));
        return o;
    }

    /**
     * Gives a lobby the seats of a saved tournament: one for each place in it. Whoever sits down plays
     * on in that place, with its deck. The place of someone who left the tournament is closed.
     */
    static void places(JsonObject saved, Lobby l) {
        JsonArray seats = saved.getAsJsonArray("seats"), looks = saved.getAsJsonObject("tournament").getAsJsonArray("players");
        for (int i = 0; i < seats.size(); i++) {
            JsonObject was = seats.get(i).getAsJsonObject(), look = looks.get(i).getAsJsonObject();
            Seat s = new Seat();
            s.who = look.has("left") ? For.CLOSED : was.get("ai").getAsBoolean() ? For.AI : For.PLAYER;
            s.name = was.get("name").getAsString();
            if (was.has("aiProfile")) s.aiProfile = was.get("aiProfile").getAsString();
            if (s.who == For.AI) s.deckLook = look.getAsJsonObject("deck").deepCopy();
            l.seats.add(s);
        }
    }

    /** Puts everyone back in the place their seat stands for, with its deck, and those who left in theirs. */
    private void takePlaces() {
        JsonArray seats = saved.getAsJsonArray("seats"), looks = saved.getAsJsonObject("tournament").getAsJsonArray("players");
        for (int i = 0; i < seats.size(); i++) {
            JsonObject was = seats.get(i).getAsJsonObject();
            Seat s = lobby.seats.get(i);
            if (s.who == For.CLOSED) {
                Entrant gone = new Entrant(s, was);
                gone.left = true;
                entrants.add(i, gone);
            }
            entrants.get(i).json.add("deck", was.get("deck"));
            entrants.get(i).deckLook = looks.get(i).getAsJsonObject().getAsJsonObject("deck");
        }
    }

    // ---------- Telling people ----------

    private void tell() {
        lobby.tournament = toJson();
        lobbies.send(lobby);
    }

    /** `tournament` in the protocol. */
    private JsonObject toJson() {
        JsonObject o = new JsonObject();
        o.addProperty("system", plan.system.code);
        o.addProperty("games", plan.games);
        o.addProperty("round", plan.rounds().size());
        o.addProperty("rounds", plan.totalRounds);
        o.addProperty("over", ended || plan.over());
        if (plan.champion() >= 0) o.addProperty("champion", plan.champion());
        JsonArray players = new JsonArray();
        for (Entrant e : entrants) {
            JsonObject p = new JsonObject();
            p.add("name", e.json.get("name"));
            p.addProperty("seat", lobby.seats.indexOf(e.seat));
            if (e.member != null) p.addProperty("player", e.member.player.id);
            p.add("deck", e.deckLook.deepCopy());
            if (e.left) p.addProperty("left", true);
            players.add(p);
        }
        o.add("players", players);
        JsonArray rounds = new JsonArray();
        for (List<Pairing> round : plan.rounds()) {
            JsonArray matches = new JsonArray();
            for (Pairing p : round) matches.add(toJson(p));
            rounds.add(matches);
        }
        o.add("matches", rounds);
        JsonArray standings = new JsonArray();
        for (Row r : plan.standings()) standings.add(toJson(r));
        o.add("standings", standings);
        return o;
    }

    private JsonObject toJson(Pairing p) {
        Play play = plays.get(p);
        JsonObject o = new JsonObject();
        JsonArray players = new JsonArray(), wins = new JsonArray();
        players.add(p.a);
        wins.add(p.winsA());
        if (!p.bye()) { players.add(p.b); wins.add(p.winsB()); }
        o.add("players", players);
        o.addProperty("state", p.done() ? "over" : play != null && play.between ? "between" : "playing");
        o.add("wins", wins);
        o.addProperty("draws", p.draws());
        if (p.winner() >= 0) o.addProperty("winner", p.winner());
        if (play != null && play.game != null) o.addProperty("game", play.game);
        return o;
    }

    private JsonObject toJson(Row r) {
        JsonObject o = new JsonObject();
        o.addProperty("player", r.player());
        o.addProperty("rank", r.rank());
        o.addProperty("points", r.points());
        o.addProperty("wins", r.wins());
        o.addProperty("losses", r.losses());
        o.addProperty("draws", r.draws());
        o.addProperty("byes", r.byes());
        if (r.played()) {
            o.add("opponentMatchWins", percent(r.opponentMatchWins()));
            o.add("gameWins", percent(r.gameWins()));
            o.add("opponentGameWins", percent(r.opponentGameWins()));
        }
        if (r.out() > 0) o.addProperty("out", r.out());
        return o;
    }

    /** With one digit after the point. */
    private static JsonPrimitive percent(double share) { return new JsonPrimitive(Math.round(share * 1000) / 10.0); }
}
