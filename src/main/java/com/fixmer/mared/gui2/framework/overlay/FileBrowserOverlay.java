package com.fixmer.mared.gui2.framework.overlay;

import com.fixmer.genesis.technology.editor.EditorLayout.Rect;
import com.fixmer.genesis.technology.editor.FileBrowserLayout;
import com.fixmer.genesis.technology.editor.FileBrowserLayout.View;
import com.fixmer.genesis.technology.editor.NavigationHistory;
import com.fixmer.genesis.technology.editor.WorkbenchTheme.Role;
import com.fixmer.genesis.technology.server.firstlaunch.LocalFileBrowser68;
import com.fixmer.genesis.technology.server.firstlaunch.LocalFileBrowser68.Entry;
import com.fixmer.genesis.technology.server.firstlaunch.LocalFileBrowser68.Listing;
import com.fixmer.mared.MaredLang;
import com.fixmer.mared.gui2.framework.render.FileIcons;
import com.fixmer.mared.gui2.framework.render.TextUtils;
import com.fixmer.mared.technology.editor.WorkbenchPaint;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import static com.fixmer.genesis.technology.editor.FileBrowserLayout.ROW_HEIGHT;
import static com.fixmer.mared.technology.editor.GenesisEditorVisuals.*;

/** Shared local Explorer. The render thread consumes results only after bounded file operations finish. */
public class FileBrowserOverlay implements Overlay {
    public enum Selection {
        FOLDER(Set.of(), "mared.browser68.choose_folder"),
        MOD(Set.of(".jar"), "mared.browser68.choose_jar"),
        TLS(Set.of(".pem",".crt",".cer",".key"), "mared.https78.choose_file");

        private final Set<String> extensions;
        private final String label;
        Selection(Set<String> extensions, String label) { this.extensions = extensions; this.label = label; }

        private Path select(Path path) throws Exception {
            return this == TLS ? LocalFileBrowser68.selectTls(path) : LocalFileBrowser68.select(path, this == FOLDER);
        }
    }

    /** A null directory represents the list of drives. */
    private record Location(Path directory) {}
    private record Place(Path path, String label, int level) {}
    private record Hit(Rect area, Runnable action) {}
    private record Columns(Rect name, Rect type, Rect size) {}
    private record FileAction(Path path, boolean openFolder) {}

    private final OverlayManager overlays;
    private final Selection mode;
    private final Consumer<Path> accepted;
    private final boolean addFolders;
    private final String title;
    private final int accent;
    private final Path home = Path.of(System.getProperty("user.home")).toAbsolutePath().normalize();
    private final List<Place> quickAccess;
    private final NavigationHistory<Location> history = new NavigationHistory<>(64);
    private final ThreadPoolExecutor worker = new ThreadPoolExecutor(1,1,0,TimeUnit.MILLISECONDS,
            new LinkedBlockingQueue<>(1), task -> {
                var thread = new Thread(task, "MaRed-file-browser");
                thread.setDaemon(true);
                return thread;
            });

    private final EditBox pathField, filter;
    private List<Entry> entries = List.of();
    private List<Path> ancestors = List.of();
    private List<Place> places = List.of();
    private final List<Hit> hits = new ArrayList<>();
    private Future<Listing> reading;
    private Future<FileAction> action;
    private boolean creating, readable, truncated, close, disposed, settingFilter, editPath;
    private int skipped, first, placeFirst, visible, placeVisible;
    private double fileWheel, placeWheel;
    private Entry selected;
    private Path lastClick;
    private long lastClickAt, filterDue;
    private String message = "";
    private View view;
    private String hoverName="", lastHoverName="";
    private long hoverSince;

