package socketforge.settings;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import forge.game.GameRules;
import forge.gamemodes.match.HostedMatch;
import forge.localinstance.properties.AbstractPreferences;
import forge.localinstance.properties.ForgeConstants;
import forge.localinstance.properties.ForgePreferences;
import socketforge.game.GameRulesChoice;
import socketforge.protocol.Messages;
import socketforge.protocol.Role;

import java.util.List;
import java.util.Map;

/**
 * Forge's preferences as this server uses and changes them: the settings an app can offer
 * (docs/protocol.md, Forge's settings), the rules a game starts with, and the few preferences
 * Socket Forge sets for itself.
 */
public final class ForgeSettings {
    private ForgeSettings() { }

    /**
     * Forge preferences the client relies on, for this session only: they aren't saved, because the
     * preferences file is Forge's own, shared with the player's other Forge installs. (Forge saves
     * its preferences itself at times, which would keep them.) Run on Forge's UI thread once Forge
     * has started. Settings Forge reads per seat go in SeatYieldPrefs instead, which leaves the
     * file alone; this one PlayerControllerHuman reads only from the global preferences.
     */
    public static void setPreferences() {
        // Ask scry as "which go to the bottom", not by reordering the whole library.
        PREFS.override("UI_SELECT_FROM_CARD_DISPLAYS", "false");
        // Forge asks every seat the order of cards going to the graveyard, and WebGuiGame answers by
        // each person's setting (SeatPrompts.asksGraveyardOrder). Forge's own lost-mana prompt is off:
        // it reaches only Forge's GUI player, and the client warns each person itself (the prompt's manaLost).
        PREFS.override("UI_ALLOW_ORDER_GRAVEYARD_WHEN_NEEDED", forge.localinstance.properties.ForgeConstants.GRAVEYARD_ORDERING_ALWAYS);
        PREFS.override("UI_MANA_LOST_PROMPT", "false");
    }

    /** @param admin sends a message to the admin's connections */
    public static void register(Messages messages, java.util.function.Consumer<JsonObject> admin, boolean adventure) {
        messages.on("forgePrefs", Role.ADMIN, r -> r.reply(forgePrefsMessage()));
        messages.on("setForgePrefs", Role.ADMIN, r -> {
            try { admin.accept(change(r.message)); }
            catch (IllegalArgumentException e) { r.error(e.getMessage(), "badMessage"); }
        });
        // Forge plays its own sounds only on Adventure's screen, which has its own settings when it runs this process.
        messages.on("soundPrefs", Role.ADMIN, r -> { if (!adventure) soundPrefs(r.message.get("settings")); });
        messages.on("lobbyRules", Role.PLAYER, r -> {
            try {
                JsonObject o = new JsonObject();
                o.addProperty("type", "lobbyRules");
                o.add("rules", defaultRules().with(r.message.get("rules")).toJson());
                r.reply(o);
            } catch (IllegalArgumentException e) { r.error(e.getMessage(), "badMessage"); }
        });
    }

    /**
     * Forge's preferences as the host changes them (HostPrefs): overrides that are never saved, and
     * Options' values, which are. Reads FModel's preferences when first used, once Forge has started.
     */
    static final HostPrefs PREFS = new HostPrefs(new HostPrefs.Store() {
        private forge.localinstance.properties.ForgePreferences p() { return forge.model.FModel.getPreferences(); }
        private forge.localinstance.properties.ForgePreferences.FPref f(String name) { return forge.localinstance.properties.ForgePreferences.FPref.valueOf(name); }
        @Override public String get(String pref) { return p().getPref(f(pref)); }
        @Override public void set(String pref, String value) { p().setPref(f(pref), value); }
        @Override public void save() { p().save(); }
    });

    /** Forge's languages for card pictures, Scryfall's code to its name (ForgeConstants). */
    static java.util.Map<String, String> languageNames() {
        java.util.Map<String, String> m = new java.util.LinkedHashMap<>();
        for (var e : ForgeConstants.getScryfallCardLanguageMapping().entrySet()) m.put(e.getValue(), e.getKey());
        return m;
    }

    /** The host's own settings in Options (HostOptions), from Forge's preferences file. */
    public static HostOptions hostOptions() { return HostOptions.fromPrefs(PREFS::saved, List.copyOf(languageNames().keySet())); }

    /** Options' rules (GameRulesChoice), from Forge's preferences file: every game without a lobby plays by them. */
    public static GameRulesChoice defaultRules() { return GameRulesChoice.fromPrefs(PREFS::saved); }

    /** Options' Forge settings for the host's pages (protocol.md, Forge's settings). */
    static JsonObject forgePrefsMessage() {
        JsonObject o = new JsonObject();
        o.addProperty("type", "forgePrefs");
        o.add("rules", defaultRules().toJson());
        o.add("ruleChoices", GameRulesChoice.choicesJson());
        JsonObject h = hostOptions().toJson(languageNames());
        for (String k : h.keySet()) o.add(k, h.get(k));
        return o;
    }

