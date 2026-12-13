package com.fixmer.mared.technology.world;

import com.fixmer.mared.Mared;
import com.fixmer.mared.gui2.framework.screen.MaredScreen;
import com.fixmer.mared.gui2.shell.MaredShellScreen;
import com.fixmer.mared.technology.editor.GenesisEditorVisuals;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.commands.Commands;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;

@EventBusSubscriber(modid = Mared.MOD_ID, value = Dist.CLIENT)
public final class WorldScanScreen extends MaredScreen {
    private static WorldScanPayload latest;
    private static String latestStatus = "";
    private static boolean openRequested;
    private final Screen parent;
    private final WorldScanPayload scan;
    private ResourceLocation texture;
    private EditBox search;
    private String query = "";
    private SavedWorldScanner.Marker selected;
    private boolean returning, noMatches;
    private double zoom = 1, imageX = 0.5, imageZ = 0.5;

    private WorldScanScreen(Screen parent, WorldScanPayload scan) {
        super(Component.translatable("mared.world.scan.title"));
        this.parent = parent;
        this.scan = scan;
    }

    public static void receive(WorldScanPayload scan) {
        latest = scan;
        var client = Minecraft.getInstance();
        if (client.player != null) {
            client.player.displayClientMessage(Component.translatable("mared.world.scan.open")
                .withStyle(style -> style.withUnderlined(true).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/maredworldmap"))), false);
        }
    }

    public static boolean available() {
        return latest != null;
    }

    public static String latestStatus() {
        return latestStatus;
    }

    @SubscribeEvent
    public static void reply(ClientChatReceivedEvent.System event) {
        if (event.getMessage().getContents() instanceof TranslatableContents text
            && (text.getKey().startsWith("mared.world.scan.") || text.getKey().startsWith("mared.world.city."))) {
            latestStatus = event.getMessage().getString();
        }
    }

    public static void openLatest() {
        if (latest == null) return;
        Minecraft client = Minecraft.getInstance();
        if (client.screen instanceof WorldScanScreen) return;
        if (client.screen instanceof MaredShellScreen shell) shell.suspendForSettings();
        client.setScreen(new WorldScanScreen(client.screen, latest));
    }

    @SubscribeEvent
    public static void commands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("maredworldmap").executes(context -> {
            if (!available()) {
                context.getSource().sendFailure(Component.translatable("mared.world.scan.no_result"));
                return 0;
            }
            openRequested = true;
            return 1;
        }));
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post event) {
        if (openRequested) {
            openRequested = false;
            openLatest();
        }
    }

    @SubscribeEvent
    public static void disconnect(ClientPlayerNetworkEvent.LoggingOut event) {
        latest = null;
        latestStatus = "";
        openRequested = false;
    }

    @Override
    protected void init() {
        super.init();
        if (texture == null) {
            try {
                validatePng(scan.png());
                var image = NativeImage.read(scan.png());
                texture = minecraft.getTextureManager().register("mared_world_scan", new DynamicTexture(image));
            } catch (IOException | RuntimeException error) {
                Mared.LOGGER.warn("Could not display the world scan", error);
            }
        }
        int searchWidth = Math.max(1, width - 178);
        search = new EditBox(font, 12, height - 23, searchWidth, 20, Component.translatable("mared.world.scan.filter"));
        search.setMaxLength(100);
        search.setValue(query);
        search.setHint(Component.translatable("mared.world.scan.filter"));
        search.setResponder(value -> { query = value; selected = null; noMatches = false; });
        addRenderableWidget(search);
        addRenderableWidget(button151(Component.translatable("mared.world.scan.find"), button -> findNext())
            .bounds(18 + searchWidth, height - 23, 68, 20).build());
        addRenderableWidget(button151(Component.translatable("gui.back"), button -> onClose())
            .bounds(width - 86, height - 23, 74, 20).build());
    }

