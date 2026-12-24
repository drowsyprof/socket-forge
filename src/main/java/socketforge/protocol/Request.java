package socketforge.protocol;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import socketforge.players.Connection;
import socketforge.players.Session;

import java.util.concurrent.Executor;

/**
 * A message someone sent, and the way to answer it. The answer repeats the message's `ref`: it is
 * the first message sent back of the type the protocol's files give (`x-answer`), or an error. When
 * a handler sends neither, the client gets `done`, so one that gave a `ref` always hears how its
 * request went.
 */
public final class Request {
    /** Who sent it, or null for work the server does by itself. */
    public final Connection from;
    /** The seat they are on, or their own session while they have none. */
    public final Session session;
    /** What they asked for: the message's `type`. */
    public final String type;
    public final JsonObject message;
    private final JsonElement ref;
    /** The type of what answers it. */
    private final String answer;
    private boolean answered, later;

    Request(Connection from, Session session, JsonObject message) {
        this.from = from;
        this.session = session;
        this.type = message.get("type").getAsString();
        this.message = message;
        this.ref = message.get("ref");
        this.answer = Schema.get().answer(type);
    }

    /** Work nobody asked for by a message. What it sends goes to this seat. */
    private Request(Session session) {
        this.from = null;
        this.session = session;
        this.type = null;
        this.message = new JsonObject();
        this.ref = null;
        this.answer = null;
        this.answered = true;
    }

    public static Request byServer(Session session) { return new Request(session); }

    public boolean admin() { return from == null || from.player.admin; }

    /** Sends to every connection on the seat, as another tab shows the same thing. */
    public void send(JsonObject m) { session.send(m, from, takeRef(m)); }

    /** Sends to the connection that asked, and no other. */
    public void reply(JsonObject m) {
        if (from == null) { session.send(m); return; }
        JsonElement r = takeRef(m);
        if (r != null) { m = m.deepCopy(); m.add("ref", r); }
        from.send(m);
    }

    /** Says that what they asked for failed, and why. */
    public void error(String message, String code) { reply(Json.error(message, code)); }

    /** Does the rest of the work on another thread. The request is finished when that work is. */
    public void on(Executor thread, Runnable work) {
        synchronized (this) { later = true; }
        thread.execute(() -> {
            try { work.run(); }
            catch (RuntimeException | LinkageError e) { broke(e); }
            finally { finish(); }
        });
    }

    /** Does the rest of the work on a thread of its own, for work that is slow or waits. */
    public void onOwnThread(Runnable work) {
        on(r -> {
            Thread t = new Thread(r, "Request-" + type);
            t.setDaemon(true);
            t.start();
        }, work);
    }

    /** The handler has returned. */
    void handled() {
        synchronized (this) { if (later) return; }
        finish();
    }

    /** Handling it threw something nobody expected. */
    void broke(Throwable e) {
        System.err.println("Could not handle " + type + ":");
        e.printStackTrace();
        error("Something went wrong in Socket Forge. Its log has the details.", "failed");
    }

    private void finish() {
        JsonObject m = new JsonObject();
        m.addProperty("type", "done");
        JsonElement r = takeRef(m);
        if (r == null) return;
        m.add("ref", r);
        from.send(m);
    }

    /** The `ref`, when this message is the answer, and null for any other. */
    private synchronized JsonElement takeRef(JsonObject m) {
        String t = m.get("type").getAsString();
        if (answered || !t.equals(answer) && !t.equals("error") && !t.equals("done")) return null;
        answered = true;
        return ref;
    }
}