    public FileBrowserOverlay(OverlayManager overlays, String title, Selection mode, Path initial,
                              Consumer<Path> accepted, int accent, boolean addFolders) {
        this.overlays = overlays;
        this.title = title;
        this.mode = mode;
        this.accepted = accepted;
        this.accent = accent;
        this.addFolders = addFolders;
        var game = Minecraft.getInstance();
        quickAccess = List.of(new Place(home, tr("home"),0),
                new Place(home.resolve("Desktop"), tr("desktop"),0),
                new Place(home.resolve("Documents"), tr("documents"),0),
                new Place(home.resolve("Downloads"), tr("downloads"),0),
                new Place(game.gameDirectory.toPath().toAbsolutePath().normalize(),tr("game"),0),
                new Place(null,tr("drives"),0));
        pathField = field(game.font, "path", 4096);
        filter = field(game.font, "search", 256);
        filter.setResponder(value -> {
            if (settingFilter || drives()) return;
            cancelRead();
            filterDue = System.nanoTime() + 150_000_000L;
            readable = false;
            selected = null;
            lastClick = null;
            entries = List.of();
            first = 0;
        });
        Path start = initial == null ? home : initial.toAbsolutePath().normalize();
        history.visit(new Location(start));
        updatePlaces(start);
        reading = worker.submit(() -> {
            Path folder = start;
            if (!Files.isDirectory(folder, LinkOption.NOFOLLOW_LINKS) && folder.getParent() != null) folder = folder.getParent();
            return read(folder, "");
        });
    }

    private static String tr(String key, Object... args) {
        return Component.translatable("mared.browser68."+key,args).getString();
    }

    private static EditBox field(Font font, String key, int limit) {
        Component label = Component.translatable("mared.browser68."+key);
        var box = new EditBox(font,0,0,60,18,label);
        box.setMaxLength(limit);
        box.setBordered(false);
        box.setHint(label);
        return box;
    }

    private Path directory() { return history.current().directory(); }
    private boolean drives() { return directory() == null; }
    private boolean loading() { return reading != null || filterDue != 0; }

    private void updatePlaces(Path directory) {
        ancestors = directory == null ? List.of() : LocalFileBrowser68.ancestors(directory);
        var next = new ArrayList<>(quickAccess);
        for (int i = 0; i < ancestors.size(); i++) {
            Path path = ancestors.get(i);
            next.add(new Place(path, name(path), Math.min(4,i+1)));
        }
        places = List.copyOf(next);
        placeFirst = 0;
        // Keep the current branch reachable even in a short window.
        placeWheel = fileWheel = 0;
    }

    private Listing read(Path folder, String query) throws Exception {
        return LocalFileBrowser68.listTypes(folder, mode.extensions, query, Thread.currentThread()::isInterrupted);
    }

    private Listing readDrives() {
        var roots = new ArrayList<Entry>();
        for (Path path : FileSystems.getDefault().getRootDirectories())
            roots.add(new Entry(path,name(path),true,0));
        return new Listing(null,List.copyOf(roots),false,0);
    }

    private void cancelRead() {
        if (reading != null) reading.cancel(true);
        reading = null;
        worker.purge();
    }

    private void load() {
        if (disposed || action != null) return;
        cancelRead();
        filterDue = 0;
        Path folder = directory();
        String query = filter.getValue();
        readable = false;
        entries = List.of();
        selected = null;
        lastClick = null;
        message = "";
        first = 0;
        reading = worker.submit(() -> folder == null ? readDrives() : read(folder,query));
    }

    private void navigate(Path path) {
        if (action != null) return;
        history.visit(new Location(path == null ? null : path.toAbsolutePath().normalize()));
        entered();
    }

    private void entered() {
        editPath = false;
        pathField.setFocused(false);
        filter.setFocused(false);
        settingFilter = true;
        filter.setValue("");
        settingFilter = false;
        updatePlaces(directory());
        load();
    }

    private void back(boolean forward) {
        if (action == null && (forward ? history.forward() : history.back()) != null) entered();
    }

    private void up() { if (!drives()) navigate(directory().getParent()); }

    public final void tick() {
        if (disposed) return;
        if (filterDue != 0 && System.nanoTime()-filterDue >= 0) load();
        if (reading != null && reading.isDone()) finishRead();
        if (action != null && action.isDone()) finishAction();
    }

