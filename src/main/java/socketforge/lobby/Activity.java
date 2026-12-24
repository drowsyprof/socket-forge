package socketforge.lobby;

import socketforge.lobby.Lobby.Member;
import socketforge.lobby.Lobby.Seat;
import socketforge.protocol.Json;

/**
 * What a lobby does once its leader has started it: a match, a draft or a tournament. One is made for
 * each start, and is the lobby's `activity` until it calls `lobbies.done`. While it goes on, the
 * lobby's seats, decks and setup don't change.
 *
 * <p>Lobbies calls everything but {@link #begin} while it holds its lock. Work that comes from
 * another thread goes through {@link #now}, which takes the lock too.
 */
abstract class Activity {
    final Lobbies lobbies;
    final Lobby lobby;

    Activity(Lobbies lobbies, Lobby lobby) { this.lobbies = lobbies; this.lobby = lobby; }

    /** Runs work under the lock, if the lobby is still open and still doing this. */
    final void now(Runnable work) {
        synchronized (lobbies) { if (lobbies.does(lobby, this)) work.run(); }
    }

    /** Ends it all, and tells everyone why. Under the lock. */
    final void fail(String why) {
        lobbies.done(lobby);
        for (Member m : lobby.members) lobbies.tell(m.player, Json.error(why, "setupFailed"));
    }

    /** Gets ready, which can take a while, and starts. On the setup thread. What it throws ends the activity and is told to the leader. */
    abstract void begin();

    /** The player of a seat has left the lobby, or was removed. */
    abstract void left(Seat s);

    /** Gives a player's seat to Forge's AI. */
    abstract void handToAi(Seat s);

    /** Gives a player's seat to someone in the lobby who has none. */
    void handTo(Seat s, Member to) { throw new LobbyProblem("lobbyPlaying", "Seats can't change hands in a draft or a tournament."); }

    /** Whether people can come to the lobby meanwhile. They have no seat until someone gives them one. */
    boolean takesNewcomers() { return false; }

    /** The leader wants to go on (`nextGame`). The work it returns is for the setup thread. */
    abstract Runnable next();

    /** The leader ends it all. */
    abstract void end();

    void ready(Member m, boolean ready) { throw new LobbyProblem("lobbyPlaying", "You are playing. Say that you are ready before the next game."); }

    /** Someone came to the lobby meanwhile. */
    void joined(Member m) { }

    /** Someone lost their connection. */
    void missed(Member m) { }

    /** Someone is back. */
    void back(Member m) { }

    /** Sends someone what they need to see of it, after they connected. */
    void show(Member m) { }

    /** For what happens with time. About once a second. */
    void tick() { }

    /** Whether it needs a player here, so that the admin can't start a game of their own. */
    boolean holds(Member m) { return lobby.seatOf(m) != null; }

    /** The lobby has stopped doing this, or has closed. */
    void stopped() { }

    /** How many games it plays at once, for the server's limits. */
    abstract int games();

    /** How many of Forge's AIs play in them. */
    abstract int ais();
}
