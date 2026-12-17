package de.erethon.questsxl.common.script;

import de.erethon.questsxl.QuestsXL;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.ComponentLike;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;

public class QTranslatable {

    public static final String MISSING = "<missing translation>";

    private static final Map<String, QTranslatable> STRING_CACHE = new HashMap<>();

    private final String key;
    private final Map<Locale, String> translations;
    private final String literal;
    private final Supplier<ComponentLike[]> argumentsSupplier;

    private Component cachedLiteralComponent;

    public QTranslatable(String key, Map<Locale, String> translations) {
        this.key = key;
        this.translations = translations == null ? new HashMap<>() : translations;
        this.literal = null;
        this.argumentsSupplier = null;
        if (!this.translations.isEmpty()) {
            QuestsXL.get().registerTranslation(this);
        }
    }

    private QTranslatable(String literal) {
        this.key = null;
        this.translations = new HashMap<>();
        this.literal = literal;
        this.argumentsSupplier = null;
    }

    private QTranslatable(String key, Map<Locale, String> translations, String literal, Supplier<ComponentLike[]> argumentsSupplier) {
        this.key = key;
        this.translations = translations == null ? new HashMap<>() : translations;
        this.literal = literal;
        this.argumentsSupplier = argumentsSupplier;
        if (key != null && !this.translations.isEmpty()) {
            QuestsXL.get().registerTranslation(this);
        }
    }

    public Component get() {
        if (key != null) {
            return argumentsSupplier == null ? Component.translatable(key) : Component.translatable(key, argumentsSupplier.get());
        }
        if (cachedLiteralComponent == null) {
            cachedLiteralComponent = MiniMessage.miniMessage().deserialize(literal == null ? "" : literal);
        }
        return cachedLiteralComponent;
    }

    public String getAsString() {
        PlainTextComponentSerializer serializer = PlainTextComponentSerializer.plainText();
        return serializer.serialize(get());
    }

    public String getKey() {
        return key;
    }

    public Map<Locale, String> getTranslations() {
        return translations;
    }

    public static QTranslatable fromString(String str) {
        return fromString(str, null);
    }

    public static QTranslatable fromString(String str, Supplier<ComponentLike[]> argumentsSupplier) {
        if (str == null) {
            return new QTranslatable("");
        }
        if (argumentsSupplier == null && STRING_CACHE.containsKey(str)) {
            return STRING_CACHE.get(str);
        }
        Map<Locale, String> parsed = new HashMap<>();
        boolean hasLocaleEntries = false;
        String[] parts = str.split(";");
        for (String part : parts) {
            String[] kv = part.split("=", 2);
            if (kv.length == 2) {
                String left = kv[0].trim();
                String right = kv[1].trim();
                // if left looks like a language tag (e.g., en or de-DE), treat as locale entry
                if (left.matches("[a-zA-Z]{2,3}(-[a-zA-Z]{2,3})?")) {
                    Locale locale = Locale.forLanguageTag(left);
                    parsed.put(locale, right);
                    hasLocaleEntries = true;
                }
            }
        }
        QTranslatable translatable;
        if (hasLocaleEntries && !parsed.isEmpty()) {
            String syntheticKey = "qxl.dynamic." + Integer.toHexString(str.hashCode());
            translatable = new QTranslatable(syntheticKey, parsed, null, argumentsSupplier);
        } else if (str.matches("[a-z][a-z0-9_]*(?:\\.[a-z][a-z0-9_]*)+")) {
            translatable = new QTranslatable(str, null, null, argumentsSupplier);
        } else {
            translatable = new QTranslatable(null, null, str, argumentsSupplier);
        }
        if (argumentsSupplier == null) {
            STRING_CACHE.put(str, translatable);
        }
        return translatable;
    }

    /** @return true if nobody has written this text yet */
    public boolean isMissing() {
        if (translations.isEmpty()) {
            return key == null && (literal == null || literal.isBlank() || literal.equals(MISSING));
        }
        return translations.values().stream().allMatch(text -> text.isBlank() || text.equals(MISSING));
    }

    /** @return this name, or a readable form of the id if there is none */
    public QTranslatable orId(String id) {
        return isMissing() || id.equals(literal) ? fromString(id.replace('_', ' ')) : this;
    }

    @Override
    public String toString() {
        // Return the same string that was used to create this QTranslatable
        if (key != null) {
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<Locale, String> entry : translations.entrySet()) {
                if (!sb.isEmpty()) {
                    sb.append("; ");
                }
                sb.append(entry.getKey().toLanguageTag()).append("=").append(entry.getValue());
            }
            return sb.toString();
        }
        return literal == null ? "" : literal;
    }
}
