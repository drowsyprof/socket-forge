package socketforge.extensions;

import socketforge.forge.AppDirs;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Adds the extensions' cards and sets to the res folder Forge is about to start with (AppDirs), and
 * finds their pictures. Forge's own files are never changed. No Forge objects.
 *
 * <p>Depends on how Forge reads its files: CardStorageReader reads `cardsfolder` with its subfolders
 * and a `cardsfolder.zip` in it, and keeps only one of two cards with the same name without a word,
 * so names are compared here first. Its sets are the files right in `editions`.
 */
public final class ExtensionContent implements AppDirs.Additions {
    /** The folder of an extension's cards in `cardsfolder` starts with this, so it is never one of Forge's. */
    private static final String FOLDER = "extension-";

    private final Extensions extensions;

    public ExtensionContent(Extensions extensions) { this.extensions = extensions; }

    /** @param res the folder of links to Forge's res */
    @Override public void addTo(Path res) throws IOException {
        Map<Manifest, Path> cards = folders("cards"), editions = folders("editions");
        // Everything is checked before anything is added.
        if (!cards.isEmpty()) checkCards(res.resolve("cardsfolder"), cards);
        List<Path> added = editions.isEmpty() ? List.of() : checkEditions(res.resolve("editions"), editions);
        if (!cards.isEmpty()) {
            Path folder = opened(res.resolve("cardsfolder"));
            for (var e : cards.entrySet()) AppDirs.link(folder.resolve(FOLDER + e.getKey().id()), e.getValue());
        }
        if (!added.isEmpty()) {
            Path folder = opened(res.resolve("editions"));
            for (Path f : added) AppDirs.link(folder.resolve(f.getFileName().toString()), f);
        }
    }

    @Override public boolean any() throws IOException { return !folders("cards").isEmpty() || !folders("editions").isEmpty(); }

    private Map<Manifest, Path> folders(String kind) throws BadExtension {
        Map<Manifest, Path> out = new java.util.LinkedHashMap<>();
        for (Manifest m : extensions.all()) {
            Path p = m.content(kind);
            if (p != null) out.put(m, p);
        }
        return out;
    }

    /** Puts a folder of links to a linked folder's files in its place, so files can be added beside them. */
    private static Path opened(Path linked) throws IOException {
        Path real = linked.toRealPath();
        Files.delete(linked);
        Files.createDirectory(linked);
        try (var children = Files.list(real)) {
            for (Path c : (Iterable<Path>) children::iterator) AppDirs.link(linked.resolve(c.getFileName().toString()), c);
        }
        return linked;
    }

    // ---------- Cards ----------

    /** Refuses a card with the name of one of Forge's, or of another extension's. */
    private static void checkCards(Path forges, Map<Manifest, Path> cards) throws IOException {
        Map<String, Path> added = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (Path folder : cards.values()) for (Path f : textFiles(folder)) {
            List<String> names = names(Files.readString(f));
            if (names.isEmpty()) throw new BadExtension(f + " has no `Name:`, so it isn't a card.");
            for (String n : names) {
                Path other = added.put(n, f);
                if (other != null && !other.equals(f)) throw new BadExtension("Two extensions' files have a card named " + n + ": " + other + " and " + f + ".");
            }
        }
        Map<String, Path> byFile = new HashMap<>();
        added.forEach((name, f) -> byFile.put(fileName(name), f));
        // Forge names a card's file after its faces, so only the files with one of our names in theirs are read.
        for (Path f : textFiles(forges)) if (mayHave(f.getFileName().toString(), byFile)) compare(added, Files.readString(f), f.toString());
        Path zip = forges.resolve("cardsfolder.zip");
        if (!Files.isRegularFile(zip)) return;
        try (ZipFile z = new ZipFile(zip.toFile())) {
            for (ZipEntry e : (Iterable<ZipEntry>) z.stream().map(ZipEntry.class::cast)::iterator) {
                String name = e.getName().substring(e.getName().lastIndexOf('/') + 1);
                if (!name.endsWith(".txt") || !mayHave(name, byFile)) continue;
                try (InputStream in = z.getInputStream(e)) { compare(added, new String(in.readAllBytes(), StandardCharsets.UTF_8), zip + " (" + e.getName() + ")"); }
            }
        }
    }

