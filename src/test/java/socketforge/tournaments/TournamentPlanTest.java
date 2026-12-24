package socketforge.tournaments;

import org.junit.jupiter.api.Test;
import socketforge.tournaments.TournamentPlan.Pairing;
import socketforge.tournaments.TournamentPlan.Row;
import socketforge.tournaments.TournamentPlan.System;

import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TournamentPlanTest {
    private static TournamentPlan plan(System system, int players, int games, long seed) { return new TournamentPlan(system, players, games, 0, new Random(seed)); }

    /** Whoever has the lower number wins every game. */
    private static void playRound(TournamentPlan t) {
        for (Pairing m : t.current()) while (!m.done()) t.game(m, Math.min(m.a, m.b));
    }

    private static void playOut(TournamentPlan t) {
        playRound(t);
        while (!t.over()) { t.nextRound(); playRound(t); }
    }

    @Test void theNumberOfRoundsFollowsTheSystem() {
        assertEquals(3, TournamentPlan.rounds(System.ELIMINATION, 8));
        assertEquals(3, TournamentPlan.rounds(System.ELIMINATION, 5));
        assertEquals(4, TournamentPlan.rounds(System.ELIMINATION, 16));
        assertEquals(7, TournamentPlan.rounds(System.ROUND_ROBIN, 8));
        assertEquals(5, TournamentPlan.rounds(System.ROUND_ROBIN, 5));
        assertEquals(3, TournamentPlan.rounds(System.SWISS, 8));
        assertEquals(4, TournamentPlan.rounds(System.SWISS, 9));
        assertEquals(3, TournamentPlan.rounds(System.SWISS, 3));
        assertEquals(2, new TournamentPlan(System.SWISS, 8, 1, 2, new Random(1)).totalRounds, "as many as were asked for");
        assertEquals(3, new TournamentPlan(System.SWISS, 4, 1, 9, new Random(1)).totalRounds, "never more than a round robin");
    }

    @Test void itHasThreeToSixteenPlayers() {
        assertThrows(IllegalArgumentException.class, () -> plan(System.SWISS, 2, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> plan(System.SWISS, 17, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> System.of("league"));
    }

    @Test void aBracketStartsWithByesAndKnocksPlayersOut() {
        TournamentPlan t = plan(System.ELIMINATION, 5, 1, 7);
        assertEquals(3, t.current().stream().filter(Pairing::bye).count(), "five players in a bracket of eight");
        playRound(t);
        t.nextRound();
        assertEquals(2, t.current().size());
        playRound(t);
        t.nextRound();
        assertEquals(1, t.current().size());
        playRound(t);
        assertTrue(t.over());
        assertEquals(0, t.champion());
        List<Row> rows = t.standings();
        assertEquals(3, rows.get(1).out(), "the finalist went out in the last round");
        assertTrue(rows.get(4).out() < 3);
        assertFalse(t.stillPlays(rows.get(4).player()));
        assertThrows(IllegalStateException.class, t::nextRound);
    }

    @Test void aBracketMatchThatStaysLevelGoesToTheHigherSeed() {
        TournamentPlan t = plan(System.ELIMINATION, 4, 1, 1);
        Pairing m = t.current().get(0);
        for (int i = 0; i < 4; i++) t.game(m, -1);
        assertFalse(m.done());
        t.game(m, -1);
        assertTrue(m.done());
        assertEquals(m.a, m.winner(), "the first of a pair is the higher seed");
    }

    @Test void aMatchIsOverWithMostGamesOrAfterDraws() {
        assertTrue(TournamentPlan.matchOver(2, 0, 0, 3, false));
        assertFalse(TournamentPlan.matchOver(1, 1, 0, 3, false));
        assertFalse(TournamentPlan.matchOver(1, 1, 2, 3, false));
        assertTrue(TournamentPlan.matchOver(1, 1, 3, 3, false));
        assertFalse(TournamentPlan.matchOver(1, 1, 3, 3, true));
        assertTrue(TournamentPlan.matchOver(1, 1, 5, 3, true));
        assertTrue(TournamentPlan.matchOver(1, 0, 4, 3, true));
        assertTrue(TournamentPlan.matchOver(1, 0, 0, 1, true));
    }

    @Test void inARoundRobinEveryoneMeetsOnce() {
        for (int players : new int[]{4, 5, 8}) {
            TournamentPlan t = plan(System.ROUND_ROBIN, players, 1, 3);
            playOut(t);
            assertEquals(players * (players - 1) / 2, meetings(t).size());
            if (players == 5) assertTrue(t.standings().stream().allMatch(r -> r.byes() == 1));
        }
    }

    /** Everyone who met, failing when two did twice. */
    private static Set<String> meetings(TournamentPlan t) {
        Set<String> met = new HashSet<>();
        for (List<Pairing> r : t.rounds()) for (Pairing m : r)
            if (!m.bye()) assertTrue(met.add(Math.min(m.a, m.b) + "-" + Math.max(m.a, m.b)), "a rematch");
        return met;
    }

    @Test void swissHasNoRematchesAndNoSecondBye() {
        for (int seed = 0; seed < 20; seed++) {
            TournamentPlan t = plan(System.SWISS, 7, 3, seed);
            playOut(t);
            assertEquals(3, t.rounds().size());
            meetings(t);
            assertTrue(t.standings().stream().allMatch(r -> r.byes() <= 1));
        }
    }

    @Test void swissPairsPlayersWithEqualPoints() {
        TournamentPlan t = plan(System.SWISS, 8, 1, 5);
        playRound(t);
        int[] points = new int[8];
        for (Row r : t.standings()) points[r.player()] = r.points();
        t.nextRound();
        for (Pairing m : t.current()) assertEquals(points[m.a], points[m.b]);
    }

    @Test void drawsAreAPointEachAndSharesHaveAFloor() {
        TournamentPlan t = plan(System.SWISS, 4, 1, 2);
        for (Pairing m : t.current()) while (!m.done()) t.game(m, -1);
        for (Row r : t.standings()) {
            assertEquals(1, r.points());
            assertEquals(1, r.rank());
            assertEquals(1 / 3.0, r.opponentMatchWins(), 0.001);
        }
    }

    @Test void aByeIsAMatchWon() {
        TournamentPlan t = plan(System.SWISS, 3, 1, 9);
        int bye = t.current().stream().filter(Pairing::bye).findFirst().orElseThrow().a;
        Row row = t.standings().stream().filter(r -> r.player() == bye).findFirst().orElseThrow();
        assertEquals(3, row.points());
        assertEquals(1, row.byes());
    }

    @Test void whoeverLeavesLosesWhatTheyWouldStillPlay() {
        TournamentPlan t = plan(System.ROUND_ROBIN, 4, 3, 3);
        Pairing m = t.current().get(0);
        t.game(m, m.a);
        t.leave(m.a);
        assertTrue(m.done());
        assertEquals(m.b, m.winner());
        assertFalse(t.stillPlays(m.a));
        playOut(t);
        assertEquals(3, t.standings().stream().filter(r -> r.player() == m.a).findFirst().orElseThrow().losses());

        TournamentPlan swiss = plan(System.SWISS, 4, 1, 3);
        swiss.leave(0);
        playRound(swiss);
        swiss.nextRound();
        assertTrue(swiss.current().stream().noneMatch(x -> x.has(0)), "Swiss doesn't pair them any more");

        TournamentPlan bracket = plan(System.ELIMINATION, 4, 1, 3);
        playRound(bracket);
        int winner = bracket.current().get(0).winner(), other = bracket.current().get(1).winner();
        bracket.leave(winner);
        bracket.nextRound();
        assertTrue(bracket.over());
        assertEquals(other, bracket.champion());
    }

    @Test void itEndsWhenOnePlayerIsLeft() {
        TournamentPlan t = plan(System.SWISS, 3, 1, 3);
        t.leave(0);
        t.leave(1);
        assertTrue(t.over());
        assertEquals(2, t.champion());
    }
}
