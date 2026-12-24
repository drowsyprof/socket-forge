package socketforge.config;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigTest {
    private static JsonObject json(String s) { return JsonParser.parseString(s.replace('\'', '"')).getAsJsonObject(); }

    private static Config with(String s) { return Config.DEFAULT.with(json(s)); }

    @Test void aNetworkServerSaysWhoMayConnect() {
        assertThrows(IllegalArgumentException.class, () -> with("{'listen':'network'}"));
        assertThrows(IllegalArgumentException.class, () -> with("{'listen':'network','access':'password'}"));
        assertThrows(IllegalArgumentException.class, () -> with("{'listen':'network','access':'password','password':'  '}"));
        assertEquals(Config.Access.OPEN, with("{'listen':'network','access':'open'}").access());
        assertEquals("a", with("{'listen':'network','access':'password','password':'a'}").password());
    }

    @Test void aMistakeIsSaidAndNotIgnored() {
        for (String s : List.of("{'pasword':'a'}", "{'port':0}", "{'port':'7171'}", "{'port':1.5}", "{'listen':'everyone'}", "{'limits':{'conections':3}}",
            "{'limits':3}", "{'savedGames':-1}", "{'savedGames':10001}", "{'limits':{'games':0}}", "{'playersCanCreateLobbies':1}", "{'origins':['play.example.com']}", "{'origins':'https://a.example'}", "{'shareSavedDecks':'yes'}"))
            assertThrows(IllegalArgumentException.class, () -> with(s), s);
    }

    @Test void theSettingsAreKeptAsTheyWereWritten() {
        Config c = with("{'port':8000,'origins':['https://Play.Example.com/'],'frontend':'D:/web','savedGames':0,'limits':{'connections':5}}");
        assertEquals(new Config.Limits(5, 10, 6, 12), c.limits());
        assertEquals(0, c.savedGames());
        assertEquals(List.of("https://play.example.com"), c.origins());
        assertEquals(c, Config.DEFAULT.with(c.toJson()));
    }

    @Test void changesAreSavedAndAWrongOneChangesNothing(@TempDir Path folder) throws IOException {
        Settings s = Settings.in(folder);
        assertTrue(Files.exists(folder.resolve(Settings.FILE)), "there is a file to edit");
        s.change(json("{'port':8000,'shareSavedDecks':true}"));
        assertEquals(List.of("port"), s.waitForRestart());
        assertThrows(IllegalArgumentException.class, () -> s.change(json("{'shareSavedDecks':false,'port':-1}")));
        assertTrue(s.now().shareSavedDecks());
        assertEquals(s.now(), Settings.in(folder).now());
    }

    /** Turning the network on needs a restart, so until then nobody else can reach the server and no password is asked. */
    @Test void aNetworkChosenLaterCountsFromTheNextStart(@TempDir Path folder) throws IOException {
        Settings s = Settings.in(folder);
        s.change(json("{'listen':'network','access':'password','password':'a'}"));
        assertFalse(s.onNetwork() || s.needsSecret());
        Settings next = Settings.in(folder);
        assertTrue(next.onNetwork() && next.needsSecret());
    }

    @Test void aBrokenFileStopsTheServer(@TempDir Path folder) throws IOException {
        Files.writeString(folder.resolve(Settings.FILE), "{\"port\": }");
        assertThrows(IOException.class, () -> Settings.in(folder));
        Files.writeString(folder.resolve(Settings.FILE), "{\"listen\": \"network\"}");
        assertTrue(assertThrows(IOException.class, () -> Settings.in(folder)).getMessage().contains("access"));
    }

    @Test void theAdminKeyIsMadeOnceAndIsLong(@TempDir Path folder, @TempDir Path other) throws IOException {
        String key = AdminKey.in(folder);
        assertTrue(key.length() >= 32);
        assertEquals(key, AdminKey.in(folder));
        assertNotEquals(key, AdminKey.in(other));
    }

    @Test void aJoinCodeHasNoLettersThatLookAlike() {
        for (int i = 0; i < 200; i++) {
            String code = Secrets.joinCode(), plain = Secrets.plainCode(code);
            assertEquals(16, plain.length(), code);
            assertTrue(plain.matches("[0-9A-HJKMNP-TV-Z]+"), code);
        }
    }
}
