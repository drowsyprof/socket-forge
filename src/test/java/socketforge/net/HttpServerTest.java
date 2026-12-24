package socketforge.net;

import com.google.gson.JsonParser;
import io.netty.channel.Channel;
import io.netty.handler.codec.http.HttpResponseStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import socketforge.config.Config;
import socketforge.config.Settings;

import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The server's routes and files (their dispatch was once removed by mistake, and only a live test caught it). */
class HttpServerTest {
    private static final HttpServer.Socket NOBODY = new HttpServer.Socket() {
        @Override public void received(Channel ch, String text) { }
        @Override public void closed(Channel ch) { }
        @Override public boolean knows(Channel ch) { return false; }
    };

    private final HttpClient client = HttpClient.newHttpClient();
    private int port;
    private FilesToken files;

    /** Starts a server with these settings that answers /hello with "hi". */
    private void start(String config) throws Exception {
        try (ServerSocket s = new ServerSocket(0)) { port = s.getLocalPort(); }
        Settings settings = Settings.of(Config.DEFAULT.with(JsonParser.parseString(config.replace('\'', '"')).getAsJsonObject())
            .with(JsonParser.parseString("{\"port\":" + port + "}").getAsJsonObject()));
        files = new FilesToken(settings);
        HttpServer http = new HttpServer(settings, files, NOBODY);
        http.route("/hello", (ctx, req) -> HttpServer.respond(ctx, HttpResponseStatus.OK, "text/plain", "hi".getBytes(StandardCharsets.UTF_8), "no-store"));
        CountDownLatch listening = new CountDownLatch(1);
        Thread t = new Thread(() -> { try { http.serve(listening::countDown); } catch (InterruptedException ignored) { } }, "test-http");
        t.setDaemon(true);
        t.start();
        listening.await();
    }

    private HttpResponse<String> get(String path, String... headers) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path));
        if (headers.length > 0) b.headers(headers);
        return client.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void aRouteAnswersItsPathAndNoOtherWebsite() throws Exception {
        start("{'origins':['https://play.example.com']}");
        assertEquals("hi", get("/hello").body());
        assertEquals(404, get("/nowhere").statusCode());
        for (String path : new String[]{"/hello", "/ws"}) assertEquals(403, get(path, "Origin", "https://example.com").statusCode(), path);
        // The browser gives a page of an allowed website the answer only when the server names the website.
        assertEquals("https://play.example.com", get("/hello", "Origin", "https://play.example.com").headers().firstValue("Access-Control-Allow-Origin").orElse(null));
    }

    /**
     * The server closes the connection after a response, and says so, so a keep-alive client
     * doesn't send its next request on a closing socket (an app's proxy did).
     */
    @Test
    void aResponseSaysTheConnectionCloses() throws Exception {
        start("{}");
        try (Socket raw = new Socket("127.0.0.1", port)) {
            raw.getOutputStream().write("GET /hello HTTP/1.1\r\nHost: localhost\r\nConnection: keep-alive\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
            String head = new String(raw.getInputStream().readAllBytes(), StandardCharsets.US_ASCII).toLowerCase(Locale.ROOT);
            assertTrue(head.contains("connection: close"), head);
        }
    }

    @Test
    void aServerWithAPasswordNeedsTheTokenForItsRoutesAndNotForTheFrontend(@TempDir Path web) throws Exception {
        Files.writeString(web.resolve("index.html"), "the frontend");
        start("{'listen':'network','access':'password','password':'a','frontend':'" + web.toString().replace('\\', '/') + "'}");
        assertEquals(403, get("/hello").statusCode());
        assertEquals(403, get("/hello?token=a").statusCode());
        assertEquals("hi", get("/hello?token=" + files.value).body());
        assertEquals("the frontend", get("/").body());
    }

    @Test
    void theFrontendNeverLeavesItsFolder(@TempDir Path folder) throws Exception {
        Path web = Files.createDirectories(folder.resolve("web"));
        Files.writeString(folder.resolve("secret.txt"), "secret");
        Files.writeString(web.resolve("app.js"), "app");
        assertTrue(Frontend.file(web.toString(), "/app.js").endsWith("app.js"));
        for (String path : new String[]{"/../secret.txt", "/..\\secret.txt", "//" + folder.resolve("secret.txt"), "/" + folder.resolve("secret.txt"), "/missing.js", "/a\0b"})
            assertNull(Frontend.file(web.toString(), path), path);
        assertNull(Frontend.file(null, "/app.js"));
    }
}
