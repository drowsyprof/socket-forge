package socketforge.lobby;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import socketforge.extensions.AddedCard;
import socketforge.extensions.ExtensionMode;
import socketforge.extensions.Extensions;
import socketforge.extensions.Manifest;
import socketforge.extensions.Programs;
import socketforge.game.GameTools;
import socketforge.game.Table;
import socketforge.lobby.Lobby.Member;
import socketforge.players.Player;
import socketforge.players.Session;
import socketforge.protocol.Messages;
import socketforge.protocol.Request;
import socketforge.protocol.Role;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * What extensions' programs do in lobbies: their notes, questions and status, and the changes to
 * their games. A program reaches only the lobbies that play a mode of its extension, and does only
 * what its manifest's `uses` says. ModeActivity asks it things as a game goes.
 */
public final class LobbyPrograms {
    /** The most a program may send as `data`, as JSON. */
    private static final int MOST_DATA = 20_000, MOST_KEPT = 200_000;
    private static final int DECK_SECONDS = 10;
    private static final Set<String> ANSWERS = Set.of("answerOptions", "answerDeck", "answerLobby", "answerPrepare", "answerFirstTurn", "answerGameOver");

    private final Lobbies lobbies;
    private final Extensions extensions;
    private final Programs programs;

    public LobbyPrograms(Lobbies lobbies, Extensions extensions, Programs programs) {
        this.lobbies = lobbies;
        this.extensions = extensions;
        this.programs = programs;
    }

    public void register(Messages messages) {
        messages.on("listExtensions", Role.ADMIN, r -> r.reply(programs.toJson()));
        messages.on("restartExtension", Role.ADMIN, r -> {
            if (!programs.restart(r.message.get("extension").getAsString())) r.error("There is no such extension with a program.", "badMessage");
        });
        messages.on("answerMode", Role.PLAYER, r -> LobbyMessages.run(r, "failed", () -> answer(r.from.player, r.message)));
        messages.on(ANSWERS, Role.EXTENSION, r -> {
            if (!programs.answered(r.from.player.extension, r.message)) r.error("Nobody waits for that answer.", "lateAnswer");
        });
        messages.on("registerCard", Role.EXTENSION, r -> LobbyMessages.run(r, "badMessage", () -> registerCard(r)));
        on(messages, "sendNote", "notes", this::note);
        on(messages, "askPlayer", "questions", this::ask);
        on(messages, "setStatus", "status", this::status);
        on(messages, "sayInLobby", "chat", (l, m) -> lobbies.say(l, speaker(l, m), m.get("text").getAsString()));
        on(messages, "keepData", "keepData", (l, m) -> l.kept = small(m, MOST_KEPT));
        messages.on("endModeGame", Role.EXTENSION, r -> LobbyMessages.run(r, "failed", () -> {
            List<Integer> winners = new ArrayList<>();
            r.message.getAsJsonArray("winners").forEach(e -> winners.add(e.getAsInt()));
            lobbies.games.endWith(table(r, "endGame"), winners, r.message.get("reason").getAsString());
        }));
        messages.on(GameTools.MESSAGES, Role.EXTENSION, r -> LobbyMessages.run(r, "badMessage", () -> lobbies.games.change(table(r, "changeGame"), r)));
    }

    private interface Work { void on(Lobby l, JsonObject m); }

    /** Takes a message about a lobby that plays a mode of the sender's extension. */
    private void on(Messages messages, String type, String ability, Work work) {
        messages.on(type, Role.EXTENSION, r -> LobbyMessages.run(r, "failed", () -> {
            Manifest by = may(r, ability);
            synchronized (lobbies) {
                Lobby l = lobbies.get(r.message.get("lobby").getAsString());
                if (l == null || extensions.owner(l.setup.get("mode").getAsString()) != by) throw new LobbyProblem("noLobby", "No lobby with that id plays a mode of yours.");
                work.on(l, r.message);
            }
        }));
    }

    private Manifest may(Request r, String ability) {
        Manifest by = manifest(r.from.player.extension);
        if (!by.uses().contains(ability)) throw new LobbyProblem("notAllowed", "The extension's manifest doesn't have " + ability + " in its `uses`.");
        return by;
    }

    private Manifest manifest(String id) { return extensions.all().stream().filter(m -> m.id().equals(id)).findFirst().orElseThrow(); }

    /** The table of the game that a program's message names. */
    private Table table(Request r, String ability) {
        ModeActivity a = game(may(r, ability).id(), r.message.get("game").getAsString());
        if (a == null) throw new LobbyProblem("noGame", "No game of yours has that id.");
        return a.table();
    }

