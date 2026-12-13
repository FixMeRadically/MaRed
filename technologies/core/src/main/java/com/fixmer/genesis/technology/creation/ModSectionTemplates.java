package com.fixmer.genesis.technology.creation;

import com.fixmer.genesis.technology.scripts.JavaFileTemplate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class ModSectionTemplates {
    public enum Kind {
        BLOCK, ENTITY, BLOCK_MODEL, ITEM_MODEL, ANIMATION, ANIMATION_CLIP, CONFIG, TRANSLATION, RECIPE, STORY_ASSEMBLY;
        public String key() { return "mared.mods.template." + name().toLowerCase(Locale.ROOT); }
    }

    public record Bundle(String mainFile, Map<String, String> files) {}

    private ModSectionTemplates() {}

    public static List<Kind> forSection(String section) {
        return switch (section) {
            case "blocks" -> List.of(Kind.BLOCK, Kind.BLOCK_MODEL);
            case "entities" -> List.of(Kind.ENTITY);
            case "models" -> List.of(Kind.BLOCK_MODEL, Kind.ITEM_MODEL);
            case "animations" -> List.of(Kind.ANIMATION, Kind.ANIMATION_CLIP);
            case "configs" -> List.of(Kind.CONFIG);
            case "resources" -> List.of(Kind.TRANSLATION, Kind.RECIPE, Kind.STORY_ASSEMBLY);
            default -> List.of();
        };
    }

    public static Bundle create(Kind kind, String id) {
        if (id == null || !id.matches("[a-z][a-z0-9_]{1,63}:[a-z][a-z0-9_]{0,62}"))
            throw new IllegalArgumentException("Expected mod_id:entry_name");
        String[] parts = id.split(":", 2);
        String namespace = parts[0];
        String name = parts[1];
        String packageRoot = "mared.generated." + namespace;
        if (!JavaFileTemplate.validTypePath(packageRoot.replace('.', '/') + "/Entry.java")) {
            throw new IllegalArgumentException("Expected a valid Java package");
        }
        var typeName = new StringBuilder();
        for (String part : name.split("_")) {
            if (!part.isEmpty()) typeName.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        String type = typeName.toString();
        String assets = "src/main/resources/assets/" + namespace + "/";
        String data = "src/main/resources/data/" + namespace + "/";
        var files = new LinkedHashMap<String, String>();
        String main = switch (kind) {
            case BLOCK -> {
                String path = java(files, packageRoot + ".blocks", type + "Block", BLOCK, namespace, name);
                files.put(assets + "blockstates/" + name + ".json", """
                        { "variants": { "": { "model": "%s:block/%s" } } }
                        """.formatted(namespace, name));
                files.put(assets + "models/block/" + name + ".json", BLOCK_MODEL);
                files.put(assets + "models/item/" + name + ".json",
                        "{ \"parent\": \"" + namespace + ":block/" + name + "\" }\n");
                files.put(data + "loot_table/blocks/" + name + ".json", """
                        { "type": "minecraft:block", "pools": [
                          { "rolls": 1, "entries": [{ "type": "minecraft:item", "name": "%s" }],
                            "conditions": [{ "condition": "minecraft:survives_explosion" }] }
                        ] }
                        """.formatted(id));
                yield path;
            }
            case ENTITY -> java(files, packageRoot + ".entities", type + "Entity", ENTITY, namespace, name);
            case BLOCK_MODEL -> put(files, assets + "models/block/" + name + ".json", BLOCK_MODEL);
            case ITEM_MODEL -> put(files, assets + "models/item/" + name + ".json", """
                    { "parent": "minecraft:item/generated", "textures": { "layer0": "minecraft:item/stick" } }
                    """);
            case ANIMATION -> java(files, packageRoot + ".animations", type + "Animation", ANIMATION, namespace, name);
            case ANIMATION_CLIP -> put(files, assets + "animations/" + name + ".animation.json", """
                    {
                      "format_version": "1.8.0",
                      "animations": {
                        "animation.%s.%s": {
                          "loop": true, "animation_length": 1.0,
                          "bones": { "body": { "rotation": {
                            "0.0": [0, 0, 0], "0.5": [0, 45, 0], "1.0": [0, 0, 0]
                          } } }
                        }
                      }
                    }
                    """.formatted(namespace, name));
            case CONFIG -> java(files, packageRoot + ".configs", type + "Config", CONFIG, namespace, name);
            case TRANSLATION -> put(files, assets + "lang/" + name + ".json", """
                    { "itemGroup.%s.main": "%s" }
                    """.formatted(namespace, type));
            case RECIPE -> put(files, data + "recipe/" + name + ".json", """
                    { "type": "minecraft:crafting_shapeless", "ingredients": [{ "item": "minecraft:dirt" }],
                      "result": { "id": "minecraft:clay_ball", "count": 1 } }
                    """);
            case STORY_ASSEMBLY -> put(files, data + "story_assemblies/" + name + ".json", """
                    {
                      "phase_items": ["minecraft:torch", "minecraft:iron_ingot"],
                      "pieces": [
                        {"template": "mared:crossroads/lookout", "x": 0, "z": 0, "anchor": "terrain", "phase": 2},
                        {"template": "mared:crossroads/commons", "x": 12, "z": 0, "rotation": 90, "anchor": "terrain", "phase": 3}
                      ]
                    }
                    """);
        };
        return new Bundle(main, Map.copyOf(files));
    }

    private static String java(Map<String, String> files, String pkg, String type, String template, String mod, String name) {
        return put(files, "src/main/java/" + pkg.replace('.', '/') + "/" + type + ".java",
                "package " + pkg + ";\n\n" + template.formatted(type, mod, name));
    }

    private static String put(Map<String, String> files, String path, String text) {
        files.put(path, text);
        return path;
    }

    private static final String BLOCK_MODEL = """
            { "parent": "minecraft:block/cube_all", "textures": { "all": "minecraft:block/stone" } }
            """;

    private static final String BLOCK = """
            import net.minecraft.world.level.block.Block;
            import net.minecraft.world.level.block.state.BlockBehaviour;
            import net.neoforged.bus.api.IEventBus;
            import net.neoforged.neoforge.registries.DeferredBlock;
            import net.neoforged.neoforge.registries.DeferredRegister;

            public final class %1$s {
                private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks("%2$s");
                private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems("%2$s");
                public static final DeferredBlock<Block> BLOCK = BLOCKS.registerSimpleBlock("%3$s",
                        BlockBehaviour.Properties.of().strength(2f));

                private %1$s() {}

                // Call once from the @Mod constructor with its mod event bus.
                public static void register(IEventBus modBus) {
                    ITEMS.registerSimpleBlockItem(BLOCK);
                    BLOCKS.register(modBus);
                    ITEMS.register(modBus);
                }
            }
            """;

    private static final String ENTITY = """
            import net.minecraft.core.registries.Registries;
            import net.minecraft.world.entity.EntityType;
            import net.minecraft.world.entity.MobCategory;
            import net.minecraft.world.entity.animal.Pig;
            import net.minecraft.world.level.Level;
            import net.neoforged.bus.api.IEventBus;
            import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
            import net.neoforged.neoforge.registries.DeferredHolder;
            import net.neoforged.neoforge.registries.DeferredRegister;

            public final class %1$s extends Pig {
                private static final DeferredRegister<EntityType<?>> TYPES =
                        DeferredRegister.create(Registries.ENTITY_TYPE, "%2$s");
                public static final DeferredHolder<EntityType<?>, EntityType<%1$s>> TYPE =
                        TYPES.register("%3$s", () -> EntityType.Builder.<%1$s>of(%1$s::new, MobCategory.CREATURE)
                                .sized(.9f, .9f).build("%2$s:%3$s"));

                private %1$s(EntityType<? extends Pig> type, Level level) { super(type, level); }

                // Call once from the @Mod constructor with its mod event bus. Test with /summon %2$s:%3$s.
                public static void register(IEventBus modBus) {
                    TYPES.register(modBus);
                    modBus.addListener((EntityAttributeCreationEvent event) -> event.put(TYPE.get(), Pig.createAttributes().build()));
                }

                @net.neoforged.fml.common.EventBusSubscriber(modid = "%2$s", value = net.neoforged.api.distmarker.Dist.CLIENT,
                        bus = net.neoforged.fml.common.EventBusSubscriber.Bus.MOD)
                public static final class Client {
                    @net.neoforged.bus.api.SubscribeEvent
                    public static void renderers(net.neoforged.neoforge.client.event.EntityRenderersEvent.RegisterRenderers event) {
                        event.registerEntityRenderer(TYPE.get(), net.minecraft.client.renderer.entity.PigRenderer::new);
                    }
                }
            }
            """;

    private static final String ANIMATION = """
            import net.minecraft.client.animation.AnimationChannel;
            import net.minecraft.client.animation.AnimationDefinition;
            import net.minecraft.client.animation.Keyframe;
            import net.minecraft.client.animation.KeyframeAnimations;

            public final class %1$s {
                private %1$s() {}

                // Rename "body" to match a part in your model.
                public static final AnimationDefinition LOOP = AnimationDefinition.Builder.withLength(1f)
                        .looping().addAnimation("body", new AnimationChannel(AnimationChannel.Targets.ROTATION,
                                new Keyframe(0f, KeyframeAnimations.degreeVec(0, 0, 0), AnimationChannel.Interpolations.LINEAR),
                                new Keyframe(.5f, KeyframeAnimations.degreeVec(0, 25, 0), AnimationChannel.Interpolations.LINEAR),
                                new Keyframe(1f, KeyframeAnimations.degreeVec(0, 0, 0), AnimationChannel.Interpolations.LINEAR)))
                        .build();
            }
            """;

    private static final String CONFIG = """
            import net.neoforged.fml.ModContainer;
            import net.neoforged.fml.config.ModConfig;
            import net.neoforged.neoforge.common.ModConfigSpec;

            public final class %1$s {
                private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();
                public static final ModConfigSpec.BooleanValue ENABLED = BUILDER.define("enabled", true);
                public static final ModConfigSpec.IntValue LIMIT = BUILDER.defineInRange("limit", 16, 1, 128);
                private static final ModConfigSpec SPEC = BUILDER.build();

                private %1$s() {}

                public static void register(ModContainer container) {
                    container.registerConfig(ModConfig.Type.COMMON, SPEC, "%2$s-%3$s.toml");
                }
            }
            """;
}
