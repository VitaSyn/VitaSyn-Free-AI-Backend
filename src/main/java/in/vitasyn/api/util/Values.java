package in.vitasyn.api.util;

import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

public final class Values {
    private static final Pattern EMAIL = Pattern.compile(
            "^[A-Za-z0-9.!#$%&'*+/=?^_`{|}~-]{1,64}@[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?(?:\\.[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?)+$");

    private Values() { }

    public static String string(Map<String, ?> values, String key) {
        Object value = values.get(key);
        return value == null ? "" : String.valueOf(value).trim();
    }

    public static String email(String value) {
        String email = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
        return email.length() <= 254 && EMAIL.matcher(email).matches() ? email : null;
    }

    public static boolean validPhone(String value) {
        return value != null && value.matches("^\\+?[1-9]\\d{9,14}$");
    }

    public static boolean bool(Map<String, ?> values, String key) {
        Object value = values.get(key);
        return value instanceof Boolean bool && bool;
    }

    public static int integer(Map<String, ?> values, String key, int fallback) {
        Object value = values.get(key);
        if (value instanceof Number number) {
            double numericValue = number.doubleValue();
            if (!Double.isFinite(numericValue) || numericValue != Math.rint(numericValue)
                    || numericValue < Integer.MIN_VALUE || numericValue > Integer.MAX_VALUE) {
                return fallback;
            }
            return (int) numericValue;
        }
        if (value instanceof String text && !text.isBlank()) {
            try {
                return Integer.parseInt(text);
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }
}