    /** What plays the game with this id, if it is one of the extension's. */
    private ModeActivity game(String extension, String game) {
        synchronized (lobbies) {
            for (Lobby l : lobbies.all())
                if (game.equals(l.game) && l.activity instanceof ModeActivity a && a.by.id().equals(extension) && a.table() != null) return a;
            return null;
        }
    }

    // ---------- Cards made for a game ----------

    private void registerCard(Request r) {
        Manifest by = may(r, "prepareGame");
        String script = r.message.get("script").getAsString();
        AddedCard card = new AddedCard(lobbies.games.cardName(script), script, r.message.has("img") ? r.message.get("img").getAsString() : null);
        if (!programs.register(by.id(), r.message.get("ask").getAsInt(), card)) throw new LobbyProblem("lateAnswer", "No game is being prepared under that number.");
    }

    // ---------- What programs show ----------

    private void note(Lobby l, JsonObject m) {
        String id = m.get("id").getAsString();
        List<Member> to = l.members;
        if (m.has("to")) {
            List<String> ids = m.getAsJsonArray("to").asList().stream().map(JsonElement::getAsString).toList();
            to = l.members.stream().filter(x -> ids.contains(x.player.id)).toList();
        }
        for (Member x : to) {
            if (m.has("title")) l.notes.note(x.player, copy(m, "id", "title", "text", "data"));
            else l.notes.removeNote(x.player, id);
            show(l, x.player);
        }
    }

    private void ask(Lobby l, JsonObject m) {
        String to = m.get("to").getAsString();
        Member x = l.members.stream().filter(p -> p.player.id.equals(to)).findFirst().orElseThrow(() -> new LobbyProblem("noPlayer", "There is no such player in this lobby."));
        JsonObject q = copy(m, "id", "title", "text", "choices", "min", "max", "data");
        for (String f : List.of("min", "max")) if (!q.has(f)) q.addProperty(f, 1);
        l.notes.ask(x.player, q);
        show(l, x.player);
    }

    /** The fields a player gets, of a message from a program. */
    private static JsonObject copy(JsonObject m, String... fields) {
        small(m, MOST_DATA);
        JsonObject out = new JsonObject();
        for (String f : fields) if (m.has(f)) out.add(f, m.get(f));
        return out;
    }

    /** A message's `data`, or null. */
    private static JsonObject small(JsonObject m, int most) {
        if (!m.has("data")) return null;
        JsonObject d = m.getAsJsonObject("data");
        if (d.toString().length() > most) throw new LobbyProblem("badMessage", "`data` is longer than " + most + " characters.");
        return d;
    }

    private void status(Lobby l, JsonObject m) {
        l.status = m.get("text").isJsonNull() || m.get("text").getAsString().isEmpty() ? null : copy(m, "text", "data");
        lobbies.send(l);
    }

    private static JsonObject speaker(Lobby l, JsonObject m) {
        JsonObject from = new JsonObject();
        from.addProperty("id", l.mode.id());
        from.add("name", m.get("name"));
        from.addProperty("bot", true);
        return from;
    }

    private void show(Lobby l, Player p) { lobbies.tell(p, l.notes.toJson(l.id, p)); }

    // ---------- What players do ----------

    private void answer(Player p, JsonObject m) {
        synchronized (lobbies) {
            Lobby l = lobbies.need(p);
            String question = m.get("question").getAsString();
            l.notes.answer(p, question, m.getAsJsonArray("choices").asList().stream().map(JsonElement::getAsString).toList());
            show(l, p);
            tellAnswer(l, question, p, m.getAsJsonArray("choices"));
            if (l.activity instanceof ModeActivity a) a.playerAnswered();
        }
    }

    private void tellAnswer(Lobby l, String question, Player p, JsonArray choices) {
        JsonObject a = new JsonObject();
        a.addProperty("type", "modeAnswer");
        a.addProperty("lobby", l.id);
        a.addProperty("question", question);
        a.addProperty("player", p.id);
        a.add("choices", choices);
        programs.tell(extensions.owner(l.mode.id()).id(), a);
    }

    /** A player has left a lobby, with the questions they had. Under the lobbies' lock. */
    void left(Lobby l, Player p) {
        for (String q : l.notes.forget(p)) tellAnswer(l, q, p, null);
    }

    // ---------- Options ----------

