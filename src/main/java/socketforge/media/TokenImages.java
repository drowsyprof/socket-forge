package socketforge.media;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import forge.item.PaperCard;
import forge.item.PaperToken;
import socketforge.decks.DeckEditing;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Token printings and pictures, from Forge's token database (TokenDb): the tokens a deck makes and a
 * token's printings. Forge gives every token of a kind one printing per game (TokenInfo.getProtoType).
 */
public final class TokenImages {
    private TokenImages() { }

    private static forge.token.TokenDb tokens() { return forge.StaticData.instance().getAllTokens(); }

    /** The scripts of the tokens a deck's cards make (Forge's CardRules.getTokens). */
    static Set<String> scriptsOf(forge.deck.Deck d) {
        Set<String> out = new LinkedHashSet<>();
        for (var section : d) for (var e : section.getValue()) {
            PaperCard c = e.getKey();
            if (c.getRules() != null) out.addAll(c.getRules().getTokens());
        }
        out.removeIf(s -> tokens().getToken(s) == null);
        return out;
    }

    /** The image key of a token's default printing, or null. */
    static String imageKey(String script) {
        PaperToken t = tokens().getToken(script);
        return t == null ? null : t.getImageKey(0);
    }

    /** The image key of one printing, given as `<set>|<number>`, or null when Forge has no such printing. */
    static String printing(String script, String choice) {
        for (var e : printings(script)) {
            JsonObject p = e.getAsJsonObject();
            if (choice.equals(p.get("set").getAsString() + "|" + p.get("number").getAsString())) return p.get("img").getAsString();
        }
        return null;
    }

    /** A token's name for the deck editor ("Zombie"). */
    public static String name(String script) {
        PaperToken t = tokens().getToken(script);
        if (t == null) return script;
        String n = t.getName();
        return n.endsWith(" Token") ? n.substring(0, n.length() - " Token".length()) : n;
    }

    /**
     * Every token Forge has, by script: its name, type line, colors, power and toughness, text and the
     * picture of a printing (`tokens`). TokenDb lists only the tokens it has given out, so the scripts
     * come from the files' names, which it knows them by.
     */
    public static JsonArray all() {
        String[] files = new java.io.File(forge.localinstance.properties.ForgeConstants.TOKEN_DATA_DIR).list((folder, file) -> file.endsWith(".txt"));
        JsonArray out = new JsonArray();
        if (files == null) return out;
        java.util.Arrays.sort(files);
        for (String file : files) {
            String script = file.substring(0, file.length() - ".txt".length());
            PaperToken t = tokens().getToken(script);
            if (t == null) continue;
            forge.card.CardRules r = t.getRules();
            JsonObject o = new JsonObject();
            o.addProperty("script", script);
            o.addProperty("name", name(script));
            o.addProperty("type", r.getType().toString());
            o.addProperty("colors", DeckEditing.letters(r.getColor()));
            if (r.getType().isCreature() && r.getPower() != null) o.addProperty("pt", r.getPower() + "/" + r.getToughness());
            String text = r.getOracleText();
            if (text != null && !text.isBlank()) o.addProperty("text", text.replace("\\n", "\n"));
            o.addProperty("img", t.getImageKey(0));
            out.add(o);
        }
        return out;
    }

    /** Every printing of a token, newest set first: set, collector number, image key, set name and release date. */
    public static JsonArray printings(String script) {
        List<forge.card.CardEdition> eds = new ArrayList<>();
        for (forge.card.CardEdition e : forge.StaticData.instance().getEditions()) if (e.getTokens().containsKey(script)) eds.add(e);
        eds.sort(java.util.Comparator.comparing((forge.card.CardEdition e) -> e.getDate() == null ? new java.util.Date(0) : e.getDate()).reversed()
            .thenComparing(forge.card.CardEdition::getCode));
        JsonArray out = new JsonArray();
        for (forge.card.CardEdition e : eds) {
            int n = e.getTokens().get(script).size();
            Set<String> seen = new java.util.HashSet<>();
            for (int i = 1; i <= n; i++) {
                PaperToken t = tokens().getToken(script, e.getCode(), i);
                if (t == null || !seen.add(t.getCollectorNumber())) continue;
                JsonObject o = new JsonObject();
                o.addProperty("set", e.getCode());
                o.addProperty("number", t.getCollectorNumber());
                o.addProperty("img", t.getImageKey(0));
                o.addProperty("setName", e.getName());
                if (e.getDate() != null) o.addProperty("released", new java.text.SimpleDateFormat("yyyy-MM-dd").format(e.getDate()));
                out.add(o);
            }
        }
        return out;
    }

    /** A deck's tokens for the deck editor: each token's script, name and its default printing's picture. */
    public static JsonArray deckTokens(forge.deck.Deck d) {
        JsonArray out = new JsonArray();
        for (String script : scriptsOf(d)) {
            JsonObject o = new JsonObject();
            o.addProperty("script", script);
            o.addProperty("name", name(script));
            String img = imageKey(script);
            if (img != null) o.addProperty("img", img);
            out.add(o);
        }
        return out;
    }
}
