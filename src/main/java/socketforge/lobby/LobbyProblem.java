package socketforge.lobby;

/** Why someone can't do what they asked for in a lobby. The code and the message go into their `error`. */
public final class LobbyProblem extends RuntimeException {
    public final String code;

    LobbyProblem(String code, String message) { super(message, null, false, false); this.code = code; }
}
