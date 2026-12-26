package socketforge.decks;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import forge.StaticData;
import forge.card.CardRules;
import forge.game.GameFormat;
import forge.item.PaperCard;
import socketforge.extensions.RulesSets;
import socketforge.net.HttpServer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Every card there is to put in a deck, for a client's own card search (GET /cards.json). Made on first
 * use from Forge's card database, and kept.
 */
public final class CardList {
    private static final Gson GSON = new Gson();

    private List<PaperCard> cards;
    private List<CardQuery.Facts> facts;
    /** Whether each of `cards` is an Alchemy rebalanced card (PaperCard.isRebalanced). */
    private boolean[] rebalanced;
    /** Forge's creature types, lower case, and the words of its type lines (loadCards). */
    private List<String> typeVocabulary;

    /** The list as it is served: its bytes as gzip, and its version (an ETag), made once. */
    private record Served(byte[] gzip, String version) { }
    private Served served;

    /** GET /cards.json: the card list (served), gzip, kept by the browser until its version (an ETag) changes. */
    public void serve(io.netty.channel.ChannelHandlerContext ctx, io.netty.handler.codec.http.FullHttpRequest req) {
        Served list;
        try { list = served(); }
        catch (RuntimeException e) {
            e.printStackTrace();
            HttpServer.respond(ctx, io.netty.handler.codec.http.HttpResponseStatus.INTERNAL_SERVER_ERROR, "text/plain", new byte[0], "no-store");
            return;
        }
        String etag = "\"" + list.version() + "\"";
        io.netty.handler.codec.http.FullHttpResponse r;
        if (etag.equals(req.headers().get(io.netty.handler.codec.http.HttpHeaderNames.IF_NONE_MATCH))) {
            r = new io.netty.handler.codec.http.DefaultFullHttpResponse(io.netty.handler.codec.http.HttpVersion.HTTP_1_1, io.netty.handler.codec.http.HttpResponseStatus.NOT_MODIFIED);
        } else {
            r = new io.netty.handler.codec.http.DefaultFullHttpResponse(io.netty.handler.codec.http.HttpVersion.HTTP_1_1, io.netty.handler.codec.http.HttpResponseStatus.OK, io.netty.buffer.Unpooled.wrappedBuffer(list.gzip()));
            r.headers().set(io.netty.handler.codec.http.HttpHeaderNames.CONTENT_TYPE, "application/json; charset=utf-8");
            r.headers().set(io.netty.handler.codec.http.HttpHeaderNames.CONTENT_ENCODING, "gzip");
            r.headers().set(io.netty.handler.codec.http.HttpHeaderNames.CONTENT_LENGTH, list.gzip().length);
        }
        r.headers().set(io.netty.handler.codec.http.HttpHeaderNames.ETAG, etag);
        r.headers().set(io.netty.handler.codec.http.HttpHeaderNames.CACHE_CONTROL, "no-cache");
        ctx.writeAndFlush(r).addListener(io.netty.channel.ChannelFutureListener.CLOSE);
    }

    private synchronized void loadCards() {
        if (cards != null) return;
        List<PaperCard> all = new ArrayList<>(StaticData.instance().getCommonCards().getUniqueCards());
        // Alchemy's rebalanced cards after the rest, so a search that includes them lists the paper cards first.
        Set<String> names = new java.util.HashSet<>();
        for (PaperCard c : all) names.add(c.getName());
        java.util.function.Predicate<PaperCard> isAlchemy = c -> CardQuery.rebalanced(c.getName(), c.isRebalanced(), names::contains);
        all.sort(Comparator.comparing(isAlchemy::test).thenComparing(PaperCard::getName));
        boolean[] reb = new boolean[all.size()];
        for (int i = 0; i < all.size(); i++) reb[i] = isAlchemy.test(all.get(i));
        // Every printing's edition and rarity, by card name, for the query's set: and r: (an app's card search).
        Map<String, Set<String>> sets = new java.util.HashMap<>(), rarities = new java.util.HashMap<>();
        for (PaperCard p : StaticData.instance().getCommonCards().getAllCards()) {
            sets.computeIfAbsent(p.getName(), k -> new java.util.HashSet<>()).add(p.getEdition());
            rarities.computeIfAbsent(p.getName(), k -> new java.util.HashSet<>()).add(p.getRarity().name());
        }
        List<CardQuery.Facts> f = new ArrayList<>(all.size());
        for (PaperCard c : all) {
            CardRules r = c.getRules();
            // Keyword names of every face: "Equip:1" is equip, "Protection from red" stays whole.
            Set<String> kws = new java.util.HashSet<>();
            for (forge.card.ICardFace face : r.getAllFaces()) {
                if (face == null || face.getKeywords() == null) continue;
                for (String k : face.getKeywords()) kws.add(k.split(":", 2)[0].trim().toLowerCase(java.util.Locale.ROOT));
            }
            f.add(new CardQuery.Facts(c.getName(), r.getType().toString(), r.getOracleText() == null ? "" : r.getOracleText(),
                DeckJson.letters(r.getColor()), DeckJson.letters(r.getColorIdentity()), r.getManaCost().getCMC(), DeckJson.group(r.getType()),
                CardQuery.stat(r.getPower()), CardQuery.stat(r.getToughness()), CardQuery.stat(r.getInitialLoyalty()), Set.copyOf(kws),
                Set.copyOf(sets.getOrDefault(c.getName(), Set.of(c.getEdition()))), Set.copyOf(rarities.getOrDefault(c.getName(), Set.of(c.getRarity().name())))));
        }
        // The words of Forge's type lines, for the type search's suggestions: card types, supertypes and subtypes.
        java.util.TreeMap<String, String> words = new java.util.TreeMap<>();
        for (CardQuery.Facts x : f) {
            for (String w : x.typeLine().split("[\\s\u2014/]+")) {
                if (w.length() > 1 && Character.isUpperCase(w.charAt(0))) words.putIfAbsent(w.toLowerCase(java.util.Locale.ROOT), w);
            }
        }
        typeVocabulary = List.copyOf(words.values());
        facts = f;
        rebalanced = reb;
        cards = all;
    }

