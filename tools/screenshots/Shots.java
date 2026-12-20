import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.*;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import javax.imageio.ImageIO;
import javax.swing.*;

/**
 * Takes the screenshots of the website's guide (src/guide.html).
 *
 * It starts Neembuu Uploader in this JVM, drives it the way a user would and
 * paints its windows to PNG files at twice their size, so it needs no
 * screen-recording permission. Nothing is uploaded: the finished upload is
 * drawn from the link given in -Dshots.link.
 *
 * Run it with take.sh, which gives the app a fresh home folder, its plugins
 * and the sample files.
 *
 * Usage: java -Duser.home=HOME -Dshots.link=URL -cp NeembuuUploader.jar:CLASSES Shots OUT_DIR FILES_DIR
 */
public class Shots {
    static File out, files;
    static JFrame main;
    static Object nu; // neembuu.uploader.NeembuuUploader

    public static void main(String[] args) throws Exception {
        out = new File(args[0]);
        files = new File(args[1]);
        out.mkdirs();
        new Thread(() -> {
            try { Class.forName("neembuu.uploader.Main").getMethod("main", String[].class).invoke(null, (Object) new String[0]); }
            catch (Throwable t) { t.printStackTrace(); }
        }, "nu-main").start();

        main = waitFor(() -> {
            for (Frame f : Frame.getFrames())
                if (f.isShowing() && f instanceof JFrame && find(f, JTabbedPane.class, null) != null) return (JFrame) f;
            return null;
        }, 60, "main window");
        // Let the plugins load and the window settle.
        waitFor(() -> hostCount() > 0 ? true : null, 60, "host plugins");
        Thread.sleep(3000);
        nu = Class.forName("neembuu.uploader.NeembuuUploader").getMethod("getInstance").invoke(null);
        edt(() -> { main.setSize(1180, 700); main.setLocationRelativeTo(null); });
        Thread.sleep(1500);
        log("hosts loaded: " + hostCount());

        // First start (the home folder is new): the app asks for a language...
        JDialog lang = waitFor(() -> visibleDialog(null), 15, "language dialog (is the home folder new?)");
        Thread.sleep(800);
        snap(lang, "language");
        click(buttonWithText(lang, "OK"));
        Thread.sleep(2500);
        // ...then opens the account manager: save it empty.
        JDialog acc = waitFor(() -> visibleDialog(null), 20, "accounts manager");
        Thread.sleep(1200);
        click(buttonWithText(acc, "Save"));
        Thread.sleep(2000);
        JDialog left = visibleDialog(null);
        if (left != null) { log("closing " + left.getTitle()); edt(() -> left.setVisible(false)); }

        // Select hosts dialog.
        click(button(main, "selectHostsButton"));
        JDialog hosts = waitFor(() -> visibleDialog(null), 20, "hosts dialog");
        Thread.sleep(1000);
        for (String h : new String[]{"Litterbox.Catbox.moe", "GoFile.io", "Catbox.moe"}) {
            JCheckBox box = hostBox(h);
            if (box == null) { log("no checkbox for " + h); continue; }
            edt(() -> { if (!box.isSelected()) box.doClick(); });
        }
        // Show the tab where hosts are picked for uploading.
        JTabbedPane hostTabs = find(hosts, JTabbedPane.class, null);
        edt(() -> { for (int i = 0; i < hostTabs.getTabCount(); i++) if (hostTabs.getTitleAt(i).contains("Free")) hostTabs.setSelectedIndex(i); });
        Thread.sleep(800);
        snap(hosts, "select-hosts");
        edt(() -> hosts.setVisible(false));
        Thread.sleep(800);

        // Files, as if dropped on the window.
        selectFiles(new File(files, "holiday-video.mp4"), new File(files, "report.pdf"));
        Thread.sleep(800);
        snap(main, "files-selected");

        // Add to queue: the first time, the app asks whether to start the queue.
        click(button(main, "addToQueueButton"));
        JDialog ask = waitFor(() -> visibleDialog(hosts), 20, "start queue question");
        Thread.sleep(800);
        snap(ask, "start-question");
        click(buttonWithText(ask, "No"));
        Thread.sleep(1500);
        snap(main, "queue");

        // Keep nothing of that queue: those files are never uploaded.
        removeAllRows();
        Thread.sleep(800);

        // A small text file queued for GoFile.io only.
        for (String h : new String[]{"Litterbox.Catbox.moe", "Catbox.moe"}) {
            JCheckBox box = hostBox(h);
            if (box != null) edt(() -> { if (box.isSelected()) box.doClick(); });
        }
        selectFiles(new File(files, "neembuu-uploader-test.txt"));
        click(button(main, "addToQueueButton"));
        Thread.sleep(1000);
        JDialog again = visibleDialog(hosts);
        if (again != null) click(buttonWithText(again, "No"));
        log("queued rows: " + rowCount() + " " + rowsDescription());
        if (rowCount() != 1 || !rowsDescription().contains("GoFile")) throw new IllegalStateException("unexpected queue: " + rowsDescription());
        // The queue was not started, so the row must still be waiting.
        if (!"QUEUED".equals(status(0))) {
            log("the upload is not waiting in the queue (" + status(0) + "): stopping before it is sent");
            System.exit(1);
        }
        String link = System.getProperty("shots.link");
        if (link == null) throw new IllegalStateException("set -Dshots.link");
        // Draw it as finished, with the link GoFile.io gave for this file.
        Object up = uploads().get(0);
        edt(() -> {
            try {
                Class<?> au = Class.forName("neembuu.uploader.interfaces.abstractimpl.AbstractUploader");
                Class<?> st = Class.forName("neembuu.uploader.interfaces.UploadStatus");
                Field f;
                f = au.getDeclaredField("downURL"); f.setAccessible(true); f.set(up, link);
                f = au.getDeclaredField("delURL"); f.setAccessible(true);
                f.set(up, st.getMethod("getLocaleSpecificString").invoke(Enum.valueOf((Class) st, "NA")));
                f = au.getDeclaredField("uploadProgress"); f.setAccessible(true);
                ((java.util.concurrent.atomic.AtomicInteger) f.get(up)).set(100);
                f = au.getDeclaredField("status"); f.setAccessible(true); f.set(up, Enum.valueOf((Class) st, "UPLOADFINISHED"));
                // Record it in the upload history the way the app does (this only writes ~/recent.log).
                Method rec = Class.forName("neembuu.uploader.uploaders.common.CommonUploaderTasks")
                        .getDeclaredMethod("writeRecentlyUploaded", Class.forName("neembuu.uploader.interfaces.Uploader"));
                rec.setAccessible(true);
                rec.invoke(null, up);
                // The app shows Stop Further enabled while its queue runs.
                button(main, "startQueueButton").setEnabled(false);
                button(main, "stopFurtherButton").setEnabled(true);
            } catch (Exception e) { throw new RuntimeException(e); }
        });
        Thread.sleep(2500);
        log("status: " + status(0) + " url: " + rowsDescription());
        if (!"UPLOADFINISHED".equals(status(0))) throw new IllegalStateException("upload did not finish");
        snap(main, "upload-finished");

        // Right-click menu on the finished upload.
        JTable table = find(main, JTable.class, null);
        edt(() -> {
            table.setRowSelectionInterval(0, 0);
            Rectangle r = table.getCellRect(0, 1, true);
            try {
                Class<?> pb = Class.forName("neembuu.uploader.PopupBuilder");
                Method gi = pb.getMethod("getInstance"); gi.setAccessible(true);
                Method show = pb.getMethod("show", Component.class, int.class, int.class); show.setAccessible(true);
                show.invoke(gi.invoke(null), table, r.x + 60, r.y + r.height / 2);
            } catch (Exception e) { throw new RuntimeException(e); }
        });
        Thread.sleep(1200);
        JPopupMenu menu = (JPopupMenu) privateField(Class.forName("neembuu.uploader.PopupBuilder").getMethod("getInstance"), "popup");
        snap(main, "links-menu", menu);
        edt(() -> MenuSelectionManager.defaultManager().clearSelectedPath());
        Thread.sleep(800);

        // The other tabs, in the app's order (the About tab is not in the guide).
        JTabbedPane tabs = find(main, JTabbedPane.class, null);
        String[] names = {null, "upload-history", "accounts", "settings"};
        for (int i = 1; i < names.length; i++) {
            final int t = i;
            edt(() -> tabs.setSelectedIndex(t));
            Thread.sleep(1500);
            log("tab " + i + ": " + tabs.getTitleAt(i));
            snap(main, names[i]);
        }
        log("done");
        System.exit(0);
    }

