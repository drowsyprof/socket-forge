package socketforge.extensions;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import socketforge.protocol.Messages;
import socketforge.protocol.Schema;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * An extension's `extension.json`: what it adds, and what its program does. Its fields are in
 * protocol/extensions.json (`extensionManifest`). No Forge objects.
 *
 * @param folder the extension's folder
 * @param run the program to start and its arguments, or an empty list
 */
public record Manifest(Path folder, String id, String name, String version, List<String> run, Set<String> uses, List<ExtensionMode> modes, JsonObject json) {
    public static final String FILE = "extension.json";

    /** What an extension's program can do here. A manifest's `uses` may name only these. */
    public static final Set<String> ABILITIES = Set.of("setOptions", "checkDeck", "checkLobby", "prepareGame", "beforeFirstTurn",
        "watchGame", "changeGame", "endGame", "playSeat", "notes", "questions", "status", "chat", "series", "keepData");

    private static final Pattern ID = Pattern.compile("[a-z][a-z0-9-]*");

    static void checkId(String id, String where) throws BadExtension {
        if (!ID.matcher(id).matches()) throw new BadExtension(where + ": the id \"" + id + "\" must be lowercase letters, digits and dashes, starting with a letter.");
    }

    static Manifest read(Path folder) throws IOException {
        Path file = folder.resolve(FILE);
        JsonElement read;
        try { read = JsonParser.parseString(Files.readString(file)); }
        catch (JsonParseException e) { throw new BadExtension(file + " isn't JSON: " + e.getMessage()); }
        Schema.Problem p = Schema.get().type("extensions", "extensionManifest", read);
        if (p != null) throw new BadExtension(file + ": " + (p.field().isEmpty() ? "it " + p.what() + "." : p));
        JsonObject m = read.getAsJsonObject();
        checkId(m.get("id").getAsString(), file.toString());
        if (m.get("protocol").getAsInt() != Messages.PROTOCOL)
            throw new BadExtension(file + ": it is for version " + m.get("protocol") + " of the protocol, and this server speaks version " + Messages.PROTOCOL + ".");
        Set<String> uses = new TreeSet<>();
        if (m.has("uses")) for (JsonElement e : m.getAsJsonArray("uses")) uses.add(e.getAsString());
        for (String u : uses) if (!ABILITIES.contains(u)) throw new BadExtension(file + ": this server has no ability \"" + u + "\". The extension may need a newer Socket Forge.");
        if (!uses.isEmpty() && !m.has("run")) throw new BadExtension(file + ": only a program can use abilities, and there is no `run`.");
        List<String> run = new ArrayList<>();
        if (m.has("run")) for (JsonElement e : m.getAsJsonArray("run")) run.add(e.getAsString());
        List<ExtensionMode> modes = new ArrayList<>();
        if (m.has("modes")) for (JsonElement e : m.getAsJsonArray("modes")) modes.add(ExtensionMode.from(whole(e.getAsJsonObject(), modes, file), file.toString()));
        Manifest out = new Manifest(folder, m.get("id").getAsString(), m.get("name").getAsString(), m.get("version").getAsString(),
            List.copyOf(run), uses, List.copyOf(modes), m);
        for (String kind : List.of("cards", "editions", "images", "decks", "banLists")) out.content(kind);
        return out;
    }

    /** A mode's fields, with those of the mode it is `like` where it has none of its own. */
    private static JsonObject whole(JsonObject mode, List<ExtensionMode> before, Path file) throws BadExtension {
        if (mode.has("like")) {
            String like = mode.get("like").getAsString();
            ExtensionMode other = before.stream().filter(m -> m.id().equals(like)).findFirst()
                .orElseThrow(() -> new BadExtension(file + ": the mode " + mode.get("id") + " is like " + like + ", which isn't a mode above it."));
            JsonObject out = other.json().deepCopy();
            for (var f : mode.entrySet()) if (!f.getKey().equals("like")) out.add(f.getKey(), f.getValue());
            return out;
        }
        if (!mode.has("base")) throw new BadExtension(file + ": the mode " + mode.get("id") + " has no `base`.");
        return mode;
    }

    /** The codes of its sets whose cards aren't for decks (RulesSets). */
    public Set<String> rulesSets() {
        Set<String> out = new TreeSet<>();
        JsonObject c = json.getAsJsonObject("content");
        if (c != null && c.has("rulesSets")) for (JsonElement e : c.getAsJsonArray("rulesSets")) out.add(e.getAsString());
        return out;
    }

    /** The folder with one kind of content (`cards`, `editions`, `images`, `decks` or `banLists`), or null without it. */
    public Path content(String kind) throws BadExtension {
        JsonObject c = json.getAsJsonObject("content");
        if (c == null || !c.has(kind)) return null;
        Path root = folder.toAbsolutePath().normalize(), dir = root.resolve(c.get(kind).getAsString()).normalize();
        if (!dir.startsWith(root) || dir.equals(root)) throw new BadExtension(folder.resolve(FILE) + ": `content." + kind + "` must be a folder inside the extension's.");
        if (!Files.isDirectory(dir)) throw new BadExtension(folder.resolve(FILE) + ": there is no folder " + dir + ".");
        return dir;
    }
}