    private void finishRead() {
        var ready = reading;
        reading = null;
        try {
            var listing = ready.get();
            if (!Objects.equals(listing.directory(), directory())) {
                // The initial value can be a file. Replace it with the actual opened folder.
                history.replaceCurrent(new Location(listing.directory()));
                updatePlaces(directory());
            }
            entries = listing.entries();
            truncated = listing.truncated();
            skipped = listing.skipped();
            readable = true;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException failed) {
            message = tr("unavailable");
        }
    }

    private void finishAction() {
        boolean madeFolder = creating;
        var ready = action;
        action = null;
        creating = false;
        try {
            var result = ready.get();
            if (result.openFolder()) navigate(result.path());
            else {
                accepted.accept(result.path());
                close = true;
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException failed) {
            String code = failed.getCause().getMessage();
            if (madeFolder) message = tr(failed.getCause() instanceof java.nio.file.FileAlreadyExistsException ? "folder_exists" : "create_failed");
            else if ("BROWSER_JAR_NAME".equals(code)) message = tr("selection_name");
            else message = tr(mode == Selection.MOD ? "selection_failed" : "choose_failed");
        } catch (RuntimeException failed) {
            message = tr("choose_failed");
        }
    }

    private static String name(Path path) {
        return path.getFileName() == null ? path.toString() : path.getFileName().toString();
    }

    private Path selection() {
        if (drives() || !readable || loading() || action != null) return null;
        if (selected != null) return selected.directory() == (mode == Selection.FOLDER) ? selected.path() : null;
        return mode == Selection.FOLDER ? directory() : null;
    }

    private void choose() {
        Path path = selection();
        if (path != null) validate(path);
    }

    private void validate(Path path) {
        if (disposed || action != null) return;
        cancelRead();
        filterDue = 0;
        message = "";
        action = worker.submit(() -> new FileAction(mode.select(path),false));
    }

    private void openPath() {
        if (action != null) return;
        editPath = true;
        filter.setFocused(false);
        pathField.setValue(drives() ? "" : directory().toString());
        pathField.setFocused(true);
        pathField.moveCursorToEnd(false);
    }

    private void openTypedPath() {
        try {
            String value = pathField.getValue().strip();
            if (value.length() > 1 && value.startsWith("\"") && value.endsWith("\"")) value = value.substring(1,value.length()-1);
            Path path = Path.of(value);
            if (!path.isAbsolute()) throw new InvalidPathException(value,"absolute");
            navigate(path);
        } catch (InvalidPathException invalid) {
            message = tr("absolute");
        }
    }

    private void newFolder() {
        if (!readable || drives() || action != null || loading()) return;
        Path parent = directory();
        overlays.push(new NameDialogOverlay(tr("new_folder"), name -> {
            if (disposed) return;
            creating = true;
            message = "";
            action = worker.submit(() -> new FileAction(LocalFileBrowser68.createDirectory(parent,name),true));
        }, accent, false, name -> LocalFileBrowser68.validDirectoryName(name) ? null : tr("folder_name"))
                .customInput().acceptLabel("mared.dialog.create").maxLength(120));
    }

    public final void drop(List<Path> paths) {
        if (action != null || disposed) return;
        if (paths.size() != 1) { message = tr("one_drop"); return; }
        Path path = paths.getFirst().toAbsolutePath().normalize();
        if (mode == Selection.FOLDER) navigate(path);
        else {
            // A file drop can select the artifact. A folder drop opens it.
            cancelRead();
            filterDue = 0;
            action = worker.submit(() -> Files.isDirectory(path,LinkOption.NOFOLLOW_LINKS)
                    ? new FileAction(path,true) : new FileAction(mode.select(path),false));
        }
    }

    @Override public final OverlayLayer layer() { return OverlayLayer.MODAL; }
    @Override public final boolean isInputBarrier() { return true; }
    @Override public final boolean consumeCloseRequest() {
        boolean requested = close;
        close = false;
        return requested;
    }
    @Override public final void onClose() {
        disposed = true;
        cancelRead();
        if (action != null) action.cancel(true);
        worker.shutdownNow();
    }

    @Override public final void render(GuiGraphics g, Font font, int width, int height, int mx, int my) {
        tick();
        if (close) return;
        view = FileBrowserLayout.layout(width,height);
        hits.clear();
        hoverName="";
        WorkbenchPaint.fill(g,new Rect(0,0,width,height),0x99000000);
        WorkbenchPaint.fill(g,view.window(),panel());
        WorkbenchPaint.outline(g,view.window(),edge());
        label(g,font,view.title(),title,text(),3);
        toolbar(g,font,mx,my);
        filters(g,font,mx,my);
        side(g,font,mx,my);
        details(g,font,mx,my);
        footer(g,font,mx,my);
        long now=System.nanoTime();
        if(!hoverName.equals(lastHoverName)){lastHoverName=hoverName;hoverSince=now;}
        if(!hoverName.isEmpty()&&now-hoverSince>=300_000_000L)
            WorkbenchPaint.hint(g,font,view.files(),List.of(hoverName),mx,my);
    }

    private void toolbar(GuiGraphics g, Font font, int mx, int my) {
        Rect bar = view.toolbar();
        if (bar.width() < 78 || bar.height() < 16) return;
        int y = bar.y(), h = bar.height()-2, x = bar.x();
        control(g,font,new Rect(x,y,19,h),"‹",history.canBack()&&action==null,mx,my,()->back(false));
        control(g,font,new Rect(x+21,y,19,h),"›",history.canForward()&&action==null,mx,my,()->back(true));
        control(g,font,new Rect(x+42,y,19,h),"↑",!drives()&&action==null,mx,my,this::up);
        int actionWidth = Math.min(64,Math.max(24,bar.width()/6));
        Rect where = new Rect(x+64,y,Math.max(0,bar.width()-67-actionWidth),h);
        WorkbenchPaint.fill(g,where,bg());
        WorkbenchPaint.outline(g,where,edge());
        var edit = new Rect(bar.right()-actionWidth,y,actionWidth,h);
        control(g,font,edit,tr(editPath?"go":"edit_path"),action==null,mx,my,editPath?this::openTypedPath:this::openPath);
        if (editPath) paintField(g,pathField,where,mx,my);
        else breadcrumbs(g,font,where,mx,my);
    }

    private void breadcrumbs(GuiGraphics g, Font font, Rect bounds, int mx, int my) {
        if (bounds.width() < 12) return;
        if (drives()) {
            label(g,font,bounds,tr("drives"),text(),5);
            return;
        }
        int x = bounds.x()+3, right = bounds.right()-2;
        var items = new ArrayList<Path>();
        int available = right-x;
        for (int i = ancestors.size()-1; i >= 0; i--) {
            Path folder = ancestors.get(i);
            int size = font.width(name(folder)) + (items.isEmpty()?10:18);
            if (!items.isEmpty() && size > available-12) break;
            items.add(folder);
            available -= Math.min(available,size);
        }
        if (items.size() < ancestors.size() && right-x > 26) {
            Rect hidden = new Rect(x,bounds.y()+1,15,bounds.height()-2);
            link(g,font,hidden,"…",mx,my,this::openPath);
            x += hidden.width();
        }
        for (int i = items.size()-1; i >= 0 && x < right; i--) {
            Path path = items.get(i);
            String text = name(path) + (i==0?"":"  ›");
            int width = Math.min(font.width(text)+8,right-x);
            link(g,font,new Rect(x,bounds.y()+1,width,bounds.height()-2),text,mx,my,()->navigate(path));
            x += width;
        }
    }

    private void filters(GuiGraphics g, Font font, int mx, int my) {
        Rect bar = view.filters();
        if (bar.height() == 0) return;
        int w = Math.min(230,bar.width()/2);
        Rect search = new Rect(bar.right()-w,bar.y(),w,18);
        if (addFolders)
            control(g,font,new Rect(bar.x(),bar.y(),Math.max(0,Math.min(120,bar.width()-w-4)),18),
                    tr("new_folder"),readable&&!drives()&&!loading()&&action==null,mx,my,this::newFolder);
        paintField(g,filter,search,mx,my);
        filter.setEditable(!drives()&&action==null);
    }

    private static void paintField(GuiGraphics g, EditBox box, Rect area, int mx, int my) {
        box.setX(area.x()+5);
        box.setY(area.y());
        box.setWidth(Math.max(1,area.width()-10));
        box.setHeight(area.height());
        WorkbenchPaint.fill(g,area,bg());
        WorkbenchPaint.outline(g,area,box.isFocused()?accent():edge());
        if (area.width() > 13) box.render(g,mx,my,0);
    }

    private void side(GuiGraphics g, Font font, int mx, int my) {
        Rect pane = view.places();
        placeVisible = Math.max(0,(pane.height()-17)/ROW_HEIGHT);
        if (placeVisible < 1) return;
        WorkbenchPaint.fill(g,pane,raised());
        label(g,font,new Rect(pane.x(),pane.y(),pane.width(),17),tr("places"),dim(),5);
        placeFirst = Math.clamp(placeFirst,0,Math.max(0,places.size()-placeVisible));
        for (int i = 0; i < placeVisible && i+placeFirst < places.size(); i++) {
            Place place = places.get(i+placeFirst);
            Rect row = new Rect(pane.x(),pane.y()+17+i*ROW_HEIGHT,pane.width(),ROW_HEIGHT);
            boolean current = Objects.equals(directory(),place.path());
            int surface = current ? selected() : row.contains(mx,my) ? hover() : raised();
            WorkbenchPaint.fill(g,row,surface);
            int icon = row.x()+5+place.level()*8;
            if (place.path()==null || place.path().getParent()==null) FileIcons.drive(g,icon,row.y()+5,surface);
            else FileIcons.folder(g,icon,row.y()+5,surface,current);
            Rect text = new Rect(icon+18,row.y(),Math.max(0,row.right()-icon-21),row.height());
            label(g,font,text,place.label(),current?text():dim(),0);
            hits.add(new Hit(row,()->navigate(place.path())));
        }
    }

    private static Columns columns(Rect row) {
        int type = row.width() >= 296 ? 83 : 0, size = type == 0 ? 0 : 63;
        int split = row.right()-type-size;
        return new Columns(new Rect(row.x(),row.y(),split-row.x(),row.height()),
                new Rect(split,row.y(),type,row.height()),new Rect(split+type,row.y(),size,row.height()));
    }

    private void details(GuiGraphics g, Font font, int mx, int my) {
        Rect heading = view.columns(), list = view.files();
        visible = view.visibleRows();
        clamp();
        boolean overflow = entries.size() > visible && visible > 0;
        WorkbenchPaint.fill(g,heading,raised());
        var column = columns(new Rect(heading.x(),heading.y(),Math.max(0,heading.width()-(overflow?6:0)),heading.height()));
        label(g,font,column.name(),tr("name"),dim(),8);
        label(g,font,column.type(),tr("type"),dim(),6);
        label(g,font,column.size(),tr("size"),dim(),6);
        WorkbenchPaint.fill(g,list,bg());
        if (entries.isEmpty()) {
            label(g,font,new Rect(list.x(),list.y(),list.width(),Math.min(22,list.height())),
                    status(),dim(),8);
            return;
        }
        for (int i = 0; i < visible && i+first < entries.size(); i++) {
            Entry entry = entries.get(i+first);
            Rect row = new Rect(list.x(),list.y()+i*ROW_HEIGHT,Math.max(0,list.width()-(overflow?6:0)),ROW_HEIGHT);
            drawEntry(g,font,row,entry,mx,my);
        }
        if (overflow) scrollbar(g,list);
    }

    private void drawEntry(GuiGraphics g, Font font, Rect row, Entry entry, int mx, int my) {
        boolean current = entry.equals(selected);
        int surface = current ? selected() : row.contains(mx,my) ? hover() : bg();
        WorkbenchPaint.fill(g,row,surface);
        if (row.width() >= 28) {
            if (drives()) FileIcons.drive(g,row.x()+9,row.y()+5,surface);
            else if (entry.directory()) FileIcons.folder(g,row.x()+9,row.y()+5,surface,current);
            else FileIcons.file(g,row.x()+9,row.y()+5,surface,entry.name());
        }
        var column = columns(row);
        label(g,font,column.name(),entry.name(),text(),26);
        String kind = drives() ? tr("drive_type") : entry.directory() ? tr("folder_type") : extension(entry.name());
        label(g,font,column.type(),kind,dim(),6);
        if (!entry.directory()) label(g,font,column.size(),size(entry.bytes()),dim(),6);
        hits.add(new Hit(row,()->click(entry)));
        if (row.contains(mx,my) && font.width(entry.name()) > column.name().width()-30)
            hoverName=entry.name();
    }

    private void scrollbar(GuiGraphics g, Rect list) {
        int range = entries.size()-visible;
        int extent = Math.max(8,list.height()*visible/entries.size());
        int y = list.y()+(list.height()-extent)*first/range;
        Rect bar = new Rect(list.right()-5,list.y(),5,list.height());
        WorkbenchPaint.fill(g,bar,raised());
        WorkbenchPaint.fill(g,new Rect(bar.x()+1,y,3,extent),dim());
    }

    private static String extension(String filename) {
        int dot = filename.lastIndexOf('.');
        return dot < 0 ? tr("file_type") : filename.substring(dot+1).toUpperCase(Locale.ROOT);
    }

    private static String size(long bytes) {
        if (bytes < 1024) return tr("bytes",bytes);
        if (bytes < 1024*1024) return tr("kib",Math.round(bytes/1024.0));
        return tr("mib",Math.round(bytes/(1024.0*1024)));
    }

    private String status() {
        if (action != null) return tr(creating?"creating":"checking");
        if (loading()) return tr("loading");
        if (!message.isEmpty()) return message;
        if (truncated) return tr("limited");
        if (skipped > 0) return tr("skipped");
        if (selected != null) return selected.name();
        if (entries.isEmpty()) return tr("empty");
        return tr("items",entries.size());
    }

    private void footer(GuiGraphics g, Font font, int mx, int my) {
        label(g,font,view.status(),status(),dim(),3);
        Rect bar = view.actions();
        int gap = Math.min(5,bar.width()), action = Math.min(150,(bar.width()-gap)/2);
        Rect cancel = new Rect(bar.right()-action,bar.y()+1,action,Math.max(0,bar.height()-2));
        Rect accept = new Rect(cancel.x()-gap-action,cancel.y(),action,cancel.height());
        control(g,font,cancel,tr("cancel"),true,mx,my,()->close=true);
        boolean enabled = selection() != null;
        WorkbenchPaint.control(g,font,accept,MaredLang.get(mode.label),Role.PRIMARY,enabled,accept.contains(mx,my),false);
        if (enabled) hits.add(new Hit(accept,this::choose));
    }

    private static void label(GuiGraphics g, Font font, Rect area, String value, int color, int inset) {
        if (area.width() <= inset+2 || area.height() < font.lineHeight) return;
        g.drawString(font,TextUtils.ellipsize(font,value,area.width()-inset-2),area.x()+inset,
                area.y()+(area.height()-font.lineHeight)/2,color,false);
    }

    private void control(GuiGraphics g, Font font, Rect area, String label, boolean enabled, int mx, int my, Runnable click) {
        WorkbenchPaint.control(g,font,area,label,Role.NORMAL,enabled,area.contains(mx,my),false);
        if (enabled) hits.add(new Hit(area,click));
    }

    private void link(GuiGraphics g, Font font, Rect area, String label, int mx, int my, Runnable click) {
        if (area.contains(mx,my)) WorkbenchPaint.fill(g,area,hover());
        label(g,font,area,label,text(),3);
        hits.add(new Hit(area,click));
    }

    private void click(Entry entry) {
        if (action != null || loading()) return;
        selected = entry;
        message = "";
        long now = System.nanoTime();
        boolean twice = entry.path().equals(lastClick) && now-lastClickAt < 460_000_000L;
        lastClick = entry.path();
        lastClickAt = now;
        if (twice) activateSelection();
    }

    private void activateSelection() {
        if (selected == null || action != null || loading()) return;
        if (selected.directory()) navigate(selected.path());
        else choose();
    }

    @Override public final boolean mouseClicked(double x, double y, int button) {
        if (view == null || close || button != 0) return true;
        if (editPath && pathField.mouseClicked(x,y,button)) {
            pathField.setFocused(true);
            filter.setFocused(false);
            return true;
        }
        if (view.filters().height() > 0 && !drives() && filter.mouseClicked(x,y,button)) {
            filter.setFocused(true);
            pathField.setFocused(false);
            return true;
        }
        pathField.setFocused(false);
        filter.setFocused(false);
        for (Hit hit : hits) if (hit.area().contains(x,y)) { hit.action().run(); return true; }
        if (view.files().contains(x,y) && x >= view.files().right()-5 && visible > 0 && entries.size() > visible) {
            first = (int)((y-view.files().y())*(entries.size()-visible)/Math.max(1,view.files().height()-1));
            clamp();
        }
        return true;
    }

    private void clamp() { first = Math.clamp(first,0,Math.max(0,entries.size()-visible)); }

    @Override public final boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (view == null || !Double.isFinite(dy)) return true;
        if (view.places().contains(x,y)) {
            placeWheel -= dy * 3;
            int delta = (int)placeWheel;
            placeWheel -= delta;
            placeFirst = Math.clamp(placeFirst+delta,0,Math.max(0,places.size()-placeVisible));
        } else if (view.files().contains(x,y)) {
            fileWheel -= dy * 3;
            int delta = (int)fileWheel;
            fileWheel -= delta;
            first += delta;
            clamp();
        }
        return true;
    }

