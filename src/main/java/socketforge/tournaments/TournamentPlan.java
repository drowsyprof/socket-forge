package socketforge.tournaments;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/**
 * A tournament's rounds, pairings, results and standings. Players are numbers from 0, in the order
 * they were entered. It knows nothing of Forge or of lobbies: whoever holds it plays the matches and
 * tells it who won each game.
 *
 * <p>Points and tiebreakers are those of Magic's tournament rules. The pairings follow the ideas of
 * Forge's own classes (forge.gamemodes.tournament.system), which nothing but its Quest Draft uses.
 */
public final class TournamentPlan {
    public static final int MIN_PLAYERS = 3, MAX_PLAYERS = 16;

    public enum System {
        ELIMINATION("elimination"), SWISS("swiss"), ROUND_ROBIN("roundRobin");
        public final String code;
        System(String code) { this.code = code; }
        public static System of(String code) {
            for (System s : values()) if (s.code.equals(code)) return s;
            throw new IllegalArgumentException("There is no kind of tournament called " + code + ".");
        }
    }

    /** Two players who meet, or one with a bye. */
    public static final class Pairing {
        public final int a;
        /** The second player, or -1 for a bye. */
        public final int b;
        private int winsA, winsB, draws, winner = -1;
        private boolean done;
        /** Both players left before they played, so it counts for nobody. */
        private boolean unplayed;

        private Pairing(int a, int b) { this.a = a; this.b = b; done = b < 0; }

        private Pairing(JsonObject saved) {
            a = saved.get("a").getAsInt();
            b = saved.get("b").getAsInt();
            winsA = saved.get("winsA").getAsInt();
            winsB = saved.get("winsB").getAsInt();
            draws = saved.get("draws").getAsInt();
            winner = saved.get("winner").getAsInt();
            done = saved.get("done").getAsBoolean();
            unplayed = saved.get("unplayed").getAsBoolean();
        }

        private JsonObject toJson() {
            JsonObject o = new JsonObject();
            o.addProperty("a", a);
            o.addProperty("b", b);
            o.addProperty("winsA", winsA);
            o.addProperty("winsB", winsB);
            o.addProperty("draws", draws);
            o.addProperty("winner", winner);
            o.addProperty("done", done);
            o.addProperty("unplayed", unplayed);
            return o;
        }

        public boolean bye() { return b < 0; }
        public boolean has(int player) { return player >= 0 && (a == player || b == player); }
        public boolean done() { return done; }
        public int winsA() { return winsA; }
        public int winsB() { return winsB; }
        public int draws() { return draws; }
        /** Who won it, or -1 while it goes on, for a draw and for a bye. */
        public int winner() { return winner; }
    }

    /**
     * A player's place in the standings. The three shares break ties: the opponents' of match points,
     * the player's own of game points, and the opponents' of game points.
     *
     * @param out the round they were knocked out in, or 0
     */
    public record Row(int player, int rank, int points, int wins, int losses, int draws, int byes,
                      double opponentMatchWins, double gameWins, double opponentGameWins, int out) {
        private Row ranked(int rank) { return new Row(player, rank, points, wins, losses, draws, byes, opponentMatchWins, gameWins, opponentGameWins, out); }
        public boolean played() { return wins + losses + draws > 0; }
    }

    public final System system;
    /** How many games a match is the best of. */
    public final int games;
    public final int totalRounds;
    private final int players;
    private final Random random;
    /** The players in the order they were seeded, which is at random. */
    private final List<Integer> seeds = new ArrayList<>();
    private final List<List<Pairing>> rounds = new ArrayList<>();
    private final boolean[] left;

    /** @param rounds how many rounds Swiss plays, or 0 for as many as suit the number of players */
    public TournamentPlan(System system, int players, int games, int rounds, Random random) {
        if (players < MIN_PLAYERS || players > MAX_PLAYERS)
            throw new IllegalArgumentException("A tournament has " + MIN_PLAYERS + " to " + MAX_PLAYERS + " players.");
        this.system = system;
        this.players = players;
        this.games = games;
        this.random = random;
        left = new boolean[players];
        for (int i = 0; i < players; i++) seeds.add(i);
        Collections.shuffle(seeds, random);
        totalRounds = system == System.SWISS && rounds > 0 ? Math.min(rounds, roundRobin(players)) : rounds(system, players);
        pair();
    }

