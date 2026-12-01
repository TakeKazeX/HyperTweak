import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.RectF;
import android.os.Debug;
import android.os.Looper;
import android.widget.ImageView;
import android.widget.TextView;
import dalvik.system.PathClassLoader;
import java.lang.reflect.*;
import java.util.*;

/** Same detached production rendering/loading paths in both APKs; no windows or device input. */
public final class RenderingPerformanceProbe {
    public static final class NativeIconShape extends ImageView {
        public NativeIconShape(Context context) { super(context); }
    }
    private interface Operation { Object run(int i) throws Exception; }
    private static volatile Object sink;
    private static long bytes() { return Long.parseLong(Debug.getRuntimeStat("art.gc.bytes-allocated")); }
    private static void measure(String name, int n, Operation operation) throws Exception {
        System.gc();
        for (int round = -3; round < 7; round++) {
            long allocated = bytes(), cpu = Debug.threadCpuTimeNanos(), start = System.nanoTime();
            for (int i = 0; i < n; i++) sink = operation.run(i);
            long elapsed = System.nanoTime()-start, cpuUsed = Debug.threadCpuTimeNanos()-cpu;
            long used = bytes()-allocated;
            if (round >= 0) System.out.printf(Locale.US, "%s,%d,%d,%.3f,%.3f,%.3f%n",
                name, round, n, (double)elapsed/n, (double)cpuUsed/n, (double)used/n);
        }
    }
    private static Method method(Class<?> type, String prefix, int parameters) {
        return Arrays.stream(type.getDeclaredMethods()).filter(m -> m.getName().startsWith(prefix)
            && m.getParameterCount() == parameters).findFirst().orElseThrow();
    }
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
    public static void main(String[] args) {
        try { run(args); }
        catch (Throwable failure) { failure.printStackTrace(System.out); System.exit(1); }
    }
    private static void run(String[] args) throws Exception {
        Looper.prepareMainLooper();
        android.graphics.Typeface.class.getDeclaredMethod("loadPreinstalledSystemFontMap").invoke(null);
        Class<?> at = Class.forName("android.app.ActivityThread");
        Object thread = at.getMethod("systemMain").invoke(null);
        Context system = (Context) at.getMethod("getSystemContext").invoke(thread);
        Context moduleContext = system.createPackageContext("com.takekazex.hypertweak", Context.CONTEXT_IGNORE_SECURITY);
        ClassLoader loader = new PathClassLoader(args[0], ClassLoader.getSystemClassLoader());
        String p = "com.takekazex.hypertweak.";
        Class<?> generator = loader.loadClass(p+"presentation.icon.SignalBarArtwork");
        Object artworks = generator.getField("INSTANCE").get(null);
        Object[] styles = loader.loadClass(p+"settings.contract.SignalArtworkStyle").getEnumConstants();
        Method stacked = method(generator, "stacked", 2);
        Class<?> rendererType = loader.loadClass(p+"presentation.icon.SignalArtworkRenderer");
        Object renderer = rendererType.getField("INSTANCE").get(null);
        Method picture = method(rendererType, "signalPicture", 5);
        Object artwork = stacked.invoke(artworks, styles[0], 0f);
        check(picture.invoke(renderer, artwork, java.util.Arrays.asList(4, 2), .4f, .2f, 0f)
            == picture.invoke(renderer, artwork, java.util.Arrays.asList(4, 2), .4f, .2f, 0f), "cached signal recording");
        System.out.println("META fingerprint="+android.os.Build.FINGERPRINT);
        System.out.println("case,round,iterations,wall_ns_op,cpu_ns_op,allocated_bytes_op");
        // A style or spacing switch regenerates the artwork and records its first picture.
        measure("signal_artwork_switch", 100, i -> picture.invoke(renderer,
            stacked.invoke(artworks, styles[i % styles.length], (i % 3) * .5f), java.util.Arrays.asList(4, 2), .4f, .2f, 0f));

        Class<?> frameType = loader.loadClass(p+"hook.rules.systemui.icon.PanelGlyphFrame");
        Method capture = frameType.getMethod("captureView", android.view.View.class, RectF.class);
        Method revision = frameType.getMethod("getRevision");
        Bitmap bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888); bitmap.eraseColor(Color.WHITE);
        NativeIconShape image = new NativeIconShape(system); image.setImageBitmap(bitmap); image.layout(0,0,64,64);
        Object imageFrame = frameType.getConstructor().newInstance();
        check((Boolean)capture.invoke(imageFrame,image,null), "image capture");
        int initial = (Integer)revision.invoke(imageFrame);
        measure("glyph_native_subclass_dirty", 2000, i -> {image.invalidate();return capture.invoke(imageFrame,image,null);});
        check((Integer)revision.invoke(imageFrame)==initial, "unchanged dirty artwork must keep revision");
        image.setImageTintList(android.content.res.ColorStateList.valueOf(Color.RED));
        capture.invoke(imageFrame,image,null);
        check((Integer)revision.invoke(imageFrame)>initial,"in-place tint must invalidate snapshot");
        TextView text = new TextView(system); text.setLayoutParams(new android.view.ViewGroup.LayoutParams(192,64));
        text.setText("Carrier 5G"); text.setTextSize(18); text.setTextColor(Color.WHITE);
        text.layout(0,0,192,64); Object textFrame = frameType.getConstructor().newInstance();
        check((Boolean)capture.invoke(textFrame,text,null), "text capture");
        measure("glyph_text_dirty", 1000, i -> {text.invalidate();return capture.invoke(textFrame,text,null);});
        text.setText("Changed");
        text.measure(android.view.View.MeasureSpec.makeMeasureSpec(192, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(64, android.view.View.MeasureSpec.EXACTLY));
        text.layout(0,0,192,64);
        int old = (Integer)revision.invoke(textFrame); capture.invoke(textFrame,text,null);
        check((Integer)revision.invoke(textFrame)>old,"text content mutation");
        System.out.println("PASS unchanged_dirty_revision tint_mutation text_mutation");
    }
}
