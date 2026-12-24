package socketforge.adventure;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import socketforge.forge.AppDirs;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Starts Forge's Adventure for a browser that asks for it (the "startAdventure" message), the way
 * Forge's desktop app does for its window. Adventure has to run in a process of its own: Forge takes one
 * front end per process, and Adventure's is Forge's libGDX app with a window, where ours is headless.
 *
 * <p>An app's launcher turns it on with SOCKET_FORGE_ADVENTURE_COMMAND, the command that starts
 * Adventure as a JSON array (such as node and scripts/adventure.mjs), and SOCKET_FORGE_ADVENTURE_PORT. The
 * started Adventure shows its screen in the client (SOCKET_FORGE_ADVENTURE_SCREEN=client), and its
 * output goes where this host's does. An Adventure host already listening on the port is used as it is.
 * Without those variables (a host started some other way) it offers nothing.
 */
public final class AdventureLauncher {
    /** Adventure's first start builds Forge's libGDX modules, which takes minutes. */
    static final long READY_TIMEOUT_MS = 15 * 60_000;

    private final List<String> command;
    private final int port;
    private Process process;
    /** Who waits to hear how starting it went. Empty while it isn't starting. */
    private final List<Consumer<JsonObject>> waiting = new ArrayList<>();

    AdventureLauncher(List<String> command, int port) {
        this.command = command;
        this.port = port;
    }

    /** From SOCKET_FORGE_ADVENTURE_COMMAND and SOCKET_FORGE_ADVENTURE_PORT, or null when they aren't set. */
    public static AdventureLauncher fromEnv(Map<String, String> env) {
        List<String> cmd = parseCommand(env.get("SOCKET_FORGE_ADVENTURE_COMMAND"));
        String port = env.get("SOCKET_FORGE_ADVENTURE_PORT");
        if (cmd == null || port == null || port.isBlank()) return null;
        return new AdventureLauncher(cmd, Integer.parseInt(port.trim()));
    }

    /** A JSON array of strings, or null if the value is missing, empty or not one. */
    static List<String> parseCommand(String json) {
        if (json == null || json.isBlank()) return null;
        try {
            JsonArray a = JsonParser.parseString(json).getAsJsonArray();
            List<String> out = new ArrayList<>();
            a.forEach(e -> out.add(e.getAsString()));
            return out.isEmpty() ? null : out;
        } catch (RuntimeException e) {
            return null;
        }
    }

    public int port() { return port; }

    /** The message telling the client where Adventure is: {type: "adventure", state, port, message?}. */
    static JsonObject message(String state, int port, String detail) {
        JsonObject m = new JsonObject();
        m.addProperty("type", "adventure");
        m.addProperty("state", state);
        m.addProperty("port", port);
        if (detail != null) m.addProperty("message", detail);
        return m;
    }

    /**
     * Starts Adventure unless it is listening already, and reports to send: "starting" (when it has
     * to start), then "ready" once its port answers, or "failed" with the reason.
     */
    public synchronized void start(Consumer<JsonObject> send) {
        if (listening(port)) { send.accept(message("ready", port, null)); return; }
        send.accept(message("starting", port, null));
        boolean starting = !waiting.isEmpty();
        waiting.add(send);
        if (starting) return;
        if (process == null || !process.isAlive()) {
            ProcessBuilder pb = new ProcessBuilder(command).inheritIO();
            pb.environment().put("PORT", Integer.toString(port));
            try { ownInstallFolder(pb); }
            catch (IOException e) {
                waiting.clear();
                send.accept(message("failed", port, "Adventure didn't start: " + e.getMessage()));
                return;
            }
            pb.environment().put("SOCKET_FORGE_ADVENTURE_SCREEN", "client");
            // Not this host's: the command sets up Adventure's own.
            pb.environment().remove("SOCKET_FORGE_ADVENTURE_COMMAND");
            try {
                process = pb.start();
            } catch (IOException e) {
                waiting.clear();
                send.accept(message("failed", port, "Adventure didn't start: " + e.getMessage()));
                return;
            }
            System.out.println("Starting Adventure on port " + port + " for the client.");
        }
        Process p = process;
        Thread waiter = new Thread(() -> {
            String result = waitUntilListening(p);
            List<Consumer<JsonObject>> tell;
            synchronized (this) { tell = List.copyOf(waiting); waiting.clear(); }
            for (Consumer<JsonObject> w : tell) w.accept(result == null ? message("ready", port, null) : message("failed", port, result));
        }, "SocketForge-AdventureStart");
        waiter.setDaemon(true);
        waiter.start();
    }

    /**
     * Runs Adventure in an install folder of its own: Forge's desktop launcher looks for res/ in the
     * working folder, and two processes can't share a folder they each build (AppDirs). A ready
     * install folder is shared as it is.
     */
    private void ownInstallFolder(ProcessBuilder pb) throws IOException {
        AppDirs dirs = AppDirs.forAdventure(port);
        if (!dirs.ready) pb.environment().put("SOCKET_FORGE_ASSETS_DIR", dirs.assets.toString());
        Files.createDirectories(dirs.assets);
        pb.directory(dirs.assets.toFile());
    }

    /** Null once the port answers, or why it never will. */
    private String waitUntilListening(Process p) {
        long until = System.currentTimeMillis() + READY_TIMEOUT_MS;
        while (System.currentTimeMillis() < until) {
            if (listening(port)) return null;
            if (!p.isAlive()) return "Adventure stopped before it was ready (exit code " + p.exitValue() + "). The host's terminal says why.";
            try { Thread.sleep(500); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return "Interrupted."; }
        }
        return "Adventure wasn't ready after " + READY_TIMEOUT_MS / 60_000 + " minutes.";
    }

    /** Stops the Adventure this host started, and what it started: node, Maven and Forge's Java. */
    public synchronized void stop() {
        if (process == null || !process.isAlive()) return;
        process.descendants().forEach(ProcessHandle::destroy);
        process.destroy();
    }

    static boolean listening(int port) {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress("127.0.0.1", port), 500);
            return true;
        } catch (IOException e) {
            return false;
        }
    }
}
