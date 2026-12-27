package socketforge.solo.conquest;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import forge.card.CardRarity;
import forge.card.ColorSet;
import forge.card.MagicColor;
import forge.gamemodes.planarconquest.ConquestCommander;
import forge.gamemodes.planarconquest.ConquestData;
import forge.gamemodes.planarconquest.ConquestPlane;
import forge.gamemodes.planarconquest.ConquestPreferences.CQPref;
import forge.gamemodes.planarconquest.ConquestUtil;
import forge.item.PaperCard;
import forge.util.Aggregates;
import forge.util.MyRandom;
import socketforge.decks.DeckJson;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The Aether, where shards buy cards of the plane (ConquestAEtherScreen).
 */
final class ConquestAether {
    private ConquestAether() { }

    /**
     * The Aether: the plane's cards not yet unlocked (no basic lands), filtered by colour, type,
     * rarity and mana value, and the shards a pull costs; with pull, a card pulled as
     * pullFromTheAEther does: a rarity from the filter's odds, lowered while none of it is left.
     */
    static JsonObject open(JsonObject filters, boolean pull) {
        ConquestData model = ConquestSaves.need();
        ConquestPlane plane = model.getCurrentPlane();
        ConquestCommander commander = model.getSelectedCommander();
        ColorSet colors = filters != null && filters.has("colors") ? colorsOf(filters.get("colors").getAsString()) : commander.getCard().getRules().getColorIdentity();
        ConquestUtil.TypeFilter type = pick(ConquestUtil.TypeFilter.class, filters, "type", ConquestUtil.TypeFilter.CREATURE);
        ConquestUtil.RarityFilter rarity = pick(ConquestUtil.RarityFilter.class, filters, "rarity", ConquestUtil.RarityFilter.COMMON);
        ConquestUtil.CMCFilter cmc = pick(ConquestUtil.CMCFilter.class, filters, "cmc", ConquestUtil.CMCFilter.CMC_LOW_MID);
        Set<PaperCard> pool = new HashSet<>(), filtered = new HashSet<>(), strict = new HashSet<>();
        for (PaperCard card : plane.getCardPool().getAllCards()) {
            if (!model.hasUnlockedCard(card) && !card.getRules().getType().isBasicLand()) pool.add(card);
        }
        CardRarity selected = rarity.getRarity();
        ColorSet identity = commander.getCard().getRules().getColorIdentity();
        for (PaperCard card : pool) {
            if (card.getRules().getColorIdentity().hasNoColorsExcept(colors) && type.test(card) && rarity.test(card) && cmc.test(card)) {
                filtered.add(card);
                if (selected == card.getRarity()) strict.add(card);
            } else if (card.getRarity() == CardRarity.BasicLand && !card.isVeryBasicLand() && !card.getName().equals("Wastes")
                    && !MagicColor.Constant.SNOW_LANDS.contains(card.getName()) && selected == CardRarity.Common
                    && cmc == ConquestUtil.CMCFilter.CMC_LOW && card.getRules().getColorIdentity().hasNoColorsExcept(identity)) {
                filtered.add(card);
            }
        }
        int cost = filtered.isEmpty() ? 0 : ConquestUtil.getShardValue(selected, CQPref.AETHER_BASE_PULL_COST);
        JsonObject m = new JsonObject();
        m.addProperty("type", "conquestAether");
        if (pull) {
            if (filtered.isEmpty() || strict.isEmpty()) throw new IllegalArgumentException("Nothing in the Aether fits these filters.");
            if (model.getAEtherShards() < cost) throw new IllegalArgumentException("A pull costs " + cost + " shards; you have " + model.getAEtherShards() + ".");
            CardRarity rolled = rarity.getRarity(MyRandom.getRandom().nextDouble());
            List<PaperCard> from = new ArrayList<>();
            for (String code : ConquestRules.pullRarities(rolled.name(), selected.name())) {
                CardRarity r = CardRarity.valueOf(code);
                for (PaperCard c : filtered) {
                    if (r == c.getRarity() || (r == CardRarity.Rare && c.getRarity() == CardRarity.Special)
                            || (r == CardRarity.Common && c.getRarity() == CardRarity.BasicLand)) from.add(c);
                }
                if (!from.isEmpty()) break;
            }
            PaperCard got = Aggregates.random(from);
            if (got == null) throw new IllegalArgumentException("Nothing in the Aether fits these filters.");
            pool.remove(got); filtered.remove(got); strict.remove(got);
            model.spendAEtherShards(cost);
            model.unlockCard(got);
            model.saveData();
            m.add("pulled", ConquestJson.card(got));
            m.addProperty("spent", cost);
            if (filtered.isEmpty()) cost = 0;
        }
        JsonObject f = new JsonObject();
        f.addProperty("colors", DeckJson.letters(colors));
        f.addProperty("type", type.name());
        f.addProperty("rarity", rarity.name());
        f.addProperty("cmc", cmc.name());
        m.add("filters", f);
        JsonObject options = new JsonObject();
        options.add("type", options(ConquestUtil.TypeFilter.values()));
        options.add("rarity", options(ConquestUtil.RarityFilter.values()));
        options.add("cmc", options(ConquestUtil.CMCFilter.values()));
        m.add("options", options);
        m.addProperty("cost", cost);
        m.addProperty("strict", strict.size());
        m.addProperty("filtered", filtered.size());
        m.addProperty("pool", pool.size());
        m.addProperty("shards", model.getAEtherShards());
        return m;
    }

    private static <E extends Enum<E>> E pick(Class<E> type, JsonObject filters, String key, E fallback) {
        if (filters == null || !filters.has(key)) return fallback;
        try { return Enum.valueOf(type, filters.get(key).getAsString()); }
        catch (IllegalArgumentException e) { throw new IllegalArgumentException("Unknown " + key + " filter: " + filters.get(key).getAsString()); }
    }

    private static JsonArray options(Enum<?>[] values) {
        JsonArray a = new JsonArray();
        for (Enum<?> v : values) {
            JsonObject o = new JsonObject();
            o.addProperty("code", v.name());
            o.addProperty("label", v.toString());
            a.add(o);
        }
        return a;
    }

    private static ColorSet colorsOf(String letters) {
        int mask = 0;
        for (char ch : letters.toUpperCase().toCharArray()) {
            switch (ch) {
                case 'W' -> mask |= MagicColor.WHITE;
                case 'U' -> mask |= MagicColor.BLUE;
                case 'B' -> mask |= MagicColor.BLACK;
                case 'R' -> mask |= MagicColor.RED;
                case 'G' -> mask |= MagicColor.GREEN;
                default -> throw new IllegalArgumentException("Unknown colour: " + ch);
            }
        }
        return ColorSet.fromMask(mask);
    }
}
