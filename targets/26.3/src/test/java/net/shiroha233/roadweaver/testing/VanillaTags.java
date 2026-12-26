package net.shiroha233.roadweaver.testing;

import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.tags.TagLoader;


/** The height map predicates read block tags, which a plain bootstrap leaves empty. */
public final class VanillaTags {
    private VanillaTags() {
    }

    public static void bind() {
        try (MultiPackResourceManager resources = new MultiPackResourceManager(PackType.SERVER_DATA,
                java.util.List.of(ServerPacksSource.createVanillaPackSource().fullResources()))) {
            TagLoader.loadTagsForExistingRegistries(resources,
                    RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY))
                    .forEach(Registry.PendingTags::apply);
        }
    }
}
