package socketforge.protocol;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * The protocol's definition: the JSON Schema files in `protocol/`, and checking messages against
 * them. It knows the part of JSON Schema that protocol/README.md lists, and refuses any other
 * keyword as it loads, so a rule in a file is never quietly ignored. No Forge objects.
 */
public final class Schema {
    /** One file for each area, in the order the reference shows them. */
    public static final List<String> FILES = List.of("common", "connecting", "server", "lobbies", "games", "playing", "decks", "images", "drafts", "tournaments", "saved",
        "limited", "puzzles", "gauntlets", "quest", "conquest", "adventure", "events", "extensions", "programs");

    private static final Set<String> KEYWORDS = Set.of("$ref", "type", "const", "enum", "properties", "required", "additionalProperties",
        "items", "minItems", "maxItems", "minimum", "maximum", "minLength", "maxLength", "oneOf", "title", "description", "examples", "x-role", "x-answer");

    private final Map<String, JsonObject> files = new TreeMap<>();
    private final Map<String, Place> messages = new TreeMap<>();

    /** A schema, and the file its own `#/` references are in. */
    private record Place(String file, JsonObject schema) { }

    /** What is wrong with a message, and where: `seats[1].deck`, or "" for the message itself. */
    public record Problem(String field, String what, boolean other) {
        /** @param other a fixed value differs, so perhaps another shape was meant */
        public Problem { }
        Problem(String field, String what) { this(field, what, false); }
        @Override public String toString() { return field.isEmpty() ? "The message " + what + "." : "`" + field + "` " + what + "."; }
    }

    private Schema() { }

    private static final class Holder { static final Schema SHARED = load(FILES); }

    /** The protocol this program was built with. */
    public static Schema get() { return Holder.SHARED; }

    private static Schema load(List<String> names) {
        Schema s = new Schema();
        for (String n : names) {
            try (InputStream in = Schema.class.getResourceAsStream("/protocol/" + n + ".json")) {
                if (in == null) throw new IllegalStateException("The protocol file " + n + ".json is missing.");
                try (Reader r = new InputStreamReader(in, StandardCharsets.UTF_8)) { s.add(n, JsonParser.parseReader(r).getAsJsonObject()); }
            } catch (IOException e) { throw new IllegalStateException("Could not read the protocol file " + n + ".json", e); }
        }
        s.verify();
        return s;
    }

    /** A schema of one file, for tests. */
    static Schema of(String name, JsonObject file) {
        Schema s = new Schema();
        s.add(name, file);
        s.verify();
        return s;
    }

    private void add(String name, JsonObject file) {
        files.put(name, file);
        for (var e : file.getAsJsonObject("$defs").entrySet()) {
            if (!e.getKey().startsWith("client.") && !e.getKey().startsWith("server.")) continue;
            if (messages.put(e.getKey(), new Place(name, e.getValue().getAsJsonObject())) != null)
                throw new IllegalStateException("The message " + e.getKey() + " is described twice.");
        }
    }

    private void verify() {
        for (var f : files.entrySet())
            for (var e : f.getValue().getAsJsonObject("$defs").entrySet()) verify(f.getKey() + ".json " + e.getKey(), new Place(f.getKey(), e.getValue().getAsJsonObject()));
    }

    private void verify(String where, Place p) {
        for (String k : p.schema.keySet()) if (!KEYWORDS.contains(k)) throw new IllegalStateException(where + " uses " + k + ", which Schema doesn't check.");
        if (p.schema.has("$ref")) resolve(p);
        for (String k : List.of("items", "additionalProperties"))
            if (p.schema.has(k)) verify(where + "." + k, new Place(p.file, p.schema.getAsJsonObject(k)));
        if (p.schema.has("properties"))
            for (var e : p.schema.getAsJsonObject("properties").entrySet()) verify(where + "." + e.getKey(), new Place(p.file, e.getValue().getAsJsonObject()));
        if (p.schema.has("oneOf")) for (JsonElement e : p.schema.getAsJsonArray("oneOf")) verify(where + ".oneOf", new Place(p.file, e.getAsJsonObject()));
    }

