import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.AssetManager;
import android.content.res.Resources;

/** A detached APK may have a different resource table from the installed release. */
final class ProbeResources extends ContextWrapper {
    private final Resources resources;
    private final Resources.Theme theme;

    ProbeResources(Context system, String apk) throws ReflectiveOperationException {
        super(system);
        AssetManager assets = AssetManager.class.getDeclaredConstructor().newInstance();
        AssetManager.class.getMethod("addAssetPath", String.class).invoke(assets, apk);
        Resources base = system.getResources();
        resources = new Resources(assets, base.getDisplayMetrics(), base.getConfiguration());
        theme = resources.newTheme();
        theme.applyStyle(android.R.style.Theme_Material, true);
    }

    @Override public String getPackageName() { return "com.takekazex.hypertweak"; }
    @Override public Resources getResources() { return resources; }
    @Override public Resources.Theme getTheme() { return theme; }
}
