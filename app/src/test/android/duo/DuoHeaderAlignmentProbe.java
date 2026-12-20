import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import java.io.FileOutputStream;
import java.lang.reflect.Constructor;
import java.util.Arrays;

/** Same network content at every battery value, using the MiSans Rounded digit runs and Canvas. */
public final class DuoHeaderAlignmentProbe {
    static void run(Context context, ClassLoader cl, String output) throws Exception {
        String p = "com.takekazex.hypertweak.presentation.icon.duo.";
        Class<?> drawableType = cl.loadClass(p + "DuoDrawable");
        Class<?> layerType = cl.loadClass(p + "DuoRenderLayer");
        Class<?> contentType = cl.loadClass(p + "DuoContent");
        Class<?> sizesType = cl.loadClass(p + "DuoSizes");
        Constructor<?> battery = cl.loadClass(p + "DuoBattery").getConstructor(int.class, boolean.class, boolean.class, Integer.class);
        Constructor<?> content = Arrays.stream(contentType.getConstructors()).filter(c -> c.getParameterCount() == 12).findFirst().get();
        Constructor<?> row = cl.loadClass(p + "DuoSignalRow").getConstructor(int.class, int.class, int.class);
        Class<?> rendererType = cl.loadClass(p + "DuoTopRenderer");
        Object renderer = rendererType.getConstructor().newInstance();
        Object layer = Enum.valueOf((Class) layerType, "COMPOSITE");
        Drawable icon = (Drawable) drawableType.getConstructor(layerType).newInstance(layer);
        Object sizes = drawableType.getMethod("getSizes").invoke(icon);
        Float firstAngle = null, lastAngle = null;
        Float baseline = null;
        for (int percent = 0; percent <= 100; percent++) for (boolean charging : new boolean[]{false, true}) {
            Object layout = rendererType.getMethod("measure", int.class, boolean.class, boolean.class, sizesType)
                .invoke(renderer, percent, true, charging, sizes);
            Object geometry = layout.getClass().getMethod("getGeometry").invoke(layout);
            float a = (Float) geometry.getClass().getMethod("getHalfGapDegrees").invoke(geometry);
            float y = (Float) geometry.getClass().getMethod("getCenterY").invoke(geometry);
            float height = (Float) geometry.getClass().getMethod("getHeight").invoke(geometry);
            if (baseline != null && Math.abs(y - baseline) > .001f)
                throw new AssertionError("Number jumped at " + percent + " charging=" + charging);
            baseline = y;
            boolean bolt = (Boolean) geometry.getClass().getMethod("getBolt").invoke(geometry);
            if (bolt != (charging && percent < 100))
                throw new AssertionError("Unexpected inline bolt at " + percent);
            if (!String.valueOf(Math.max(1, percent)).equals(layout.getClass().getMethod("getText").invoke(layout)))
                throw new AssertionError("Wrong charge label at " + percent);
            // 13 pt is the top of the smaller dual-line Wi-Fi symbol frame.
            if (y + height / 2f > 13f) throw new AssertionError("Header crowds network glyph: " + percent + " charging=" + charging);
            Object withoutNumber = rendererType.getMethod("measure", int.class, boolean.class, boolean.class, sizesType)
                .invoke(renderer, percent, false, charging, sizes);
            if ((withoutNumber != null) != charging)
                throw new AssertionError("Wrong bolt-only state at " + percent);
            if (firstAngle == null) firstAngle = a;
            lastAngle = a;
        }
        if (Math.abs(firstAngle - lastAngle) < 1f) throw new AssertionError("Opening must follow actual width");
        int[] values = {0, 7, 23, 72, 85, 96, 99, 100};
        Bitmap sheet = Bitmap.createBitmap(144 * values.length, 176 * 2, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(sheet); canvas.drawColor(Color.rgb(18, 18, 20));
        Paint label = new Paint(Paint.ANTI_ALIAS_FLAG); label.setColor(Color.WHITE);
        label.setTextSize(12); label.setTextAlign(Paint.Align.CENTER);
        drawableType.getMethod("setShowTopPercent", boolean.class).invoke(icon, true);
        drawableType.getMethod("setDualSignalDots", boolean.class).invoke(icon, true);
        drawableType.getMethod("setForeground", int.class).invoke(icon, Color.WHITE);
        for (int charging = 0; charging < 2; charging++) for (int i = 0; i < values.length; i++) {
            Object state = DuoRenderProbe.content(content,battery.newInstance(values[i], charging == 1, false, null),
                4, null, 4, false, false, false, Arrays.asList(4, 2),
                Arrays.asList(row.newInstance(1, 0, 4), row.newInstance(2, 1, 2)), 1);
            drawableType.getMethod("setContent", contentType).invoke(icon, state);
            int x = i * 144, y = charging * 176;
            icon.setBounds(x + 8, y + 8, x + 136, y + 136); icon.draw(canvas);
            canvas.drawText(values[i] + (charging == 1 ? " charging" : " normal"), x + 72, y + 160, label);
        }
        try (FileOutputStream out = new FileOutputStream(output)) { sheet.compress(Bitmap.CompressFormat.PNG, 100, out); }
        System.out.println("PASS actual_font_header_alignment_cases=202 same_content_render_cases=16");
    }
}