    private Place resolve(Place p) {
        String ref = p.schema.get("$ref").getAsString();
        int hash = ref.indexOf("#/$defs/");
        String file = hash <= 0 ? p.file : ref.substring(0, hash).replaceFirst("\\.json$", "");
        JsonObject f = files.get(file);
        JsonElement d = f == null || hash < 0 ? null : f.getAsJsonObject("$defs").get(ref.substring(hash + 8));
        if (d == null) throw new IllegalStateException(p.file + ".json refers to " + ref + ", which isn't there.");
        return new Place(file, d.getAsJsonObject());
    }

    /** The messages a client can send, with the role each needs. */
    public Map<String, Role> clientMessages() {
        Map<String, Role> out = new TreeMap<>();
        messages.forEach((name, p) -> {
            if (name.startsWith("client.")) out.put(name.substring(7), Role.of(p.schema.get("x-role").getAsString()));
        });
        return out;
    }

    /** The `type` of what answers a client's message, or `done`. */
    public String answer(String type) { return messages.get("client." + type).schema.get("x-answer").getAsString(); }

    /** Every message's examples, by the message's name with its `client.` or `server.`. */
    Map<String, List<JsonObject>> examples() {
        Map<String, List<JsonObject>> out = new TreeMap<>();
        messages.forEach((name, p) -> out.put(name, p.schema.has("examples")
            ? p.schema.getAsJsonArray("examples").asList().stream().map(JsonElement::getAsJsonObject).toList() : List.of()));
        return out;
    }

    /** What is wrong with a client's message, or null. */
    public Problem client(JsonObject m) { return check("client.", m, false); }

    /** What is wrong with a message of the server's, or null. Unlike a client's, it may have no field that isn't described. */
    public Problem server(JsonObject m) { return check("server.", m, true); }

    /** What is wrong with a value of one of the types in a file, such as an extension's manifest, or null. It may have no field that isn't described. */
    public Problem type(String file, String name, JsonElement value) {
        return check(new Place(file, files.get(file).getAsJsonObject("$defs").getAsJsonObject(name)), value, "", true);
    }

    private Problem check(String from, JsonObject m, boolean strict) {
        JsonElement t = m.get("type");
        if (t == null || !t.isJsonPrimitive()) return new Problem("type", "is missing");
        Place p = messages.get(from + t.getAsString());
        if (p == null) return new Problem("type", "is \"" + t.getAsString() + "\", which isn't a message of this protocol");
        return check(p, m, "", strict);
    }

    private Problem check(Place p, JsonElement v, String at, boolean strict) {
        JsonObject s = p.schema;
        if (s.has("$ref")) return check(resolve(p), v, at, strict);
        if (s.has("const") && !s.get("const").equals(v)) return new Problem(at, "must be " + s.get("const"), true);
        if (s.has("enum") && !contains(s.getAsJsonArray("enum"), v)) return new Problem(at, "must be one of " + s.get("enum"), true);
        if (s.has("type") && !isType(s.get("type"), v)) return new Problem(at, "must be " + typeNames(s.get("type")));
        if (v.isJsonPrimitive()) {
            Problem x = checkPrimitive(s, v, at);
            if (x != null) return x;
        }
        if (v.isJsonArray()) {
            JsonArray a = v.getAsJsonArray();
            if (s.has("minItems") && a.size() < s.get("minItems").getAsInt()) return new Problem(at, "must have at least " + s.get("minItems") + " entries");
            if (s.has("maxItems") && a.size() > s.get("maxItems").getAsInt()) return new Problem(at, "must have at most " + s.get("maxItems") + " entries");
            if (s.has("items")) for (int i = 0; i < a.size(); i++) {
                Problem x = check(new Place(p.file, s.getAsJsonObject("items")), a.get(i), at + "[" + i + "]", strict);
                if (x != null) return x;
            }
        }
        if (v.isJsonObject()) {
            Problem x = checkObject(p, v.getAsJsonObject(), at, strict);
            if (x != null) return x;
        }
        return s.has("oneOf") ? checkShapes(p, v, at, strict) : null;
    }

