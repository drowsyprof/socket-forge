package socketforge;

import com.google.gson.JsonObject;
import forge.deck.Deck;
import forge.game.GameRules;
import forge.game.GameType;
import forge.game.GameView;
import forge.gamemodes.match.HostedMatch;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.http.FullHttpRequest;
import io.netty.handler.codec.http.HttpResponseStatus;
import socketforge.adventure.AdventureDuels;
import socketforge.adventure.AdventureLauncher;
import socketforge.adventure.saves.Campaign;
import socketforge.config.AdminKey;
import socketforge.config.Config;
import socketforge.config.DataFolder;
import socketforge.config.Settings;
import socketforge.decks.DeckCatalog;
import socketforge.decks.DeckEditing;
import socketforge.decks.DeckMessages;
import socketforge.drafts.Boosters;
import socketforge.drafts.DraftChoices;
import socketforge.extensions.BadExtension;
import socketforge.extensions.BanList;
import socketforge.extensions.BorrowedArt;
import socketforge.extensions.ExtensionContent;
import socketforge.extensions.RulesSets;
import socketforge.extensions.Extensions;
import socketforge.extensions.Manifest;
import socketforge.extensions.Programs;
import socketforge.forge.ForgeLoading;
import socketforge.forge.ForgeRuntime;
import socketforge.forge.HeadlessGui;
import socketforge.forge.SetupAsker;
import socketforge.game.Games;
import socketforge.game.MatchRun;
import socketforge.game.MatchSetup;
import socketforge.game.PuzzleStart;
import socketforge.game.SeatDecks;
import socketforge.game.SeatPlan;
import socketforge.game.Table;
import socketforge.game.Tables;
import socketforge.lobby.ForgeLobbyGames;
import socketforge.lobby.Lobbies;
import socketforge.lobby.LobbyGames;
import socketforge.lobby.LobbyMessages;
import socketforge.lobby.LobbyModes;
import socketforge.lobby.LobbyProblem;
import socketforge.media.CardImages;
import socketforge.media.ImageDownloads;
import socketforge.media.MediaRoutes;
import socketforge.media.Portraits;
import socketforge.net.FilesToken;
import socketforge.net.HttpServer;
import socketforge.play.PlayerActions;
import socketforge.play.WebGuiGame;
import socketforge.players.AdminMessages;
import socketforge.players.Connection;
import socketforge.players.Door;
import socketforge.players.Players;
import socketforge.players.Session;
import socketforge.players.Wire;
import socketforge.protocol.Hello;
import socketforge.protocol.Messages;
import socketforge.protocol.Request;
import socketforge.protocol.Role;
import socketforge.protocol.Schema;
import socketforge.protocol.ServerInfo;
import socketforge.records.GameRecorder;
import socketforge.records.SavedGameMessages;
import socketforge.records.SavedGames;
import socketforge.tournaments.SavedTournaments;
import socketforge.settings.ForgeSettings;
import socketforge.solo.SoloGames;
import socketforge.solo.conquest.ConquestRunner;
import socketforge.solo.gauntlet.GauntletRunner;
import socketforge.solo.limited.LimitedRunner;
import socketforge.solo.limited.SealedRunner;
import socketforge.solo.puzzle.PuzzleRunner;
import socketforge.solo.quest.QuestRunner;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Socket Forge: starts Forge, makes each part and connects them. It holds no rules, games or
 * messages of its own. Start here to find the class for a job.
 *
 * <p>It runs Forge for the people and programs that connect, against each other or Forge's AI. They
 * speak the protocol in `protocol/` over a WebSocket at /ws. To start it: node scripts/start.mjs.
 */
public final class Main {
    /** What the modes and features may use of Socket Forge (Host). */
    private final Host services = new Services();
    private final DeckCatalog catalog;

    // ---------- Settings and players ----------

    private final Settings settings;
    private final Door door;
    private final Players players;

    // ---------- Connections, tables and games ----------

