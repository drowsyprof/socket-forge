package socketforge.lobby;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import socketforge.extensions.AddedCard;
import socketforge.extensions.Manifest;
import socketforge.extensions.Programs;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A game with what an extension's program changed about its start (`answerPrepare`).
 *
 * @param game         the game to start (`gameSetup`)
 * @param seats        its seats as the program knows them (`gameSeat`), those it added among them
 * @param programSeats the seats the program plays
 * @param cards        the cards it made for the game
 */
record PreparedGame(JsonObject game, JsonArray seats, Set<Integer> programSeats, List<AddedCard> cards) {
    /** LobbyProblem says what the program got wrong, or why it won't have the game played. */
    static PreparedGame of(JsonObject setup, JsonArray plainSeats, JsonObject answer, Manifest by) {
        if (answer.has("message")) throw new LobbyProblem("setupFailed", answer.get("message").getAsString());
        JsonObject game = setup.deepCopy();
        JsonArray seats = plainSeats.deepCopy();
        Set<Integer> programSeats = new HashSet<>();
        JsonArray list = game.getAsJsonArray("seats");
        List<Integer> teams = new ArrayList<>();
        boolean anyTeam = game.has("teams");
        for (int i = 0; i < list.size(); i++) teams.add(anyTeam ? game.getAsJsonArray("teams").get(i).getAsInt() : 100 + i);
        if (answer.has("seats")) for (JsonElement e : answer.getAsJsonArray("seats")) {
            JsonObject change = e.getAsJsonObject().deepCopy();
            int seat = change.remove("seat").getAsInt();
            if (seat >= list.size()) throw new LobbyProblem("setupFailed", "The extension " + by.name() + " changed the seat " + seat + ", which isn't there.");
            if (change.has("team")) { teams.set(seat, change.remove("team").getAsInt()); anyTeam = true; }
            for (var f : change.entrySet()) list.get(seat).getAsJsonObject().add(f.getKey(), f.getValue());
        }
        if (answer.has("addedSeats")) for (JsonElement e : answer.getAsJsonArray("addedSeats")) {
            JsonObject added = e.getAsJsonObject().deepCopy();
            boolean program = added.remove("playedBy").getAsString().equals("program");
            if (program && !by.uses().contains("playSeat")) throw new LobbyProblem("setupFailed", "The extension " + by.name() + " doesn't say that it plays seats.");
            int seat = list.size();
            if (added.has("team")) { teams.add(added.remove("team").getAsInt()); anyTeam = true; } else teams.add(100 + seat);
            added.addProperty("player", program ? "human" : "ai");
            added.addProperty("sideboarding", false);
            list.add(added);
            if (program) programSeats.add(seat);
            JsonObject o = new JsonObject();
            o.addProperty("seat", seat);
            o.add("name", added.get("name"));
            o.addProperty("playedBy", program ? "program" : "ai");
            seats.add(o);
        }
        if (anyTeam) {
            JsonArray t = new JsonArray();
            teams.forEach(n -> t.add(new JsonPrimitive(n)));
            game.add("teams", t);
        }
        if (answer.has("sharedTeamTurns")) game.add("sharedTeamTurns", answer.get("sharedTeamTurns"));
        JsonArray avatars = game.getAsJsonArray("avatars");
        if (avatars != null) while (avatars.size() < list.size()) avatars.add("");
        return new PreparedGame(game, seats, programSeats, Programs.cardsIn(answer));
    }
}
