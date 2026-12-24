package socketforge.sims;

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The cards whose spell or ability Forge's AI chose to play and then couldn't pay for, counted by the
 * player who tried (a copy or a card taken from an opponent counts for that player): the line Forge's AI prints
 * when it can't pay for a spell it chose (ComputerUtil.handlePlayingSpellAbility, "[player] AI failed
 * to play Card (id) [zone]"), which Forge reports nowhere else. Depends on that line's wording and on
 * a card's toString being its name and id; an upgrade that changes either leaves the counts empty.
 * AiSims names its players "<index>: <deck>", so the counts are by deck. No Forge objects.
 */
final class AiPlayFailures {
    private static final Pattern LINE = Pattern.compile("^\\[(\\d+): .*?\\] AI failed to play (.+?) \\(\\d+\\) \\[");

    /** Counts by deck index, then card name. */
    private final Map<Integer, Map<String, Integer>> counts = new ConcurrentHashMap<>();

    /** Counts the line if it is one of those. */
    void line(String s) {
        Matcher m = LINE.matcher(s);
        if (!m.find()) return;
        counts.computeIfAbsent(Integer.parseInt(m.group(1)), k -> new ConcurrentHashMap<>()).merge(m.group(2), 1, Integer::sum);
    }

    /** A deck's counts by card name, in name order. */
    Map<String, Integer> of(int deck) {
        return new TreeMap<>(counts.getOrDefault(deck, Map.of()));
    }

    /** An output stream that passes everything on to out and gives each line it sees to line(). */
    OutputStream tee(OutputStream out) {
        return new OutputStream() {
            private final ByteArrayOutputStream buf = new ByteArrayOutputStream();

            @Override public synchronized void write(int b) throws java.io.IOException {
                out.write(b);
                take(b);
            }

            @Override public synchronized void write(byte[] b, int off, int len) throws java.io.IOException {
                out.write(b, off, len);
                for (int i = off; i < off + len; i++) take(b[i]);
            }

            @Override public void flush() throws java.io.IOException { out.flush(); }

            private void take(int b) {
                if (b == '\n') {
                    line(buf.toString(StandardCharsets.UTF_8).replace("\r", ""));
                    buf.reset();
                } else if (buf.size() < 4096) {
                    buf.write(b);
                }
            }
        };
    }
}