    /**
     * Has a mode's program set its options, when the mode, the options or the number of seats has
     * changed since it last did. Under the lobbies' lock, and doesn't wait for the answer.
     */
    void askOptions(Lobby l) {
        // A saved tournament goes on with the options it had.
        Manifest by = l.mode == null || l.resumes != null ? null : extensions.owner(l.mode.id());
        String now = by != null && by.uses().contains("setOptions") ? optionsFor(l) : null;
        if (java.util.Objects.equals(now, l.optionsFor)) return;
        l.optionsFor = now;
        CompletableFuture<JsonObject> before = l.optionsAsked;
        l.optionsAsked = null;
        if (before != null) before.cancel(false);
        if (now == null) return;
        JsonObject q = new JsonObject();
        q.addProperty("type", "askOptions");
        q.addProperty("lobby", l.id);
        q.addProperty("mode", l.mode.id());
        q.add("options", l.setup.getAsJsonObject("options").deepCopy());
        q.addProperty("seats", playersOfAGame(l));
        if (l.optionsData != null) q.add("data", l.optionsData.deepCopy());
        CompletableFuture<JsonObject> asked = l.optionsAsked = programs.ask(by.id(), q);
        asked.orTimeout(DECK_SECONDS, TimeUnit.SECONDS).whenComplete((a, e) -> {
            synchronized (lobbies) {
                if (l.optionsAsked != asked) return;
                l.optionsAsked = null;
                if (a != null) setOptions(l, a, by);
                else System.err.println("The extension " + by.name() + " didn't set the options of a lobby in time.");
            }
        });
    }

    private static int playersOfAGame(Lobby l) { return l.kind().equals("tournament") ? 2 : l.openSeats().size(); }

    private static String optionsFor(Lobby l) { return l.mode.id() + " " + playersOfAGame(l) + " " + l.setup.get("options"); }

    private void setOptions(Lobby l, JsonObject answer, Manifest by) {
        try {
            l.optionsData = small(answer, MOST_DATA);
            if (!answer.has("options")) return;
            JsonObject setup = lobbies.withOptions(l.setup, answer.getAsJsonObject("options"));
            if (setup.get("options").equals(l.setup.get("options"))) return;
            l.setup = setup;
            l.optionsFor = optionsFor(l);
            l.nobodyReady();
            lobbies.send(l);
        } catch (LobbyProblem | IllegalArgumentException e) { System.err.println("The extension " + by.name() + " set options that can't be used. " + e.getMessage()); }
    }

    // ---------- Decks ----------

    /** The extension whose program checks a mode's decks, or null. */
    Manifest checksDecks(ExtensionMode mode) {
        Manifest m = mode == null ? null : extensions.owner(mode.id());
        return m != null && m.uses().contains("checkDeck") ? m : null;
    }

    /**
     * Has a mode's program check a deck, and waits for it, so never under a lock or on a thread that
     * others need. Returns what others see of the deck. LobbyProblem says why the mode doesn't allow it.
     */
    JsonObject checked(ExtensionMode mode, JsonObject options, JsonObject cards, JsonObject look) {
        Manifest by = checksDecks(mode);
        if (by == null || cards == null) return look;
        JsonObject a;
        try { a = programs.ask(by.id(), askDeck(mode, options, cards)).orTimeout(DECK_SECONDS, TimeUnit.SECONDS).join(); }
        catch (java.util.concurrent.CompletionException | java.util.concurrent.CancellationException e) {
            look.addProperty("unchecked", true);
            return look;
        }
        if (a.get("ok").getAsBoolean()) return look;
        throw new LobbyProblem("illegalDeck", "Not legal for " + mode.name() + ": " + (a.has("message") ? a.get("message").getAsString() : ""));
    }

    static JsonObject askDeck(ExtensionMode mode, JsonObject options, JsonObject cards) {
        JsonObject q = new JsonObject();
        q.addProperty("type", "askDeck");
        q.addProperty("mode", mode.id());
        q.add("options", options == null ? new JsonObject() : options.deepCopy());
        q.add("deck", cards);
        return q;
    }

    // ---------- Programs coming back ----------

    /** Tells a program that has connected what is being played of its modes, then asks again what it hasn't answered. */
    public void arrived(String extension) {
        synchronized (lobbies) {
            for (Lobby l : lobbies.all())
                if (l.activity instanceof ModeActivity a && a.by.id().equals(extension) && a.gameJson() != null) programs.tell(extension, a.gameJson());
        }
        programs.repeat(extension);
    }

    /** The seat of a game that a program plays, for its connection, or null when it plays no such seat. */
    public Session seat(String extension, String game, int seat) {
        ModeActivity a = game(extension, game);
        return a != null && a.programPlays(seat) ? a.table().session(seat) : null;
    }
}
