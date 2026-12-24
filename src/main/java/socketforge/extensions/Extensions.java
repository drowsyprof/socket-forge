package socketforge.extensions;

import com.google.gson.JsonElement;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/** The extensions in the server's `extensions` folder, read once as it starts. No Forge objects. */
public final class Extensions {
    /** Forge's own modes that aren't deck formats, whose names an extension's mode can't have. */
    private static final List<String> FORGES = List.of("constructed", "commander", "draft", "commanderdraft");
    public static final Extensions NONE = new Extensions(List.of());

    private final List<Manifest> all;
    private final Map<String, ExtensionMode> modes = new TreeMap<>();
    /** What a program can do in a tournament, where many games are played at once. */
    private static final Set<String> IN_TOURNAMENTS = new TreeSet<>(Set.of("setOptions", "checkDeck", "prepareGame"));

    private final Map<String, Manifest> owners = new TreeMap<>();
    private final Map<String, BanList> banLists = new TreeMap<>();

    private Extensions(List<Manifest> all) { this.all = List.copyOf(all); }

    /** The data folder's `extensions`, and the folders in SOCKET_FORGE_EXTENSIONS, for an app that comes with some of its own. */
    public static Extensions forProcess(Path dataFolder) throws IOException {
        List<Path> folders = new ArrayList<>();
        folders.add(dataFolder.resolve("extensions"));
        String more = System.getenv("SOCKET_FORGE_EXTENSIONS");
        if (more != null) for (String f : more.split(java.io.File.pathSeparator)) if (!f.isBlank()) folders.add(Path.of(f.trim()));
        return in(folders.toArray(Path[]::new));
    }

    /** Reads each folder with an `extension.json` in these folders, by name. One that isn't there has none. */
    public static Extensions in(Path... folders) throws IOException {
        List<Path> dirs = new ArrayList<>();
        for (Path folder : folders) {
            if (!Files.isDirectory(folder)) continue;
            try (var l = Files.list(folder)) { l.filter(d -> Files.isRegularFile(d.resolve(Manifest.FILE))).sorted().forEach(dirs::add); }
        }
        List<Manifest> read = new ArrayList<>();
        for (Path d : dirs) {
            Manifest m = Manifest.read(d);
            for (Manifest o : read) if (o.id().equals(m.id())) throw new BadExtension("Two extensions have the id " + m.id() + ": " + o.folder() + " and " + m.folder() + ".");
            read.add(m);
        }
        Extensions out = new Extensions(read);
        for (Manifest m : read) for (BanList b : BanList.of(m)) out.banLists.put(b.id(), b);
        for (Manifest m : read) for (ExtensionMode mode : m.modes()) {
            if (FORGES.contains(mode.id())) throw new BadExtension(m.folder().resolve(Manifest.FILE) + ": Forge has a mode " + mode.id() + " already.");
            Manifest other = out.owners.put(mode.id(), m);
            if (other != null) throw new BadExtension("Two modes have the id " + mode.id() + ": in " + other.folder() + " and " + m.folder() + ".");
            for (ModeOption o : mode.options())
                if (o.isBanList() && out.unknown(o.byDefault())) throw new BadExtension(m.folder().resolve(Manifest.FILE) + ": the default of the option " + o.id() + " isn't a ban list that is installed.");
            if (mode.tournaments() && !IN_TOURNAMENTS.containsAll(m.uses())) throw new BadExtension(m.folder().resolve(Manifest.FILE) + ": the mode " + mode.id()
                + " can't be for tournaments, where a program has only " + String.join(", ", IN_TOURNAMENTS) + ".");
            out.modes.put(mode.id(), mode);
        }
        return out;
    }

    public List<Manifest> all() { return all; }

    public Collection<BanList> banLists() { return banLists.values(); }

    /** A ban list by its id, or null. An option without one is empty. */
    public BanList banList(String id) { return banLists.get(id); }

    /** Whether a `banList` option's value names a list that isn't there. */
    public boolean unknown(JsonElement banList) { return !banList.getAsString().isEmpty() && banList(banList.getAsString()) == null; }

    /** An extension's mode, or null for one of Forge's. */
    public ExtensionMode mode(String id) { return id == null ? null : modes.get(id); }

    /** The extension a mode is from, or null for one of Forge's. */
    public Manifest owner(String mode) { return mode == null ? null : owners.get(mode); }
}