    /**
     * Every card the editor searches, once each, in the order a search lists them: each as the editor shows
     * its default printing (card), with `q`, the rest of the facts the search matches (CardQuery.Facts), `legal`, the
     * format codes and Forge format names whose deck rules or card pool take it, `leads`, the kinds of deck
     * it may lead, and `alchemy` for one of Alchemy's rebalanced cards. Also `editions`, each set's Forge
     * code and Scryfall code, for the query's set:. What Forge says of each card is all here, so the client
     * searches without the host. Made on first use, as gzip; the version changes when the list does.
     */
    private synchronized Served served() {
        if (served != null) return served;
        loadCards();
        java.util.List<GameFormat> pools = new ArrayList<>();
        for (GameFormat g : forge.model.FModel.getFormats().getSanctionedList()) pools.add(g);
        for (DeckFormats.Format f : DeckFormats.ALL) if (f.gameFormat() != null && pools.stream().noneMatch(p -> p.getName().equals(f.gameFormat()))) {
            GameFormat g = forge.model.FModel.getFormats().get(f.gameFormat());
            if (g != null) pools.add(g);
        }
        JsonArray list = new JsonArray();
        for (int i = 0; i < cards.size(); i++) {
            PaperCard c = cards.get(i);
            CardQuery.Facts f = facts.get(i);
            if (f.sets().stream().allMatch(RulesSets::has)) continue;
            JsonObject o = DeckJson.card(c, f);
            JsonObject q = new JsonObject();
            // The card's type, colors, identity, group and mv are the facts' own (card); these are the rest.
            q.addProperty("text", f.text());
            if (f.power() != null) q.addProperty("power", f.power());
            if (f.toughness() != null) q.addProperty("toughness", f.toughness());
            if (f.loyalty() != null) q.addProperty("loyalty", f.loyalty());
            q.add("keywords", GSON.toJsonTree(f.keywords()));
            q.add("sets", GSON.toJsonTree(f.sets()));
            q.add("rarities", GSON.toJsonTree(f.rarities()));
            o.add("q", q);
            JsonArray legal = new JsonArray(), leads = new JsonArray();
            for (var e : DeckChecks.RULES.entrySet()) {
                if (e.getValue().isLegalCard(c)) legal.add(e.getKey());
                if (e.getValue().isLegalCommander(c.getRules())) leads.add(e.getKey());
            }
            for (GameFormat p : pools) if (p.getFilterRules().test(c)) legal.add(p.getName());
            o.add("legal", legal);
            o.add("leads", leads);
            // The card's facts for the app's own deck rules (CardFacts).
            o.add("f", CardFacts.of(c));
            if (rebalanced[i]) o.addProperty("alchemy", true);
            list.add(o);
        }
        JsonArray editions = new JsonArray();
        for (forge.card.CardEdition e : StaticData.instance().getEditions()) {
            JsonArray x = new JsonArray();
            x.add(e.getCode());
            x.add(e.getScryfallCode() == null ? "" : e.getScryfallCode());
            editions.add(x);
        }
        JsonObject out = new JsonObject();
        out.add("editions", editions);
        out.add("types", GSON.toJsonTree(typeVocabulary));
        out.add("cards", list);
        byte[] bytes = out.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
        try {
            String version = java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-1").digest(bytes)).substring(0, 16);
            java.io.ByteArrayOutputStream z = new java.io.ByteArrayOutputStream();
            try (var gz = new java.util.zip.GZIPOutputStream(z)) { gz.write(bytes); }
            served = new Served(z.toByteArray(), version);
        } catch (Exception e) { throw new IllegalStateException("Could not make the card list: " + e.getMessage()); }
        return served;
    }
}