    /** What people ask for while Forge loads waits for it. */
    private final ForgeLoading loading;
    private final HttpServer http;
    private final Tables tables;
    /** The extensions' programs. */
    private final Programs programs;
    private final SavedGames savedGames;
    private final GameRecorder records;
    private final Games games;
    private final LobbyGames lobbyGames;
    private final Lobbies lobbies;
    private final AdventureDuels duels;
    /** Forge's setup dialogs, asked at the main table's first seat. */
    private final SetupAsker setupAsker;
    private final ServerInfo info;
    private final Messages messages;

    // ---------- Forge's modes ----------

    /** Forge's limited events and their rounds. */
    private final LimitedRunner limited = new LimitedRunner(services);
    /** Sealed games dealt as Jumpstart. */
    private final SealedRunner sealed = new SealedRunner(services);
    /** Forge's puzzles. */
    private final PuzzleRunner puzzles = new PuzzleRunner(services);
    /** Forge's Quest mode. */
    private final QuestRunner quest = new QuestRunner(services);
    /** Forge's Planar Conquest. */
    private final ConquestRunner conquest = new ConquestRunner(services);
    /** Forge's gauntlets. */
    private final GauntletRunner gauntlet = new GauntletRunner(services);

    // ---------- Decks, pictures and Adventure ----------

    /** Sets up the admin's own games. Forge asks questions as it does, and waits here for the answers, so lobbies start theirs elsewhere (Games). */
    private final ExecutorService soloSetup = oneThread("SocketForge-SoloSetup");
    private final SeatDecks seatDecks;
    private final DeckMessages deckMessages;
    /** Forge's Download Card Images. */
    private final ImageDownloads imageDownloads;
    private volatile CardImages cardImages;
    private volatile Portraits portraits;
    /** The deck editor and the player's Adventure saves, once Forge has loaded. */
    private DeckEditing deckEditing;
    private Campaign campaign;
    private HeadlessGui gui;
    /** Starts Adventure when the admin asks, or null when this server can't. */
    private AdventureLauncher adventure;
    /** Takes what the admin does on Adventure's screen. Null outside Adventure's process. */
    private volatile Consumer<JsonObject> adventureInput;

    /** @param embedded whether another Forge front end (Adventure) runs this process and starts the matches */
    private Main(DeckCatalog catalog, Settings settings, String adminKey, boolean embedded, Extensions extensions, ForgeLoading loading) {
        this.catalog = catalog;
        this.loading = loading;
        this.settings = settings;
        door = new Door(settings, adminKey, System::currentTimeMillis);
        programs = new Programs(extensions, this::sayExtensions);
        players = new Players(settings, door, programs::owner);
        tables = new Tables(players);
        // No folder, no saved games: for tests and Adventure.
        savedGames = new SavedGames(settings.folder() == null ? null : settings.folder().resolve("games"), () -> settings.now().savedGames(),
            System::currentTimeMillis, oneThread("SavedGames"));
        records = new GameRecorder(services, players, savedGames);
        setupAsker = new SetupAsker(tables.session(0));
        seatDecks = new SeatDecks(catalog);
        games = new Games(tables, catalog, records);
        duels = new AdventureDuels(tables, games, embedded);
        lobbyGames = new ForgeLobbyGames(tables, games, seatDecks, catalog, this::portraits, duels);
        lobbies = new Lobbies(settings, players, tables, lobbyGames, extensions, programs,
            new SavedTournaments(settings.folder() == null ? null : settings.folder().resolve("tournaments"), System::currentTimeMillis, oneThread("SavedTournaments")), System::currentTimeMillis);
        deckMessages = new DeckMessages(catalog, settings, players);
        imageDownloads = new ImageDownloads(players::sendAdmin);
        FilesToken files = new FilesToken(settings);
        info = new ServerInfo(loading, this::portraits, embedded, () -> adventure != null, LobbyModes.toJson(extensions), LobbyModes.banLists(extensions));
        messages = new Messages(players, tables, lobbies, new Hello(players, tables, lobbies, programs, lobbies.programs(), files, info,
            c -> loading.whenDone(() -> deckMessages.sendAllFacts(c))), loading);
        http = new HttpServer(settings, files, new Sockets());
        MediaRoutes.add(this::routeWithForge, this::portraits, () -> cardImages);
        if (!embedded) {
            // The card list for the client's search (DeckEditing.serveCardList).
            routeWithForge("/cards.json", (ctx, req) -> deckEditing.serveCardList(ctx, req));
            routeWithForge("/campaign/portrait", this::campaignPortrait);
        }
        register(embedded);
    }

