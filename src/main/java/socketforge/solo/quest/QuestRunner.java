package socketforge.solo.quest;

import com.google.gson.JsonObject;
import forge.deck.Deck;
import forge.game.GameType;
import forge.game.GameView;
import forge.gamemodes.match.HostedMatch;
import socketforge.Host;
import socketforge.forge.HeadlessGui;
import socketforge.forge.UiThread;
import socketforge.game.MatchSetup;
import socketforge.game.SeatPlan;
import socketforge.play.WebGuiGame;
import socketforge.players.Session;
import socketforge.protocol.Json;
import socketforge.protocol.Messages;
import socketforge.protocol.Request;
import socketforge.protocol.Role;
import socketforge.solo.limited.Limited;

import java.util.EnumSet;
import java.util.List;

/**
 * Forge's Quest mode (Quest): its messages, and its matches played at the host's main table.
 *
 * <p>One of Forge's modes (docs/protocol.md, Forge's modes).
 */
public final class QuestRunner {
    private final Host host;

    public QuestRunner(Host host) { this.host = host; }

    // ---------- Quest mode (Quest) ----------

    /** The quest match being played (QuestMatch), its opponent's name, and what started it, for its later games. */
    private volatile QuestMatch questMatch;
    private volatile String questOpponent;
    private volatile List<Deck> questDecks;
    private volatile MatchSetup questHow;
    /** How to quit the quest match before its last game (Forge's Quit button mid-match), or null. */
    private volatile Runnable questQuit;

    /** Forge's dialogs during quest work: SetupAsker's questions, and the cards Forge shows sent as questCards. */
    private final HeadlessGui.Chooser questDialogs = new HeadlessGui.Chooser() {
        @Override public <T> List<T> getChoices(String message, int min, int max, java.util.Collection<T> choices, java.util.Collection<T> selected, forge.util.FSerializableFunction<T, String> display) {
            return host.setupAsker().getChoices(message, min, max, choices, selected, display);
        }
        @Override public String input(String message, String initial, List<String> options, boolean numeric) { return host.setupAsker().input(message, initial, options, numeric); }
        @Override public int option(String message, List<String> options, int defaultOption) { return host.setupAsker().option(message, options, defaultOption); }
        @Override public void showCards(String title, String message, List<forge.item.PaperCard> cards) {
            JsonObject m = new JsonObject();
            m.addProperty("type", "questCards");
            if (title != null) m.addProperty("title", title);
            if (message != null) m.addProperty("message", message);
            m.add("cards", Quest.cardList(cards));
            host.session(0).send(m);
        }
    };

    private interface QuestWork { void run() throws Exception; }

    /**
     * Runs quest work on the setup thread, one piece at a time, with Forge's dialogs going to the
     * browser. A refusal goes back as an error with its code.
     */
    private void questDo(Request r, QuestWork work) {
        host.onSetupThread(r, () -> {
            try {
                host.setupAsker().begin(List.of(), false, false, false);
                host.setupAsker().begun();
                host.askThrough(questDialogs);
                work.run();
            } catch (Quest.Refused e) {
                r.error(e.getMessage(), e.code);
            } catch (Quest.IllegalQuestDeck e) {
                r.error(e.getMessage(), "illegalDeck");
            } catch (IllegalArgumentException e) {
                r.error(e.getMessage(), "questFailed");
            } catch (Exception e) {
                System.err.println("Quest work failed:");
                e.printStackTrace();
                r.error("Forge's quest code failed: " + e, "questFailed");
            } finally {
                host.askThrough(null);
            }
        });
    }

    public void register(Messages messages) {
        messages.on(List.of("quests", "questOptions", "questNew", "questLoad", "questDelete", "quest", "questLoadout", "questZeppelin", "questUnlock",
            "questTravel", "questDeck", "questSaveDeck", "questDeleteDeck", "questSelectDeck", "questShop", "questBuy", "questSell",
            "questSellExtras", "questBazaar", "questBazaarBuy", "questPlay", "questContinue", "questQuit", "questDrafts", "questDraftJoin",
            "questDraftStart", "questDraftNext", "questDraftLeave", "questSpendToken"),
            Role.ADMIN, this::message);
    }