    /**
     * Options changes Forge's settings: saved in Forge's preferences file (HostPrefs.set), so Forge's
     * own screens and every game without a lobby use them. The rules take effect as the next game
     * starts (applyRules); the art preference at once, as Forge's mobile settings apply it
     * (SettingsPage: StaticData.setCardArtPreference, setEnableSmartCardArtSelection). Returns the new
     * settings, for every connection.
     */
    static JsonObject change(JsonObject m) {
        GameRulesChoice rules = m.has("rules") ? defaultRules().with(m.get("rules")) : null;
        HostOptions options = hostOptions().with(m, List.copyOf(languageNames().keySet()));
        java.util.Map<String, String> prefs = new java.util.LinkedHashMap<>();
        if (rules != null) prefs.putAll(rules.prefs());
        prefs.putAll(options.prefs());
        PREFS.set(prefs);
        forge.StaticData.instance().setCardArtPreference(options.art());
        forge.StaticData.instance().setEnableSmartCardArtSelection(options.smartArt());
        return forgePrefsMessage();
    }

    /**
     * Forge's sound settings follow the host's own page's (the client's `sound`, `volume` and
     * `musicVolume`), for Adventure's screen, which plays Forge's own sounds and music. Saved only
     * when they change.
     */
    static void soundPrefs(JsonElement settings) {
        if (settings == null || !settings.isJsonObject()) return;
        JsonObject o = settings.getAsJsonObject();
        java.util.Map<String, String> p = new java.util.LinkedHashMap<>();
        try {
            if (o.has("sound")) p.put("UI_ENABLE_SOUNDS", String.valueOf(o.get("sound").getAsBoolean()));
            if (o.has("volume")) p.put("UI_VOL_SOUNDS", String.valueOf(Math.round(Math.max(0, Math.min(1, o.get("volume").getAsDouble())) * 100)));
            if (o.has("musicVolume")) {
                double v = Math.max(0, Math.min(1, o.get("musicVolume").getAsDouble()));
                p.put("UI_ENABLE_MUSIC", String.valueOf(v > 0));
                p.put("UI_VOL_MUSIC", String.valueOf(Math.round(v * 100)));
            }
        } catch (RuntimeException e) {
            return; // not the client's settings as it sends them
        }
        p.entrySet().removeIf(e -> e.getValue().equals(PREFS.saved(e.getKey())));
        if (!p.isEmpty()) PREFS.set(p);
    }

    /**
     * Puts a game's rules in place as its match starts, on Forge's UI thread (GameRulesChoice). The AI's
     * time limit is read there from the preferences (HostedMatch.startGame), so it is an override
     * (HostPrefs), never saved. Cheating and sideboarding go in the match's own GameRules, as Forge's
     * HostedMatch.getDefaultRules puts them. Depends on those classes of Forge's; recheck on an upgrade.
     */
    public static void applyRules(GameRulesChoice r, GameRules rules) {
        PREFS.override(GameRulesChoice.MATCH_AI_TIMEOUT, String.valueOf(r.aiTimeout()));
        if (rules == null) return;
        var side = sideboarding(r);
        rules.setAllowCheatShuffle(r.aiCheats());
        rules.setAISideboardingEnabled(side != forge.ai.AiProfileUtil.AISideboardingMode.Off);
        rules.setSideboardForAI(side == forge.ai.AiProfileUtil.AISideboardingMode.HumanForAI);
    }

    /**
     * The rules Forge has one value of for all its games, and reads while a game goes on: each game puts
     * its own in place again before Forge does (SharedRules). The mulligan rule and filtered hands are
     * StaticData's, and the AI's sideboarding AiProfileUtil's, as FModel sets them from the preferences
     * when Forge starts. Undo isn't among them: see undoHere.
     */
    public static void applyShared(GameRulesChoice r) {
        forge.StaticData.instance().setMulliganRule(forge.MulliganDefs.MulliganRule.valueOf(r.mulligan()));
        forge.StaticData.instance().setFilteredHandsEnabled(r.filteredHands());
        forge.ai.AiProfileUtil.setAiSideboardingMode(sideboarding(r));
    }

    /**
     * Sets how much the game on the calling thread lets people undo, whatever other games allow. Forge
     * reads its preference on the game's thread each time it asks a player to act.
     */
    public static void undoHere(String undo) {
        PerThreadMap<ForgePreferences.FPref, String> own = OwnPrefs.VALUES;
        if (own != null) own.putHere(ForgePreferences.FPref.UI_UNDO_MODE, undo);
        else PREFS.override(GameRulesChoice.UI_UNDO_MODE, undo);
    }

    /** Forge's preferences, with values of a thread's own. Made when first used, once Forge has started. */
    private static final class OwnPrefs {
        /** Null when Forge keeps its preferences in another way: then every game follows the last one's rule. */
        static final PerThreadMap<ForgePreferences.FPref, String> VALUES = make();

        /** Puts the map in place of AbstractPreferences' own, a private field. Recheck it on an upgrade. */
        @SuppressWarnings("unchecked")
        private static PerThreadMap<ForgePreferences.FPref, String> make() {
            try {
                var values = AbstractPreferences.class.getDeclaredField("preferenceValues");
                values.setAccessible(true);
                var prefs = forge.model.FModel.getPreferences();
                var own = new PerThreadMap<>((Map<ForgePreferences.FPref, String>) values.get(prefs));
                values.set(prefs, own);
                return own;
            } catch (ReflectiveOperationException | RuntimeException e) {
                System.err.println("Games at the same time can't have different undo rules on this Forge: " + e);
                return null;
            }
        }
    }

    private static forge.ai.AiProfileUtil.AISideboardingMode sideboarding(GameRulesChoice r) {
        return forge.ai.AiProfileUtil.AISideboardingMode.normalizedValueOf(r.aiSideboarding());
    }
}
