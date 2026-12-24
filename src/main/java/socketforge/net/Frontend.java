package socketforge.net;

import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.http.HttpResponseStatus;
import socketforge.config.Settings;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;

/**
 * Serves the web files in the folder the `frontend` setting names, so opening the server's address
 * opens a frontend. They need no password: they are what asks for it.
 */
final class Frontend {
    private static final Map<String, String> TYPES = Map.ofEntries(
        Map.entry("html", "text/html; charset=utf-8"), Map.entry("js", "text/javascript; charset=utf-8"), Map.entry("mjs", "text/javascript; charset=utf-8"),
        Map.entry("css", "text/css; charset=utf-8"), Map.entry("json", "application/json; charset=utf-8"), Map.entry("webmanifest", "application/manifest+json"),
        Map.entry("svg", "image/svg+xml"), Map.entry("png", "image/png"), Map.entry("jpg", "image/jpeg"), Map.entry("webp", "image/webp"),
        Map.entry("ico", "image/x-icon"), Map.entry("woff2", "font/woff2"), Map.entry("mp3", "audio/mpeg"), Map.entry("wasm", "application/wasm"));

    private final Settings settings;

    Frontend(Settings settings) { this.settings = settings; }

    void serve(ChannelHandlerContext ctx, String path) {
        Path f = file(settings.frontend(), path);
        if (f == null) { HttpServer.notFound(ctx); return; }
        String name = f.getFileName().toString();
        String type = TYPES.getOrDefault(name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT), "application/octet-stream");
        // The browser asks each time whether the file changed, so an updated frontend shows at once.
        try { HttpServer.respond(ctx, HttpResponseStatus.OK, type, Files.readAllBytes(f), "no-cache"); }
        catch (IOException e) { HttpServer.notFound(ctx); }
    }

    /** The file a path names in the folder, or null. Never one outside it, by `..` or by a link. */
    static Path file(String folder, String path) {
        if (folder == null) return null;
        try {
            Path root = Path.of(folder).toRealPath();
            Path f = root.resolve(path.substring(1));
            if (Files.isDirectory(f)) f = f.resolve("index.html");
            f = f.toRealPath();
            return f.startsWith(root) && Files.isRegularFile(f) ? f : null;
        } catch (IOException | InvalidPathException e) { return null; }
    }
}