    /** Quest mode's messages (Messages, after the host's checks of who may send them). */
    void message(Request r) {
        if (!host.mayStart(r)) return;
        JsonObject m = r.message;
        switch (r.type) {
            case "quests" -> questDo(r, () -> r.send(Quest.listJson()));
            case "questOptions" -> questDo(r, () -> r.send(Quest.optionsJson()));
            case "questNew" -> questDo(r, () -> { Quest.create(QuestOptions.from(m)); r.send(Quest.hubJson()); r.send(Quest.listJson()); });
            case "questLoad" -> questDo(r, () -> { Quest.load(Json.text(m, "name")); r.send(Quest.hubJson()); });
            case "questDelete" -> questDo(r, () -> { Quest.delete(Json.text(m, "name")); r.send(Quest.listJson()); r.send(Quest.hubJson()); });
            case "quest" -> questDo(r, () -> r.send(Quest.hubJson()));
            case "questLoadout" -> questDo(r, () -> { Quest.loadout(m); r.send(Quest.hubJson()); });
            case "questZeppelin" -> questDo(r, () -> { Quest.zeppelin(); r.send(Quest.hubJson()); });
            case "questUnlock" -> questDo(r, () -> { Quest.unlock(); r.send(Quest.hubJson()); });
            case "questTravel" -> questDo(r, () -> { Quest.travel(); r.send(Quest.hubJson()); });
            case "questDeck" -> questDo(r, () -> r.send(Quest.deckJson(Json.text(m, "name"))));
            case "questSaveDeck" -> questDo(r, () -> { Quest.saveDeck(m); r.send(Quest.deckJson(Json.text(m, "name"))); r.send(Quest.hubJson()); });
            case "questDeleteDeck" -> questDo(r, () -> { Quest.deleteDeck(Json.text(m, "name")); r.send(Quest.hubJson()); });
            case "questSelectDeck" -> questDo(r, () -> { Quest.selectDeck(Json.text(m, "name")); r.send(Quest.hubJson()); });
            case "questShop" -> questDo(r, () -> r.send(Quest.shopJson()));
            case "questBuy" -> questDo(r, () -> { Quest.buy(items(m)); r.send(Quest.shopJson()); r.send(Quest.hubJson()); });
            case "questSell" -> questDo(r, () -> { Quest.sell(items(m)); r.send(Quest.shopJson()); r.send(Quest.hubJson()); });
            case "questSellExtras" -> questDo(r, () -> { Quest.sellExtras(); r.send(Quest.shopJson()); });
            case "questBazaar" -> questDo(r, () -> r.send(Quest.bazaarJson()));
            case "questBazaarBuy" -> questDo(r, () -> {
                Quest.bazaarBuy(Json.text(m, "stall"), m.has("i") ? m.get("i").getAsInt() : -1, Json.text(m, "name"));
                r.send(Quest.bazaarJson());
                r.send(Quest.hubJson());
            });
            case "questPlay" -> {
                boolean allowIllegal = m.has("allowIllegal") && m.get("allowIllegal").getAsBoolean();
                host.setupAsker().cancel();
                questDo(r, () -> startQuestMatch(Quest.start(Json.text(m, "kind"), m.has("i") ? m.get("i").getAsInt() : -1, Json.text(m, "title"), Json.text(m, "id"), allowIllegal)));
            }
            case "questContinue" -> questContinue(r);
            case "questQuit" -> {
                QuestMatch qm = questMatch;
                Runnable quit = questQuit;
                if (qm == null || quit == null || !qm.quit()) { r.error("There is no quest match to quit.", "questFailed"); return; }
                questQuit = null;
                for (Session x : host.mainTable().sessions) x.forget("questResult");
                questDo(r, () -> { quit.run(); r.send(Quest.hubJson()); if (qm.kind.equals("draft")) r.send(Quest.draftsJson()); });
            }
            case "questDrafts" -> questDo(r, () -> r.send(Quest.draftsJson()));
            case "questDraftJoin" -> {
                int i = m.has("i") ? m.get("i").getAsInt() : -1;
                host.setupAsker().cancel();
                Limited.DraftRun old = host.limited().draftRun;
                if (old != null) old.cancel();
                questDo(r, () -> {
                    Limited.DraftRun run = new Limited.DraftRun("questDraft");
                    host.limited().draftRun = run;
                    try {
                        boolean made = Quest.joinDraft(i, run, r::send);
                        r.session.forget("draft");
                        if (made) {
                            JsonObject ev = Limited.eventJson("questDraft", forge.gamemodes.quest.QuestEventDraft.DECK_NAME);
                            ev.addProperty("new", true);
                            r.send(ev);
                        } else if (!run.cancelled()) r.error("The draft was cancelled.", "setupCancelled");
                        r.send(Quest.draftsJson());
                    } finally {
                        if (host.limited().draftRun == run) host.limited().draftRun = null;
                        r.session.forget("draft");
                    }
                });
            }
            case "questDraftStart" -> questDo(r, () -> { Quest.startTournament(); r.send(Quest.draftsJson()); });
            case "questDraftNext" -> {
                boolean allowIllegal = m.has("allowIllegal") && m.get("allowIllegal").getAsBoolean();
                host.setupAsker().cancel();
                questDo(r, () -> {
                    Quest.Start st = Quest.draftStart(allowIllegal);
                    r.send(Quest.draftsJson());
                    if (st == null) r.error("You have no match left in this tournament.", "questNoMatch");
                    else startQuestMatch(st);
                });
            }
            case "questDraftLeave" -> questDo(r, () -> { Quest.leaveTournament(); r.send(Quest.draftsJson()); r.send(Quest.hubJson()); });
            case "questSpendToken" -> questDo(r, () -> { Quest.spendToken(); r.send(Quest.draftsJson()); });
            default -> r.error("Unknown quest message: " + r.type, "badMessage");
        }
    }

