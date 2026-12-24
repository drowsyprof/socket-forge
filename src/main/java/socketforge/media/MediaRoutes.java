package socketforge.media;

import forge.localinstance.properties.ForgeConstants;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.http.FullHttpRequest;
import io.netty.handler.codec.http.HttpResponseStatus;
import socketforge.net.HttpServer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;

/** Serves pictures and music: card images at /img, and Forge's backdrops, portraits and tracks. */
public final class MediaRoutes {
    private static final String A_DAY = "public, max-age=86400";

    private MediaRoutes() { }

    public static void add(BiConsumer<String, BiConsumer<ChannelHandlerContext, FullHttpRequest>> routes, Supplier<Portraits> portraits, Supplier<CardImages> images) {
        routes.accept("/backdrop", (ctx, req) -> file(ctx, req, "image/jpeg", name -> Backdrop.file(Path.of(ForgeConstants.DEFAULT_SKINS_DIR), name)));
        routes.accept("/music", (ctx, req) -> file(ctx, req, "audio/mpeg", name -> Music.file(Path.of(ForgeConstants.ADVENTURE_COMMON_MUSIC_DIR), name)));
        routes.accept("/portrait", (ctx, req) -> {
            String i = HttpServer.query(req, "i");
            try {
                byte[] png = i.matches("\\d{1,4}") ? portraits.get().png(Integer.parseInt(i)) : null;
                if (png == null) HttpServer.notFound(ctx);
                else HttpServer.respond(ctx, HttpResponseStatus.OK, "image/png", png, A_DAY);
            } catch (IOException e) { HttpServer.notFound(ctx); }
        });
        routes.accept("/img", (ctx, req) -> image(ctx, req, images.get()));
    }

    private static void file(ChannelHandlerContext ctx, FullHttpRequest req, String type, Function<String, Path> find) {
        try {
            Path f = find.apply(HttpServer.query(req, "name"));
            if (f == null || !Files.isRegularFile(f)) HttpServer.notFound(ctx);
            else HttpServer.respond(ctx, HttpResponseStatus.OK, type, Files.readAllBytes(f), A_DAY);
        } catch (IOException e) { HttpServer.notFound(ctx); }
    }

    /** /img?key=<Forge image key>[&crop=1]: the card image, downloaded once and kept in Forge's cache folder. */
    private static void image(ChannelHandlerContext ctx, FullHttpRequest req, CardImages images) {
        images.get(HttpServer.query(req, "key"), HttpServer.query(req, "crop").equals("1")).whenComplete((file, err) -> {
            if (file == null) { HttpServer.notFound(ctx); return; }
            // The key names the printing, so the picture at an address never changes.
            try { HttpServer.respond(ctx, HttpResponseStatus.OK, file.toString().endsWith(".png") ? "image/png" : "image/jpeg", Files.readAllBytes(file), "public, max-age=31536000, immutable"); }
            catch (IOException e) { HttpServer.notFound(ctx); }
        });
    }
}
