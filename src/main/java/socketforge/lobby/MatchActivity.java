package socketforge.lobby;

import com.google.gson.JsonObject;
import socketforge.extensions.AddedCard;
import socketforge.game.GameHooks;
import socketforge.game.Table;
import socketforge.lobby.Lobby.Member;
import socketforge.lobby.Lobby.Seat;
import socketforge.lobby.Lobby.State;

import java.util.List;
import java.util.function.Consumer;

/** One match that the whole lobby plays: a game, or several with the same seats and decks. */
class MatchActivity extends Activity {
    final JsonObject setup;
    /** Null until the first game starts. */
    Table table;
    /** Whether someone who started the match no longer plays it, so it has no next game. */
    boolean broken;

    /** @param starter whoever starts it, who is ready by that */
    MatchActivity(Lobbies lobbies, Lobby lobby, Member starter) {
        super(lobbies, lobby);
        setup = lobby.toStart(starter, lobbies.dealsDecks(lobby));
    }

    @Override void begin() {
        lobbies.checkBans(lobby, setup);
        play(setup, List.of(), null);
    }

    /**
     * Starts a game (`gameSetup`), on the setup thread.
     *
     * @param cards cards that are only in this game
     */
    final void play(JsonObject game, List<AddedCard> cards, GameHooks hooks) {
        LobbyGames.Match match = lobbies.games.match(game, cards);
        now(() -> {
            checkEveryoneIsHere();
            List<Table> before = List.copyOf(lobby.tables);
            table = lobbies.openTable(lobby);
            for (Member m : lobby.members) sit(m);
            before.forEach(t -> lobbies.closeTable(lobby, t));
            table.hooks = hooks;
            lobby.game = match.start(table, whenOver());
            lobbies.send(lobby);
            started();
        });
    }

    /** A game has started. */
    void started() { }

    private void checkEveryoneIsHere() {
        if (broken) throw new LobbyProblem("notReady", "Someone left as the game was starting.");
    }

    /**
     * Puts someone at the match's table, or away from the last one's when they don't play. Whoever
     * would only watch, and is in a game of their own, stays in that.
     */
    private void sit(Member m) {
        Seat s = lobby.seatOf(m);
        if (s != null) lobbies.tables.sit(m.player, table.session(s.gameSeat));
        else if (lobbies.games.playsAlone(m.player)) return;
        else if (lobby.onlyAis()) lobbies.tables.sit(m.player, table.session(0));
        else lobbies.stand(lobby, m.player);
    }

    /** Everyone in a lobby of Forge's AIs watches its game. */
    @Override void joined(Member m) { if (table != null) sit(m); }

    private Consumer<LobbyGames.Over> whenOver() {
        return how -> now(() -> { if (lobby.state == State.PLAYING) over(how); });
    }

    /** A game is over. */
    void over(LobbyGames.Over how) {
        if (how.goesOn() && !broken && lobby.setup.get("games").getAsInt() > 1) pause();
        else lobbies.done(lobby);
    }

    /** Another game follows, when the leader says so. */
    final void pause() {
        lobby.state = State.BETWEEN;
        lobbies.giveTimeToComeBack(lobby);
        lobbies.send(lobby);
    }

    @Override void left(Seat s) {
        if (s.gameSeat == null) return;
        if (lobby.state == State.PLAYING && table != null && !s.handedToAi) lobbies.games.concede(table, s.gameSeat);
        breakUp();
    }

    @Override void handToAi(Seat s) {
        if (lobby.state != State.PLAYING || table == null || s.gameSeat == null) throw new LobbyProblem("lobbyPlaying", "That can't change until the match is over.");
        if (!s.handedToAi) lobbies.games.handToAi(table, s.gameSeat);
        s.handedToAi = true;
        breakUp();
    }

    /** The game goes on where it is: the seat sends them its board and the question that is open. */
    @Override void handTo(Seat s, Member to) {
        if (table == null || s.gameSeat == null || s.member == null || s.handedToAi) throw new LobbyProblem("seatTaken", "Only a seat that a player has in the game can change hands.");
        Member from = s.member;
        s.member = to;
        lobbies.stand(lobby, from.player);
        sit(to);
    }

    @Override boolean takesNewcomers() { return true; }

    private void breakUp() {
        broken = true;
        if (lobby.state == State.BETWEEN) lobbies.done(lobby);
    }

    @Override Runnable next() {
        if (lobby.state != State.BETWEEN) throw new LobbyProblem("noGame", "There is no next game in this match.");
        lobbies.nobodyPlaysAlone(lobby);
        lobby.state = State.PLAYING;
        return () -> now(() -> {
            checkEveryoneIsHere();
            for (Member m : lobby.members) sit(m);
            lobby.game = lobbies.games.next(table, whenOver());
            lobbies.send(lobby);
        });
    }

    @Override void end() {
        if (lobby.state == State.BETWEEN) lobbies.done(lobby);
        else if (table != null) lobbies.games.end(table);
    }

    @Override boolean holds(Member m) { return lobby.state == State.PLAYING && m.player.at != null && m.player.at.table == table; }

    @Override int games() { return lobby.state == State.PLAYING ? 1 : 0; }
    @Override int ais() { return lobby.state == State.PLAYING ? lobby.ais() : 0; }
}
