import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

import kotlin.sequences.Sequence;
import shark.CloseableHeapGraph;
import shark.GcRoot;
import shark.HeapField;
import shark.HeapGraph;
import shark.HeapObject;
import shark.HeapValue;
import shark.HprofHeapGraph;
import shark.HprofIndex;

/**
 * The health pass's bitmap list (the speed critic, round 10: 119.6 MB of bitmaps in the heap at
 * 1080p, four bigger than the screen, and nothing said whose they were). Reads a heap dump with
 * Shark (LeakCanary's heap reader, the jars shark-cli brings) and prints every Bitmap of at least
 * the given size in MB, largest first, with what holds it, up to five holders up: each line the
 * holder's class and the field (or array) the bitmap or the holder below sits in. A holder in the
 * app's own code (com.lumera) ends the chain early, as that is the one to look at.
 *
 * javac -cp "$SHARK/lib/*" HeapBitmaps.java; java -cp "$SHARK/lib/*:." HeapBitmaps heap.hprof 4
 */
public class HeapBitmaps {
    private static final int UP = 5;

    public static void main(String[] args) throws Exception {
        File file = new File(args[0]);
        double minMb = args.length > 1 ? Double.parseDouble(args[1]) : 4.0;
        CloseableHeapGraph graph = HprofHeapGraph.Companion.openHeapGraph(file, null, HprofIndex.Companion.defaultIndexedGcRootTags());
        try {
            run(graph, minMb);
        } finally {
            graph.close();
        }
    }

    private static <T> Iterable<T> each(Sequence<T> s) {
        return s::iterator;
    }

    private static final class Big {
        final long id; final int w; final int h; final long bytes; final String config;
        Big(long id, int w, int h, long bytes, String config) { this.id = id; this.w = w; this.h = h; this.bytes = bytes; this.config = config; }
    }

