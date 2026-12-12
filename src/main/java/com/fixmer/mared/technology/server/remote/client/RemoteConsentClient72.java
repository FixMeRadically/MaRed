package com.fixmer.mared.technology.server.remote.client;

import com.fixmer.genesis.technology.server.remote.PinnedTls159;
import com.fixmer.genesis.technology.server.remote.DeviceRollout;
import com.fixmer.genesis.technology.server.remote.RemoteClient69;
import com.fixmer.genesis.technology.server.remote.RemoteConsent72.Choice;
import com.fixmer.genesis.technology.server.remote.RemoteConsent72.Frame;
import com.fixmer.genesis.technology.server.remote.RemoteConsentIntent125;
import com.fixmer.genesis.technology.server.remote.RemoteJoinRoute;
import com.fixmer.mared.Mared;
import com.fixmer.mared.technology.permissions.MaopClient153;
import com.fixmer.mared.gui2.framework.screen.MaredScreen;
import com.fixmer.mared.technology.server.remote.RemoteConsentPayloads72;
import com.fixmer.mared.technology.server.setup.RemoteService69;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/** Verifies a release for the current game connection before allowing local consent. */
@EventBusSubscriber(modid = Mared.MOD_ID, value = Dist.CLIENT)
public final class RemoteConsentClient72 {
    private enum Verification { CHECKING, ROUTE, ADDRESS, UNTRUSTED, TRUSTED, MISMATCH, FAILED }
    private record Review(Verification state, String join, String detail) {
        Review(Verification state, String join) { this(state, join, ""); }
    }
    private static final long FRESH_NANOS = 10_000_000_000L;
    private static final long RESEND_NANOS = 2_000_000_000L;
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "genesis-remote72-client");
        thread.setDaemon(true);
        return thread;
    });
    private static final AtomicBoolean busy = new AtomicBoolean();
    private static final RemoteConsentIntent125 intent = new RemoteConsentIntent125();

    private static AtomicBoolean cancelled = new AtomicBoolean();
    private static Object connection;
    private static Frame view;
    private static long received, deadline, sent;
    private static boolean needInspect, needTrust, confirmedRoute;
    private static Review review = new Review(Verification.CHECKING, "");
    private static ConsentScreen screen;
    private static UUID dismissed, request;
    private static Boolean answer;
    private static int attempts;

    static { RemoteConsentPayloads72.clientSink = offer -> receive(offer.frame()); }

    private RemoteConsentClient72() {}

    private static Component tr(String key, Object... args) {
        return Component.translatable("mared.remote72." + key, args);
    }

    private static boolean same(Frame a, Frame b) {
        return a != null && b != null && a.instance().equals(b.instance())
                && a.round().equals(b.round()) && a.ticket().equals(b.ticket());
    }

    private static boolean binding(Frame a, Frame b) {
        return same(a, b) && a.release().equals(b.release()) && a.distribution().equals(b.distribution())
                && a.sha().equals(b.sha()) && a.game().equals(b.game()) && a.endpoint().equals(b.endpoint())
                && a.signer().equals(b.signer()) && a.revision() == b.revision();
    }

    private static void resetRound() {
        intent.clear();
        cancelled.set(true);
        cancelled = new AtomicBoolean();
        request = null;
        answer = null;
        attempts = 0;
        needInspect = needTrust = confirmedRoute = false;
        review = new Review(Verification.CHECKING, "");
    }

    private static void reset(Minecraft mc) {
        resetRound();
        connection = null;
        view = null;
        dismissed = null;
        if (screen != null && mc.screen == screen) mc.setScreen(null);
        screen = null;
    }

    private static void receive(Frame next) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getConnection() == null || mc.getCurrentServer() == null) return;
        if (connection != mc.getConnection()) reset(mc);
        connection = mc.getConnection();
        long now = System.nanoTime();
        if (same(view, next)) {
            if (next.serial() <= view.serial()) return;
            if (!binding(view, next)) {
                review = new Review(Verification.MISMATCH, "");
                intent.clear();
                cancelled.set(true);
                return;
            }
            deadline = Math.min(deadline, now + next.remaining() * 1_000_000L);
        } else {
            resetRound();
            deadline = now + next.remaining() * 1_000_000L;
            needInspect = true;
        }
        view = next;
        received = now;
        if (RemoteFlow73.completed(next)) {
            cancelled.set(true);
            needInspect = needTrust = false;
            dismissed = next.ticket();
            if (screen != null && mc.screen == screen) mc.setScreen(screen.previous);
            return;
        }
        if (next.phase().equals("CANCELLED")) {
            cancelled.set(true);
            needInspect = needTrust = false;
        } else if (!Objects.equals(dismissed, next.ticket()) && (screen == null || mc.screen != screen)) {
            screen = new ConsentScreen(mc.screen);
            mc.setScreen(screen);
        }
    }

    public static Frame current73() { return view; }

    public static boolean authorized125() {
        return intent.permits(view) && verifiedJoin(view) != null;
    }

    public static void clearIntent125() { intent.clear(); }

    static String verifiedJoin(Frame frame) {
        return binding(view, frame) && active() && !cancelled.get() && review.state() == Verification.TRUSTED
                && RemoteJoinRoute.canUse(review.join(), frame.game(), RemoteFlow73.mode(frame))
                && Minecraft.getInstance().getConnection() == connection ? review.join() : null;
    }

    private static long remaining() {
        return Math.max(0, (deadline - System.nanoTime()) / 1_000_000L);
    }

    private static boolean fresh() {
        return System.nanoTime() - received < FRESH_NANOS;
    }

    private static boolean active() {
        return view != null && view.phase().equals("ACTIVE") && fresh();
    }

    private static boolean pending() {
        return active() && view.decision().equals("PENDING") && remaining() > 0;
    }

    private static boolean reviewing() {
        return pending() || active() && view.decision().equals("ACCEPTED") && RemoteFlow73.matches(view);
    }

    private static boolean matches(Frame frame, RemoteClient69.Preview preview) {
        var offer = preview.offer();
        return offer.release().equals(frame.release()) && offer.distribution().equals(frame.distribution())
                && offer.archiveSha().equals(frame.sha()) && offer.game().equals(frame.game())
                && offer.endpoint().equals(frame.endpoint()) && offer.signer().equals(frame.signer())
                && offer.sequence() == frame.revision();
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (connection != null && connection != mc.getConnection()) {
            reset(mc);
            return;
        }
        if (cancelled.get() || !reviewing() || !(needInspect || needTrust) || !busy.compareAndSet(false, true))
            return;
        Frame frame = view;
        Object expected = connection;
        AtomicBoolean cancel = cancelled;
        var server = mc.getCurrentServer();
        UUID account = mc.player == null ? mc.getUser().getProfileId() : mc.player.getUUID();
        String mode = RemoteFlow73.mode(frame);
        boolean trust = needTrust;
        boolean confirmed = confirmedRoute;
        String entered = server == null ? "" : server.ip;
        needInspect = needTrust = false;
        review = new Review(Verification.CHECKING, review.join());

        IO.execute(() -> {
            try {
                Review result = inspect(entered, frame, account, mode, confirmed, trust, cancel);
                mc.execute(() -> {
                    if (connection == expected && cancelled == cancel && !cancel.get() && binding(view, frame))
                        review = result;
                });
            } finally {
                busy.set(false);
            }
        });
    }

    private static Review inspect(String entered, Frame frame, UUID account, String mode, boolean confirmed,
                                  boolean trust, AtomicBoolean cancel) {
        String join;
        try {
            join = RemoteJoinRoute.normalize(entered);
            if (!RemoteJoinRoute.canUse(join, frame.game(), mode)) return new Review(Verification.ADDRESS, join);
        } catch (IllegalArgumentException invalid) {
            return new Review(Verification.ADDRESS, "");
        }

        try {
            var cache = RemoteService69.root();
            if (RemoteJoinRoute.requiresConfirmation(join, frame.game()) && !confirmed
                    && !RemoteJoinRoute.remembered(cache, join, frame, account))
                return new Review(Verification.ROUTE, join);
            String neo = ModList.get().getModContainerById("neoforge").orElseThrow().getModInfo().getVersion().toString();
            var client = new RemoteClient69(cache, "1.21.1", neo);
            PinnedTls159.hint(frame.endpoint(), frame.signer());
            var preview = client.inspect(frame.game(), frame.endpoint(), cancel::get);
            if (!matches(frame, preview)) return new Review(Verification.MISMATCH, join);
            if (trust && !preview.trusted()) {
                if (cancel.get()) throw new IOException("REMOTE_CANCELLED");
                client.trust(preview);
            }
            return new Review(trust || preview.trusted() ? Verification.TRUSTED : Verification.UNTRUSTED, join);
        } catch (Exception failure) {
            String message = Objects.toString(failure.getMessage(), "");
            String detail = message.matches("[A-Z][A-Z0-9_]{1,100}") ? message : failure.getClass().getSimpleName();
            if (!cancel.get()) Mared.LOGGER.warn("MaRed: update verification failed: {}", detail);
            return new Review(Verification.FAILED, join, detail);
        }
    }

    private static boolean canAnswer(boolean accept) {
        return pending() && (!accept || verifiedJoin(view) != null)
                && (!MaopClient153.required()||DeviceRollout.local(view.game(),view.endpoint())||RemoteFlow73.matches(view))
                && (request == null || Objects.equals(answer, accept) && attempts < 3
                    && System.nanoTime() - sent >= RESEND_NANOS);
    }

    private static void choose(boolean accept) {
        var listener = Minecraft.getInstance().getConnection();
        if (!canAnswer(accept) || listener == null || listener != connection
                || !listener.hasChannel(RemoteConsentPayloads72.Answer.TYPE.id()))
            return;
        UUID nonce=request==null?UUID.randomUUID():request;
        var choice=new Choice(view.round(),view.release(),view.sha(),view.ticket(),nonce,accept);
        if(DeviceRollout.MODE.equals(RemoteFlow73.mode(view))){
            var player=Minecraft.getInstance().player;
            if(player==null||!listener.hasChannel(RemoteConsentPayloads72.DeviceAnswer.TYPE.id()))return;
            try{
                String proof=MaopClient153.signRollout(DeviceRollout.choice(choice,player.getUUID()));
                PacketDistributor.sendToServer(new RemoteConsentPayloads72.DeviceAnswer(choice,proof));
            }catch(Exception unavailable){return;}
        }else{
            PacketDistributor.sendToServer(new RemoteConsentPayloads72.Answer(choice));
        }
        if(request==null){
            if(accept)intent.accept(view);
            else intent.clear();
            request=nonce;
            answer=accept;
        }
        sent=System.nanoTime();
        attempts++;
    }

    private static boolean accepted() {
        return active() && view.decision().equals("ACCEPTED") && RemoteFlow73.matches(view);
    }

    private static void checkAgain() {
        if (!reviewing() || busy.get() || cancelled.get()) return;
        switch (review.state()) {
            case ROUTE -> {
                confirmedRoute = true;
                needTrust = true;
            }
            case UNTRUSTED -> needTrust = true;
            case FAILED, MISMATCH -> needInspect = true;
            default -> { }
        }
    }

    private static final class ConsentScreen extends MaredScreen {
        private final Screen previous;
        private Button yes, no, verify;
        private int scroll, maxScroll;

        ConsentScreen(Screen previous) {
            super(tr("title"));
            this.previous = previous;
        }

        @Override protected void init() {
            int size = Math.max(180, Math.min(520, width - 24)), left = (width - size) / 2, half = (size - 6) / 2;
            yes = addRenderableWidget(button151(tr("accept"), b -> {
                if (accepted()) RemoteFlow73.authorize(view);
                else choose(true);
            }, true).bounds(left, height - 78, half, 20).build());
            no = addRenderableWidget(button151(tr("decline"), b -> {
                if (accepted()) RemoteFlow73.cancelExplicit(view);
                else choose(false);
            }).bounds(left + half + 6, height - 78, half, 20).build());
            verify = addRenderableWidget(button151(tr("trust"), b -> checkAgain())
                    .bounds(left, height - 53, size, 20).build());
            addRenderableWidget(button151(tr("close"), b -> onClose())
                    .bounds(left, height - 28, size, 20).build());
            tick();
        }

        @Override public void tick() {
            boolean accepted = accepted();
            boolean trusted = verifiedJoin(view) != null;
            yes.setMessage(tr(accepted ? "prepare73" : "accept"));
            no.setMessage(tr(accepted ? "cancel73" : "decline"));
            yes.active = accepted ? trusted && RemoteFlow73.canPrepare() : canAnswer(true);
            no.active = accepted ? trusted && !Set.of("ARMING", "ARMED").contains(RemoteFlow73.phase()) : canAnswer(false);
            verify.setMessage(tr(switch (review.state()) {
                case ROUTE -> "review_route";
                case UNTRUSTED -> "trust";
                default -> "retry";
            }));
            verify.active = reviewing() && !cancelled.get() && !busy.get()
                    && Set.of(Verification.ROUTE, Verification.UNTRUSTED, Verification.FAILED, Verification.MISMATCH)
                          .contains(review.state());
        }

        @Override public boolean isPauseScreen() { return false; }

        @Override public void onClose() {
            if (view != null) dismissed = view.ticket();
            minecraft.setScreen(previous);
        }

        @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
            scroll = Math.max(0, Math.min(maxScroll, scroll + (int) (-dy * 24)));
            return true;
        }

        @Override public void render(GuiGraphics graphics, int mx, int my, float delta) {
            graphics.fill(0, 0, width, height, 0xF0151820);
            graphics.drawCenteredString(font, title, width / 2, 12, 0xFFFFFFFF);
            int size = Math.max(120, Math.min(520, width - 24)), left = (width - size) / 2;
            List<Component> text = new ArrayList<>();
            if (view != null) {
                text.add(tr(RemoteFlow73.matches(view) ? "explanation73" : "explanation"));
                text.add(tr("server", view.game()));
                if (!review.join().isBlank() && !review.join().equals(view.game()))
                    text.add(tr("join_route", review.join()));
                if (review.state() == Verification.ROUTE || review.state() == Verification.FAILED)
                    text.add(tr("https_route", view.endpoint()));
                text.add(tr("release", view.release().toString()));
                text.add(tr("key", view.signer()));
                String phase = view.phase().equals("CANCELLED") ? "CANCELLED" : fresh() ? view.decision() : "STALE";
                text.add(tr("decision." + phase, (remaining() + 999) / 1000));
                if (reviewing()) text.add(tr("verify." + review.state()));
                if (!review.detail().isBlank()) text.add(Component.literal(review.detail()));
                text.add(tr(RemoteFlow73.matches(view) ? "flow73" : "consent_only",
                        Component.translatable("mared.remote73.phase." + RemoteFlow73.phase())));
                String failure = RemoteFlow73.failureReason();
                if (!failure.isBlank())
                    text.add(Component.translatableWithFallback("mared.remote73.failure." + failure, failure));
            }
            List<FormattedCharSequence> lines = new ArrayList<>();
            for (Component line : text) lines.addAll(font.split(line, size));
            int row = font.lineHeight + 3, top = 35, bottom = Math.max(top, height - 85);
            maxScroll = Math.max(0, lines.size() * row - (bottom - top));
            scroll = Math.min(scroll, maxScroll);
            graphics.enableScissor(left, top, left + size, bottom);
            int y = top - scroll;
            for (var line : lines) {
                if (y + font.lineHeight >= top && y < bottom)
                    graphics.drawString(font, line, left, y, 0xFFCCD0DC, false);
                y += row;
            }
            graphics.disableScissor();
            super.render(graphics, mx, my, delta);
        }
    }
}
