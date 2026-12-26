/* Checks that the worldgen fingerprint is stable for equal inputs and changes with the generation inputs. */
package net.shiroha233.roadweaver.persistence;

import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunctions;
import net.minecraft.nbt.NbtOps;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertSame;

class WorldgenFingerprintServiceTest {
    private static HolderLookup.Provider registries;
    private static int dataVersion;

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        registries = VanillaRegistries.createWorldLookup();
        dataVersion = SharedConstants.getCurrentVersion().getDataVersion().getVersion();
    }

    @Test
    void fingerprintIsStableForSameWorldgenInputs() {
        Holder<NoiseGeneratorSettings> overworld = noiseSettings(NoiseGeneratorSettings.OVERWORLD);

        WorldgenFingerprint first = WorldgenFingerprintService.create(
                Level.OVERWORLD.location(),
                0x5EED_1234_ABCDL,
                "minecraft:noise|test",
                registries,
                overworld,
                dataVersion,
                WorldgenFingerprintService.CURRENT_SCHEMA_VERSION);
        WorldgenFingerprint second = WorldgenFingerprintService.create(
                Level.OVERWORLD.location(),
                0x5EED_1234_ABCDL,
                "minecraft:noise|test",
                registries,
                overworld,
                dataVersion,
                WorldgenFingerprintService.CURRENT_SCHEMA_VERSION);

        assertEquals(first, second);
    }

    @Test
    void fingerprintChangesWhenSeedOrNoiseSettingsChange() {
        Holder<NoiseGeneratorSettings> overworld = noiseSettings(NoiseGeneratorSettings.OVERWORLD);
        Holder<NoiseGeneratorSettings> nether = noiseSettings(NoiseGeneratorSettings.NETHER);

        WorldgenFingerprint baseline = WorldgenFingerprintService.create(
                Level.OVERWORLD.location(),
                12345L,
                "minecraft:noise|test",
                registries,
                overworld,
                dataVersion,
                WorldgenFingerprintService.CURRENT_SCHEMA_VERSION);
        WorldgenFingerprint differentSeed = WorldgenFingerprintService.create(
                Level.OVERWORLD.location(),
                12346L,
                "minecraft:noise|test",
                registries,
                overworld,
                dataVersion,
                WorldgenFingerprintService.CURRENT_SCHEMA_VERSION);
        WorldgenFingerprint differentSettings = WorldgenFingerprintService.create(
                Level.NETHER.location(),
                12345L,
                "minecraft:noise|test",
                registries,
                nether,
                dataVersion,
                WorldgenFingerprintService.CURRENT_SCHEMA_VERSION);

        assertNotEquals(baseline.namespace(), differentSeed.namespace());
        assertNotEquals(baseline.namespace(), differentSettings.namespace());
    }

    @Test
    void nestedDirectHoldersAreSerializableWithoutChangingTheLiveGraph() {
        NoiseGeneratorSettings original = noiseSettings(NoiseGeneratorSettings.OVERWORLD).value();
        NoiseGeneratorSettings nested = withNestedDensity(original, 0.25F);
        var ops = registries.createSerializationContext(NbtOps.INSTANCE);
        assertThrows(UnsupportedOperationException.class,
                () -> NoiseGeneratorSettings.DIRECT_CODEC.encodeStart(ops, nested));
        DensityFunction live = nested.noiseRouter().finalDensity();

        WorldgenFingerprint first = fingerprint(nested);
        assertEquals(first, fingerprint(nested));
        assertNotEquals(first, fingerprint(withNestedDensity(original, 0.5F)));
        assertSame(live, nested.noiseRouter().finalDensity());
    }

    private static NoiseGeneratorSettings withNestedDensity(NoiseGeneratorSettings settings, float value) {
        DensityFunction nested = new DensityFunctions.HolderHolder(Holder.direct(
                new DensityFunctions.HolderHolder(Holder.direct(DensityFunctions.constant(value)))));
        var router = new NoiseRouter(nested, nested, nested, nested, nested, nested, nested, nested);
        return new NoiseGeneratorSettings(settings.noiseSettings(), settings.defaultBlock(), settings.defaultFluid(),
                router, settings.materialRule(), settings.spawnTarget(), settings.seaLevel(),
                settings.disableMobGeneration(), settings.aquifers(), settings.useLegacyRandomSource(),
                settings.debugFunctions());
    }

    private static WorldgenFingerprint fingerprint(NoiseGeneratorSettings settings) {
        return WorldgenFingerprintService.create(Level.OVERWORLD.location(), 12345L, "minecraft:noise|test",
                registries, Holder.direct(settings), dataVersion, WorldgenFingerprintService.CURRENT_SCHEMA_VERSION);
    }

    private static Holder<NoiseGeneratorSettings> noiseSettings(net.minecraft.resources.ResourceKey<NoiseGeneratorSettings> key) {
        return registries.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(key);
    }
}
