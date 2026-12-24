package socketforge.sims;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import forge.LobbyPlayer;
import forge.deck.Deck;
import forge.deck.io.DeckSerializer;
import forge.game.GameRules;
import forge.game.GameType;
import forge.game.Match;
import forge.game.player.RegisteredPlayer;
import forge.item.PaperCard;
import forge.player.GamePlayerUtil;
import socketforge.decks.DeckCatalog;
import socketforge.forge.ForgeRuntime;

import java.io.File;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Command-line tool: plays every pair of decks against each other, Forge's AI in every seat, off-screen
 * as Forge's own simulator plays (AiMatches.play), several games at once, and writes what happened as
 * JSON lines on standard output (Forge's own messages go to standard error):
 * <ul>
 * <li>{@code {"t":"deck","index","name","file","noAi":[...]}} for each deck, in index order: noAi lists
 *     the cards Forge's AI won't play (CardAiHints.getRemAIDecks, the "RemAIDeck" SVar of a card
 *     script); {@code "unreadable":true} for a file Forge can't read, which plays no games;</li>
 * <li>{@code {"t":"game","a","b","winner","turn","how","lost","timedOut","failed","ms"}} for each game: the
 *     decks' indexes, the winner's index or null for a draw, why the loser lost (Forge's GameLossReason) (a game past its time or one that failed is a draw);</li>
 * <li>{@code {"t":"aiFailed","index","cards":{name:count}}} for each readable deck once the games are
 *     over: the cards whose spell or ability Forge's AI chose and then couldn't pay for, and how often, by the deck whose player tried (AiPlayFailures);</li>
 * <li>{@code {"t":"done","games","ms"}} at the end.</li>
 * </ul>
 * Options are SimPlan's. Each game is a match of its own, so the games don't depend on each other.
 * Usage: mvn -q exec:java -Dexec.mainClass=socketforge.sims.AiSims "-Dexec.args=--mode commander --games 20 decks/"
 */
public final class AiSims {
    private AiSims() { }

    public static void main(String[] args) throws Exception {
        SimPlan.Options o;
        try {
            o = SimPlan.parse(args, Runtime.getRuntime().availableProcessors());
        } catch (IllegalArgumentException e) {
            System.err.println(e.getMessage());
            System.err.println(SimPlan.USAGE);
            System.exit(2);
            return;
        }
        PrintStream out = System.out;
        // Forge's own messages go to standard error, and its AI's failed plays are counted on the way.
        AiPlayFailures failures = new AiPlayFailures();
        System.setOut(new PrintStream(failures.tee(System.err), true, java.nio.charset.StandardCharsets.UTF_8));
        ForgeRuntime.start(ForgeRuntime.defaultRes());
        long t0 = System.currentTimeMillis();

        List<File> files = new ArrayList<>();
        for (String d : o.decks()) {
            Path p = Path.of(d).toAbsolutePath();
            if (Files.isDirectory(p)) files.addAll(DeckCatalog.deckFiles(p, false));
            else files.add(p.toFile());
        }
        List<Deck> decks = new ArrayList<>();
        List<Integer> readable = new ArrayList<>();
        for (int i = 0; i < files.size(); i++) {
            File f = files.get(i);
            Deck d = f.isFile() ? DeckSerializer.fromFile(f) : null;
            JsonObject line = new JsonObject();
            line.addProperty("t", "deck");
            line.addProperty("index", i);
            line.addProperty("file", f.toString());
            if (d == null) {
                line.addProperty("unreadable", true);
            } else {
                DeckCatalog.restoreCommanders(d, f.toPath());
                line.addProperty("name", d.getName());
                line.add("noAi", noAi(d));
                readable.add(i);
            }
            decks.add(d);
            emit(out, line);
        }

        preloadTokens();
        String type = SimPlan.gameType(o.mode());
        EnumSet<GameType> variants = type == null ? EnumSet.noneOf(GameType.class) : EnumSet.of(GameType.valueOf(type));
        List<SimPlan.Game> plan = SimPlan.roundRobin(readable.size(), o.games());
        System.err.printf("AI sims: %d games of %d decks, %s, %d at a time, %d s each at most.%n",
            plan.size(), readable.size(), o.mode(), o.threads(), o.timeout());
        ExecutorService pool = Executors.newFixedThreadPool(o.threads(), r -> {
            Thread t = new Thread(r, "ai-sims");
            t.setDaemon(true);
            return t;
        });
        AtomicInteger played = new AtomicInteger();
        for (SimPlan.Game g : plan) {
            int a = readable.get(g.a()), b = readable.get(g.b());
            pool.submit(() -> {
                try {
                    JsonObject line = game(decks.get(a), a, decks.get(b), b, variants, o);
                    emit(out, line);
                    System.err.printf("AI sims: %d of %d games.%n", played.incrementAndGet(), plan.size());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (RuntimeException e) {
                    System.err.println("AI sims: a game couldn't start:");
                    e.printStackTrace();
                }
            });
        }
        pool.shutdown();
        pool.awaitTermination(Long.MAX_VALUE, TimeUnit.DAYS);
        for (int i : readable) {
            JsonObject line = new JsonObject();
            line.addProperty("t", "aiFailed");
            line.addProperty("index", i);
            JsonObject cards = new JsonObject();
            failures.of(i).forEach(cards::addProperty);
            line.add("cards", cards);
            emit(out, line);
        }
        JsonObject done = new JsonObject();
        done.addProperty("t", "done");
        done.addProperty("games", played.get());
        done.addProperty("ms", System.currentTimeMillis() - t0);
        emit(out, done);
        out.flush();
        // Games past their time may still be running on their own threads.
        System.exit(0);
    }

    /**
     * Forge reads a set's tokens the first time a game asks for one, into a map that isn't safe for
     * games on several threads (TokenDb.loadTokenFromSet): this reads them all before the games start.
     * Token by token, since TokenDb.preloadTokens stops at the first token a set lists without a script.
     */
    private static void preloadTokens() {
        forge.token.TokenDb tokens = forge.StaticData.instance().getAllTokens();
        for (forge.card.CardEdition e : forge.StaticData.instance().getEditions()) {
            for (String name : e.getTokens().keySet()) {
                try { tokens.getToken(name, e.getCode()); }
                catch (RuntimeException ignored) { /* a token without a script: no game makes it */ }
            }
        }
    }

    /** One game between decks a and b, a in the first seat. */
    private static JsonObject game(Deck a, int ia, Deck b, int ib, EnumSet<GameType> variants, SimPlan.Options o) throws InterruptedException {
        GameRules rules = new GameRules(GameType.Constructed);
        rules.setGamesPerMatch(1);
        rules.setAppliedVariants(variants);
        // Copies: Forge's Match changes a player's deck in place (Match.prepareAllZones).
        RegisteredPlayer pa = seat(new Deck(a), variants, o.life()), pb = seat(new Deck(b), variants, o.life());
        // Names by index, so two decks of the same name stay apart.
        pa.setPlayer(GamePlayerUtil.createAiPlayer(ia + ": " + a.getName()));
        pb.setPlayer(GamePlayerUtil.createAiPlayer(ib + ": " + b.getName()));
        Match match = new Match(rules, List.of(pa, pb), a.getName() + " vs " + b.getName());
        long t0 = System.currentTimeMillis();
        AiMatches.Played p = AiMatches.play(match, o.timeout(), a.getName() + " vs " + b.getName());
        LobbyPlayer w = p.winner();
        JsonObject line = new JsonObject();
        line.addProperty("t", "game");
        line.addProperty("a", ia);
        line.addProperty("b", ib);
        if (w == null) line.add("winner", com.google.gson.JsonNull.INSTANCE);
        else line.addProperty("winner", w.equals(pa.getPlayer()) ? ia : ib);
        line.addProperty("turn", p.turn());
        line.addProperty("how", p.how());
        if (p.lost() != null) line.addProperty("lost", p.lost());
        line.addProperty("timedOut", p.timedOut());
        line.addProperty("failed", p.failed());
        line.addProperty("ms", System.currentTimeMillis() - t0);
        return line;
    }

    /** A seat with the variant's setup (commanders in the command zone, its life), and the given life over it. */
    private static RegisteredPlayer seat(Deck deck, Set<GameType> variants, Integer life) {
        RegisteredPlayer rp = variants.isEmpty() ? new RegisteredPlayer(deck) : RegisteredPlayer.forVariants(2, variants, deck, null, false, null, null);
        if (life != null) rp.setStartingLife(life);
        return rp;
    }

    /** The names of a deck's cards that Forge's AI won't play, each once. */
    private static JsonArray noAi(Deck d) {
        Set<String> names = new LinkedHashSet<>();
        for (var e : d) {
            for (var c : e.getValue()) {
                PaperCard pc = c.getKey();
                if (pc.getRules().getAiHints().getRemAIDecks()) names.add(pc.getName());
            }
        }
        JsonArray arr = new JsonArray();
        names.forEach(arr::add);
        return arr;
    }

    private static synchronized void emit(PrintStream out, JsonObject line) {
        out.println(line);
        out.flush();
    }
}
