package socketforge.solo.conquest;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import forge.deck.DeckFormat;
import forge.game.GameType;
import forge.gamemodes.planarconquest.ConquestCommander;
import forge.gamemodes.planarconquest.ConquestData;
import forge.gamemodes.planarconquest.ConquestEvent;
import forge.gamemodes.planarconquest.ConquestLocation;
import forge.gamemodes.planarconquest.ConquestPlane;
import forge.gamemodes.planarconquest.ConquestPlaneData;
import forge.gamemodes.planarconquest.ConquestRegion;
import forge.gamemodes.planarconquest.ConquestUtil;
import forge.item.PaperCard;
import socketforge.decks.DeckJson;
import socketforge.forge.HeadlessGui;

import java.util.List;

/**
 * The open conquest's map: its plane's regions and events, and the planeswalker's way between them
 * (ConquestMultiverseScreen).
 */
final class ConquestMap {
    private ConquestMap() { }

    /**
     * The open conquest: the planeswalker, its plane's map, the commanders. {none: true} when there is none.
     * pendingChaos is whether a chaos battle waits, battle the one being played, or null.
     */
    static JsonObject state(boolean pendingChaos, JsonObject battle) {
        JsonObject m = new JsonObject();
        m.addProperty("type", "conquest");
        m.addProperty("key", "conquest");
        ConquestData model = ConquestSaves.model();
        if (model == null) { m.addProperty("none", true); return m; }
        m.addProperty("name", model.getName());
        m.addProperty("shards", model.getAEtherShards());
        m.addProperty("emblems", model.getPlaneswalkEmblems());
        m.addProperty("progress", model.getProgress());
        m.add("planeswalker", ConquestJson.card(model.getPlaneswalker()));
        ConquestPlane plane = model.getCurrentPlane();
        ConquestPlaneData data = model.getCurrentPlaneData();
        ConquestRules.Grid grid = grid(plane);
        JsonObject p = new JsonObject();
        p.addProperty("name", plane.getName());
        p.addProperty("label", ConquestJson.label(plane.getName()));
        p.addProperty("rows", grid.rows());
        p.addProperty("cols", grid.cols());
        JsonArray regions = new JsonArray();
        for (ConquestRegion r : plane.getRegions()) {
            JsonObject o = new JsonObject();
            o.addProperty("name", r.getName());
            o.addProperty("colors", DeckJson.letters(r.getColorSet()));
            PaperCard art = regionArt(r);
            if (art != null) o.add("art", ConquestJson.card(art));
            regions.add(o);
        }
        p.add("regions", regions);
        m.add("plane", p);
        ConquestLocation here = model.getCurrentLocation();
        JsonObject loc = new JsonObject();
        loc.addProperty("region", here.getRegionIndex());
        loc.addProperty("row", here.getRow());
        loc.addProperty("col", here.getCol());
        m.add("location", loc);
        boolean[] conquered = new boolean[grid.events()];
        for (int i = 0; i < grid.regions(); i++)
            for (int r = 0; r < grid.rows(); r++)
                for (int c = 0; c < grid.cols(); c++) conquered[grid.index(i, r, c)] = data.hasConquered(i, r, c);
        JsonArray events = new JsonArray();
        for (int i = 0; i < grid.regions(); i++) {
            for (int r = 0; r < grid.rows(); r++) {
                for (int c = 0; c < grid.cols(); c++) {
                    ConquestEvent e = plane.getEvent(new ConquestLocation(plane, i, r, c));
                    JsonObject o = new JsonObject();
                    o.addProperty("region", i);
                    o.addProperty("row", r);
                    o.addProperty("col", c);
                    o.addProperty("name", e.getName());
                    if (e.getDescription() != null) o.addProperty("description", e.getDescription());
                    o.addProperty("opponent", e.getOpponentName());
                    JsonArray variants = new JsonArray();
                    for (GameType v : e.getVariants()) variants.add(v.name().toLowerCase());
                    o.add("variants", variants);
                    try { PaperCard a = e.getAvatarCard(); if (a != null) o.add("avatar", ConquestJson.card(a)); }
                    catch (RuntimeException ex) { /* no avatar */ }
                    o.addProperty("status", grid.status(conquered, i, r, c));
                    ConquestEvent.ConquestEventRecord rec = data.getEventRecord(i, r, c);
                    o.addProperty("tier", rec == null ? -1 : rec.getHighestConqueredTier());
                    o.addProperty("wins", rec == null ? 0 : rec.getTotalWins());
                    o.addProperty("losses", rec == null ? 0 : rec.getTotalLosses());
                    events.add(o);
                }
            }
        }
        m.add("events", events);
        JsonArray commanders = new JsonArray();
        ConquestCommander selected = model.getSelectedCommander();
        for (ConquestCommander c : model.getCommanders()) {
            JsonObject o = new JsonObject();
            o.add("card", ConquestJson.card(c.getCard()));
            o.addProperty("origin", c.getOrigin());
            o.addProperty("wins", c.getRecord().getWins());
            o.addProperty("losses", c.getRecord().getLosses());
            String problem = DeckFormat.PlanarConquest.getDeckConformanceProblem(c.getDeck());
            if (problem != null) o.addProperty("problem", problem);
            o.addProperty("deck", c.getDeck().getMain().countAll());
            if (c == selected) o.addProperty("selected", true);
            commanders.add(o);
        }
        m.add("commanders", commanders);
        JsonArray walkers = new JsonArray();
        for (PaperCard pw : model.getSortedPlaneswalkers()) {
            JsonObject o = ConquestJson.card(pw);
            if (pw == model.getPlaneswalker()) o.addProperty("selected", true);
            walkers.add(o);
        }
        m.add("planeswalkers", walkers);
        JsonObject chaos = new JsonObject();
        chaos.addProperty("wins", model.getChaosBattleRecord().getWins());
        chaos.addProperty("losses", model.getChaosBattleRecord().getLosses());
        chaos.addProperty("pending", pendingChaos);
        m.add("chaos", chaos);
        if (battle != null) m.add("battle", battle);
        m.add("stats", ConquestStats.lines(model, plane));
        return m;
    }

