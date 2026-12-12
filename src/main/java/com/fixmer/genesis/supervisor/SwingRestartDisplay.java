package com.fixmer.genesis.supervisor;

import java.awt.*;
import java.awt.event.*;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.swing.*;

/** Minimisable desktop progress window. The client handoff remains independent of this window. */
final class SwingRestartDisplay implements RestartPresentation.Display {
    private final boolean reducedMotion;
    private final Path game;
    private final RestartCover.Publisher cover;
    private final AtomicBoolean closed = new AtomicBoolean();
    private JFrame window;
    private Timer timer;
    private boolean active;
    private long begin;
    private String stage = "Подготовка перезапуска";

    SwingRestartDisplay(Path game, boolean reducedMotion) {
        if (GraphicsEnvironment.isHeadless()) throw new HeadlessException();
        this.game = game;
        this.reducedMotion = reducedMotion;
        cover = new RestartCover.Publisher(RestartSurface.path(game));
    }

    @Override public void begin(String phase) {
        run(() -> {
            active = true;
            var surface = RestartSurface.load(RestartSurface.path(game));
            begin = System.currentTimeMillis();
            stage = phase;
            if (window == null) makeWindow();
            var monitor = selectMonitor(surface).getBounds();
            var logical = rasterSize(surface, monitor);
            int width = Math.min(monitor.width, Math.clamp(logical.width, 380, 510));
            int height = Math.min(monitor.height, 206);
            window.setBounds(monitor.x+(monitor.width-width)/2, monitor.y+(monitor.height-height)/2, width, height);
            window.setExtendedState(Frame.NORMAL);
            window.setVisible(true);
            cover.show(surface);
            timer.start();
        });
    }

    private void makeWindow() {
        window = new JFrame("MaRed");
        window.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        window.setAutoRequestFocus(false);
        window.setMinimumSize(new Dimension(300, 175));
        var panel = new JPanel() {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D copy = (Graphics2D) graphics.create();
                try {
                    double seconds = (System.currentTimeMillis()-begin)/1000.0;
                    RestartCorePainter.paint(copy,getWidth(),getHeight(),seconds,stage,reducedMotion);
                } finally {
                    copy.dispose();
                }
            }
        };
        window.setContentPane(panel);
        window.addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent event) { hide(); }
            @Override public void windowIconified(WindowEvent event) { cover.hide(); }
            @Override public void windowDeiconified(WindowEvent event) { if (active) panel.repaint(); }
        });
        timer = new Timer(reducedMotion ? 250 : 33, event -> {
            if (System.currentTimeMillis()-begin > 300_000) hide();
            else if ((window.getExtendedState() & Frame.ICONIFIED) == 0) panel.repaint();
        });
    }

    /** Bound the logical dimensions before using them to size the progress window. */
    static Dimension rasterSize(RestartSurface surface,Rectangle bounds){
        int width=surface==null?Math.max(320,bounds.width/3):surface.guiWidth();
        int height=surface==null?Math.max(180,bounds.height/3):surface.guiHeight();
        final int maxPixels=4*1024*1024;
        long pixels=(long)width*height;
        if(pixels>maxPixels){
            double scale=Math.sqrt(maxPixels/(double)pixels);
            width=Math.max(1,(int)Math.floor(width*scale));height=Math.max(1,(int)Math.floor(height*scale));
            height=Math.min(height,Math.max(1,maxPixels/width));
        }
        return new Dimension(width,height);
    }
    static GraphicsConfiguration selectMonitor(RestartSurface surface){
        GraphicsConfiguration best=GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice().getDefaultConfiguration();
        if(surface==null)return best;long area=-1;
        for(GraphicsDevice device:GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices()){
            GraphicsConfiguration gc=device.getDefaultConfiguration();Rectangle r=windowBounds(surface,gc).intersection(gc.getBounds());long a=r.isEmpty()?0:(long)r.width*r.height;
            if(a>area){area=a;best=gc;}
        }
        return best;
    }
    static Rectangle windowBounds(RestartSurface s,GraphicsConfiguration gc){
        double sx=gc.getDefaultTransform().getScaleX(),sy=gc.getDefaultTransform().getScaleY();Rectangle monitor=gc.getBounds();
        return new Rectangle(monitor.x+(int)Math.round((s.x()-monitor.x*sx)/sx),monitor.y+(int)Math.round((s.y()-monitor.y*sy)/sy),Math.max(64,(int)Math.round(s.width()/sx)),Math.max(64,(int)Math.round(s.height()/sy)));
    }
    private void hide() {
        active = false;
        if (timer != null) timer.stop();
        if (window != null) window.setVisible(false);
        cover.hide();
    }

    @Override public void phase(String phase) {
        run(() -> { if (active) { stage = phase; window.repaint(); } });
    }

    @Override public void ready() { run(this::hide); }

    @Override public void close() {
        if (closed.compareAndSet(false, true)) {
            cover.close();
            SwingUtilities.invokeLater(() -> {
                hide();
                if (window != null) {
                    window.dispose();
                    window = null;
                }
            });
        }
    }

    private void run(Runnable action) {
        if (!closed.get()) SwingUtilities.invokeLater(() -> {
            if (!closed.get()) {
                try { action.run(); }
                catch (RuntimeException | LinkageError unavailable) { close(); }
            }
        });
    }
}
