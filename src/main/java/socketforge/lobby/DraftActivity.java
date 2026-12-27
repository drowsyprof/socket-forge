package socketforge.lobby;

import com.google.gson.JsonObject;
import socketforge.drafts.Draft;
import socketforge.drafts.DraftPlan;
import socketforge.drafts.DraftTable;
import socketforge.drafts.DraftedDeck;
import socketforge.lobby.Lobby.For;
import socketforge.lobby.Lobby.Member;
import socketforge.lobby.Lobby.Seat;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/**
 * A booster draft. DraftTable runs it. This seats the lobby at it, tells everyone what they see, and
 * leaves the lobby with the decks they drafted.
 */
final class DraftActivity extends Activity {
    /** Who drafts, in the order packs are passed. A seat's place here is its number at the draft. */
    private final List<Seat> seats;
    private final List<String> names;
    private Draft draft;
    /** Null until the packs are there. */
    private DraftTable table;

    /** @param starter whoever starts it, who is ready by that */
    DraftActivity(Lobbies lobbies, Lobby lobby, Member starter) {
        super(lobbies, lobby);
        names = lobby.contestants(starter, false).stream().map(s -> s.has("name") ? s.get("name").getAsString() + "'s draft" : "Forge's draft").toList();
        seats = lobby.openSeats();
        if (seats.size() < 2 || seats.size() > 8) throw new LobbyProblem("notReady", "A draft has two to eight seats that aren't closed.");
        if (seats.stream().noneMatch(s -> s.who == For.PLAYER)) throw new LobbyProblem("notReady", "A draft needs a player.");
    }

    @Override void begin() {
        var people = new TreeSet<Integer>();
        synchronized (lobbies) { for (int i = 0; i < seats.size(); i++) if (seats.get(i).who == For.PLAYER) people.add(i); }
        JsonObject setup = lobby.setup.getAsJsonObject("draft");
        Draft ready = lobbies.games.draft(setup, seats.size(), people);
        now(() -> {
            lobbies.closeTables(lobby);
            draft = ready;
            DraftPlan plan = DraftPlan.of(setup);
            // Nobody waits for someone who drafts with Forge's AIs alone.
            boolean alone = people.size() == 1;
            table = new DraftTable(draft.pod(), alone ? 0 : plan.pickTime(), alone ? 0 : plan.graceTime(), lobbies.clock);
            table.start();
            for (int i : people) {
                Seat s = seats.get(i);
                if (s.member == null) table.left(i);
                else if (!s.member.here() && !alone) table.missed(i);
            }
            tell();
        });
    }

    /** Sends everyone what has changed. After the last pick, the decks are next. */
    private void tell() {
        for (int i = 0; i < seats.size(); i++) seats.get(i).packs = table.packs(i);
        boolean over = table.over();
        for (int i : table.changed()) if (!over && seats.get(i).member != null) lobbies.tell(seats.get(i).member.player, pack(i));
        lobbies.send(lobby);
        if (over) lobbies.games.onSetupThread(this::buildDecks);
    }

    private JsonObject pack(int seat) {
        JsonObject m = new JsonObject();
        m.addProperty("type", "draftPack");
        m.addProperty("lobby", lobby.id);
        if (draft.product() != null) m.addProperty("product", draft.product());
        table.view(seat).entrySet().forEach(e -> m.add(e.getKey(), e.getValue()));
        return m;
    }

    /** On the setup thread. */
    private void buildDecks() {
        List<DraftedDeck> decks;
        try { decks = draft.finish(names); }
        catch (RuntimeException e) {
            System.err.println("Forge couldn't build the decks of a draft:");
            e.printStackTrace();
            now(() -> lobbies.done(lobby));
            return;
        }
        now(() -> {
            boolean commander = decks.get(0).commander();
            for (int i = 0; i < seats.size(); i++) {
                Seat s = seats.get(i);
                if (s.member != null) s.member.draft(decks.get(i));
                else { s.drafted = decks.get(i); s.deck = decks.get(i).decklist(); s.deckLook = decks.get(i).look(); }
            }
            lobby.drafted = true;
            lobby.setup.addProperty("kind", "game");
            lobby.setup.addProperty("mode", commander ? "commanderDraft" : "draft");
            lobbies.done(lobby);
            for (Member m : lobby.members) lobbies.showDraftedDeck(lobby, m);
        });
    }

    void pick(Member m, int round, int pick, int index) {
        int seat = seats.indexOf(lobby.seatOf(m));
        if (seat < 0 || table == null || table.over()) throw new LobbyProblem("noGame", "You aren't drafting.");
        if (!table.pick(seat, round, pick, index)) throw new LobbyProblem("latePick", "That pick isn't yours to make any more.");
        tell();
    }

    /** Forge's AI has the seat from now on. It plays the deck, but the first cards are taken for what is left of the draft. */
    @Override void left(Seat s) {
        if (s.who != For.PLAYER) return;
        s.who = For.AI;
        s.member = null;
        if (table == null || table.over()) return;
        table.left(seats.indexOf(s));
        tell();
    }

    @Override void handToAi(Seat s) { left(s); }

    @Override void missed(Member m) { at(m, i -> table.missed(i)); }
    @Override void back(Member m) { at(m, i -> table.back(i)); }

    private void at(Member m, java.util.function.IntConsumer work) {
        int seat = seats.indexOf(lobby.seatOf(m));
        if (seat < 0 || table == null || table.over()) return;
        work.accept(seat);
        tell();
    }

    @Override void show(Member m) {
        int seat = seats.indexOf(lobby.seatOf(m));
        if (seat >= 0 && table != null && !table.over()) lobbies.tell(m.player, pack(seat));
    }

    @Override void tick() {
        if (table == null || table.over()) return;
        table.tick();
        if (table.over() || table.hasChanges()) tell();
    }

    @Override Runnable next() { throw new LobbyProblem("noGame", "The draft goes on by itself."); }
    @Override void end() { lobbies.done(lobby); }

    @Override int games() { return 0; }
    @Override int ais() { return 0; }
}