    /** Serves an HTTP path that needs Forge: requests that come while it loads are answered afterwards. */
    private void routeWithForge(String path, BiConsumer<ChannelHandlerContext, FullHttpRequest> handler) {
        http.route(path, (ctx, req) -> {
            if (loading.done()) { handler.accept(ctx, req); return; }
            req.retain();
            loading.whenDone(() -> ctx.executor().execute(() -> {
                try { if (ctx.channel().isActive()) handler.accept(ctx, req); }
                finally { req.release(); }
            }));
        });
    }

    private void campaignPortrait(ChannelHandlerContext ctx, FullHttpRequest req) {
        byte[] png = null;
        try { png = campaign.portrait(HttpServer.query(req, "save")); }
        catch (IllegalArgumentException e) { /* no such save */ }
        if (png == null) HttpServer.notFound(ctx);
        else HttpServer.respond(ctx, HttpResponseStatus.OK, "image/png", png, "public, max-age=86400");
    }

    private void sayExtensions() { players.sendAdmin(programs.toJson()); }

    /** Every part names the messages it handles. */
    private void register(boolean embedded) {
        new AdminMessages(settings, door, players, tables, lobbies, deckMessages::sendDecks).register(messages);
        new LobbyMessages(lobbies, lobbyGames).register(messages);
        new SavedGameMessages(savedGames, lobbies::plays).register(messages);
        new SoloGames(services, tables, games, seatDecks, setupAsker, duels).register(messages);
        lobbies.programs().register(messages);
        new PlayerActions(tables, setupAsker, embedded).register(messages);
        deckMessages.register(messages);
        imageDownloads.register(messages);
        ForgeSettings.register(messages, players::sendAdmin, embedded);
        limited.register(messages);
        sealed.register(messages);
        puzzles.register(messages);
        quest.register(messages);
        conquest.register(messages);
        gauntlet.register(messages);
        messages.on("draftChoices", Role.PLAYER, r -> r.reply(DraftChoices.message()));
        messages.on("boosterSets", Role.PLAYER, r -> r.reply(Boosters.setsJson()));
        messages.on("openBoosters", Role.PLAYER, r -> {
            try { r.reply(Boosters.boosters(r.message)); }
            catch (IllegalArgumentException e) { r.error(e.getMessage(), "badMessage"); }
        });
        messages.on("startAdventure", Role.ADMIN, r -> {
            if (adventure == null) r.error("This server can't start Adventure: it was started without SOCKET_FORGE_ADVENTURE_COMMAND. Run scripts/adventure.mjs instead.", "noAdventure");
            else adventure.start(r::send);
        });
        messages.on("adventureInput", Role.ADMIN, r -> {
            Consumer<JsonObject> input = adventureInput;
            if (input == null) r.error("Adventure's screen isn't here.", "noAdventure");
            else input.accept(r.message);
        });
    }

    // ---------- Starting ----------