    private static void validatePng(byte[] bytes) throws IOException {
        if (bytes.length < 24) throw new IOException("Incomplete scan image");
        var header = ByteBuffer.wrap(bytes);
        if (header.getLong() != 0x89504e470d0a1a0aL || header.getInt() != 13 || header.getInt() != 0x49484452
            || header.getInt() != SavedWorldScanner.SIDE || header.getInt() != SavedWorldScanner.SIDE) {
            throw new IOException("Invalid scan image dimensions");
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        graphics.fill(0, 0, width, height, GenesisEditorVisuals.bg());
        graphics.drawString(font, title, 12, 8, 0xffffffff, false);
        graphics.drawString(font, scan.dimension() + "  ·  " + scan.x() + ", " + scan.z() + "  ·  "
            + scan.radius() + " m  ·  " + scan.chunks(), 12, 20, 0xffc7c9d2, false);
        int side = mapSize();
        int left = (width - side) / 2;
        int top = 33;
        int imageSize = Math.max(side, (int) (side * zoom));
        int drawX = left + side / 2 - (int) (imageX * imageSize);
        int drawY = top + side / 2 - (int) (imageZ * imageSize);
        if (texture != null) {
            graphics.enableScissor(left, top, left + side, top + side);
            graphics.blit(texture, drawX, drawY, imageSize, imageSize, 0, 0, SavedWorldScanner.SIDE,
                SavedWorldScanner.SIDE, SavedWorldScanner.SIDE, SavedWorldScanner.SIDE);
            graphics.disableScissor();
        } else {
            graphics.drawCenteredString(font, Component.translatable("mared.world.scan.failed"), width / 2, height / 2, 0xffffffff);
        }
        var legend = selected == null
            ? Component.translatable(noMatches ? "mared.world.scan.filter_missing" : "mared.world.scan.legend")
            : markerLabel(selected);
        graphics.drawString(font, font.plainSubstrByWidth(legend.getString(), Math.max(0, width - 24)),
            12, top + side + 5, 0xffc7c9d2, false);
        super.render(graphics, mouseX, mouseY, delta);
        if (texture == null || !overMap(mouseX, mouseY)) return;
        int x = scan.x() - scan.radius() + (int) ((mouseX - drawX) * (2.0 * scan.radius() + 1) / imageSize);
        int z = scan.z() - scan.radius() + (int) ((mouseY - drawY) * (2.0 * scan.radius() + 1) / imageSize);
        long closest = (long) Math.pow(7.0 * (2L * scan.radius() + 1) / imageSize, 2);
        SavedWorldScanner.Marker found = null;
        for (var marker : scan.markers()) {
            long dx = (long) marker.x() - x, dz = (long) marker.z() - z;
            long distance = dx * dx + dz * dz;
            if (distance <= closest) {
                closest = distance;
                found = marker;
            }
        }
        if (found != null) graphics.renderTooltip(font, markerLabel(found), mouseX, mouseY);
        else graphics.renderTooltip(font, Component.literal(x + ", " + z), mouseX, mouseY);
    }

    private void findNext() {
        String filter = query.strip().toLowerCase(Locale.ROOT);
        var markers = scan.markers();
        int start = selected == null ? -1 : markers.indexOf(selected);
        for (int step = 1; step <= markers.size(); step++) {
            var marker = markers.get((start + step) % markers.size());
            if (!marker.id().toLowerCase(Locale.ROOT).contains(filter)) continue;
            selected = marker;
            noMatches = false;
            zoom = Math.max(zoom, 5);
            imageX = (marker.x() - (double) scan.x() + scan.radius()) / (2 * scan.radius() + 1);
            imageZ = (marker.z() - (double) scan.z() + scan.radius()) / (2 * scan.radius() + 1);
            pan(0, 0);
            return;
        }
        noMatches = true;
    }

    private static Component markerLabel(SavedWorldScanner.Marker marker) {
        return Component.literal(marker.id() + " · " + marker.x() + ", " + marker.z() + " · " + marker.status());
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (!overMap(x, y)) return super.mouseScrolled(x, y, horizontal, vertical);
        zoom = Mth.clamp(zoom * Math.pow(1.35, vertical), 1.0, 12.0);
        pan(0, 0);
        return true;
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        return button == 0 && overMap(x, y) || super.mouseClicked(x, y, button);
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (button != 0 || !overMap(x, y)) return super.mouseDragged(x, y, button, dx, dy);
        pan(dx, dy);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER && search.isFocused()) {
            findNext();
            return true;
        }
        if (selected != null && !search.isFocused() && key == org.lwjgl.glfw.GLFW.GLFW_KEY_C && hasControlDown()) {
            minecraft.keyboardHandler.setClipboard(selected.x() + " " + selected.z());
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    private void pan(double x, double y) {
        double half = 0.5 / zoom;
        imageX = Mth.clamp(imageX - x / (mapSize() * zoom), half, 1 - half);
        imageZ = Mth.clamp(imageZ - y / (mapSize() * zoom), half, 1 - half);
    }

    private int mapSize() {
        return Math.max(1, Math.min(width - 24, height - 65));
    }

    private boolean overMap(double x, double y) {
        int size = mapSize();
        int left = (width - size) / 2;
        return x >= left && x < left + size && y >= 33 && y < 33 + size;
    }

    @Override
    public void removed() {
        if (texture != null) {
            minecraft.getTextureManager().release(texture);
            texture = null;
        }
        if (!returning && parent instanceof MaredShellScreen shell) shell.closeSuspendedTool146();
        super.removed();
    }

    @Override
    public void onClose() {
        returning = true;
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
