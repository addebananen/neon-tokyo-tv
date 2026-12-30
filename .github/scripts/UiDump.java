import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.UiAutomation;
import android.graphics.Rect;
import android.os.HandlerThread;
import android.os.Looper;
import android.view.accessibility.AccessibilityNodeInfo;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeoutException;

/**
 * The screen's elements as `uiautomator dump` writes them, without its waiting: that one asks for a
 * whole second in which nothing on the screen changes and gives up after ten, with no file, so on a
 * page with a playing film or a moving clock every look at the screen took ten seconds and more
 * (2026-12-30: a walk of forty minutes spent most of them there). This one waits a short quiet of
 * its own, a moment at most, and then writes what is there.
 *
 * It also leaves the box's own accessibility service (the Control Center, the banners) as it is,
 * which `uiautomator dump` unbinds while it runs.
 *
 * adb shell CLASSPATH=/data/local/tmp/uidump.dex app_process /system/bin UiDump <file> [quiet ms] [at most ms]
 */
public final class UiDump {
    private static final int KEEP_SERVICES = 1; // UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES

    public static void main(String[] args) throws Exception {
        File out = new File(args[0]);
        long quiet = args.length > 1 ? Long.parseLong(args[1]) : 300;
        long most = args.length > 2 ? Long.parseLong(args[2]) : 1500;
        HandlerThread thread = new HandlerThread("UiDump");
        thread.start();
        Object connection = Class.forName("android.app.UiAutomationConnection").getConstructor().newInstance();
        UiAutomation automation = UiAutomation.class
                .getDeclaredConstructor(Looper.class, Class.forName("android.app.IUiAutomationConnection"))
                .newInstance(thread.getLooper(), connection);
        UiAutomation.class.getMethod("connect", int.class).invoke(automation, KEEP_SERVICES);
        int code = 1;
        try {
            AccessibilityServiceInfo info = automation.getServiceInfo();
            info.flags |= AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS;
            automation.setServiceInfo(info);
            try {
                automation.waitForIdle(quiet, most);
            } catch (TimeoutException moving) {
                // a screen that never rests is written as it is
            }
            AccessibilityNodeInfo root = null;
            for (int i = 0; i < 10 && root == null; i++) {
                root = automation.getRootInActiveWindow();
                if (root == null) Thread.sleep(200);
            }
            if (root == null) {
                System.err.println("ERROR: no window in front");
            } else {
                File part = new File(out.getPath() + ".part");
                try (Writer w = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(part), StandardCharsets.UTF_8))) {
                    w.write("<?xml version='1.0' encoding='UTF-8' standalone='yes' ?><hierarchy rotation=\"0\">");
                    node(w, root, 0);
                    w.write("</hierarchy>");
                }
                if (part.renameTo(out)) {
                    code = 0;
                    System.out.println("UI hierchary dumped to: " + out + " (" + nodes + " elements, " + words + " with words, window " + root.getWindowId() + ")");
                }
            }
        } finally {
            UiAutomation.class.getMethod("disconnect").invoke(automation);
        }
        // (the binder threads would keep the process)
        System.exit(code);
    }

    private static int nodes, words;

    private static void node(Writer w, AccessibilityNodeInfo n, int index) throws Exception {
        nodes++;
        if ((n.getText() != null && n.getText().length() > 0) || (n.getContentDescription() != null && n.getContentDescription().length() > 0)) words++;
        w.write("<node");
        put(w, "index", Integer.toString(index));
        put(w, "text", n.getText());
        put(w, "resource-id", n.getViewIdResourceName());
        put(w, "class", n.getClassName());
        put(w, "package", n.getPackageName());
        put(w, "content-desc", n.getContentDescription());
        put(w, "checkable", Boolean.toString(n.isCheckable()));
        put(w, "checked", Boolean.toString(n.isChecked()));
        put(w, "clickable", Boolean.toString(n.isClickable()));
        put(w, "enabled", Boolean.toString(n.isEnabled()));
        put(w, "focusable", Boolean.toString(n.isFocusable()));
        put(w, "focused", Boolean.toString(n.isFocused()));
        put(w, "scrollable", Boolean.toString(n.isScrollable()));
        put(w, "long-clickable", Boolean.toString(n.isLongClickable()));
        put(w, "password", Boolean.toString(n.isPassword()));
        put(w, "selected", Boolean.toString(n.isSelected()));
        Rect r = new Rect();
        n.getBoundsInScreen(r);
        // (as uiautomator: only what is on the screen)
        if (!r.intersect(SCREEN)) r.setEmpty();
        put(w, "bounds", r.toShortString());
        w.write(">");
        int count = n.getChildCount();
        for (int i = 0; i < count; i++) {
            AccessibilityNodeInfo child = n.getChild(i);
            if (child != null && child.isVisibleToUser()) node(w, child, i);
        }
        w.write("</node>");
    }

    private static final Rect SCREEN = screen();

    private static Rect screen() {
        try {
            Object global = Class.forName("android.hardware.display.DisplayManagerGlobal").getMethod("getInstance").invoke(null);
            Object info = global.getClass().getMethod("getDisplayInfo", int.class).invoke(global, 0);
            return new Rect(0, 0, info.getClass().getField("logicalWidth").getInt(info), info.getClass().getField("logicalHeight").getInt(info));
        } catch (Exception e) {
            return new Rect(0, 0, 3840, 2160);
        }
    }

    private static void put(Writer w, String name, CharSequence value) throws Exception {
        w.write(" " + name + "=\"");
        if (value != null) {
            for (int i = 0; i < value.length(); i++) {
                char c = value.charAt(i);
                switch (c) {
                    case '&': w.write("&amp;"); break;
                    case '<': w.write("&lt;"); break;
                    case '>': w.write("&gt;"); break;
                    case '"': w.write("&quot;"); break;
                    case '\n': w.write("&#10;"); break;
                    case '\r': w.write("&#13;"); break;
                    case '\t': w.write("&#9;"); break;
                    // (a sign XML can't hold, a lone half of an emoji: a dot, as uiautomator)
                    default: w.write(c < 0x20 || c == 0xFFFE || c == 0xFFFF || lone(value, i) ? '.' : c);
                }
            }
        }
        w.write("\"");
    }

    private static boolean lone(CharSequence s, int i) {
        char c = s.charAt(i);
        if (Character.isHighSurrogate(c)) return i + 1 >= s.length() || !Character.isLowSurrogate(s.charAt(i + 1));
        if (Character.isLowSurrogate(c)) return i == 0 || !Character.isHighSurrogate(s.charAt(i - 1));
        return false;
    }
}
