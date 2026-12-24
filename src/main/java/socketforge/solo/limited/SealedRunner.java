package socketforge.solo.limited;

import com.google.gson.JsonObject;
import forge.deck.Deck;
import forge.game.GameType;
import socketforge.Host;
import socketforge.forge.SetupAsker;
import socketforge.game.MatchSetup;
import socketforge.game.SeatPlan;
import socketforge.protocol.Messages;
import socketforge.protocol.Request;
import socketforge.protocol.Role;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

/**
 * Sealed games dealt as Forge deals Jumpstart (startSealed), and the blocks the lobby offers for them.
 *
 * <p>One of Forge's modes (docs/protocol.md, Forge's modes).
 */
public final class SealedRunner {
    private final Host host;

    public SealedRunner(Host host) { this.host = host; }

    /**
     * Starts a Sealed game the way Forge deals Jumpstart: Forge's Sealed generator opens the chosen
     * block's packs, asking the player to choose each packet. Computer players get random packets
     * from their own blocks. Each pool becomes that player's deck.
     */
    private void startSealed(String block, List<String> opponentBlocks, Request from) {
        host.setupAsker().cancel();
        host.onSetupThread(from, () -> {
            try {
                host.setupAsker().begun();
                host.askThrough(host.setupAsker());
                Deck mine = sealedDeck(block, false);
                if (mine == null) {
                    // Cancelled by the player or by a newer start: nothing to report.
                    if (!host.setupAsker().cancelled()) from.error("Forge dealt no cards for " + block + ".", "setupFailed");
                    return;
                }
                List<Deck> decks = new ArrayList<>(List.of(mine));
                for (String b : opponentBlocks) {
                    Deck d = sealedDeck(b, true);
                    if (d == null) { from.error("Could not deal packets from " + b + ".", "setupFailed"); return; }
                    decks.add(d);
                }
                // You in the first seat, Forge's AI in the others. The deck ids aren't used: the decks are dealt.
                JsonObject seats = new JsonObject();
                seats.addProperty("deck", block);
                com.google.gson.JsonArray opps = new com.google.gson.JsonArray();
                opponentBlocks.forEach(opps::add);
                seats.add("opponents", opps);
                host.replaceGame(SeatPlan.from(seats), decks, new MatchSetup(EnumSet.noneOf(GameType.class), null, false, null, -1, null, null));
            } catch (Exception e) {
                System.err.println("Could not start a Sealed game:");
                e.printStackTrace();
                from.error("Could not start the game: " + e.getMessage(), "setupFailed");
            } finally {
                host.askThrough(null);
            }
        });
    }
    /** One player's deck from Forge's Sealed generator for the named block. */
    private Deck sealedDeck(String block, boolean computer) {
        host.setupAsker().begin(List.of(block), true, computer);
        var generator = new forge.gamemodes.limited.SealedCardPoolGenerator(forge.gamemodes.limited.LimitedPoolType.Block);
        if (generator.isEmpty()) throw new IllegalArgumentException("Forge has no block named " + block);
        forge.deck.CardPool pool = generator.getCardPool(true);
        if (pool == null || pool.isEmpty()) return null;
        List<String> packets = host.setupAsker().packets();
        Deck d = new Deck(packets.isEmpty() ? block : String.join(" + ", packets));
        d.getMain().addAll(pool);
        return d;
    }

    /** Forge's Jumpstart-style blocks: those of the res Forge runs on, an app's additions included. */
    private JsonObject blocksJson() {
        JsonObject m = new JsonObject();
        m.addProperty("type", "blocks");
        com.google.gson.JsonArray forgeBlocks = new com.google.gson.JsonArray();
        for (forge.model.CardBlock b : forge.model.FModel.getBlocks()) {
            String name = b.getName();
            boolean jumpstartLike = b.getCntBoostersSealed() == 2 && b.getMetaSetNames().iterator().hasNext() && name.toLowerCase().matches(".*jump ?start.*");
            if (!jumpstartLike) continue;
            int[] counts = packetCounts(b);
            if (counts[1] < b.getCntBoostersSealed()) continue; // not enough packets Forge can open
            JsonObject o = new JsonObject();
            o.addProperty("name", name);
            o.addProperty("packs", b.getCntBoostersSealed());
            o.addProperty("packets", counts[1]);
            if (counts[0] > counts[1]) o.addProperty("missingPackets", counts[0] - counts[1]);
            forgeBlocks.add(o);
        }
        m.add("forge", forgeBlocks);
        return m;
    }

    /**
     * [listed, usable] packet counts for a Jumpstart-style block's choose list. Reads UnOpenedMeta's
     * private metaSets list (the pinned Forge has no getter); if Forge renames it, every packet counts
     * as usable.
     */
    private static int[] packetCounts(forge.model.CardBlock b) {
        int listed = 0, usable = 0;
        for (String meta : b.getMetaSetNames()) {
            Object product = b.getBooster(meta);
            if (!(product instanceof forge.model.UnOpenedMeta)) continue;
            try {
                java.lang.reflect.Field f = forge.model.UnOpenedMeta.class.getDeclaredField("metaSets");
                f.setAccessible(true);
                for (Object ms : (List<?>) f.get(product)) {
                    listed++;
                    if (ms instanceof forge.model.MetaSet m && SetupAsker.usable(m)) usable++;
                }
            } catch (ReflectiveOperationException e) {
                return new int[]{0, b.getCntBoostersSealed()}; // can't tell; assume usable
            }
        }
        return new int[]{listed, usable};
    }

    public void register(Messages messages) {
        messages.on(List.of("listBlocks", "startSealed"), Role.ADMIN, this::message);
    }

    /** The messages for Sealed games (Messages, after the host's checks of who may send them). */
    void message(Request r) {
        JsonObject m = r.message;
        switch (r.type) {
            case "listBlocks" -> r.send(blocksJson());
            case "startSealed" -> {
                if (!host.mayStart(r)) return;
                host.endModeRuns();
                List<String> opps = new ArrayList<>();
                m.getAsJsonArray("opponents").forEach(e -> opps.add(e.getAsString()));
                try { startSealed(m.get("block").getAsString(), opps, r); }
                catch (IllegalArgumentException e) { r.error(e.getMessage(), "setupFailed"); }
            }
            default -> throw new IllegalArgumentException("Not a message for SealedRunner: " + r.type);
        }
    }
}