    // ---------- Saving ----------

    /** Goes on with a tournament that `toJson` gave. */
    public TournamentPlan(JsonObject saved, Random random) {
        system = System.of(saved.get("system").getAsString());
        games = saved.get("games").getAsInt();
        totalRounds = saved.get("totalRounds").getAsInt();
        this.random = random;
        for (JsonElement e : saved.getAsJsonArray("seeds")) seeds.add(e.getAsInt());
        players = seeds.size();
        left = new boolean[players];
        for (JsonElement e : saved.getAsJsonArray("left")) left[e.getAsInt()] = true;
        for (JsonElement round : saved.getAsJsonArray("rounds")) {
            List<Pairing> pairings = new ArrayList<>();
            for (JsonElement m : round.getAsJsonArray()) pairings.add(new Pairing(m.getAsJsonObject()));
            rounds.add(pairings);
        }
    }

    public JsonObject toJson() {
        JsonObject o = new JsonObject();
        o.addProperty("system", system.code);
        o.addProperty("games", games);
        o.addProperty("totalRounds", totalRounds);
        JsonArray order = new JsonArray(), gone = new JsonArray(), all = new JsonArray();
        seeds.forEach(order::add);
        for (int i = 0; i < players; i++) if (left[i]) gone.add(i);
        for (List<Pairing> round : rounds) {
            JsonArray r = new JsonArray();
            for (Pairing m : round) r.add(m.toJson());
            all.add(r);
        }
        o.add("seeds", order);
        o.add("left", gone);
        o.add("rounds", all);
        return o;
    }

    // ---------- Rounds ----------

    public boolean left(int player) { return left[player]; }

    private static int roundRobin(int players) { return players % 2 == 0 ? players - 1 : players; }

    /** How many rounds a system needs: for Swiss enough for one undefeated player, and at least three. */
    static int rounds(System system, int players) {
        int bracket = 32 - Integer.numberOfLeadingZeros(players - 1);
        return switch (system) {
            case ELIMINATION -> bracket;
            case SWISS -> Math.min(roundRobin(players), Math.max(3, bracket));
            case ROUND_ROBIN -> roundRobin(players);
        };
    }

    public List<List<Pairing>> rounds() { return Collections.unmodifiableList(rounds); }
    public List<Pairing> current() { return Collections.unmodifiableList(rounds.get(rounds.size() - 1)); }
    public boolean roundDone() { return current().stream().allMatch(Pairing::done); }

    public boolean over() {
        return roundDone() && (rounds.size() >= totalRounds || playing().size() <= 1 || system == System.ELIMINATION && stillIn().size() <= 1);
    }

    /** The winner once it is over, or -1. It is the only one left when everyone else has gone. */
    public int champion() {
        if (!over()) return -1;
        return playing().size() == 1 ? playing().get(0) : standings().get(0).player;
    }

    /** Pairs the next round. */
    public void nextRound() {
        if (!roundDone()) throw new IllegalStateException("The round isn't over.");
        if (over()) throw new IllegalStateException("The tournament is over.");
        pair();
    }

    /** Whether a player has more to play: they haven't left, nor been knocked out. */
    public boolean stillPlays(int player) { return !left[player] && (system != System.ELIMINATION || stillIn().contains(player)); }

    private List<Integer> playing() { return seeds.stream().filter(p -> !left[p]).toList(); }

    // ---------- Results ----------

    /** Counts a game of a match of the round being played. @param winner the player who won it, or -1 for a draw */
    public void game(Pairing m, int winner) {
        if (m.done) throw new IllegalStateException("That match is over.");
        if (winner == m.a) m.winsA++;
        else if (winner == m.b) m.winsB++;
        else m.draws++;
        boolean bracket = system == System.ELIMINATION;
        if (matchOver(m.winsA, m.winsB, m.draws, games, bracket)) end(m, m.winsA > m.winsB ? m.a : m.winsB > m.winsA ? m.b : bracket ? higherSeed(m) : -1);
    }

    private int higherSeed(Pairing m) { return seeds.indexOf(m.a) < seeds.indexOf(m.b) ? m.a : m.b; }

