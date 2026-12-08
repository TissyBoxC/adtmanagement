package io.github.tissyboxc.adtmanagement.gui;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;

/**
 * Player-facing GUI text.
 *
 * <p>Server code cannot resolve {@code Component.translatable(...)} for the
 * player: a dedicated server always renders with its own (en_us) language, so
 * resolving there would show English to every client. Instead the strings put
 * on the wire keep the translation key and positional arguments, and the
 * client turns them back into {@link Component#translatable(String, Object...)}
 * so each player sees his own language.</p>
 */
public final class GuiText {
    public static final String PREFIX = "gui.adtmanagement.";
    public static final char SEPARATOR = '\u001F';

    private GuiText() {
    }

    public static String key(String suffix) {
        return PREFIX + suffix;
    }

    /**
     * Encodes a translation key plus its arguments into one wire string.
     */
    public static String tr(String suffix, Object... args) {
        StringBuilder encoded = new StringBuilder(key(suffix));
        for (Object arg : args) {
            encoded.append(SEPARATOR).append(arg == null ? "" : arg);
        }
        return encoded.toString();
    }

    public static boolean isKey(String raw) {
        return raw != null && raw.startsWith(PREFIX);
    }

    public static Component component(String raw) {
        if (!isKey(raw)) {
            return Component.literal(raw == null ? "" : raw);
        }
        List<String> args = arguments(raw);
        int cut = raw.indexOf(SEPARATOR);
        String key = cut < 0 ? raw : raw.substring(0, cut);
        if (args.isEmpty()) {
            return Component.translatable(key);
        }
        Object[] resolved = new Object[args.size()];
        for (int index = 0; index < args.size(); index++) {
            String arg = args.get(index);
            resolved[index] = isKey(arg) ? component(arg) : arg;
        }
        return Component.translatable(key, resolved);
    }

    public static String resolve(String raw) {
        return component(raw).getString();
    }

    /**
     * Locale-neutral, control-character-free form used for the audit log and
     * other persisted text: {@code action.rule_updated adt:test}.
     */
    public static String plain(String raw) {
        if (!isKey(raw)) {
            return raw == null ? "" : raw;
        }
        int cut = raw.indexOf(SEPARATOR);
        String key = cut < 0 ? raw.substring(PREFIX.length()) : raw.substring(PREFIX.length(), cut);
        if (cut < 0) {
            return key;
        }
        StringBuilder plain = new StringBuilder(key);
        for (String arg : arguments(raw)) {
            plain.append(' ').append(isKey(arg) ? plain(arg) : arg);
        }
        return plain.toString();
    }

    static List<String> arguments(String encoded) {
        int cut = encoded == null ? -1 : encoded.indexOf(SEPARATOR);
        if (cut < 0) {
            return List.of();
        }
        String tail = encoded.substring(cut + 1);
        List<String> result = new ArrayList<>();
        int start = 0;
        for (int index = 0; index < tail.length(); index++) {
            if (tail.charAt(index) == SEPARATOR) {
                result.add(tail.substring(start, index));
                start = index + 1;
            }
        }
        result.add(tail.substring(start));
        return result;
    }
}
