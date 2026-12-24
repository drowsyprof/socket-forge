package socketforge.net;

import io.netty.bootstrap.ServerBootstrap;
import io.netty.buffer.Unpooled;
import io.netty.channel.Channel;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.SocketChannel;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import io.netty.handler.codec.http.DefaultFullHttpResponse;
import io.netty.handler.codec.http.FullHttpRequest;
import io.netty.handler.codec.http.FullHttpResponse;
import io.netty.handler.codec.http.HttpHeaderNames;
import io.netty.handler.codec.http.HttpHeaderValues;
import io.netty.handler.codec.http.HttpObjectAggregator;
import io.netty.handler.codec.http.HttpResponse;
import io.netty.handler.codec.http.HttpResponseStatus;
import io.netty.handler.codec.http.HttpServerCodec;
import io.netty.handler.codec.http.HttpVersion;
import io.netty.handler.codec.http.QueryStringDecoder;
import io.netty.handler.codec.http.websocketx.TextWebSocketFrame;
import io.netty.handler.codec.http.websocketx.WebSocketServerProtocolHandler;
import socketforge.config.Settings;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;

/**
 * The HTTP and WebSocket server (Netty). It serves the paths its parts add as routes and the
 * frontend's files, and hands the WebSocket's messages on. It knows nothing of what they say.
 */
public final class HttpServer {
    /** What hears the WebSocket connections at /ws. */
    public interface Socket {
        void received(Channel ch, String text);
        void closed(Channel ch);
        /** Whether a connection has got in. One that hasn't soon after it opened is closed. */
        boolean knows(Channel ch);
    }

    /** The longest message a client may send. A big deck is some 100 KB. */
    private static final int LONGEST_MESSAGE = 1 << 20;
    private static final int SECONDS_TO_SAY_HELLO = 15;

    private final Settings settings;
    private final FilesToken files;
    private final Socket socket;
    private final AllowedRequests allowed;
    private final Frontend frontend;
    private final Map<String, BiConsumer<ChannelHandlerContext, FullHttpRequest>> routes = new ConcurrentHashMap<>();

    public HttpServer(Settings settings, FilesToken files, Socket socket) {
        this.settings = settings;
        this.files = files;
        this.socket = socket;
        this.allowed = new AllowedRequests(settings);
        this.frontend = new Frontend(settings);
    }

    /**
     * Serves requests for this path with the handler, on Netty's thread. The handler writes the
     * response; the request is released when it returns.
     */
    public void route(String path, BiConsumer<ChannelHandlerContext, FullHttpRequest> handler) { routes.put(path, handler); }

    /** Listens until the program ends. */
    public void serve(Runnable listening) throws InterruptedException {
        NioEventLoopGroup boss = new NioEventLoopGroup(1), workers = new NioEventLoopGroup(2);
        try {
            InetSocketAddress at = settings.onNetwork() ? new InetSocketAddress(settings.port()) : new InetSocketAddress("127.0.0.1", settings.port());
            Channel ch = new ServerBootstrap().group(boss, workers).channel(NioServerSocketChannel.class).childHandler(pipeline()).bind(at).sync().channel();
            listening.run();
            ch.closeFuture().sync();
        } finally {
            boss.shutdownGracefully();
            workers.shutdownGracefully();
        }
    }

    /** The handlers for each connection: HTTP, then the WebSocket at /ws. */
    private ChannelInitializer<SocketChannel> pipeline() {
        return new ChannelInitializer<>() {
            @Override protected void initChannel(SocketChannel sc) {
                sc.pipeline().addLast(new HttpServerCodec(), new CloseAfterResponse(), new HttpObjectAggregator(LONGEST_MESSAGE), new Allowed(),
                    new WebSocketServerProtocolHandler("/ws", null, false, LONGEST_MESSAGE), new Files(), new SocketHandler());
            }
        };
    }

