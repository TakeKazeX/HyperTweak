import android.graphics.Bitmap;

import com.takekazex.hypertweak.presentation.icon.*;
import com.takekazex.hypertweak.settings.contract.SignalArtworkStyle;

import java.io.*;

/** Keep this probe compatible with the pre-refactor renderer so two APKs can be compared. */
public final class SignalPixels {
    public static void main(String[] args) throws Exception {
        var renderer = SignalArtworkRenderer.INSTANCE;
        int count = 0;
        try (var out =
                new DataOutputStream(new BufferedOutputStream(new FileOutputStream(args[0])))) {
            for (var style : SignalArtworkStyle.values()) {
                var single = SignalBarArtwork.INSTANCE.single(style, 0);
                var stacked = SignalBarArtwork.INSTANCE.stacked(style, 0);
                for (float weight : new float[] {0, .5f, 1})
                    for (float alpha : new float[] {0, .28f, .4f, 1}) {
                        var config = new SignalRenderConfig(60, 1, 1, alpha, .2f, 480, 1, weight);
                        for (int level = -1; level <= 4; level++)
                            for (int lower = -2; lower <= 4; lower++) {
                                Bitmap bitmap =
                                        lower == -2
                                                ? renderer.renderSingle(single, level, config)
                                                : renderer.renderStacked(
                                                        stacked, level, lower, config);
                                int width = bitmap.getWidth(), height = bitmap.getHeight();
                                int[] pixels = new int[width * height];
                                bitmap.getPixels(pixels, 0, width, 0, 0, width, height);
                                out.writeInt(width);
                                out.writeInt(height);
                                for (int pixel : pixels) out.writeByte(pixel >>> 24);
                                count++;
                            }
                    }
            }
        }
        System.out.println("Rendered " + count + " alpha masks");
    }
}
