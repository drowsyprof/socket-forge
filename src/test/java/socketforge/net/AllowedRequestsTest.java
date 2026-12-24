package socketforge.net;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import socketforge.config.Config;
import socketforge.config.Settings;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AllowedRequestsTest {
    private static AllowedRequests with(String config) {
        return new AllowedRequests(Settings.of(Config.DEFAULT.with(JsonParser.parseString(config.replace('\'', '"')).getAsJsonObject())));
    }

    private final AllowedRequests local = with("{}");

    @Test
    void programsAndPagesOnThisComputerMayConnect() {
        assertTrue(local.allows("127.0.0.1:7171", null));
        assertTrue(local.allows(null, null));
        assertTrue(local.allows("localhost:7171", "http://localhost:5173"));
        assertTrue(local.allows("[::1]:7171", "http://127.0.0.1:7171"));
    }

    @Test
    void websitesMayNot() {
        assertFalse(local.allows("localhost:7171", "https://example.com"));
        assertFalse(local.allows("localhost:7171", "http://localhost.example.com"));
        assertFalse(local.allows("localhost:7171", "http://localhost@example.com"));
        assertFalse(local.allows("localhost:7171", "null"));
        assertFalse(local.allows("localhost:7171", ""));
        // A website whose own name was pointed at this computer (DNS rebinding).
        assertFalse(local.allows("example.com:7171", null));
    }

    @Test
    void theSettingsMayAllowAWebsite() {
        AllowedRequests more = with("{'origins':['https://play.example.com','https://other.example']}");
        assertTrue(more.allows("localhost:7171", "https://play.example.com"));
        assertFalse(more.allows("localhost:7171", "https://example.com"));
    }

    @Test
    void onANetworkTheServersOwnPagesMayConnectUnderAnyName() {
        AllowedRequests network = with("{'listen':'network','access':'open'}");
        assertTrue(network.allows("192.168.1.5:7171", null));
        assertTrue(network.allows("192.168.1.5:7171", "http://192.168.1.5:7171"));
        assertTrue(network.allows("games.example.com", "https://games.example.com"));
        assertFalse(network.allows("192.168.1.5:7171", "https://example.com"));
        assertFalse(network.allows("192.168.1.5:7171", "null"));
    }
}