    private static void end(Pairing m, int winner) { m.done = true; m.winner = winner; }

    /**
     * Whether a match is over: someone has won most of its games, or draws have made it two games
     * longer. A match that needs a winner goes on to four games past its length.
     */
    static boolean matchOver(int winsA, int winsB, int draws, int games, boolean needsWinner) {
        int most = games / 2 + 1, played = winsA + winsB + draws;
        if (winsA >= most || winsB >= most) return true;
        if (!needsWinner) return played >= games + 2;
        return played >= games + 4 || played >= games + 2 && winsA != winsB;
    }

    /** A player leaves for good, and loses the match they are in and any they would still have. */
    public void leave(int player) {
        left[player] = true;
        current().forEach(this::forfeit);
    }

    /** Ends a match that can't be played because someone in it has left. */
    private void forfeit(Pairing m) {
        if (m.done || !left[m.a] && !left[m.b]) return;
        int most = games / 2 + 1;
        if (left[m.a] && left[m.b]) {
            m.unplayed = true;
            end(m, system == System.ELIMINATION ? higherSeed(m) : -1);
        } else if (left[m.a]) { m.winsB = most; end(m, m.b); }
        else { m.winsA = most; end(m, m.a); }
    }

    // ---------- Pairing ----------

    private void pair() {
        List<Pairing> round = switch (system) {
            case ELIMINATION -> elimination();
            case SWISS -> swiss();
            case ROUND_ROBIN -> circle(rounds.size());
        };
        rounds.add(round);
        round.forEach(this::forfeit);
    }

    /** The players not knocked out of a bracket, in its order. */
    private List<Integer> stillIn() {
        if (rounds.isEmpty()) return seeds;
        List<Integer> in = new ArrayList<>();
        for (Pairing m : current()) {
            if (m.bye()) in.add(m.a);
            else if (m.done) in.add(m.winner);
            else { in.add(m.a); in.add(m.b); }
        }
        return in;
    }

    /** The first round gives the first seeds byes, so that the players left fill a bracket. */
    private List<Pairing> elimination() {
        List<Integer> in = stillIn();
        int full = 1;
        while (full < in.size()) full *= 2;
        int byes = full - in.size();
        List<Pairing> out = new ArrayList<>();
        for (int i = 0; i < byes; i++) out.add(new Pairing(in.get(i), -1));
        for (int i = byes; i + 1 < in.size(); i += 2) out.add(new Pairing(in.get(i), in.get(i + 1)));
        return out;
    }

    /** The circle method: the first seed stays, and the others move on by one place each round. */
    private List<Pairing> circle(int round) {
        List<Integer> others = new ArrayList<>(seeds);
        if (others.size() % 2 == 1) others.add(-1);
        int first = others.remove(0);
        Collections.rotate(others, round);
        others.add(0, first);
        List<Pairing> out = new ArrayList<>();
        for (int i = 0, n = others.size(); i < n / 2; i++) {
            int x = others.get(i), y = others.get(n - 1 - i);
            out.add(x < 0 ? new Pairing(y, -1) : new Pairing(x, y));
        }
        return out;
    }

    /**
     * The first round goes by seed. Later ones go by points, at random among equals: each player meets
     * the next one they haven't met, trying again where that leaves someone over. Only when it can't be
     * done otherwise do two meet twice. A bye goes to the lowest player who hasn't had one.
     */
    private List<Pairing> swiss() {
        List<Integer> order = new ArrayList<>(playing());
        if (!rounds.isEmpty()) {
            Collections.shuffle(order, random);
            int[] points = new int[players];
            for (Row r : standings()) points[r.player] = r.points;
            order.sort(Comparator.comparingInt(p -> -points[p]));
        }
        Pairing bye = null;
        if (order.size() % 2 == 1) {
            int who = order.get(order.size() - 1);
            for (int i = order.size() - 1; i >= 0; i--) if (!hadBye(order.get(i))) { who = order.get(i); break; }
            order.remove((Integer) who);
            bye = new Pairing(who, -1);
        }
        List<Pairing> out = new ArrayList<>();
        if (!pairUp(order, out, false)) pairUp(order, out, true);
        if (bye != null) out.add(bye);
        return out;
    }

