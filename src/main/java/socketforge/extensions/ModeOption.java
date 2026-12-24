package socketforge.extensions;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/** Something a lobby's leader chooses about an extension's mode. No Forge objects. */
public record ModeOption(String id, JsonObject json) {
    private static final int MOST_TEXT = 10_000;

    JsonElement byDefault() { return json.get("default"); }

    boolean isDeck() { return json.get("kind").getAsString().equals("deck"); }

    boolean isBanList() { return json.get("kind").getAsString().equals("banList"); }

    /** What is wrong with a value for this option, or null. Whether a deck is there is for Forge to say, and a ban list for Extensions. */
    String problem(JsonElement v) {
        String label = json.get("label").getAsString();
        if (isDeck()) return v != null && (v.isJsonObject() || v.isJsonPrimitive() && v.getAsJsonPrimitive().isString()) ? null : label + " needs a deck.";
        if (v == null || !v.isJsonPrimitive()) return label + " needs a value.";
        var p = v.getAsJsonPrimitive();
        switch (json.get("kind").getAsString()) {
            case "set":
                return p.isString() && !p.getAsString().isEmpty() && p.getAsString().length() <= 50 ? null : label + " needs a set.";
            case "banList": return p.isString() ? null : label + " needs a ban list, or nothing.";
            case "text":
                if (!p.isString()) return label + " is text.";
                return p.getAsString().length() <= MOST_TEXT ? null : label + " is at most " + MOST_TEXT + " characters long.";
            case "yesNo": return p.isBoolean() ? null : label + " is true or false.";
            case "choice":
                if (p.isString()) for (JsonElement c : json.getAsJsonArray("choices")) if (c.getAsJsonObject().get("id").equals(v)) return null;
                return label + " has no choice " + v + ".";
            default:
                if (!p.isNumber() || p.getAsDouble() != Math.rint(p.getAsDouble())) return label + " is a whole number.";
                if (json.has("min") && p.getAsDouble() < json.get("min").getAsInt()) return label + " is at least " + json.get("min") + ".";
                if (json.has("max") && p.getAsDouble() > json.get("max").getAsInt()) return label + " is at most " + json.get("max") + ".";
                return null;
        }
    }
}