    // ---- app helpers ------------------------------------------------------

    static int hostCount() {
        try {
            Method m = Class.forName("neembuu.uploader.NeembuuUploader").getDeclaredMethod("unsyncEntries_map");
            m.setAccessible(true);
            return ((Set<?>) m.invoke(null)).size();
        } catch (Exception e) { return 0; }
    }

    /** The checkbox that selects a host for the next uploads (not the one that activates its plugin). */
    @SuppressWarnings("unchecked")
    static JCheckBox hostBox(String name) throws Exception {
        Method m = Class.forName("neembuu.uploader.NeembuuUploader").getDeclaredMethod("unsyncEntries_map");
        m.setAccessible(true);
        for (Map.Entry<JCheckBox, ?> e : (Set<Map.Entry<JCheckBox, ?>>) m.invoke(null))
            if (name.equalsIgnoreCase(e.getKey().getText())) return e.getKey();
        return null;
    }

    static void selectFiles(File... fs) throws Exception {
        edt(() -> {
            try {
                Field f = nu.getClass().getDeclaredField("files"); f.setAccessible(true);
                f.set(nu, new ArrayList<>(Arrays.asList(fs)));
                Field t = nu.getClass().getDeclaredField("inputFileTextField"); t.setAccessible(true);
                ((JTextField) t.get(nu)).setText(fs.length == 1 ? fs[0].toString() : fs.length + " files selected");
            } catch (Exception e) { throw new RuntimeException(e); }
        });
        // Use the app's own wording for "n files selected".
        if (fs.length > 1) edt(() -> {
            try {
                Object tr = Class.forName("neembuu.uploader.translation.Translation").getMethod("T").invoke(null);
                String word = (String) tr.getClass().getMethod("nfilesselected").invoke(tr);
                Field t = nu.getClass().getDeclaredField("inputFileTextField"); t.setAccessible(true);
                ((JTextField) t.get(nu)).setText(fs.length + " " + word);
            } catch (Exception e) { throw new RuntimeException(e); }
        });
    }

