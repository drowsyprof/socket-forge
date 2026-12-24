package socketforge.extensions;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ExtensionsTest {
    @TempDir Path tmp;

    /** Writes an extension with the fields every one needs, and these. */
    private void extension(String folder, String id, String more) throws IOException {
        Path d = Files.createDirectories(tmp.resolve(folder));
        Files.writeString(d.resolve(Manifest.FILE), "{'id':'%s','name':'Test','version':'1.0.0','protocol':1%s}".formatted(id, more).replace('\'', '"'));
    }

    private String refused() {
        return assertThrows(BadExtension.class, () -> Extensions.in(tmp)).getMessage();
    }

    @Test
    void noFolderIsNoExtensions() throws Exception {
        assertTrue(Extensions.in(tmp.resolve("missing")).all().isEmpty());
        Files.createDirectories(tmp.resolve("not-one"));
        assertTrue(Extensions.in(tmp).all().isEmpty());
    }

    @Test
    void rulesSetsAreNotForDecks() throws Exception {
        extension("birds", "birds", ",'content':{'rulesSets':['BRD']}");
        RulesSets.use(Extensions.in(tmp));
        assertTrue(RulesSets.has("BRD"));
        assertFalse(RulesSets.has("LEA"));
        RulesSets.use(Extensions.NONE);
        assertFalse(RulesSets.has("BRD"));
    }

    @Test
    void aModeCanBeLikeAnother() throws Exception {
        extension("o", "o", ",'modes':[{'id':'small','name':'Small','base':'constructed','players':{'min':1,'max':4}},{'id':'large','name':'Large','like':'small','base':'commander'}]");
        ExtensionMode m = Extensions.in(tmp).mode("large");
        assertEquals("Large commander 1 4", m.name() + " " + m.base() + " " + m.min() + " " + m.max());
        assertFalse(m.json().has("like"));
        extension("o", "o", ",'modes':[{'id':'large','name':'Large','like':'small'}]");
        assertTrue(refused().contains("isn't a mode above it"));
        extension("o", "o", ",'modes':[{'id':'large','name':'Large'}]");
        assertTrue(refused().contains("has no `base`"));
    }

    @Test
    void readsAModeWithFixedSeats() throws Exception {
        extension("duel", "duel", ",'modes':[{'id':'giant','name':'Giant','base':'constructed','seats':[{'for':'player'},{'for':'any','deck':'none','startingHand':0}]}]");
        Extensions all = Extensions.in(tmp);
        ExtensionMode m = all.mode("giant");
        assertEquals(2, m.min());
        assertEquals(2, m.max());
        assertTrue(m.forgeAi());
        assertEquals("duel", all.owner("giant").id());
        assertNull(all.mode("constructed"));
        assertNull(all.owner("constructed"));
    }

    @Test
    void optionsHaveTheirDefaultsUntilTheLeaderChooses() throws Exception {
        extension("o", "o", ",'modes':[{'id':'m','name':'M','base':'commander','options':[{'id':'size','label':'Size','kind':'number','min':1,'max':2,'default':1},"
            + "{'id':'fast','label':'Fast','kind':'yesNo','default':true},{'id':'deck','label':'Deck','kind':'choice','choices':[{'id':'a','label':'A'},{'id':'b','label':'B'}],'default':'a'}]}]");
        ExtensionMode m = Extensions.in(tmp).mode("m");
        assertEquals(json("{'size':1,'fast':true,'deck':'a'}"), m.options(null));
        assertEquals(json("{'size':2,'fast':true,'deck':'b'}"), m.options(json("{'size':2,'deck':'b'}")));
        assertEquals("Size is at most 2.", assertThrows(IllegalArgumentException.class, () -> m.options(json("{'size':3}"))).getMessage());
        assertEquals("Size is a whole number.", assertThrows(IllegalArgumentException.class, () -> m.options(json("{'size':1.5}"))).getMessage());
        assertThrows(IllegalArgumentException.class, () -> m.options(json("{'fast':'yes'}")));
        assertThrows(IllegalArgumentException.class, () -> m.options(json("{'deck':'c'}")));
        assertEquals("M has no option other.", assertThrows(IllegalArgumentException.class, () -> m.options(json("{'other':1}"))).getMessage());
    }

    @Test
    void anyModeCanUseAnyExtensionsBanList() throws Exception {
        String mode = ",'modes':[{'id':'m','name':'M','base':'commander','options':[{'id':'bans','label':'Bans','kind':'banList','default':'%s'}]}]";
        extension("lists", "lists", ",'content':{'banLists':'lists'}");
        Files.writeString(Files.createDirectories(tmp.resolve("lists/lists")).resolve("No fun.txt"), "# From a friend\nMoat\r\n\n Dread \nMoat\n");
        extension("game", "game", mode.formatted("lists:No fun"));
        Extensions all = Extensions.in(tmp);
        BanList list = all.banList("lists:No fun");
        assertEquals(List.of("Moat", "Dread"), list.cards());
        assertEquals("No fun", list.name());
        assertEquals(List.of("Moat"), list.among(List.of("Forest", "moat")));
        assertEquals(List.of("bans"), all.mode("m").banLists());
        extension("game", "game", mode.formatted("lists:Gone"));
        assertTrue(refused().contains("isn't a ban list"), refused());
    }

    @Test
    void saysWhichFileIsWrongAndHow() throws Exception {
        extension("a", "a", ",'modez':[]");
        assertTrue(refused().contains(Path.of("a", Manifest.FILE).toString()), refused());
        assertTrue(refused().contains("`modez`"), refused());
        extension("a", "A b", "");
        assertTrue(refused().contains("\"A b\""), refused());
        extension("a", "a", ",'run':['x'],'uses':['fly']");
        assertTrue(refused().contains("no ability \"fly\""), refused());
        extension("a", "a", ",'uses':['notes']");
        assertTrue(refused().contains("no `run`"), refused());
        extension("a", "a", ",'modes':[{'id':'m','name':'M','base':'commander','options':[{'id':'n','label':'N','kind':'number','max':2,'default':3}]}]");
        assertTrue(refused().contains("N is at most 2."), refused());
        Files.writeString(tmp.resolve("a").resolve(Manifest.FILE), "{");
        assertTrue(refused().contains("isn't JSON"), refused());
    }

    @Test
    void contentStaysInTheExtensionsFolder() throws Exception {
        Files.createDirectories(tmp.resolve("other"));
        extension("a", "a", ",'content':{'cards':'../other'}");
        assertTrue(refused().contains("inside the extension's"), refused());
        extension("a", "a", ",'content':{'cards':'cards'}");
        assertTrue(refused().contains("there is no folder"), refused());
        Path cards = Files.createDirectories(tmp.resolve("a/cards"));
        Manifest m = Extensions.in(tmp).all().get(0);
        assertEquals(cards.toAbsolutePath().normalize(), m.content("cards"));
        assertNull(m.content("decks"));
    }

    @Test
    void idsAreForOneExtensionAndOneMode() throws Exception {
        extension("a", "same", "");
        extension("b", "same", "");
        assertTrue(refused().startsWith("Two extensions have the id same"), refused());
        String mode = ",'modes':[{'id':'%s','name':'M','base':'commander'}]";
        extension("a", "a", mode.formatted("m"));
        extension("b", "b", mode.formatted("m"));
        assertTrue(refused().startsWith("Two modes have the id m"), refused());
        extension("b", "b", mode.formatted("commander"));
        assertTrue(refused().contains("Forge has a mode commander already"), refused());
    }

    private static JsonObject json(String s) { return JsonParser.parseString(s.replace('\'', '"')).getAsJsonObject(); }
}