    public static void main(String[] args) throws Exception {
        // First, so a wrong setting is said at once, and not after Forge has loaded.
        Settings settings;
        String adminKey;
        Extensions extensions;
        try {
            settings = Settings.in(DataFolder.path());
            extensions = Extensions.forProcess(DataFolder.path());
            adminKey = AdminKey.in(DataFolder.path());
        } catch (IOException e) {
            System.err.println("Socket Forge can't start. " + e.getMessage());
            System.exit(1);
            return;
        }
        try (ServerSocket free = new ServerSocket()) { free.bind(new InetSocketAddress("127.0.0.1", settings.port())); }
        catch (IOException e) {
            System.err.printf("Socket Forge can't start. Port %d is in use. Stop what runs there, or choose another port: `port` in config.json, or PORT.%n", settings.port());
            System.exit(1);
            return;
        }
        if (System.getenv("SOCKET_FORGE_CHECK") != null) checkWhatIsSent();
        Main host = new Main(new DeckCatalog(), settings, adminKey, false, extensions, new ForgeLoading());
        host.adventure = AdventureLauncher.fromEnv(System.getenv());
        if (host.adventure != null) Runtime.getRuntime().addShutdownHook(new Thread(host.adventure::stop, "SocketForge-AdventureStop"));
        Runtime.getRuntime().addShutdownHook(new Thread(host.programs::stop, "Extensions-Stop"));
        host.watchLobbies();
        // Before anything else can wait, so people hear it before the answers to what they asked.
        host.loading.whenDone(host::sayForgeLoaded);
        // Forge takes many seconds to load. People can come in meanwhile (ForgeLoading).
        host.http.serve(() -> {
            sayWhereToGo(settings, adminKey);
            new Thread(() -> host.loadForge(extensions), "Forge-Loading").start();
        });
    }

    /** Loads Forge and what needs it, then answers whoever waited. Ends the program when Forge doesn't start. */
    private void loadForge(Extensions extensions) {
        long t0 = System.currentTimeMillis();
        try {
            startForge(extensions);
        } catch (BadExtension e) {
            System.err.println("Socket Forge can't start. " + e.getMessage());
            System.exit(1);
        } catch (Exception | LinkageError e) {
            System.err.println("Socket Forge can't start, because Forge doesn't:");
            e.printStackTrace();
            System.exit(1);
        }
        System.out.printf("Forge started in %d ms.%n", System.currentTimeMillis() - t0);
        programs.start("ws://127.0.0.1:" + settings.port() + "/ws");
        portraits();
        loading.finished();
    }

    /** Tells everyone who came in while Forge was loading. On each connection's own thread, so that it comes after a welcome that is being sent now. */
    private void sayForgeLoaded() {
        JsonObject loaded = info.forgeLoaded();
        for (Connection c : players.connections()) c.channel.eventLoop().execute(() -> c.send(loaded));
    }

    private void startForge(Extensions extensions) throws Exception {
        Path res = ForgeRuntime.defaultRes();
        ExtensionContent content = new ExtensionContent(extensions);
        RulesSets.use(extensions);
        BorrowedArt.use(extensions);
        ForgeRuntime.start(res, true, content);
        gui = ForgeRuntime.gui();
        gui.invokeInEdtAndWait(ForgeSettings::setPreferences);
        catalog.add("precon", "Forge precons", res.resolve("quest/precons"));
        catalog.add("commander", "Forge Commander precons", res.resolve("quest/commanderprecons"));
        for (Manifest m : extensions.all()) {
            if (m.content("decks") != null) catalog.addExtension(m.id(), m.name(), m.content("decks"));
            System.out.println("Extension: " + m.name() + " " + m.version());
        }
        for (BanList b : extensions.banLists()) for (String c : b.cards())
            if (!forge.StaticData.instance().getCommonCards().contains(c)) System.err.println("The ban list " + b.id() + " has a card that Forge doesn't: " + c + ".");
        BorrowedArt.all().forEach((card, art) -> {
            if (!forge.StaticData.instance().getCommonCards().contains(art.split("\\|")[0])) System.err.println("The card " + card + " has the art of one that Forge doesn't have: " + art + ".");
        });
        // The player's own decks: Forge's decks folder, where Forge's deck editor keeps them.
        Path decks = Path.of(forge.localinstance.properties.ForgeConstants.DECK_BASE_DIR);
        catalog.addMine(decks);
        // The player's Adventure saves: their decks to play and edit, their characters' portraits.
        campaign = Campaign.forge();
        catalog.addCampaign(campaign);
        deckEditing = new DeckEditing(catalog, decks, campaign);
        deckMessages.edits(deckEditing);
        cardImages = new CardImages(gui, content::image);
    }

