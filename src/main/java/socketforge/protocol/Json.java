package socketforge.protocol;

import com.google.gson.JsonObject;

/**
 * Reads and makes the JSON of messages. No Forge objects.
 */
public final class Json {
    private Json() { }

    /** A message's string field, or null. */
    public static String text(JsonObject m, String field) {
        return m.has(field) && m.get(field).isJsonPrimitive() ? m.get(field).getAsString() : null;
    }

    /** A message's number field, or null. */
    public static Integer intOf(JsonObject o, String k) {
        return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsInt() : null;
    }

    /** An error message, with its code when it has one. */
    public static JsonObject error(String message, String code) {
        JsonObject e = new JsonObject();
        e.addProperty("type", "error");
        e.addProperty("message", message);
        if (code != null) e.addProperty("code", code);
        return e;
    }
}
