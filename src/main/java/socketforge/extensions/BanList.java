package socketforge.extensions;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * A ban list that an extension comes with: a text file named after the list, with a card on each line.
 * A mode of any extension can have the leader choose one (an option of the kind `banList`). No Forge objects.
 *
 * @param id   the extension's id and the list's name, as in `horde:HordeMagic.com`
 * @param from the extension's id
 */
public record BanList(String id, String name, String from, List<String> cards) {
    private static final String ENDING = ".txt";

    /** An extension's ban lists, by name. */
    static List<BanList> of(Manifest m) throws IOException {
        Path folder = m.content("banLists");
        List<BanList> out = new ArrayList<>();
        if (folder == null) return out;
        List<Path> files;
        try (var l = Files.list(folder)) { files = l.filter(f -> f.toString().endsWith(ENDING)).sorted().toList(); }
        for (Path f : files) {
            String file = f.getFileName().toString(), name = file.substring(0, file.length() - ENDING.length());
            out.add(new BanList(m.id() + ":" + name, name, m.id(), read(Files.readString(f))));
        }
        return out;
    }

    /** The cards of a list. Blank lines and lines that start with # are left out. */
    static List<String> read(String text) {
        Set<String> cards = new LinkedHashSet<>(text.lines().map(String::trim).filter(l -> !l.isEmpty() && !l.startsWith("#")).toList());
        return List.copyOf(cards);
    }

    /** The banned cards among these names, in the list's order. */
    public List<String> among(Iterable<String> names) {
        Set<String> have = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        names.forEach(have::add);
        return cards.stream().filter(have::contains).collect(Collectors.toList());
    }
}
