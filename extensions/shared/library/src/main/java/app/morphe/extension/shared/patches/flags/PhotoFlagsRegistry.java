package app.morphe.extension.shared.patches.flags;

import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import app.morphe.extension.shared.Logger;

/**
 * Registry for Morphe Google Photos Flags.
 * Pre-populated with verified flags, tool-centric categories, and subsystem trigger explanations.
 * Contains only the flags that override Google's defaults or provide custom features.
 */
public final class PhotoFlagsRegistry {

    private PhotoFlagsRegistry() {}

    public enum FlagType {
        BOOLEAN,
        LONG,
        STRING,
        FLOAT
    }

    public static class CuratedFlag {
        public final String key;
        public final String title;
        public final String description;
        public final String category;
        public final String triggerTarget;
        public final FlagType type;
        public final Object defaultValue;
        public final int sinceVersion;

        public CuratedFlag(String key, String title, String description, String category, String triggerTarget, FlagType type, Object defaultValue) {
            this(key, title, description, category, triggerTarget, type, defaultValue, 1);
        }

        public CuratedFlag(String key, String title, String description, String category, String triggerTarget, FlagType type, Object defaultValue, int sinceVersion) {
            this.key = key;
            this.title = title;
            this.description = description;
            this.category = category;
            this.triggerTarget = triggerTarget;
            this.type = type;
            this.defaultValue = defaultValue;
            this.sinceVersion = sinceVersion;
        }

        public boolean isBoolean() {
            return type == FlagType.BOOLEAN;
        }

        public boolean isLong() {
            return type == FlagType.LONG;
        }

        public boolean isFloat() {
            return type == FlagType.FLOAT;
        }
    }

    public static final int CURATED_VERSION = 2;
    public static final List<CuratedFlag> CURATED_FLAGS = new ArrayList<>();
    public static final Map<String, CuratedFlag> FLAG_MAP = new LinkedHashMap<>();
    public static final Map<String, String> CATEGORY_TRIGGERS = new LinkedHashMap<>();

    static {
        CATEGORY_TRIGGERS.put("🤖 Gemini & Ask Photos Search", "⚡ Triggers: Natural language photo search, conversational query engine & Gemini sparkle");
        CATEGORY_TRIGGERS.put("🪄 AI Photo & Video Editor Tools", "⚡ Triggers: Magic Editor lasso selection, AI Enhance V2 & Bluejay AI backend");
        CATEGORY_TRIGGERS.put("🎞️ Create Tab: Motion & Animation", "⚡ Triggers: Animation tool card, burst loop generator & motion photo stabilizer pill");
        CATEGORY_TRIGGERS.put("🧭 Modern Navigation & Filters", "⚡ Triggers: \"On this device\" media filter pill & local photo isolation");
        CATEGORY_TRIGGERS.put("🎬 Create Tab & Reels Remix Hub", "⚡ Triggers: Modern AuraTab storefront, video remix recipes & Reels-style preview cards");
        CATEGORY_TRIGGERS.put("✨ Memories: Explore & Games", "⚡ Triggers: Stacked Memories Explore (Video Lane) feed & Photo Puzzle mini-game card");
        CATEGORY_TRIGGERS.put("⭕ OneGoogle: Subscriber Avatar Rings", "⚡ Triggers: Modern Blue Gemini Aura subscriber ring around avatar");
        initFlags();
    }

    private static void initFlags() {
        // Pre-seeded curated flags removed on feat/microg-re-native;
        // MicroG-RE delivers server flags organically and users may still add custom overrides.
    }

    private static void register(String key, String title, String description, String category, String triggerTarget, FlagType type, Object defaultValue) {
        register(key, title, description, category, triggerTarget, type, defaultValue, 1);
    }

    private static void register(String key, String title, String description, String category, String triggerTarget, FlagType type, Object defaultValue, int sinceVersion) {
        CuratedFlag flag = new CuratedFlag(key, title, description, category, triggerTarget, type, defaultValue, sinceVersion);
        CURATED_FLAGS.add(flag);
        FLAG_MAP.put(key, flag);
    }

    public static String getCategoryTriggerDescription(String category) {
        String trig = CATEGORY_TRIGGERS.get(category);
        return trig != null ? trig : "Controls features and parameters in this subsystem";
    }

    public static List<String> getCategories() {
        List<String> categories = new ArrayList<>();
        for (CuratedFlag f : CURATED_FLAGS) {
            if (!categories.contains(f.category)) {
                categories.add(f.category);
            }
        }
        return categories;
    }

    public static List<CuratedFlag> getFlagsForCategory(String category) {
        List<CuratedFlag> list = new ArrayList<>();
        for (CuratedFlag f : CURATED_FLAGS) {
            if (f.category.equals(category)) {
                list.add(f);
            }
        }
        return list;
    }

    public static void applyCuratedDefaults(SharedPreferences prefs) {
        SharedPreferences.Editor edit = prefs.edit();
        for (CuratedFlag f : CURATED_FLAGS) {
            putFlagDefault(edit, f);
        }
        edit.putBoolean("_presets_loaded", true);
        edit.commit();
    }

    public static int applyCuratedDefaultsSince(SharedPreferences prefs, int lastSeededVersion) {
        int applied = 0;
        SharedPreferences.Editor edit = prefs.edit();
        for (CuratedFlag f : CURATED_FLAGS) {
            if (f.sinceVersion > lastSeededVersion) {
                putFlagDefault(edit, f);
                applied++;
            }
        }
        if (applied > 0) {
            edit.commit();
        }
        return applied;
    }

    private static void putFlagDefault(SharedPreferences.Editor edit, CuratedFlag f) {
        if (f.defaultValue instanceof Boolean) {
            edit.putBoolean(f.key, (Boolean) f.defaultValue);
        } else if (f.defaultValue instanceof Long) {
            edit.putLong(f.key, (Long) f.defaultValue);
        } else if (f.defaultValue instanceof Integer) {
            edit.putInt(f.key, (Integer) f.defaultValue);
        } else if (f.defaultValue instanceof Float) {
            edit.putFloat(f.key, (Float) f.defaultValue);
        } else if (f.defaultValue instanceof String) {
            edit.putString(f.key, (String) f.defaultValue);
        }
    }

    public static void applyAll26Defaults(SharedPreferences prefs) {
        applyCuratedDefaults(prefs);
    }
}