    private static com.google.gson.JsonArray items(JsonObject m) {
        return m.has("items") && m.get("items").isJsonArray() ? m.getAsJsonArray("items") : new com.google.gson.JsonArray();
    }

    /**
     * Starts a quest match: the player in the first seat under Forge's player name, the event's
     * opponent as Forge's AI with the event's AI profile, played as Forge's Quest (with Commander's
     * rules in a Commander quest, as QuestUtil.finishStartingGame does) or Quest Draft, with the
     * match's rules and seats tuned as Forge's quest code sets them. Runs on the setup thread.
     */
    private void startQuestMatch(Quest.Start st) throws InterruptedException {
        host.limited().endLimitedRun();
        questMatch = null;
        questQuit = null;
        for (Session x : host.mainTable().sessions) x.forget("questResult");
        String me = Quest.playerName(), them = st.aiName();
        if (them == null || them.isBlank()) them = st.title();
        if (them.equals(me)) them = them + " (AI)";
        JsonObject seats = new JsonObject();
        com.google.gson.JsonArray list = new com.google.gson.JsonArray();
        JsonObject mine = new JsonObject();
        mine.addProperty("deck", "quest:" + st.mine().getName());
        mine.addProperty("player", "human");
        mine.addProperty("name", me);
        JsonObject theirs = new JsonObject();
        theirs.addProperty("deck", "quest:" + st.title());
        theirs.addProperty("player", "ai");
        theirs.addProperty("name", them);
        if (st.aiProfile() != null && forge.ai.AiProfileUtil.getAvailableProfiles().contains(st.aiProfile())) theirs.addProperty("aiProfile", st.aiProfile());
        list.add(mine);
        list.add(theirs);
        seats.add("seats", list);
        EnumSet<GameType> variants = st.commander() ? EnumSet.of(GameType.Commander) : EnumSet.noneOf(GameType.class);
        MatchSetup how = new MatchSetup(variants, null, true, null, -1, null, st.base(), st.tuning());
        List<Deck> decks = List.of(st.mine(), st.theirs());
        host.replaceGame(SeatPlan.from(seats), decks, how);
        questDecks = decks;
        questHow = how;
        questOpponent = them;
        questMatch = new QuestMatch(st.kind(), st.title(), host.gameNo());
    }

    /**
     * A quest game is over: Forge's quest code gives the rewards (Quest.duelResult) or the bracket
     * its winner (Quest.draftResult), and every page hears it in questResult.
     */
    public void questResult(int gameNo, GameView view) {
        QuestMatch qm = questMatch;
        if (qm == null) return;
        boolean over;
        try { over = view.isMatchOver(); } catch (RuntimeException e) { over = true; }
        if (!qm.finished(gameNo, over)) return;
        String opponent = questOpponent, game = host.mainTable().lastGameId;
        questDo(Request.byServer(host.session(0)), () -> {
            Quest.Finished f = qm.kind.equals("draft") ? Quest.draftResult(view, opponent) : Quest.duelResult(view);
            questQuit = f.quit();
            JsonObject m = f.message();
            m.addProperty("game", game);
            m.addProperty("kind", qm.kind);
            m.addProperty("title", qm.title);
            m.addProperty("opponent", opponent);
            m.addProperty("canContinue", qm.canContinue());
            m.addProperty("games", qm.games());
            host.sendAll(m);
        });
    }

    /**
     * Plays the quest match's next game, as the win/lose screen's Continue does
     * (HostedMatch.continueMatch). The match keeps its game number, and its id says which game of the match it is.
     */
    private void questContinue(Request r) {
        QuestMatch qm = questMatch;
        HostedMatch hm = host.mainTable().match;
        if (qm == null || hm == null || qm.gameNo != host.gameNo() || !qm.nextGame()) { r.error("There is no next game in this match.", "questFailed"); return; }
        questQuit = null;
        for (Session x : host.mainTable().sessions) {
            x.forget("questResult");
            x.forget("gameOver");
            x.forget("state");
            x.forget("prompt");
            x.forgetPrefix("ask:");
        }
        WebGuiGame[] g = host.mainTable().games;
        for (WebGuiGame w : g) if (w != null) w.nextGameOfMatch();
        String id = host.records().startRecording(host.mainTable(), host.mainTable().plan, host.mainTable().deckNames, questDecks, questHow, qm.gameNo, g);
        host.mainTable().lastGameId = id;
        JsonObject started = new JsonObject();
        started.addProperty("type", "started");
        started.addProperty("game", id);
        host.sendAll(started);
        host.sendSeats();
        UiThread.post(hm::continueMatch);
    }
}