    static JButton button(Object owner, String field) throws Exception {
        Field f = nu.getClass().getDeclaredField(field); f.setAccessible(true);
        return (JButton) f.get(nu);
    }

    static List<?> uploads() throws Exception {
        return (List<?>) Class.forName("neembuu.uploader.NUTableModel").getField("uploadList").get(null);
    }

    static int rowCount() throws Exception { return uploads().size(); }

    static String status(int i) {
        try {
            Object u = uploads().get(i);
            return String.valueOf(u.getClass().getMethod("getStatus").invoke(u));
        } catch (Exception e) { return ""; }
    }

    static String rowsDescription() throws Exception {
        StringBuilder sb = new StringBuilder();
        for (Object u : new ArrayList<>(uploads())) {
            Class<?> c = Class.forName("neembuu.uploader.interfaces.Uploader");
            sb.append("[").append(c.getMethod("getFileName").invoke(u)).append(" -> ")
              .append(c.getMethod("getHost").invoke(u)).append(" ")
              .append(c.getMethod("getStatus").invoke(u)).append(" ")
              .append(c.getMethod("getDownloadURL").invoke(u)).append("]");
        }
        return sb.toString();
    }

    static void removeAllRows() throws Exception {
        Object model = Class.forName("neembuu.uploader.NUTableModel").getMethod("getInstance").invoke(null);
        Method rm = model.getClass().getMethod("removeUpload", int.class);
        edt(() -> {
            try { for (int i = rowCount() - 1; i >= 0; i--) rm.invoke(model, i); }
            catch (Exception e) { throw new RuntimeException(e); }
        });
        if (rowCount() != 0) throw new IllegalStateException("rows left: " + rowsDescription());
    }

    // ---- Swing helpers ----------------------------------------------------

