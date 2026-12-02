package app.morphe.extension.shared.patches;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.Set;
import app.morphe.extension.shared.Logger;

/**
 * Phenotype helper for native MicroG-RE builds.
 * Baseline Phenotype flags and snapshot tokens are served organically by MicroG-RE;
 * startup auto-seeding is disabled so stock MicroG-RE server values apply unmodified
 * unless the user explicitly enables custom overrides or Curated Presets in Settings.
 */
public final class PhenotypeSeedData {

    private PhenotypeSeedData() {}

    public static int restoreOfficialFlags(Context context, SharedPreferences prefs) {
        Logger.printInfo(() -> "PhenotypeSeedData: Baseline handled organically by MicroG-RE");
        return 0;
    }

    public static void restoreOfficialFlags(Context context, SharedPreferences prefs, Set<String> targetFlagNames) {
        if (prefs == null || targetFlagNames == null || targetFlagNames.isEmpty()) return;
        SharedPreferences.Editor edit = prefs.edit();
        for (String name : targetFlagNames) {
            if (name != null && !name.isEmpty()) {
                edit.remove(name);
            }
        }
        edit.commit();
        Logger.printInfo(() -> "PhenotypeSeedData: Removed " + targetFlagNames.size() + " custom override(s) for MicroG-RE baseline sync");
    }

    public static long getAssetCrc(Context context) {
        return 0L;
    }

    public static void ensureSeeded(Context context) {
        // No-op: MicroG-RE syncs and commits Phenotype flags natively on startup.
    }

    public static void syncActiveAccount(Context context) {
        // No-op: MicroG-RE manages Phenotype account bindings and snapshot tokens natively.
    }
}
