import android.content.Context;
import android.content.SharedPreferences;
import app.morphe.extension.shared.patches.PhenotypeFlagManager;
import app.morphe.extension.shared.patches.PhenotypeSeedData;
import app.morphe.extension.shared.patches.flags.PhotoFlagsRegistry;
import app.morphe.extension.shared.patches.flags.PhotoFlagsRegistry.CuratedFlag;
import app.morphe.extension.shared.patches.flags.PhotoFlagsRegistry.FlagType;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashSet;
import java.util.Set;

public final class FlagsAndSeederTest {
    private static int checks = 0;

    private static void check(boolean ok, String msg) {
        checks++;
        if (!ok) throw new AssertionError(msg);
    }

    public static void main(String[] args) throws Exception {
        // 1. Validate curated flag registry consistency
        check(PhotoFlagsRegistry.CURATED_FLAGS.size() == PhotoFlagsRegistry.FLAG_MAP.size(),
                "Duplicate keys in PhotoFlagsRegistry: list=" + PhotoFlagsRegistry.CURATED_FLAGS.size()
                        + " map=" + PhotoFlagsRegistry.FLAG_MAP.size());
        check(PhotoFlagsRegistry.CURATED_FLAGS.size() >= 20, "Unexpectedly few curated flags");

        Set<String> seenKeys = new HashSet<>();
        for (CuratedFlag f : PhotoFlagsRegistry.CURATED_FLAGS) {
            check(f.key != null && !f.key.isBlank(), "Empty flag key");
            check(seenKeys.add(f.key), "Duplicate curated flag key: " + f.key);
            check(f.title != null && !f.title.isBlank(), "Empty title for " + f.key);
            check(f.category != null && !f.category.isBlank(), "Empty category for " + f.key);
            check(f.sinceVersion >= 1 && f.sinceVersion <= PhotoFlagsRegistry.CURATED_VERSION,
                    "Invalid sinceVersion " + f.sinceVersion + " on " + f.key);
            if (f.type == FlagType.BOOLEAN) check(f.defaultValue instanceof Boolean, "Expected Boolean for " + f.key);
            else if (f.type == FlagType.LONG) check(f.defaultValue instanceof Long, "Expected Long for " + f.key);
            else if (f.type == FlagType.STRING) check(f.defaultValue instanceof String, "Expected String for " + f.key);
            else if (f.type == FlagType.FLOAT) check(f.defaultValue instanceof Float, "Expected Float for " + f.key);
        }

        // 2. Validate PhenotypeSeedData against real asset XML + override preservation
        Path tmp = Files.createTempDirectory("morphe-flags-test");
        try {
            File assetsDir = Paths.get("extensions/shared/library/src/main/assets").toFile();
            Context ctx = new Context(tmp.toFile(), assetsDir);
            SharedPreferences pheno = ctx.getSharedPreferences("com.google.android.apps.photos.phenotype", Context.MODE_PRIVATE);

            // Simulate pre-existing user custom override before initial seed / asset CRC update
            Set<String> customKeys = new HashSet<>();
            customKeys.add("45724258"); // Ask Photos custom override
            pheno.edit()
                    .putStringSet(PhenotypeFlagManager.CUSTOM_FLAGS_KEY, customKeys)
                    .putBoolean("45724258", false)
                    .commit();

            long crc = PhenotypeSeedData.getAssetCrc(ctx);
            check(crc != 0L, "Real phenotype.xml asset missing or empty");

            PhenotypeSeedData.ensureSeeded(ctx);
            check(pheno.getBoolean("_presets_loaded", false), "_presets_loaded must be true after ensureSeeded");
            check(pheno.getAll().size() > 2000,
                    "Expected >2000 seeded official phenotype flags, got " + pheno.getAll().size());
            check(!pheno.getBoolean("45724258", true),
                    "Custom flag override must be preserved across seed/asset upgrade");
            check(pheno.getBoolean("45763041", false),
                    "Curated v2 flag (Memories Explore) must be seeded on initial seed");

            // 3. Verify incremental curated version bump adds only sinceVersion > 1 flags without overwriting v1 user edits
            pheno.edit().putBoolean("45763041", false).putBoolean("3013", false).commit();
            int added = PhotoFlagsRegistry.applyCuratedDefaultsSince(pheno, 1);
            check(added >= 2, "Expected >=2 v2 curated flags, got " + added);
            check(pheno.getBoolean("45763041", false), "v2 curated flag must be seeded on version bump");
            check(!pheno.getBoolean("3013", true), "v1 flag should not be overwritten by applyCuratedDefaultsSince(1)");
        } finally {
            Files.walk(tmp).sorted((a, b) -> b.compareTo(a)).forEach(p -> {
                try { Files.deleteIfExists(p); } catch (Exception ignored) {}
            });
        }
        System.out.println("Passed " + checks + " flags & seeder checks.");
    }
}
