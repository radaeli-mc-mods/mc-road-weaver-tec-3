package com.radaeli.roadweaver.compat;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.shiroha233.roadweaver.generation.progress.InitialGenerationProgressTracker;
import net.shiroha233.roadweaver.pathfinding.cache.AccurateSamplingStats;
import net.shiroha233.roadweaver.persistence.WorldgenFingerprintService;

/** Read-only administrator diagnostics for reproducible terrain reports. */
public final class SamplingDiagnostics {
    private SamplingDiagnostics() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("roadweaver").requires(source -> source.hasPermission(2))
                .then(Commands.literal("diagnostics").executes(command -> {
                    var source = command.getSource();
                    var level = source.getLevel();
                    var snapshot = InitialGenerationProgressTracker.snapshot(true);
                    var generator = level.getChunkSource().getGenerator();
                    String settings = "generator=" + generator.getClass().getName();
                    if (generator instanceof NoiseBasedChunkGenerator noise) {
                        var context = SamplingContext.capture(level, noise, level.getChunkSource().randomState());
                        settings += " minY=" + context.noiseSettings().minY() + " height=" + context.noiseSettings().height();
                        try {
                            settings += " fluids=" + FluidPickerProfile.capture(context.fluidPicker(), context.settings(), context.noiseSettings());
                        } catch (IllegalArgumentException unsupported) {
                            settings += " fluids=CPU (" + unsupported.getMessage() + ")";
                        }
                    }
                    final String message = settings + "\nworldgen=" + WorldgenFingerprintService.forLevel(level).namespace()
                            + "\nbackend=" + snapshot.backend() + " device=" + snapshot.deviceName()
                            + " fallback=" + snapshot.fallbackReason() + "\n" + AccurateSamplingStats.backendSnapshot();
                    source.sendSuccess(() -> Component.literal(message), false);
                    return 1;
                })));
    }
}
