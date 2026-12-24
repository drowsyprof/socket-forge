package socketforge.players;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import socketforge.config.DataFolder;
import socketforge.config.Settings;
import socketforge.game.SeatPlan;
import socketforge.game.Table;
import socketforge.game.Tables;
import socketforge.lobby.Lobbies;
import socketforge.protocol.Messages;
import socketforge.protocol.Request;
import socketforge.protocol.Role;

import java.io.IOException;

/** What the admin does with the server and the people on it, and what each player says about themself. */
public final class AdminMessages {
    private final Settings settings;
    private final Door door;
    private final Players players;
    private final Tables tables;
    private final Lobbies lobbies;
    /** Run when a changed setting may change which decks each player sees. */
    private final Runnable sendDecks;

    public AdminMessages(Settings settings, Door door, Players players, Tables tables, Lobbies lobbies, Runnable sendDecks) {
        this.settings = settings;
        this.door = door;
        this.players = players;
        this.tables = tables;
        this.lobbies = lobbies;
        this.sendDecks = sendDecks;
    }

    public void register(Messages messages) {
        messages.on("setProfile", Role.PLAYER, r -> {
            r.from.player.profile(r.message);
            lobbies.profileChanged(r.from.player);
            players.sendAdmin(players.toJson());
        });
        messages.on("getSettings", Role.ADMIN, r -> r.reply(settingsJson()));
        messages.on("changeSettings", Role.ADMIN, this::changeSettings);
        messages.on("getPlayers", Role.ADMIN, r -> r.reply(players.toJson()));
        messages.on("kick", Role.ADMIN, r -> remove(r, false));
        messages.on("ban", Role.ADMIN, r -> remove(r, true));
        messages.on("peer", Role.ADMIN, r -> {
            door.peer(r.message.get("on").getAsBoolean(), r.message.has("newCode") && r.message.get("newCode").getAsBoolean());
            r.reply(peerJson());
            others(r, peerJson());
        });
        messages.on("sit", Role.ADMIN, this::sit);
    }

    private void changeSettings(Request r) {
        boolean shared = settings.now().shareSavedDecks();
        try { settings.change(r.message.getAsJsonObject("settings")); }
        catch (IllegalArgumentException e) { r.error(e.getMessage(), "badSetting"); return; }
        catch (IOException e) { r.error("Could not save the settings: " + e.getMessage(), "failed"); return; }
        r.reply(settingsJson());
        others(r, settingsJson());
        if (settings.now().shareSavedDecks() != shared) sendDecks.run();
    }

    /** Sends to the admin's other connections. */
    private void others(Request r, JsonObject m) {
        for (Connection c : players.connections()) if (c.player.admin && c != r.from) c.send(m);
    }

    private void remove(Request r, boolean ban) {
        Player p = player(r);
        if (p == null) return;
        if (p.admin) { r.error("The admin can't be removed.", "notAllowed"); return; }
        lobbies.gone(p);
        tables.sit(p, null);
        players.remove(p, ban);
        players.sendAdmin(players.toJson());
    }

    /** The player a message names, or null after answering that there is none. */
    private Player player(Request r) {
        Player p = players.get(r.message.get("player").getAsString());
        if (p == null) r.error("There is no such player.", "noPlayer");
        return p;
    }

    /** Puts a player on a seat at a table. */
    private void sit(Request r) {
        Player p = r.message.has("player") ? player(r) : r.from.player;
        if (p == null) return;
        Table t = tables.get(r.message.get("table").getAsInt());
        if (t == null) { r.error("There is no such table.", "noGame"); return; }
        // A lobby seats its own players, and nobody else sees what they see.
        if (lobbies.in(p) || lobbies.playsAt(t)) { r.error("Lobbies seat their own players.", "inLobby"); return; }
        int seat = r.message.get("seat").getAsInt();
        if (seat >= SeatPlan.MAX_SEATS) { r.error("Seats are numbered from 0 to " + (SeatPlan.MAX_SEATS - 1) + ".", "badMessage"); return; }
        tables.sit(p, t.session(seat));
    }

    private JsonObject settingsJson() {
        JsonObject m = new JsonObject();
        m.addProperty("type", "settings");
        m.add("settings", settings.now().toJson());
        JsonArray wait = new JsonArray();
        settings.waitForRestart().forEach(wait::add);
        m.add("needRestart", wait);
        JsonObject folders = new JsonObject();
        folders.addProperty("data", DataFolder.path().toString());
        folders.addProperty("forge", forge.localinstance.properties.ForgeConstants.USER_DIR);
        folders.addProperty("forgeCache", forge.localinstance.properties.ForgeConstants.CACHE_DIR);
        m.add("folders", folders);
        return m;
    }

    private JsonObject peerJson() {
        JsonObject m = new JsonObject();
        m.addProperty("type", "peer");
        String code = door.joinCode();
        m.addProperty("on", code != null);
        if (code != null) m.addProperty("code", code);
        return m;
    }
}
