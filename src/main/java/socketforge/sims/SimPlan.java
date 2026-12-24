package socketforge.sims;

import socketforge.decks.DeckFormats;

import java.util.ArrayList;
import java.util.List;

/**
 * The plan of an AiSims run, with no Forge objects: its options as the command line gives them, and
 * the games to play. Forge's names are strings here, as in DeckFormats.
 */
final class SimPlan {
    private SimPlan() { }

    static final String USAGE = "Usage: AiSims [--mode <mode>] [--life <n>] [--games <n>] [--threads <n>] [--timeout <seconds>] <deck file or folder>...\n"
        + "  --mode     constructed (the default), commander, or a format code a start's mode takes (brawl, oathbreaker...)\n"
        + "  --life     every player's starting life, in place of the game type's\n"
        + "  --games    games for each pair of decks (default 10)\n"
        + "  --threads  games played at once (default: the processors less one)\n"
        + "  --timeout  seconds a game may run before it ends as a draw (default 120)";

    /**
     * @param mode    how the games are played, as a start message's `mode` names it
     * @param life    every player's starting life, or null for the game type's
     * @param games   games for each pair of decks
     * @param threads games played at once
     * @param timeout seconds a game may run before it ends as a draw
     * @param decks   deck files and folders of decks
     */
    record Options(String mode, Integer life, int games, int threads, int timeout, List<String> decks) { }

    /** The options of a command line. cores: the processors to size the default threads by. Throws with what is wrong. */
    static Options parse(String[] args, int cores) {
        String mode = "constructed";
        Integer life = null;
        int games = 10, threads = Math.max(1, cores - 1), timeout = 120;
        List<String> decks = new ArrayList<>();
        for (int i = 0; i < args.length; i++) {
            String a = args[i];
            if (!a.startsWith("--")) { decks.add(a); continue; }
            if (i + 1 >= args.length) throw new IllegalArgumentException(a + " needs a value.");
            String v = args[++i];
            switch (a) {
                case "--mode" -> mode = v;
                case "--life" -> life = number(a, v, 1, 100000);
                case "--games" -> games = number(a, v, 1, 100000);
                case "--threads" -> threads = number(a, v, 1, 1024);
                case "--timeout" -> timeout = number(a, v, 1, 86400);
                default -> throw new IllegalArgumentException("Unknown option: " + a);
            }
        }
        gameType(mode);
        if (decks.isEmpty()) throw new IllegalArgumentException("No decks given.");
        return new Options(mode, life, games, threads, timeout, List.copyOf(decks));
    }

    private static int number(String option, String v, int min, int max) {
        int n;
        try { n = Integer.parseInt(v); }
        catch (NumberFormatException e) { throw new IllegalArgumentException(option + " takes a whole number, not " + v + "."); }
        if (n < min || n > max) throw new IllegalArgumentException(option + " must be from " + min + " to " + max + ".");
        return n;
    }

    /**
     * The Forge GameType a mode plays its games with on top of Constructed, as a start's mode does
     * (MatchSetup.from): none for constructed and for a constructed format, Commander for commander,
     * a commander format's own GameType. Throws for a mode that isn't one.
     */
    static String gameType(String mode) {
        if (mode.equals("constructed")) return null;
        if (mode.equals("commander")) return "Commander";
        DeckFormats.Format f = DeckFormats.of(mode);
        if (f == null) throw new IllegalArgumentException("Unknown mode: " + mode);
        return f.gameType();
    }

    /** One game: the decks' indexes, a's seat first. */
    record Game(int a, int b) { }

    /**
     * Every pair of decks, `games` times each, round by round so the first games cover every pair. The
     * decks swap seats each round; Forge picks who goes first by its own roll.
     */
    static List<Game> roundRobin(int decks, int games) {
        List<Game> out = new ArrayList<>();
        for (int r = 0; r < games; r++)
            for (int i = 0; i < decks; i++)
                for (int j = i + 1; j < decks; j++) out.add(r % 2 == 0 ? new Game(i, j) : new Game(j, i));
        return out;
    }
}
