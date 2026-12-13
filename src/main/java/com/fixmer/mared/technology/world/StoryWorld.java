package com.fixmer.mared.technology.world;

import com.fixmer.mared.Mared;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.serialization.MapCodec;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

@EventBusSubscriber(modid = Mared.MOD_ID)
public final class StoryWorld {
    private static final DeferredRegister<MapCodec<? extends ChunkGenerator>> GENERATORS =
        DeferredRegister.create(Registries.CHUNK_GENERATOR, Mared.MOD_ID);
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
        DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, Mared.MOD_ID);

    static {
        GENERATORS.register("split_seed", () -> SplitSeedChunkGenerator.CODEC);
        StoryCity.register(ATTACHMENTS);
    }

    private StoryWorld() {}

    public static void register(IEventBus modBus) {
        GENERATORS.register(modBus);
        ATTACHMENTS.register(modBus);
        modBus.addListener(WorldScanPayload::register);
    }

    @SubscribeEvent
    public static void registerCommands(RegisterCommandsEvent event) {
        var scanner = Commands.literal("scan")
            .then(Commands.literal("status").executes(context -> scanStatus(context.getSource())))
            .then(Commands.literal("cancel").executes(context -> cancel(context.getSource())))
            .then(coordinate("x").then(coordinate("z")
                .executes(context -> scan(context, SavedWorldScanner.MAX_RADIUS))
                .then(Commands.argument("radius", IntegerArgumentType.integer(64, SavedWorldScanner.MAX_RADIUS))
                    .executes(context -> scan(context, IntegerArgumentType.getInteger(context, "radius"))))));
        event.getDispatcher().register(Commands.literal("maredworld").requires(source -> source.hasPermission(2))
            .then(scanner).then(assembly("assembly")).then(assembly("city")));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> placement(String command, boolean commit) {
        return Commands.literal(command).then(coordinate("x").then(coordinate("z")
            .executes(context -> plan(context, StoryCity.DEFAULT, commit))
            .then(Commands.argument("template", ResourceLocationArgument.id())
                .executes(context -> plan(context, ResourceLocationArgument.getId(context, "template"), commit)))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> assembly(String name) {
        return Commands.literal(name)
            .then(Commands.literal("status").executes(context -> cityStatus(context.getSource())))
            .then(Commands.literal("unlock").executes(context -> {
                StoryCity.get(context.getSource().getLevel()).unlock();
                return cityStatus(context.getSource());
            }))
            .then(Commands.literal("retry").executes(context -> {
                StoryCity.get(context.getSource().getLevel()).retry();
                return cityStatus(context.getSource());
            }))
            .then(Commands.literal("pause").executes(context -> pause(context.getSource(), true)))
            .then(Commands.literal("resume").executes(context -> pause(context.getSource(), false)))
            .then(Commands.literal("archive").executes(context -> archive(context.getSource())))
            .then(placement("check", false))
            .then(placement("plan", true));
    }

    private static int pause(CommandSourceStack source, boolean pause) {
        StoryCity.get(source.getLevel()).pause(pause);
        return cityStatus(source);
    }

    private static int archive(CommandSourceStack source) {
        try {
            StoryCity.get(source.getLevel()).archive(source.getLevel());
            source.sendSuccess(() -> Component.translatable("mared.world.city.archived"), false);
            return 1;
        } catch (IllegalStateException failure) {
            source.sendFailure(Component.translatable("mared.world.city.rejected", failure.getMessage()));
            return 0;
        }
    }

    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, Integer> coordinate(String name) {
        return Commands.argument(name, IntegerArgumentType.integer(-30_000_000, 30_000_000));
    }

    @SubscribeEvent
    public static void tick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (level.dimension() == Level.OVERWORLD) StoryCity.get(level).tick(level);
        SavedWorldScanner.tick(level);
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) SavedWorldScanner.stop(level);
    }

    private static int scan(CommandContext<CommandSourceStack> context, int radius) {
        var source = context.getSource();
        int x = IntegerArgumentType.getInteger(context, "x"), z = IntegerArgumentType.getInteger(context, "z");
        if (!SavedWorldScanner.start(source, x, z, radius)) {
            source.sendFailure(Component.translatable("mared.world.scan.busy"));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable("mared.world.scan.started", x, z, radius), false);
        return 1;
    }

    private static int scanStatus(CommandSourceStack source) {
        String state = SavedWorldScanner.status(source.getLevel());
        source.sendSuccess(() -> state.isEmpty() ? Component.translatable("mared.world.scan.idle")
            : Component.translatable("mared.world.scan.status", state), false);
        return state.isEmpty() ? 0 : 1;
    }

    private static int cancel(CommandSourceStack source) {
        if (!SavedWorldScanner.cancel(source.getLevel())) return scanStatus(source);
        source.sendSuccess(() -> Component.translatable("mared.world.scan.cancelled"), false);
        return 1;
    }

    private static int plan(CommandContext<CommandSourceStack> context, ResourceLocation template, boolean commit) {
        var source = context.getSource();
        if (source.getLevel().dimension() != Level.OVERWORLD) {
            source.sendFailure(Component.translatable("mared.world.city.overworld"));
            return 0;
        }
        try {
            int x = IntegerArgumentType.getInteger(context, "x"), z = IntegerArgumentType.getInteger(context, "z");
            if (commit) {
                StoryCity.get(source.getLevel()).schedule(source.getLevel(), x, z, template);
                return cityStatus(source);
            }
            var fit = StoryCity.check(source.getLevel(), x, z, template);
            source.sendSuccess(() -> Component.translatable("mared.world.city.fit", template.toString(), fit.origin().getX(),
                fit.origin().getY(), fit.origin().getZ(), fit.pieces(), fit.chunks(), fit.phases()), false);
            return 1;
        } catch (IllegalArgumentException | IllegalStateException unsuitable) {
            source.sendFailure(Component.translatable("mared.world.city.rejected", unsuitable.getMessage()));
            return 0;
        }
    }

    private static int cityStatus(CommandSourceStack source) {
        StoryCity city = StoryCity.get(source.getLevel());
        var plan = city.plan();
        if (plan == null) {
            source.sendSuccess(() -> Component.translatable(city.mayAutoSchedule() && StoryCity.active(source.getLevel())
                ? "mared.world.city.searching" : "mared.world.city.unplanned"), false);
            return 0;
        }
        var origin = plan.origin();
        source.sendSuccess(() -> Component.translatable("mared.world.city.status", plan.template().toString(),
            origin.getX(), origin.getY(), origin.getZ(), city.status()), false);
        return 1;
    }
}
