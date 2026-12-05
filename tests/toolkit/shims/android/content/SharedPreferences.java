package android.content;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public interface SharedPreferences {
    Map<String, ?> getAll();
    String getString(String key, String defValue);
    Set<String> getStringSet(String key, Set<String> defValues);
    int getInt(String key, int defValue);
    long getLong(String key, long defValue);
    float getFloat(String key, float defValue);
    boolean getBoolean(String key, boolean defValue);
    boolean contains(String key);
    Editor edit();

    interface Editor {
        Editor putString(String key, String value);
        Editor putStringSet(String key, Set<String> values);
        Editor putInt(String key, int value);
        Editor putLong(String key, long value);
        Editor putFloat(String key, float value);
        Editor putBoolean(String key, boolean value);
        Editor remove(String key);
        Editor clear();
        boolean commit();
        void apply();
    }

    final class InMemory implements SharedPreferences {
        private final Map<String, Object> data = new ConcurrentHashMap<>();

        @Override public Map<String, ?> getAll() { return new HashMap<>(data); }
        @Override public String getString(String k, String d) {
            Object v = data.get(k); return v instanceof String ? (String) v : d;
        }
        @Override @SuppressWarnings("unchecked") public Set<String> getStringSet(String k, Set<String> d) {
            Object v = data.get(k); return v instanceof Set ? new HashSet<>((Set<String>) v) : d;
        }
        @Override public int getInt(String k, int d) {
            Object v = data.get(k);
            if (v instanceof Integer) return (Integer) v;
            if (v != null && !(v instanceof Number)) throw new ClassCastException(v.getClass().getName());
            return d;
        }
        @Override public long getLong(String k, long d) {
            Object v = data.get(k); return v instanceof Long ? (Long) v : d;
        }
        @Override public float getFloat(String k, float d) {
            Object v = data.get(k); return v instanceof Float ? (Float) v : d;
        }
        @Override public boolean getBoolean(String k, boolean d) {
            Object v = data.get(k); return v instanceof Boolean ? (Boolean) v : d;
        }
        @Override public boolean contains(String k) { return data.containsKey(k); }

        @Override public Editor edit() {
            return new Editor() {
                private final Map<String, Object> pending = new HashMap<>();
                private final Set<String> removals = new HashSet<>();
                private boolean clearAll = false;

                @Override public Editor putString(String k, String v) {
                    if (v == null) removals.add(k); else pending.put(k, v); return this;
                }
                @Override public Editor putStringSet(String k, Set<String> v) {
                    if (v == null) removals.add(k); else pending.put(k, new HashSet<>(v)); return this;
                }
                @Override public Editor putInt(String k, int v) { pending.put(k, v); return this; }
                @Override public Editor putLong(String k, long v) { pending.put(k, v); return this; }
                @Override public Editor putFloat(String k, float v) { pending.put(k, v); return this; }
                @Override public Editor putBoolean(String k, boolean v) { pending.put(k, v); return this; }
                @Override public Editor remove(String k) { removals.add(k); pending.remove(k); return this; }
                @Override public Editor clear() { clearAll = true; pending.clear(); removals.clear(); return this; }
                @Override public boolean commit() {
                    if (clearAll) data.clear();
                    for (String r : removals) data.remove(r);
                    data.putAll(pending);
                    return true;
                }
                @Override public void apply() { commit(); }
            };
        }
    }
}