    private static void compare(Map<String, Path> added, String script, String file) throws BadExtension {
        for (String n : names(script)) if (added.containsKey(n)) throw new BadExtension("Forge has a card named " + n + " already: " + file + ". The extension's is " + added.get(n) + ".");
    }

    private static boolean mayHave(String file, Map<String, Path> ours) {
        String name = "_" + file.replaceFirst("\\.txt$", "") + "_";
        // Each run of whole words in the file's name, longest first: "fire_ice" has fire, ice and fire_ice.
        for (int from = 0; from < name.length() - 1; from = name.indexOf('_', from + 1))
            for (int to = name.length() - 1; to > from; to = name.lastIndexOf('_', to - 1))
                if (ours.containsKey(name.substring(from + 1, to))) return true;
        return false;
    }

    /** The names of a card's faces, from its script. */
    static List<String> names(String script) {
        return script.lines().filter(l -> l.startsWith("Name:")).map(l -> l.substring(5).trim()).filter(n -> !n.isEmpty()).toList();
    }

    /** A card's name as Forge's card files have it. */
    static String fileName(String card) {
        return Normalizer.normalize(card, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT)
            .replace("'", "").replaceAll("(?<=[0-9]),(?=[0-9])", "").replaceAll("[^a-z0-9]+", "_").replaceAll("^_|_$", "");
    }

    static List<Path> textFiles(Path folder) throws IOException {
        List<Path> out = new ArrayList<>();
        // The folder can be a link itself, and so can those in it.
        try (var walk = Files.walk(folder.toRealPath(), java.nio.file.FileVisitOption.FOLLOW_LINKS)) {
            walk.filter(f -> f.toString().endsWith(".txt") && Files.isRegularFile(f)).sorted().forEach(out::add);
        }
        return out;
    }

    // ---------- Sets ----------

    /** The extensions' sets, none with the file name or code of one of Forge's or of another's. */
    private static List<Path> checkEditions(Path forges, Map<Manifest, Path> editions) throws IOException {
        Map<String, Path> files = new TreeMap<>(String.CASE_INSENSITIVE_ORDER), codes = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        List<Path> added = new ArrayList<>();
        for (Path folder : editions.values()) for (Path f : textFiles(folder)) added.add(f);
        List<Path> all = new ArrayList<>(textFiles(forges));
        all.addAll(added);
        for (Path f : all) {
            boolean ours = added.contains(f);
            Path same = files.put(f.getFileName().toString(), f);
            if (same != null && ours) throw new BadExtension("Two sets have the file name " + f.getFileName() + ": " + same + " and " + f + ".");
            String code = code(f);
            if (code == null) {
                if (ours) throw new BadExtension(f + " has no `Code=`, so it isn't a set.");
                continue;
            }
            same = codes.put(code, f);
            if (same != null && ours) throw new BadExtension("Two sets have the code " + code + ": " + same + " and " + f + ".");
        }
        return added;
    }

    private static String code(Path edition) throws IOException {
        try (var lines = Files.lines(edition)) {
            return lines.map(String::trim).filter(l -> l.startsWith("Code=")).map(l -> l.substring(5).trim()).findFirst().orElse(null);
        }
    }

    // ---------- Pictures ----------

    /** An extension's picture with this file name, such as `Storm Crow.fullborder.jpg`, or null. */
    public Path image(String file) {
        for (Manifest m : extensions.all()) {
            try {
                Path folder = m.content("images");
                if (folder == null) continue;
                Path f = folder.resolve(file).normalize();
                if (folder.equals(f.getParent()) && Files.isRegularFile(f)) return f;
            } catch (BadExtension | java.nio.file.InvalidPathException e) { /* the folder has gone since the start, or no file can have that name */ }
        }
        return null;
    }
}
