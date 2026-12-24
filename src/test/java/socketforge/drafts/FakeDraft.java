package socketforge.drafts;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import socketforge.decks.IllegalDeck;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * A draft without Forge: two rounds of packs with two cards each. Seat 0's packs have the cards 0 and
 * 1, seat 1's 10 and 11, and so on. An AI takes the last card of a pack.
 */
public final class FakeDraft implements Draft, DraftTable.Pod {
    private final Set<Integer> people;
    private final int size;
    private final List<Deque<List<Integer>>> queues = new ArrayList<>();
    public final List<List<Integer>> picked = new ArrayList<>();
    int round;
    boolean finished;

    FakeDraft(int people, int size) { this(IntStream.range(0, people).boxed().collect(Collectors.toSet()), size); }

    public FakeDraft(Set<Integer> people, int size) {
        this.people = people;
        this.size = size;
        for (int i = 0; i < size; i++) { queues.add(new ArrayDeque<>()); picked.add(new ArrayList<>()); }
        startRound();
    }

    @Override public DraftTable.Pod pod() { return this; }
    @Override public String product() { return "Numbers"; }
    @Override public List<DraftedDeck> finish(List<String> names) {
        return IntStream.range(0, size).<DraftedDeck>mapToObj(i -> new Cards(names.get(i), picked.get(i), picked.get(i))).toList();
    }

    @Override public int size() { return size; }
    @Override public boolean ai(int seat) { return !people.contains(seat); }
    @Override public int headSize(int seat) { return queues.get(seat).isEmpty() ? 0 : queues.get(seat).peek().size(); }
    @Override public int queue(int seat) { return queues.get(seat).size(); }
    @Override public void pick(int seat, int index) {
        List<Integer> pack = queues.get(seat).remove();
        picked.get(seat).add(pack.remove(index));
        if (!pack.isEmpty()) queues.get(Math.floorMod(seat + (round % 2 == 1 ? 1 : -1), size)).add(pack);
    }
    @Override public boolean aiStep() {
        for (int i = 0; i < size; i++) if (ai(i) && headSize(i) > 0) { pick(i, headSize(i) - 1); return true; }
        return false;
    }
    @Override public boolean roundOver() { return queues.stream().allMatch(Deque::isEmpty); }
    @Override public boolean startRound() {
        if (round == 2) return false;
        round++;
        for (int i = 0; i < size; i++) queues.get(i).add(new ArrayList<>(List.of(i * 10, i * 10 + 1)));
        return true;
    }
    @Override public int round() { return round; }
    @Override public int rounds() { return 2; }
    @Override public JsonArray pack(int seat) { return cards(queues.get(seat).peek()); }
    @Override public JsonObject picked(int seat) { return sections(List.of(), picked.get(seat)); }
    @Override public void finish() { finished = true; }

    private static final String CARD = """
        {"set":"M20","art":1,"number":"160","img":"","type":"Instant","cost":"","text":"","mv":1,"colors":"R","identity":"R","group":"instant","rarity":"Common","count":1}""";

    /** Cards named by their numbers, as `cardInfo`. */
    private static JsonArray cards(List<Integer> numbers) {
        JsonArray a = new JsonArray();
        for (int n : numbers) {
            JsonObject c = JsonParser.parseString(CARD).getAsJsonObject();
            c.addProperty("name", String.valueOf(n));
            a.add(c);
        }
        return a;
    }

    private static JsonObject sections(List<Integer> main, List<Integer> side) {
        JsonObject o = new JsonObject();
        o.add("Commander", new JsonArray());
        o.add("Main", cards(main));
        o.add("Sideboard", cards(side));
        return o;
    }

    private record Cards(String name, List<Integer> picks, List<Integer> main) implements DraftedDeck {
        @Override public boolean commander() { return false; }
        @Override public JsonObject decklist() {
            JsonObject o = details();
            o.remove("mainMin");
            return o;
        }
        @Override public JsonObject look() { JsonObject o = new JsonObject(); o.addProperty("name", name); return o; }
        @Override public JsonObject details() {
            JsonObject o = new JsonObject();
            o.addProperty("name", name);
            o.add("sections", sections(main, List.of()));
            o.addProperty("mainMin", 1);
            return o;
        }
        @Override public DraftedDeck with(JsonObject decklist) {
            List<Integer> next = new ArrayList<>();
            decklist.getAsJsonObject("sections").getAsJsonArray("Main").forEach(c -> next.add(Integer.parseInt(c.getAsJsonObject().get("name").getAsString())));
            if (!picks.containsAll(next)) throw new IllegalDeck("You didn't draft that.");
            return new Cards(name, picks, next);
        }
    }
}
