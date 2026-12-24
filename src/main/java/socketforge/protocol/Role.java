package socketforge.protocol;

/** Who may send a message. */
public enum Role {
    /** Anyone who has said hello. */
    PLAYER,
    /** Whoever leads the lobby they are in, and the admin in any lobby. */
    LEADER,
    /** Whoever has the server's admin key. */
    ADMIN,
    /** An extension's program (Programs). */
    EXTENSION;

    static Role of(String code) { return valueOf(code.toUpperCase(java.util.Locale.ROOT)); }
}