    @Override public final boolean keyPressed(int key,int scan,int mods) {
        boolean ctrl = (mods&2)!=0, alt = (mods&4)!=0;
        boolean enter = key==257 || key==335;
        if (ctrl && key==76) { openPath(); return true; }
        if (ctrl && key==70 && view!=null && view.filters().height()>0 && !drives() && action==null) {
            pathField.setFocused(false);
            filter.setFocused(true);
            return true;
        }
        if (ctrl && enter) { choose(); return true; }
        if (alt && key==263) { back(false); return true; }
        if (alt && key==262) { back(true); return true; }
        if (alt && key==265) { up(); return true; }
        if (key==294) { load(); return true; }
        if (key==296) { navigate(null); return true; }
        if (pathField.isFocused()) {
            if (enter) openTypedPath(); else pathField.keyPressed(key,scan,mods);
            return true;
        }
        if (filter.isFocused()) {
            if (enter) { filter.setFocused(false); load(); }
            else filter.keyPressed(key,scan,mods);
            return true;
        }
        if (key==259) up();
        else if (key==265 || key==264 || key==266 || key==267) moveSelection(key);
        else if (enter) activateSelection();
        else if (ctrl && key==67 && !drives())
            Minecraft.getInstance().keyboardHandler.setClipboard((selected == null ? directory() : selected.path()).toString());
        return true;
    }

    private void moveSelection(int key) {
        if (entries.isEmpty()) return;
        int old = selected == null ? -1 : entries.indexOf(selected);
        int delta = switch (key) {
            case 265 -> -1;
            case 264 -> 1;
            case 266 -> -Math.max(1,visible);
            default -> Math.max(1,visible);
        };
        int target = old == -1 ? Math.clamp(first,0,entries.size()-1) : Math.clamp(old+delta,0,entries.size()-1);
        selected = entries.get(target);
        lastClick = null;
        if (target < first) first = target;
        else if (target >= first+visible) first = target - Math.max(1,visible) + 1;
        clamp();
    }

    @Override public final boolean charTyped(char codePoint, int mods) {
        if (pathField.isFocused()) pathField.charTyped(codePoint,mods);
        else if (filter.isFocused()) filter.charTyped(codePoint,mods);
        return true;
    }
}