    static JDialog visibleDialog(Window except) {
        for (Window w : Window.getWindows())
            if (w.isShowing() && w instanceof JDialog && w != except) return (JDialog) w;
        return null;
    }

    static JButton buttonWithText(Container root, String text) {
        return find(root, JButton.class, b -> text.equalsIgnoreCase(b.getText()));
    }

    interface Test<T> { boolean ok(T t); }

    @SuppressWarnings("unchecked")
    static <T extends Component> T find(Container root, Class<T> type, Test<T> test) {
        for (Component c : root.getComponents()) {
            if (type.isInstance(c) && (test == null || test.ok((T) c))) return (T) c;
            if (c instanceof Container) {
                T found = find((Container) c, type, test);
                if (found != null) return found;
            }
        }
        return null;
    }

    static void click(JButton b) {
        if (b == null) throw new IllegalStateException("button not found");
        SwingUtilities.invokeLater(b::doClick); // may open a modal dialog: do not wait
    }

    interface Check<T> { T get() throws Exception; }

    static <T> T waitFor(Check<T> c, int seconds, String what) throws Exception {
        long end = System.currentTimeMillis() + seconds * 1000L;
        while (System.currentTimeMillis() < end) {
            AtomicReference<T> r = new AtomicReference<>();
            edt(() -> { try { r.set(c.get()); } catch (Exception e) { /* not yet */ } });
            if (r.get() != null) return r.get();
            Thread.sleep(300);
        }
        throw new IllegalStateException("timed out waiting for " + what);
    }

    static void edt(Runnable r) throws Exception {
        if (SwingUtilities.isEventDispatchThread()) r.run(); else SwingUtilities.invokeAndWait(r);
    }

    static Object privateField(Method getInstance, String name) throws Exception {
        getInstance.setAccessible(true);
        Object o = getInstance.invoke(null);
        Field f = o.getClass().getDeclaredField(name); f.setAccessible(true);
        return f.get(o);
    }

    static void snap(Window w, String name) throws Exception { snap(w, name, null); }

    static void snap(Window w, String name, JComponent overlay) throws Exception {
        edt(() -> {
            JRootPane root = ((RootPaneContainer) w).getRootPane();
            int scale = 2;
            int height = root.getHeight();
            JTabbedPane tabs = w == main ? find(main, JTabbedPane.class, null) : null;
            if (tabs != null && tabs.getSelectedIndex() == 0) {
                // Stop below the Upload Queue panel: the banner under it is empty (its image came from neembuu.com).
                try {
                    Container queuePanel = button(main, "startQueueButton").getParent();
                    Rectangle r = SwingUtilities.convertRectangle(queuePanel.getParent(), queuePanel.getBounds(), root);
                    height = Math.min(height, r.y + r.height + 8);
                } catch (Exception e) { throw new RuntimeException(e); }
            }
            BufferedImage img = new BufferedImage(root.getWidth() * scale, height * scale, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = img.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.scale(scale, scale);
            root.printAll(g);
            if (overlay != null && overlay.isShowing()) {
                // A popup menu is its own window: draw it where it is on screen.
                Point o = overlay.getLocationOnScreen(), r0 = root.getLocationOnScreen();
                g.translate(o.x - r0.x, o.y - r0.y);
                int pw = overlay.getWidth(), ph = overlay.getHeight();
                for (int i = 6; i > 0; i--) { // soft shadow
                    g.setColor(new Color(0, 0, 0, 8));
                    g.fillRoundRect(-i + 2, -i + 4, pw + 2 * i - 4, ph + 2 * i - 4, 14, 14);
                }
                g.setColor(new Color(0xF4F4F4));
                g.fillRoundRect(0, 0, pw, ph, 10, 10);
                g.clipRect(0, 0, pw, ph);
                overlay.printAll(g);
                g.setClip(null);
                g.setColor(new Color(0xC8C8C8));
                g.drawRoundRect(0, 0, pw - 1, ph - 1, 10, 10);
            } else if (overlay != null) log("overlay not showing");
            g.dispose();
            try { ImageIO.write(img, "png", new File(out, name + ".png")); }
            catch (Exception e) { throw new RuntimeException(e); }
        });
        log("saved " + name);
    }

    static void log(String s) { System.out.println("[shots] " + s); }
}
