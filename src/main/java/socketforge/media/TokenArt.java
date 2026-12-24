package socketforge.media;

import java.util.HashMap;
import java.util.Map;
import java.util.function.BinaryOperator;

/**
 * The printings that a deck's owner chose for its tokens, from the deck's tags:
 * {@code token:<script>=<set>|<number>}. Forge plays all tokens of a kind in one printing, so only the
 * pictures that clients are sent change. No Forge objects.
 */
public final class TokenArt {
    private TokenArt() { }

    private static final String TAG = "token:";

    /**
     * The chosen pictures' keys, by token script. Tags that name no printing are passed over: a deck
     * may have been made with another Forge.
     *
     * @param printing the picture's key for a script and a {@code <set>|<number>}, or null when there is none
     */
    static Map<String, String> chosen(Iterable<String> tags, BinaryOperator<String> printing) {
        Map<String, String> out = new HashMap<>();
        for (String tag : tags) {
            int eq = tag.indexOf('=');
            if (!tag.startsWith(TAG) || eq < 0) continue;
            String script = tag.substring(TAG.length(), eq), key = printing.apply(script, tag.substring(eq + 1));
            if (key != null) out.put(script, key);
        }
        return out;
    }

    /** The pictures a deck's tags choose. */
    public static Map<String, String> of(forge.deck.Deck d) { return chosen(d.getTags(), TokenImages::printing); }

    /**
     * The picture to show in place of another.
     *
     * @param key    a picture's key: `t:script|SET|number` for a token, `c:name|SET|art` for a card
     * @param chosen the pictures its owner's deck chose, by script
     */
    public static String instead(String key, Map<String, String> chosen) {
        if (chosen.isEmpty() || !key.startsWith("t:")) return key;
        int bar = key.indexOf('|');
        return chosen.getOrDefault(key.substring(2, bar < 0 ? key.length() : bar), key);
    }
}
