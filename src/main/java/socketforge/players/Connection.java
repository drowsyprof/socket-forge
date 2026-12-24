package socketforge.players;

import com.google.gson.JsonObject;
import io.netty.channel.Channel;

/** One open connection, after its hello. A player can have several, such as two browser tabs. */
public final class Connection {
    public final Channel channel;
    public final Player player;
    /** Whether it asked to hear every table's events (`supports` has `events`). Only the admin can. */
    public final boolean events;
    /** How many of its messages wait for Forge to load (Messages). Only its channel's thread uses this. */
    public int held;
    private final Pace pace;

    Connection(Channel channel, Player player, boolean events, long now) {
        this.channel = channel;
        this.player = player;
        this.events = events;
        this.pace = new Pace(300, 60, now);
    }

    /** Sends to this connection alone. */
    public void send(JsonObject m) { Wire.send(channel, m); }

    /** Counts a message from it. False when it sends faster than anyone plays. The admin's own frontend may stream mouse moves. */
    public boolean keepsPace() { return player.admin || player.extension != null || pace.allows(System.currentTimeMillis()); }
}
