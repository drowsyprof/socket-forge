package socketforge.extensions;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Runs an extension's program, starts it again when it stops by itself, and gives up on one that
 * keeps stopping. What the program prints goes to the server's own log, after the extension's id.
 */
final class ProgramProcess {
    private static final int MOST_STOPS = 5;
    private static final long WITHIN = 2 * 60_000, PAUSE = 1000;

    private final Manifest manifest;
    private final Map<String, String> env;
    private final Consumer<String> gaveUp;
    private final Deque<Long> stops = new ArrayDeque<>();
    private volatile boolean stopped;
    private volatile Process process;

    /** @param gaveUp told why it isn't started any more */
    ProgramProcess(Manifest manifest, Map<String, String> env, Consumer<String> gaveUp) {
        this.manifest = manifest;
        this.env = env;
        this.gaveUp = gaveUp;
    }

    void start() {
        Thread t = new Thread(this::run, "Extension-" + manifest.id());
        t.setDaemon(true);
        t.start();
    }

    private void run() {
        while (!stopped) {
            String how;
            try { how = "it stopped with code " + once(); }
            catch (IOException e) { gaveUp.accept("Its program couldn't be started: " + e.getMessage()); return; }
            catch (InterruptedException e) { return; }
            if (stopped) return;
            say("The program stopped.");
            long now = System.currentTimeMillis();
            stops.add(now);
            while (now - stops.peek() > WITHIN) stops.remove();
            if (stops.size() >= MOST_STOPS) { gaveUp.accept("Its program keeps stopping. The last time " + how + ". The server's log has what it said."); return; }
            try { Thread.sleep(PAUSE); } catch (InterruptedException e) { return; }
        }
    }

    private int once() throws IOException, InterruptedException {
        ProcessBuilder b = new ProcessBuilder(command(manifest.run(), System.getenv("SOCKET_FORGE_NODE"))).directory(manifest.folder().toFile()).redirectErrorStream(true);
        b.environment().putAll(env);
        Process p = b.start();
        process = p;
        // Stopped as it was starting.
        if (stopped) kill(p);
        try (var out = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            for (String line; (line = out.readLine()) != null; ) say(line);
        } catch (IOException e) { /* it was stopped */ }
        return p.waitFor();
    }

    /** The command to run: a program for Node uses the one this server was told of, since a player's computer may have none. */
    static List<String> command(List<String> run, String node) {
        List<String> out = new ArrayList<>(run);
        if (node != null && !node.isBlank() && out.get(0).equals("node")) out.set(0, node);
        return out;
    }

    private void say(String line) { System.out.println("[" + manifest.id() + "] " + line); }

    void stop() {
        stopped = true;
        Process p = process;
        if (p != null) kill(p);
    }

    private static void kill(Process p) {
        p.descendants().forEach(ProcessHandle::destroy);
        p.destroy();
    }
}
