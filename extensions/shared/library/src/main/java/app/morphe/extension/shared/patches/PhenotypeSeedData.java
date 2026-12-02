package app.morphe.extension.shared.patches;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.Set;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.patches.flags.PhotoFlagsRegistry;

/**
 * Curated Morphe Phenotype helper for native MicroG-RE builds.
 * Baseline Phenotype flags and snapshot tokens are served organically by MicroG-RE;
 * this helper only removes explicit custom overrides on reset and applies newly added
 * curated Morphe feature flags once per curated version without forging snapshot tokens.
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
        if (context == null) return;
        SharedPreferences seedPrefs = context.getSharedPreferences("morphe_seed_meta", Context.MODE_PRIVATE);
        int seededCuratedVersion = seedPrefs.getInt("seeded_curated_version", 0);
        int currentCuratedVersion = PhotoFlagsRegistry.CURATED_VERSION;
        if (seededCuratedVersion >= currentCuratedVersion) {
            return;
        }

        SharedPreferences phenoPrefs = context.getSharedPreferences(
            "com.google.android.apps.photos.phenotype", Context.MODE_PRIVATE);
        int added = PhotoFlagsRegistry.applyCuratedDefaultsSince(phenoPrefs, seededCuratedVersion);
        seedPrefs.edit()
            .putInt("seeded_curated_version", currentCuratedVersion)
            .commit();

        final int finalAdded = added;
        Logger.printInfo(() -> "PhenotypeSeedData: Applied " + finalAdded + " curated Morphe flags (v" +
            seededCuratedVersion + " -> v" + currentCuratedVersion + "); baseline served by MicroG-RE");
    }

    public static void syncActiveAccount(Context context) {
        // No-op: MicroG-RE manages Phenotype account bindings and snapshot tokens natively.
    }
}
