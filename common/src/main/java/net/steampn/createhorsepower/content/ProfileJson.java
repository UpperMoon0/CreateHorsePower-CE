package net.steampn.createhorsepower.content;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/** Reject coercion before Gson or a lenient optional codec can silently change a pack rule. */
public final class ProfileJson {
    private ProfileJson() {}

    public static boolean bool(JsonObject json, String key, boolean fallback) {
        if (!json.has(key)) return fallback;
        var value = json.get(key);
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean())
            throw new IllegalArgumentException(key + " must be a boolean");
        return value.getAsBoolean();
    }

    public static String string(JsonObject json, String key, String fallback) {
        if (!json.has(key)) return fallback;
        var value = json.get(key);
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString())
            throw new IllegalArgumentException(key + " must be a string");
        return value.getAsString();
    }

    public static float number(JsonElement value, String key) {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()
                || !Float.isFinite(value.getAsFloat()))
            throw new IllegalArgumentException(key + " must be a finite number");
        return value.getAsFloat();
    }

    public static int integer(JsonObject json, String key, int fallback) {
        if (!json.has(key)) return fallback;
        var value = json.get(key);
        if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()) {
            try {
                return value.getAsBigDecimal().intValueExact();
            } catch (ArithmeticException | NumberFormatException ignored) {
                // Report the field name for both fractions and out-of-range values.
            }
        }
        throw new IllegalArgumentException(key + " must be a 32-bit integer");
    }
}