    private static void run(HeapGraph graph, double minMb) {
        HeapObject.HeapClass bitmapClass = graph.findClassByName("android.graphics.Bitmap");
        if (bitmapClass == null) { System.out.println("no android.graphics.Bitmap in this heap"); return; }
        List<Big> bigs = new ArrayList<>();
        long all = 0; int count = 0;
        for (HeapObject.HeapInstance i : each(graph.getInstances())) {
            if (!i.instanceOf(bitmapClass)) continue;
            Integer w = intField(i, "mWidth"), h = intField(i, "mHeight");
            if (w == null || h == null) continue;
            Boolean recycled = boolField(i, "mRecycled");
            if (recycled != null && recycled) continue;
            // (bytes as ARGB_8888, the box's own; a hardware bitmap's pixels are on the GPU)
            long bytes = 4L * w * h;
            all += bytes; count++;
            if (bytes >= minMb * 1024 * 1024) bigs.add(new Big(i.getObjectId(), w, h, bytes, configOf(i)));
        }
        bigs.sort((a, b) -> Long.compare(b.bytes, a.bytes));
        System.out.printf("Bitmaps: %d, %.1f MB as ARGB_8888; %d of %.0f MB or more%n", count, all / 1048576.0, bigs.size(), minMb);
        if (bigs.isEmpty()) return;
        Set<Long> roots = new HashSet<>();
        for (GcRoot r : graph.getGcRoots()) roots.add(r.getId());
        // The chains: each level one pass over the heap for what holds the level below
        Map<Long, String> held = new HashMap<>();       // object -> "Holder.field" of its first holder
        Map<Long, Long> holder = new HashMap<>();       // object -> its first holder
        Map<Long, String> weak = new HashMap<>();       // object -> a Reference class that refers to it
        Set<Long> want = new HashSet<>();
        for (Big b : bigs) want.add(b.id);
        for (int level = 0; level < UP && !want.isEmpty(); level++) {
            Set<Long> next = new HashSet<>();
            for (HeapObject o : each(graph.getObjects())) {
                if (o instanceof HeapObject.HeapInstance) {
                    HeapObject.HeapInstance i = (HeapObject.HeapInstance) o;
                    for (HeapField f : each(i.readFields())) {
                        Long to = f.getValue().getAsObjectId();
                        // (a Reference's referent holds nothing: every Bitmap is a Cleaner's referent,
                        // NativeAllocationRegistry's, and as the first holder found it hid the real one,
                        // run 51414984524's four 14 MB pictures "held by sun.misc.Cleaner")
                        if (to != null && "referent".equals(f.getName())
                                && "java.lang.ref.Reference".equals(f.getDeclaringClass().getName())) {
                            if (want.contains(to)) weak.putIfAbsent(to, i.getInstanceClassName());
                            continue;
                        }
                        if (to != null && want.contains(to) && !holder.containsKey(to)) {
                            holder.put(to, i.getObjectId());
                            held.put(to, i.getInstanceClassName() + "." + f.getName());
                            if (!i.getInstanceClassName().startsWith("com.lumera.")) next.add(i.getObjectId());
                        }
                    }
                } else if (o instanceof HeapObject.HeapObjectArray) {
                    HeapObject.HeapObjectArray a = (HeapObject.HeapObjectArray) o;
                    if (a.getArrayClassName().startsWith("java.lang.Object") && a.readByteSize() > 4 * 1024 * 1024) continue;
                    int n = 0;
                    for (HeapValue v : each(a.readElements())) {
                        Long to = v.getAsObjectId();
                        if (to != null && want.contains(to) && !holder.containsKey(to)) {
                            holder.put(to, a.getObjectId());
                            held.put(to, a.getArrayClassName() + "[" + n + "]");
                            next.add(a.getObjectId());
                        }
                        n++;
                    }
                } else if (o instanceof HeapObject.HeapClass) {
                    HeapObject.HeapClass c = (HeapObject.HeapClass) o;
                    for (HeapField f : each(c.readStaticFields())) {
                        Long to = f.getValue().getAsObjectId();
                        if (to != null && want.contains(to) && !holder.containsKey(to)) {
                            holder.put(to, c.getObjectId());
                            held.put(to, "static " + c.getName() + "." + f.getName());
                        }
                    }
                }
            }
            next.removeAll(roots);
            want = next;
        }
        for (Big b : bigs) {
            StringBuilder line = new StringBuilder();
            line.append(String.format("%5.1f MB  %dx%d%s", b.bytes / 1048576.0, b.w, b.h, b.config.isEmpty() ? "" : " " + b.config));
            long at = b.id;
            for (int level = 0; level < UP; level++) {
                String by = held.get(at);
                if (by == null) {
                    if (roots.contains(at)) line.append("  <- (a GC root)");
                    else if (weak.containsKey(at)) line.append("  <- only a ").append(weak.get(at)).append(" (no strong holder: garbage the next GC takes)");
                    else if (level == 0) line.append("  <- (no holder found)");
                    break;
                }
                line.append("  <- ").append(by);
                Long up = holder.get(at);
                if (up == null || by.startsWith("com.lumera.") || by.startsWith("static ")) break;
                at = up;
            }
            System.out.println(line);
        }
    }

    private static Integer intField(HeapObject.HeapInstance i, String name) {
        HeapField f = i.get("android.graphics.Bitmap", name);
        return f == null ? null : f.getValue().getAsInt();
    }

    private static Boolean boolField(HeapObject.HeapInstance i, String name) {
        HeapField f = i.get("android.graphics.Bitmap", name);
        return f == null ? null : f.getValue().getAsBoolean();
    }

    private static String configOf(HeapObject.HeapInstance i) {
        // (mHardware where the heap keeps it: a GPU picture, none of its pixels in the app's memory)
        HeapField hw = i.get("android.graphics.Bitmap", "mHardware");
        if (hw != null && Boolean.TRUE.equals(hw.getValue().getAsBoolean())) return "(hardware)";
        return "";
    }
}