    /** `oneOf`: null when one of the shapes fits, else what is wrong with the one that was most likely meant. */
    private Problem checkShapes(Place p, JsonElement v, String at, boolean strict) {
        Problem best = null;
        for (JsonElement o : p.schema.getAsJsonArray("oneOf")) {
            Problem x = check(new Place(p.file, o.getAsJsonObject()), v, at, strict);
            if (x == null) return null;
            // Not a shape whose fixed value differs, then the one whose problem is deepest in the value.
            if (best == null || best.other && !x.other || best.other == x.other && x.field.length() > best.field.length()) best = x;
        }
        return best;
    }

    private static Problem checkPrimitive(JsonObject s, JsonElement v, String at) {
        if (v.getAsJsonPrimitive().isNumber()) {
            double n = v.getAsDouble();
            if (s.has("minimum") && n < s.get("minimum").getAsDouble()) return new Problem(at, "must be at least " + s.get("minimum"));
            if (s.has("maximum") && n > s.get("maximum").getAsDouble()) return new Problem(at, "must be at most " + s.get("maximum"));
        }
        if (v.getAsJsonPrimitive().isString()) {
            int n = v.getAsString().length();
            if (s.has("minLength") && n < s.get("minLength").getAsInt()) return new Problem(at, n == 0 ? "is empty" : "is too short");
            if (s.has("maxLength") && n > s.get("maxLength").getAsInt()) return new Problem(at, "is longer than " + s.get("maxLength") + " characters");
        }
        return null;
    }

    private Problem checkObject(Place p, JsonObject o, String at, boolean strict) {
        JsonObject s = p.schema, props = s.has("properties") ? s.getAsJsonObject("properties") : new JsonObject();
        String dot = at.isEmpty() ? "" : at + ".";
        // Fixed values first: they tell which of several shapes was meant.
        for (var e : props.entrySet()) {
            JsonObject rule = e.getValue().getAsJsonObject();
            if (!o.has(e.getKey()) || !rule.has("const") && !rule.has("enum")) continue;
            Problem x = check(new Place(p.file, rule), o.get(e.getKey()), dot + e.getKey(), strict);
            if (x != null) return x;
        }
        if (s.has("required")) for (JsonElement r : s.getAsJsonArray("required")) if (!o.has(r.getAsString())) return new Problem(dot + r.getAsString(), "is missing");
        for (var e : o.entrySet()) {
            JsonElement rule = props.has(e.getKey()) ? props.get(e.getKey()) : s.get("additionalProperties");
            if (rule == null) {
                if (strict && s.has("properties")) return new Problem(dot + e.getKey(), "isn't described in the protocol");
                continue;
            }
            Problem x = check(new Place(p.file, rule.getAsJsonObject()), e.getValue(), dot + e.getKey(), strict);
            if (x != null) return x;
        }
        return null;
    }

    private static boolean contains(JsonArray a, JsonElement v) {
        for (JsonElement e : a) if (e.equals(v)) return true;
        return false;
    }

    private static List<String> types(JsonElement type) {
        return type.isJsonArray() ? type.getAsJsonArray().asList().stream().map(JsonElement::getAsString).toList() : List.of(type.getAsString());
    }

    private static boolean isType(JsonElement type, JsonElement v) {
        for (String t : types(type)) {
            boolean is = switch (t) {
                case "null" -> v.isJsonNull();
                case "object" -> v.isJsonObject();
                case "array" -> v.isJsonArray();
                case "string" -> v.isJsonPrimitive() && v.getAsJsonPrimitive().isString();
                case "boolean" -> v.isJsonPrimitive() && v.getAsJsonPrimitive().isBoolean();
                case "number" -> v.isJsonPrimitive() && v.getAsJsonPrimitive().isNumber();
                case "integer" -> v.isJsonPrimitive() && v.getAsJsonPrimitive().isNumber() && v.getAsDouble() == Math.rint(v.getAsDouble()) && Math.abs(v.getAsDouble()) < 1L << 53;
                default -> throw new IllegalStateException("There is no JSON Schema type " + t + ".");
            };
            if (is) return true;
        }
        return false;
    }

    private static String typeNames(JsonElement type) {
        return String.join(" or ", types(type).stream().map(t -> switch (t) {
            case "null" -> "null";
            case "object" -> "an object";
            case "array" -> "a list";
            case "string" -> "text";
            case "boolean" -> "true or false";
            case "integer" -> "a whole number";
            default -> "a number";
        }).toList());
    }
}
