package socketforge.net;

import socketforge.config.Settings;

import java.net.URI;
import java.util.Locale;

/**
 * Which requests the server answers. A browser lets any website open a WebSocket to a server on
 * this computer or its network, so a request a browser says comes from a page (its Origin) must
 * come from a page of this server, of this computer, or of a website in the `origins` setting.
 * While the server is only for this computer, a request must also be addressed to this computer
 * (its Host): that stops a website whose own name was pointed here. Programs send no Origin, and
 * need the server's secrets like anyone else (Door).
 */
final class AllowedRequests {
    private final Settings settings;

    AllowedRequests(Settings settings) { this.settings = settings; }

    /** Whether to answer a request with these headers. Null is a header it doesn't have. */
    boolean allows(String host, String origin) {
        if (!settings.onNetwork() && host != null && !isLocal("http://" + host)) return false;
        if (origin == null || isLocal(origin)) return true;
        String o = origin.toLowerCase(Locale.ROOT);
        return settings.now().origins().contains(o) || host != null && o.replaceFirst("^https?://", "").equals(host.toLowerCase(Locale.ROOT));
    }

    private static boolean isLocal(String url) {
        try {
            String h = URI.create(url).getHost();
            if (h == null) return false;
            h = h.toLowerCase(Locale.ROOT);
            return h.equals("localhost") || h.endsWith(".localhost") || h.equals("127.0.0.1") || h.equals("[::1]");
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