    private static ConquestRules.Grid grid(ConquestPlane p) {
        return new ConquestRules.Grid(p.getRegions().size(), p.getRowsPerRegion(), p.getCols());
    }

    /**
     * The card a region's art is from, as Forge picks it: ConquestRegion.getArt finds the card and
     * asks the GUI for its picture, and HeadlessGui answers with the card. The client shows the
     * card's front face, also when Forge would pick the back face.
     */
    private static PaperCard regionArt(ConquestRegion r) {
        try {
            return r.getArt() instanceof HeadlessGui.CardArt a ? a.card() : null;
        } catch (RuntimeException e) {
            return null; // a region whose art card isn't in Forge's database
        }
    }

    /**
     * Moves the planeswalker as the map does when a square is tapped (PlaneGrid.tap and its
     * MoveAnimation): along Forge's path through conquered squares, closing the way to a secret plane
     * the last square opened, and saving the new location. Returns the squares walked through.
     */
    static JsonArray move(int region, int row, int col) {
        ConquestData model = ConquestSaves.need();
        ConquestPlane plane = model.getCurrentPlane();
        if (!grid(plane).contains(region, row, col)) throw new IllegalArgumentException("That square isn't on the plane.");
        ConquestLocation dest = new ConquestLocation(plane, region, row, col);
        JsonArray steps = new JsonArray();
        if (!model.getCurrentLocation().equals(dest)) {
            List<ConquestLocation> path = model.getPath(dest);
            if (path == null) throw new IllegalArgumentException("The planeswalker can't reach that square yet.");
            String secret = model.getCurrentLocation().getEvent().getTemporaryUnlock();
            if (secret != null) ConquestUtil.setPlaneTemporarilyAccessible(secret, false);
            model.setCurrentLocation(path.get(path.size() - 1));
            model.saveData();
            for (ConquestLocation l : path) {
                JsonObject o = new JsonObject();
                o.addProperty("region", l.getRegionIndex());
                o.addProperty("row", l.getRow());
                o.addProperty("col", l.getCol());
                steps.add(o);
            }
        }
        return steps;
    }
}