    private boolean pairUp(List<Integer> order, List<Pairing> out, boolean rematches) {
        if (order.isEmpty()) return true;
        int p = order.get(0);
        for (int q : order.subList(1, order.size())) {
            if (!rematches && met(p, q)) continue;
            out.add(new Pairing(p, q));
            if (pairUp(order.stream().filter(x -> x != p && x != q).toList(), out, rematches)) return true;
            out.remove(out.size() - 1);
        }
        return false;
    }

    private boolean met(int p, int q) { return rounds.stream().flatMap(List::stream).anyMatch(m -> m.has(p) && m.has(q)); }
    private boolean hadBye(int p) { return rounds.stream().flatMap(List::stream).anyMatch(m -> m.bye() && m.a == p); }

    // ---------- Standings ----------

    /** A share of the points there were, of which there are three for each match or game. Magic's rules count no less than 33%. */
    private static double share(int points, int of) { return of == 0 ? 0.33 : Math.max(0.33, points / (3.0 * of)); }

    /** Everyone, best first. */
    public List<Row> standings() {
        int[] points = new int[players], matches = new int[players], gamePoints = new int[players], gamesPlayed = new int[players];
        int[] wins = new int[players], losses = new int[players], draws = new int[players], byes = new int[players], out = new int[players];
        List<List<Integer>> opponents = new ArrayList<>();
        for (int i = 0; i < players; i++) opponents.add(new ArrayList<>());
        for (int round = 0; round < rounds.size(); round++) for (Pairing m : rounds.get(round)) {
            if (!m.done || m.unplayed) continue;
            matches[m.a]++;
            if (m.bye()) {
                // As a match won 2-0.
                byes[m.a]++; wins[m.a]++; points[m.a] += 3; gamePoints[m.a] += 6; gamesPlayed[m.a] += 2;
                continue;
            }
            matches[m.b]++;
            if (m.winner < 0) for (int p : new int[]{m.a, m.b}) { draws[p]++; points[p]++; }
            else {
                int loser = m.winner == m.a ? m.b : m.a;
                wins[m.winner]++; points[m.winner] += 3; losses[loser]++;
                if (system == System.ELIMINATION) out[loser] = round + 1;
            }
            int count = m.winsA + m.winsB + m.draws;
            gamePoints[m.a] += 3 * m.winsA + m.draws; gamesPlayed[m.a] += count;
            gamePoints[m.b] += 3 * m.winsB + m.draws; gamesPlayed[m.b] += count;
            opponents.get(m.a).add(m.b); opponents.get(m.b).add(m.a);
        }
        List<Row> rows = new ArrayList<>();
        for (int i = 0; i < players; i++) {
            double matchWins = opponents.get(i).stream().mapToDouble(o -> share(points[o], matches[o])).average().orElse(0);
            double gameWins = opponents.get(i).stream().mapToDouble(o -> share(gamePoints[o], gamesPlayed[o])).average().orElse(0);
            rows.add(new Row(i, 0, points[i], wins[i], losses[i], draws[i], byes[i], matchWins, share(gamePoints[i], gamesPlayed[i]), gameWins, out[i]));
        }
        Comparator<Row> order = Comparator.<Row>comparingInt(r -> -r.points).thenComparingDouble(r -> -r.opponentMatchWins)
            .thenComparingDouble(r -> -r.gameWins).thenComparingDouble(r -> -r.opponentGameWins);
        // In a bracket how far they got comes first. Those still in it have gone further than anyone who is out.
        if (system == System.ELIMINATION) order = Comparator.<Row>comparingInt(r -> r.out == 0 ? Integer.MIN_VALUE : -r.out).thenComparing(order);
        rows.sort(order.thenComparingInt(r -> seeds.indexOf(r.player)));
        for (int i = 0; i < players; i++)
            rows.set(i, rows.get(i).ranked(i > 0 && order.compare(rows.get(i - 1), rows.get(i)) == 0 ? rows.get(i - 1).rank : i + 1));
        return rows;
    }

    @Override public String toString() { return system.code + ", round " + rounds.size() + " of " + totalRounds + ", left " + Arrays.toString(left); }
}