    /** Has the lobbies look every second at what happens with time: a pick that took too long, someone away for too long. */
    private void watchLobbies() {
        Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "Lobbies");
            t.setDaemon(true);
            return t;
        }).scheduleWithFixedDelay(() -> {
            try { lobbies.tick(); }
            catch (RuntimeException e) { e.printStackTrace(); }
        }, 1, 1, TimeUnit.SECONDS);
    }

    /** Does work in order, on a thread that doesn't keep the server from stopping. */
    private static ExecutorService oneThread(String name) {
        return Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, name);
            t.setDaemon(true);
            return t;
        });
    }

    /** Prints the address that opens the server as its admin. The key is after the #, which a browser never sends. */
    private static void sayWhereToGo(Settings settings, String adminKey) {
        System.out.printf("Open http://localhost:%d/#admin=%s%n", settings.port(), adminKey);
        System.out.println("That address is for you alone: whoever has it runs this server.");
        if (settings.onNetwork()) System.out.printf("Others on your network open http://<this computer's address>:%d/%n", settings.port());
        if (settings.frontend() == null) System.out.println("No frontend is set, so that page is empty. Set `frontend` in " + DataFolder.path().resolve(Settings.FILE) + ".");
    }

    /** For testing: says in the log when a message the server sends isn't as protocol/ describes it. */
    private static void checkWhatIsSent() {
        Wire.check(m -> {
            Schema.Problem p = Schema.get().server(m);
            if (p != null) System.err.println("Sent a wrong " + m.get("type") + ": " + p);
        });
    }

    /**
     * A host inside a process where another Forge front end has started Forge and owns its UI thread
     * (Adventure's libGDX app). It serves the app on PORT from a background thread, and plays only
     * the matches that front end starts, through {@link #adventureSeat}. The lobby's start requests
     * are refused.
     */
    public static Main embedded() {
        // Always for this computer only, whatever the settings say. The admin's key is the same one.
        String adminKey;
        try { adminKey = AdminKey.in(DataFolder.path()); }
        catch (IOException e) { throw new java.io.UncheckedIOException(e); }
        if (System.getenv("SOCKET_FORGE_CHECK") != null) checkWhatIsSent();
        JsonObject noLobbies = new JsonObject();
        noLobbies.addProperty("playersCanCreateLobbies", false);
        Main host = new Main(new DeckCatalog(), Settings.of(Config.DEFAULT.with(noLobbies)), adminKey, true, Extensions.NONE, ForgeLoading.over());
        host.cardImages = new CardImages(forge.gui.GuiBase.getInterface());
        Thread t = new Thread(() -> {
            try { host.http.serve(() -> System.out.println("Adventure is ready.")); }
            catch (Exception e) { System.err.println("The web host stopped:"); e.printStackTrace(); }
        }, "SocketForge-WebHost");
        t.setDaemon(true);
        t.start();
        return host;
    }

    /** Socket Forge with every part made and connected, and Forge not started, for tests. */
    static Main unstarted() { return new Main(new DeckCatalog(), Settings.of(Config.DEFAULT), "the admin key of the tests", false, Extensions.NONE, ForgeLoading.over()); }

    Messages messages() { return messages; }

    // ---------- For the front end this server runs inside (Adventure) ----------

    /** A new seat for a match the front end is about to start (AdventureDuels.seat). */
    public forge.gui.interfaces.IGuiGame adventureSeat(Consumer<GameView> afterFinish) { return duels.seat(afterFinish); }

    /** Serves an HTTP path (HttpServer.route). */
    public void route(String path, BiConsumer<ChannelHandlerContext, FullHttpRequest> handler) { http.route(path, handler); }

    /** Streams Adventure's screen at /adventure/screen, and hears what the admin does on it, on Netty's thread. */
    public void offerAdventureScreen(Consumer<JsonObject> input) {
        adventureInput = input;
        info.adventureScreen = true;
    }

    // ---------- What the parts share ----------

    private final class Sockets implements HttpServer.Socket {
        @Override public void received(Channel ch, String text) { messages.received(ch, text); }
        @Override public boolean knows(Channel ch) { return players.of(ch) != null; }
        @Override public void closed(Channel ch) {
            Connection c = players.closed(ch);
            if (c == null) return;
            tables.closed(c);
            if (c.player.extension != null) { programs.closed(c); return; }
            lobbies.closed(c);
            players.sendAdmin(players.toJson());
        }
    }

    /** Forge's player avatars, read from its default skin's sprite sheet the first time they're needed. */
    private Portraits portraits() {
        Portraits p = portraits;
        if (p == null) portraits = p = Portraits.load(Path.of(forge.localinstance.properties.ForgeConstants.DEFAULT_SKINS_DIR, forge.localinstance.properties.ForgeConstants.SPRITE_AVATARS_FILE));
        return p;
    }

    /** Host, for the classes that run the host's modes and features. */
    private final class Services implements Host {
        @Override public void onSetupThread(Runnable work) { soloSetup.execute(work); }
        @Override public boolean mayStart(Request from) {
            if (duels.refuses(from)) return false;
            if (from.from == null) return true;
            try { lobbies.playAlone(from.from.player); return true; }
            catch (LobbyProblem e) { from.error(e.getMessage(), e.code); return false; }
        }
        @Override public void replaceGame(SeatPlan seats, List<Deck> decks, MatchSetup how) throws InterruptedException {
            games.replace(tables.main, seats, decks, how, null, null, null);
        }
        @Override public void replaceGame(SeatPlan seats, List<Deck> decks, MatchSetup how, PuzzleStart puzzle, GameRules matchRules,
                                          Function<WebGuiGame, HostedMatch> starter) throws InterruptedException {
            games.replace(tables.main, seats, decks, how, puzzle, matchRules, starter);
        }
        @Override public void replaceGame(Table t, SeatPlan seats, List<Deck> decks, MatchSetup how, PuzzleStart puzzle, GameRules matchRules,
                                          Function<WebGuiGame, HostedMatch> starter) throws InterruptedException {
            games.replace(t, seats, decks, how, puzzle, matchRules, starter);
        }
        @Override public void continueMatch(List<Deck> decks, MatchSetup how) { games.next(tables.main, decks, how); }
        @Override public void continueMatch(Table t, List<Deck> decks, MatchSetup how) { games.next(t, decks, how); }
        @Override public void forgetGame() { games.forget(tables.main); }
        @Override public void playAsLobbyMatch(List<Deck> decks, MatchSetup how) { tables.main.run = new MatchRun(decks, how); }
        @Override public int gameNo() { return games.number(); }
        @Override public Table mainTable() { return tables.main; }
        @Override public void endModeRuns() {
            limited.endLimitedRun();
            gauntlet.gauntletRun = null;
        }
        @Override public void gameFinished(int gameNo, String firstSeatName, GameView view) {
            limited.limitedResult(gameNo, firstSeatName, view);
            quest.questResult(gameNo, view);
        }
        @Override public SetupAsker setupAsker() { return setupAsker; }
        @Override public void askThrough(HeadlessGui.Chooser chooser) { gui.setChooser(chooser); }
        @Override public Session session(int seat) { return tables.session(seat); }
        @Override public void sendAll(JsonObject m) { tables.main.sendAll(m); }
        @Override public void sendSeats() { tables.sendSeats(); }
        @Override public void sendDecks() { deckMessages.sendDecks(); }
        @Override public DeckCatalog catalog() { return catalog; }
        @Override public Portraits portraits() { return Main.this.portraits(); }
        @Override public GameRecorder records() { return records; }
        @Override public LimitedRunner limited() { return limited; }
        @Override public void sendEvents(JsonObject m) { players.sendEvents(m); }
    }
}
