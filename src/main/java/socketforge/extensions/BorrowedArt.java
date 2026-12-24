package socketforge.extensions;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * The extensions' cards that are shown with a real card's art, so that no extension has to come with
 * pictures. A card says whose in its script, as "Name" or "Name|SET":
 *
 * <pre>SVar:ArtOf:Storm Crow|ALL</pre>
 *
 * Forge keeps an SVar that it doesn't know and does nothing with it. Set once, as the server starts,
 * like Forge's own card data. No Forge objects.
 */
public final class BorrowedArt {
    private static final String LINE = "SVar:ArtOf:";

    private BorrowedArt() { }

    private static volatile Map<String, String> byCard = Map.of();

    public static void use(Extensions extensions) throws IOException { byCard = read(extensions); }

    /** Whose art a card has, or null when it has its own pictures or none. */
    public static String of(String card) { return card == null ? null : byCard.get(card); }

    /** Every card with another's art, and whose. */
    public static Map<String, String> all() { return byCard; }

    static Map<String, String> read(Extensions extensions) throws IOException {
        Map<String, String> out = new HashMap<>();
        for (Manifest m : extensions.all()) {
            Path cards = m.content("cards");
            if (cards == null) continue;
            for (Path f : ExtensionContent.textFiles(cards)) {
                String script = Files.readString(f);
                String art = script.lines().filter(l -> l.startsWith(LINE)).map(l -> l.substring(LINE.length()).trim()).findFirst().orElse("");
                if (!art.isEmpty()) for (String name : ExtensionContent.names(script)) out.put(name, art);
            }
        }
        return Map.copyOf(out);
    }
}
