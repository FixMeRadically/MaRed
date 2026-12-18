package com.fixmer.genesis.technology.creation;

import com.fixmer.genesis.technology.scripts.JavaFileTemplate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class ModSectionTemplates {
    public enum Kind {
        BLOCK, ITEM, FOOD, SWORD, PICKAXE, MATERIAL, COMMAND, ENTITY, BLOCK_MODEL, ITEM_MODEL,
        ANIMATION, ANIMATION_CLIP, CONFIG, TRANSLATION, RECIPE, SHAPED, SMELTING, ITEM_TAG, BLOCK_TAG,
        ADVANCEMENT, LOOT, STORY_ASSEMBLY;
        public String key() { return "mared.mods.template." + name().toLowerCase(Locale.ROOT); }
    }

    public record Bundle(String mainFile, Map<String, String> files) {}

    private ModSectionTemplates() {}

    public static List<Kind> forSection(String section) {
        return switch (section) {
            case "scripts" -> List.of(Kind.COMMAND);
            case "items" -> List.of(Kind.MATERIAL, Kind.ITEM, Kind.FOOD, Kind.SWORD, Kind.PICKAXE, Kind.ITEM_MODEL);
            case "data" -> List.of(Kind.RECIPE, Kind.SHAPED, Kind.SMELTING, Kind.ITEM_TAG, Kind.BLOCK_TAG,
                    Kind.ADVANCEMENT, Kind.LOOT, Kind.STORY_ASSEMBLY);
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
        return create(kind, id, defaults(kind));
    }

    /** Values are resource identifiers, never Java fragments supplied by the editor. */
    public static List<String> defaults(Kind kind) {
        return switch (kind) {
            case MATERIAL -> List.of("minecraft:raw_iron", "minecraft:item/iron_ingot", "minecraft:block/iron_block");
            case RECIPE -> List.of("minecraft:dirt", "minecraft:clay_ball");
            case SHAPED -> List.of("minecraft:stone", "minecraft:stone_bricks");
            case SMELTING -> List.of("minecraft:cobblestone", "minecraft:stone");
            case ITEM_TAG, ADVANCEMENT, LOOT -> List.of("minecraft:iron_ingot");
            case BLOCK_TAG -> List.of("minecraft:stone");
            case BLOCK, BLOCK_MODEL -> List.of("minecraft:block/stone");
            case ITEM, ITEM_MODEL -> List.of("minecraft:item/stick");
            case FOOD -> List.of("minecraft:item/apple");
            case SWORD -> List.of("minecraft:item/iron_sword");
            case PICKAXE -> List.of("minecraft:item/iron_pickaxe");
            default -> List.of();
        };
    }

    public static boolean validResource(String value) {
        return value != null && value.length() <= 192 && value.matches("[a-z0-9_][a-z0-9_.-]*:[a-z0-9_-][a-z0-9_./-]*")
                && !value.contains("..") && !value.contains("//") && !value.contains("/.") && !value.endsWith("/");
    }

    public static Bundle create(Kind kind, String id, List<String> inputs) {
        if (inputs.size() != defaults(kind).size() || !inputs.stream().allMatch(ModSectionTemplates::validResource))
            throw new IllegalArgumentException("Invalid resource");
        String input = inputs.isEmpty() ? "" : inputs.getFirst();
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
            case MATERIAL -> {
                String ingotId = id + "_ingot", blockId = id + "_block";
                var ingot = create(Kind.ITEM, ingotId, List.of(inputs.get(1)));
                files.putAll(ingot.files());
                files.putAll(create(Kind.BLOCK, blockId, List.of(inputs.get(2))).files());
                files.putAll(create(Kind.SMELTING, id + "_smelt", List.of(input, ingotId)).files());
                files.put(data + "recipe/" + name + "_pack.json", """
                        { "type": "minecraft:crafting_shaped", "pattern": ["###", "###", "###"],
                          "key": { "#": { "item": "%s" } }, "result": { "id": "%s" } }
                        """.formatted(ingotId, blockId));
                files.put(data + "recipe/" + name + "_unpack.json", """
                        { "type": "minecraft:crafting_shapeless", "ingredients": [{ "item": "%s" }],
                          "result": { "id": "%s", "count": 9 } }
                        """.formatted(blockId, ingotId));
                files.put(data + "advancement/" + name + "_recipes.json", """
                        { "criteria": { "found": { "trigger": "minecraft:inventory_changed",
                          "conditions": { "items": [{ "items": ["%s", "%s", "%s"] }] } } },
                          "rewards": { "recipes": ["%s_smelt", "%s_pack", "%s_unpack"] } }
                        """.formatted(input, ingotId, blockId, id, id, id));
                yield ingot.mainFile();
            }
            case BLOCK -> {
                String path = java(files, packageRoot + ".blocks", type + "Block", BLOCK, namespace, name);
                files.put(assets + "blockstates/" + name + ".json", """
                        { "variants": { "": { "model": "%s:block/%s" } } }
                        """.formatted(namespace, name));
                files.put(assets + "models/block/" + name + ".json", BLOCK_MODEL.replace("minecraft:block/stone", input));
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
            case ITEM, FOOD, SWORD, PICKAXE -> {
                boolean tool = kind == Kind.SWORD || kind == Kind.PICKAXE;
                String expression = switch (kind) {
                    case FOOD -> "new Item(new Item.Properties().food(new net.minecraft.world.food.FoodProperties.Builder().nutrition(4).saturationModifier(.3f).build()))";
                    case SWORD -> "new SwordItem(Tiers.IRON, new Item.Properties().attributes(SwordItem.createAttributes(Tiers.IRON, 3, -2.4F)))";
                    case PICKAXE -> "new PickaxeItem(Tiers.IRON, new Item.Properties().attributes(PickaxeItem.createAttributes(Tiers.IRON, 1F, -2.8F)))";
                    default -> "new Item(new Item.Properties())";
                };
                String path = java(files, packageRoot + ".items", type + "ItemEntry",
                        ITEM.replace("$factory", expression).replace("$tab", switch (kind) {
                            case FOOD -> "FOOD_AND_DRINKS";
                            case SWORD -> "COMBAT";
                            case PICKAXE -> "TOOLS_AND_UTILITIES";
                            default -> "INGREDIENTS";
                        }), namespace, name);
                files.put(assets + "models/item/" + name + ".json", itemModel(input, tool));
                yield path;
            }
            case COMMAND -> java(files, packageRoot + ".commands", type + "Command", COMMAND, namespace, name);
            case ENTITY -> java(files, packageRoot + ".entities", type + "Entity", ENTITY, namespace, name);
            case BLOCK_MODEL -> put(files, assets + "models/block/" + name + ".json", BLOCK_MODEL.replace("minecraft:block/stone", input));
            case ITEM_MODEL -> put(files, assets + "models/item/" + name + ".json", itemModel(input, false));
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
            case RECIPE, SHAPED, SMELTING -> put(files, data + "recipe/" + name + ".json", (switch (kind) {
                case SHAPED -> """
                        { "type": "minecraft:crafting_shaped", "pattern": ["##", "##"],
                          "key": { "#": { "item": "%s" } }, "result": { "id": "%s", "count": 4 } }
                        """;
                case SMELTING -> """
                        { "type": "minecraft:smelting", "ingredient": { "item": "%s" },
                          "result": { "id": "%s" }, "experience": 0.1, "cookingtime": 200 }
                        """;
                default -> """
                        { "type": "minecraft:crafting_shapeless", "ingredients": [{ "item": "%s" }],
                          "result": { "id": "%s", "count": 1 } }
                        """;
            }).formatted(input, inputs.get(1)));
            case ITEM_TAG, BLOCK_TAG -> put(files, data + "tags/" + (kind == Kind.ITEM_TAG ? "item/" : "block/") + name + ".json", """
                    { "replace": false, "values": ["%s"] }
                    """.formatted(input));
            case ADVANCEMENT -> put(files, data + "advancement/" + name + ".json", """
                    { "criteria": { "found": { "trigger": "minecraft:inventory_changed",
                      "conditions": { "items": [{ "items": "%s" }] } } }, "rewards": { "experience": 5 } }
                    """.formatted(input));
            case LOOT -> put(files, data + "loot_table/chests/" + name + ".json", """
                    { "type": "minecraft:chest", "pools": [
                      { "rolls": 1, "entries": [{ "type": "minecraft:item", "name": "%s" }] }
                    ] }
                    """.formatted(input));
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
                "package " + pkg + ";\n\n// MaRed: " + mod + ":" + name + "\n" + template.formatted(type, mod, name));
    }

    private static String put(Map<String, String> files, String path, String text) {
        files.put(path, text);
        return path;
    }

    private static final String BLOCK_MODEL = """
            { "parent": "minecraft:block/cube_all", "textures": { "all": "minecraft:block/stone" } }
            """;

    private static String itemModel(String texture, boolean handheld) {
        return """
                { "parent": "minecraft:item/%s", "textures": { "layer0": "%s" } }
                """.formatted(handheld ? "handheld" : "generated", texture);
    }

    private static final String COMMAND = """
            import net.minecraft.commands.Commands;
            import net.minecraft.network.chat.Component;
            import net.neoforged.neoforge.common.NeoForge;
            import net.neoforged.neoforge.event.RegisterCommandsEvent;

            @net.neoforged.fml.common.Mod("%2$s")
            public final class %1$s {
                public %1$s() {
                    NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent event) ->
                        event.getDispatcher().register(Commands.literal("%2$s_%3$s")
                            .executes(ctx -> {
                                ctx.getSource().sendSuccess(() -> Component.literal("%2$s:%3$s"), false);
                                return 1;
                            })));
                }
            }
            """;

    private static final String ITEM = """
            import net.minecraft.world.item.*;
            import net.neoforged.bus.api.IEventBus;
            import net.neoforged.neoforge.registries.DeferredRegister;
            import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;

            @net.neoforged.fml.common.Mod("%2$s")
            public final class %1$s {
                private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems("%2$s");
                public static final java.util.function.Supplier<Item> VALUE = ITEMS.register("%3$s", () -> $factory);

                public %1$s(IEventBus bus) {
                    ITEMS.register(bus);
                    bus.addListener((BuildCreativeModeTabContentsEvent event) -> {
                        if (event.getTabKey().equals(CreativeModeTabs.$tab)) event.accept(VALUE.get());
                    });
                }
            }
            """;

    private static final String BLOCK = """
            import net.minecraft.world.level.block.Block;
            import net.minecraft.world.level.block.state.BlockBehaviour;
            import net.neoforged.bus.api.IEventBus;
            import net.neoforged.neoforge.registries.DeferredBlock;
            import net.neoforged.neoforge.registries.DeferredRegister;

            @net.neoforged.fml.common.Mod("%2$s")
            public final class %1$s {
                private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks("%2$s");
                private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems("%2$s");
                public static final DeferredBlock<Block> BLOCK = BLOCKS.registerSimpleBlock("%3$s",
                        BlockBehaviour.Properties.of().strength(2f));

                public %1$s(IEventBus modBus) {
                    ITEMS.registerSimpleBlockItem(BLOCK);
                    BLOCKS.register(modBus);
                    modBus.addListener((net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent event) -> {
                        if (event.getTabKey().equals(net.minecraft.world.item.CreativeModeTabs.BUILDING_BLOCKS))
                            event.accept(BLOCK.get());
                    });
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

                @net.neoforged.fml.common.Mod("%2$s")
                public static final class Registration {
                    public Registration(IEventBus modBus) {
                        TYPES.register(modBus);
                        modBus.addListener((EntityAttributeCreationEvent event) -> event.put(TYPE.get(), Pig.createAttributes().build()));
                    }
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

            @net.neoforged.fml.common.Mod("%2$s")
            public final class %1$s {
                private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();
                public static final ModConfigSpec.BooleanValue ENABLED = BUILDER.define("enabled", true);
                public static final ModConfigSpec.IntValue LIMIT = BUILDER.defineInRange("limit", 16, 1, 128);
                private static final ModConfigSpec SPEC = BUILDER.build();

                public %1$s(ModContainer container) {
                    container.registerConfig(ModConfig.Type.COMMON, SPEC, "%2$s-%3$s.toml");
                }
            }
            """;
}
