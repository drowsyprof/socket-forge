package socketforge.protocol;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import socketforge.forge.ForgeLoading;
import socketforge.game.AiProfiles;
import socketforge.media.Music;
import socketforge.media.Portraits;

import java.util.Comparator;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** What this server has, for everyone's welcome: its Forge, and what Forge offers to choose from. */
public final class ServerInfo implements Supplier<JsonObject> {
    private final ForgeLoading loading;
    private final Supplier<Portraits> portraits;
    /** Whether Adventure runs this process. */
    private final boolean adventure;
    private final BooleanSupplier startsAdventure;
    /** The modes its extensions add. */
    private final JsonArray modes, banLists;
    /** Set when Adventure's screen streams at /adventure/screen. */
    public volatile boolean adventureScreen;

    public ServerInfo(ForgeLoading loading, Supplier<Portraits> portraits, boolean adventure, BooleanSupplier startsAdventure, JsonArray modes, JsonArray banLists) {
        this.loading = loading;
        this.portraits = portraits;
        this.adventure = adventure;
        this.modes = modes;
        this.banLists = banLists;
        this.startsAdventure = startsAdventure;
    }

    /** The welcome's fields about the server. */
    @Override public JsonObject get() {
        JsonObject w = new JsonObject();
        w.addProperty("forge", forge.util.BuildInfo.getVersionString());
        // Adventure's backdrops and music tracks, for a frontend's own use (Backdrop, Music).
        w.add("scenes", Music.scenesJson());
        if (loading.done()) addForges(w);
        else w.addProperty("loading", true);
        add(w, "modes", modes.deepCopy());
        add(w, "banLists", banLists.deepCopy());
        if (adventure) w.addProperty("adventure", true);
        if (adventureScreen) w.addProperty("adventureScreen", true);
        if (startsAdventure.getAsBoolean()) w.addProperty("startsAdventure", true);
        return w;
    }

    /** The message for everyone who was welcomed before Forge had loaded: the fields that their welcome left out. */
    public JsonObject forgeLoaded() {
        JsonObject m = new JsonObject();
        m.addProperty("type", "forgeLoaded");
        addForges(m);
        return m;
    }

    /** The fields that come from Forge's loaded data. Adventure's server leaves out what isn't there yet (WhileLoading). */
    private void addForges(JsonObject w) {
        add(w, "aiProfiles", WhileLoading.orNone(AiProfiles::toJson));
        add(w, "vanguards", WhileLoading.orNone(ServerInfo::vanguards));
        add(w, "portraits", WhileLoading.orNone(() -> portraits.get().toJson()));
    }

    private static void add(JsonObject w, String name, JsonArray list) { if (list != null && !list.isEmpty()) w.add(name, list); }

    /** Forge's Vanguard avatars. `noAi` marks the ones Forge's AI can't play. */
    private static JsonArray vanguards() {
        JsonArray l = new JsonArray();
        forge.model.FModel.getAvatarPool().toFlatList().stream().sorted(Comparator.comparing(forge.item.PaperCard::getName)).forEach(c -> {
            JsonObject o = new JsonObject();
            o.addProperty("name", c.getName());
            if (c.getRules().getAiHints().getRemAIDecks()) o.addProperty("noAi", true);
            l.add(o);
        });
        return l;
    }
}
