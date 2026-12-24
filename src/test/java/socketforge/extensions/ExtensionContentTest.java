package socketforge.extensions;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import socketforge.forge.AppDirs;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class ExtensionContentTest {
    @TempDir Path tmp;
    private Path forge, res;

    /** Forge's res, and a folder of links to it as AppDirs makes. */
    @BeforeEach
    void forgesFiles() throws IOException {
        forge = tmp.resolve("forge");
        write(forge.resolve("cardsfolder/f/fire_ice.txt"), "Name:Fire\nTypes:Instant\n\nALTERNATE\n\nName:Ice\nTypes:Instant\n");
        write(forge.resolve("cardsfolder/s/storm_crow.txt"), "Name:Storm Crow\n");
        write(forge.resolve("editions/Alpha.txt"), "[metadata]\nCode=LEA\n");
        res = Files.createDirectories(tmp.resolve("res"));
        for (String f : new String[] { "cardsfolder", "editions" }) AppDirs.link(res.resolve(f), forge.resolve(f));
    }

    private static void write(Path f, String text) throws IOException {
        Files.createDirectories(f.getParent());
        Files.writeString(f, text);
    }

    private void extension(String id, String card, String edition) throws IOException {
        Path d = tmp.resolve("extensions").resolve(id);
        write(d.resolve("cards/card.txt"), card);
        write(d.resolve("sets/" + id + ".txt"), edition);
        write(d.resolve("images/Test Bird.fullborder.jpg"), id);
        write(d.resolve(Manifest.FILE), ("{'id':'" + id + "','name':'Test','version':'1','protocol':1,'content':{'cards':'cards','editions':'sets','images':'images'}}").replace('\'', '"'));
    }

    private ExtensionContent content() throws IOException { return new ExtensionContent(Extensions.in(tmp.resolve("extensions"))); }

    private String refused() { return assertThrows(BadExtension.class, () -> content().addTo(res)).getMessage(); }

    @Test
    void addsCardsAndSetsBesideForges() throws Exception {
        extension("birds", "Name:Test Bird\n", "[metadata]\nCode=BRD\n");
        content().addTo(res);
        assertEquals("Name:Test Bird\n", Files.readString(res.resolve("cardsfolder/extension-birds/card.txt")));
        assertTrue(Files.exists(res.resolve("cardsfolder/s/storm_crow.txt")));
        assertTrue(Files.exists(res.resolve("editions/birds.txt")));
        assertTrue(Files.exists(res.resolve("editions/Alpha.txt")));
        try (var l = Files.list(forge.resolve("cardsfolder"))) { assertEquals(2, l.count(), "Forge's own folder is as it was"); }
        try (var l = Files.list(forge.resolve("editions"))) { assertEquals(1, l.count()); }
    }

    @Test
    void withoutContentTheLinksStay() throws Exception {
        content().addTo(res);
        assertEquals(forge.resolve("cardsfolder").toRealPath(), res.resolve("cardsfolder").toRealPath());
    }

    @Test
    void refusesACardForgeHas() throws Exception {
        extension("birds", "Name:storm crow\n", "Code=BRD\n");
        assertTrue(refused().startsWith("Forge has a card named Storm Crow already"), refused());
        assertTrue(refused().contains("storm_crow.txt") && refused().contains("card.txt"), refused());
        extension("birds", "Name:Ice\n", "Code=BRD\n");
        assertTrue(refused().contains("fire_ice.txt"), refused());
    }

    @Test
    void refusesACardInForgesZip() throws Exception {
        try (ZipOutputStream z = new ZipOutputStream(Files.newOutputStream(forge.resolve("cardsfolder/cardsfolder.zip")))) {
            z.putNextEntry(new ZipEntry("t/test_bird.txt"));
            z.write("Name:Test Bird\n".getBytes());
        }
        extension("birds", "Name:Test Bird\n", "Code=BRD\n");
        assertTrue(refused().contains("t/test_bird.txt"), refused());
        extension("birds", "Name:Other Bird\n", "Code=BRD\n");
        content().addTo(res);
        assertTrue(Files.isRegularFile(res.resolve("cardsfolder/cardsfolder.zip")), "Forge's zip and the extension's card are there");
        assertTrue(Files.exists(res.resolve("cardsfolder/extension-birds/card.txt")));
    }

    @Test
    void refusesTheSameCardOrSetTwice() throws Exception {
        extension("a", "Name:Test Bird\n", "Code=AAA\n");
        extension("b", "Name:Test Bird\n", "Code=BBB\n");
        assertTrue(refused().startsWith("Two extensions' files have a card named Test Bird"), refused());
        extension("b", "Name:Other Bird\n", "Code=LEA\n");
        assertTrue(refused().startsWith("Two sets have the code LEA"), refused());
    }

    @Test
    void findsPicturesByFileNameOnly() throws Exception {
        extension("birds", "Name:Test Bird\n", "Code=BRD\n");
        ExtensionContent c = content();
        assertEquals("birds", Files.readString(c.image("Test Bird.fullborder.jpg")));
        assertNull(c.image("Storm Crow.fullborder.jpg"));
        assertNull(c.image("../extension.json"));
        assertNull(c.image("bad|name?.jpg"));
    }

    @Test
    void aCardCanHaveARealCardsArt() throws Exception {
        extension("birds", "Name:Test Bird\nTypes:Effect\nSVar:ArtOf:Storm Crow|ALL\n", "Code=BRD\n");
        extension("fish", "Name:Test Fish\n", "Code=FSH\n");
        assertEquals(java.util.Map.of("Test Bird", "Storm Crow|ALL"), BorrowedArt.read(Extensions.in(tmp.resolve("extensions"))));
    }

    @Test
    void namesFilesAsForgeDoes() {
        assertEquals("lim_duls_vault", ExtensionContent.fileName("Lim-Dûl's Vault"));
        assertEquals("borrowing_100000_arrows", ExtensionContent.fileName("Borrowing 100,000 Arrows"));
    }
}