    /**
     * Says `Connection: close` on every HTTP response but the WebSocket's upgrade. The server closes
     * each connection after its response (respond). Without the header a client that keeps connections
     * sends its next request on a socket that is closing, and gets a hang-up or no answer.
     */
    private static final class CloseAfterResponse extends ChannelOutboundHandlerAdapter {
        @Override public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) throws Exception {
            if (msg instanceof HttpResponse r && r.status().code() != 101) r.headers().set(HttpHeaderNames.CONNECTION, HttpHeaderValues.CLOSE);
            super.write(ctx, msg, promise);
        }
    }

    /**
     * Refuses requests from other websites (AllowedRequests), before the routes and the WebSocket's
     * upgrade. An answer to an allowed one names the website, or the browser would keep it from the page.
     */
    private final class Allowed extends ChannelDuplexHandler {
        private String origin;
        @Override public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
            if (msg instanceof FullHttpRequest req) {
                String from = req.headers().get(HttpHeaderNames.ORIGIN);
                if (!allowed.allows(req.headers().get(HttpHeaderNames.HOST), from)) {
                    req.release();
                    refuse(ctx, "This server doesn't answer that website. Its admin can add the website to `origins` in the settings.");
                    return;
                }
                origin = from;
            }
            super.channelRead(ctx, msg);
        }
        @Override public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) throws Exception {
            if (origin != null && msg instanceof HttpResponse r) {
                r.headers().set(HttpHeaderNames.ACCESS_CONTROL_ALLOW_ORIGIN, origin);
                r.headers().set(HttpHeaderNames.VARY, HttpHeaderNames.ORIGIN);
            }
            super.write(ctx, msg, promise);
        }
    }

    /** Serves the routes, which on a server with a password need its files token, and else the frontend. */
    private final class Files extends SimpleChannelInboundHandler<FullHttpRequest> {
        @Override protected void channelRead0(ChannelHandlerContext ctx, FullHttpRequest req) {
            String path = new QueryStringDecoder(req.uri()).path();
            var route = routes.get(path);
            if (route == null) frontend.serve(ctx, path);
            else if (files.allows(query(req, "token"))) route.accept(ctx, req);
            else refuse(ctx, "This address needs `token`: the `filesToken` from `welcome`.");
        }
    }

    private final class SocketHandler extends SimpleChannelInboundHandler<TextWebSocketFrame> {
        @Override public void userEventTriggered(ChannelHandlerContext ctx, Object event) throws Exception {
            if (event instanceof WebSocketServerProtocolHandler.HandshakeComplete)
                ctx.executor().schedule(() -> { if (!socket.knows(ctx.channel())) ctx.close(); }, SECONDS_TO_SAY_HELLO, TimeUnit.SECONDS);
            super.userEventTriggered(ctx, event);
        }
        @Override public void channelInactive(ChannelHandlerContext ctx) throws Exception {
            socket.closed(ctx.channel());
            super.channelInactive(ctx);
        }
        /** A client that went away without saying so, or sent something that isn't HTTP or a WebSocket frame. */
        @Override public void exceptionCaught(ChannelHandlerContext ctx, Throwable e) {
            if (!(e instanceof IOException)) System.err.println("Closed a connection: " + e);
            ctx.close();
        }
        @Override protected void channelRead0(ChannelHandlerContext ctx, TextWebSocketFrame frame) { socket.received(ctx.channel(), frame.text()); }
    }

    // ---------- For the routes ----------

    /** A value from a request's address, or "". */
    public static String query(FullHttpRequest req, String name) {
        return new QueryStringDecoder(req.uri()).parameters().getOrDefault(name, List.of("")).get(0);
    }

    public static void respond(ChannelHandlerContext ctx, HttpResponseStatus status, String type, byte[] body, String cache) {
        FullHttpResponse r = new DefaultFullHttpResponse(HttpVersion.HTTP_1_1, status, Unpooled.wrappedBuffer(body));
        r.headers().set(HttpHeaderNames.CONTENT_TYPE, type);
        r.headers().set(HttpHeaderNames.CONTENT_LENGTH, body.length);
        r.headers().set(HttpHeaderNames.CACHE_CONTROL, cache);
        // A browser must take a file as the type we say, and not guess.
        r.headers().set("X-Content-Type-Options", "nosniff");
        ctx.writeAndFlush(r).addListener(ChannelFutureListener.CLOSE);
    }

    public static void notFound(ChannelHandlerContext ctx) { say(ctx, HttpResponseStatus.NOT_FOUND, "Not found"); }

    private static void refuse(ChannelHandlerContext ctx, String why) { say(ctx, HttpResponseStatus.FORBIDDEN, why); }

    private static void say(ChannelHandlerContext ctx, HttpResponseStatus status, String text) {
        respond(ctx, status, "text/plain; charset=utf-8", text.getBytes(StandardCharsets.UTF_8), "no-store");
    }
}
