import android.content.*;
import android.content.res.*;
import android.graphics.*;
import android.graphics.drawable.*;

import com.takekazex.hypertweak.hook.rules.systemui.icon.MobileTypeConfig;
import com.takekazex.hypertweak.hook.rules.systemui.icon.MobileTypeOutput;
import com.takekazex.hypertweak.hook.rules.systemui.icon.MobileTypeRenderer;
import com.takekazex.hypertweak.hook.rules.systemui.icon.duo.DuoDotHandoverRenderer;
import com.takekazex.hypertweak.hook.rules.systemui.icon.duo.DuoIconView;
import com.takekazex.hypertweak.presentation.icon.*;
import com.takekazex.hypertweak.presentation.icon.duo.*;
import com.takekazex.hypertweak.settings.contract.*;

import java.io.*;
import java.util.*;

/** Offscreen catalog rendered by the debug APK on Android. */
public final class IconAtlas {
    static int W = 2160, H = 4375, white = -1, accent = 0xff79dccc, ink = 0xffdbe2ec;
    static Bitmap page = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
    static Canvas c = new Canvas(page);
    static Resources res;
    static Context ctx;
    static String pkg = "com.takekazex.hypertweak";

    static Paint paint(int color) {
        Paint p = new Paint(3);
        p.setColor(color);
        return p;
    }

    static void text(String s, int x, int y, int size, int weight, int color, boolean center) {
        Paint p = paint(color);
        p.setTypeface(Typeface.create(Typeface.DEFAULT, weight, false));
        p.setTextSize(size);
        if (center) p.setTextAlign(Paint.Align.CENTER);
        if (center && p.measureText(s) > 310) throw new Error(s);
        c.drawText(s, x, y, p);
    }

    static int y, n;

    static void section(int top, String name, String right) {
        y = top + 65;
        n = 0;
        text(name, 90, top, 44, 650, white, false);
        text(right, W - 90 - (int) measure(right), top, 30, 450, accent, false);
        c.drawRect(90, top + 31, W - 90, top + 33, paint(0xff334052));
    }

    static float measure(String s) {
        Paint p = paint(white);
        p.setTextSize(30);
        return p.measureText(s);
    }

    static void cell(String label) {
        int x = 255 + n % 6 * 330, v = y + n / 6 * 265 + 87;
        n++;
        text(label, x, v + 126, 34, 450, ink, true);
        c.save();
        c.translate(x, v);
    }

    static void end() {
        c.restore();
    }

    static Drawable resource(String key) {
        int id = res.getIdentifier(key, "drawable", pkg);
        return res.getDrawable(id, null).mutate();
    }

    static Drawable stat(String key) {
        return resource("ic_stat_sys_" + key);
    }

    static void draw(Drawable d, int side) {
        int a = d.getIntrinsicWidth(), b = d.getIntrinsicHeight();
        float r = a > 0 && b > 0 ? (float) a / b : 1;
        int w = Math.round(side * Math.min(1, r) / 2),
                h = Math.round(side * Math.min(1, 1 / r) / 2);
        d.setBounds(-w, -h, w, h);
        d.draw(c);
    }

    static void item(String label, Drawable d, int side) {
        cell(label);
        draw(d, side);
        end();
    }

    static SignalArtwork art(int i, boolean dual) {
        var s = SignalArtworkStyle.values()[i];
        return dual
                ? SignalBarArtwork.INSTANCE.stacked(s, 0f)
                : SignalBarArtwork.INSTANCE.single(s, 0f);
    }

    static Picture bars(int i, boolean dual) {
        return SignalArtworkRenderer.INSTANCE.signalPicture(
                art(i, dual), dual ? Arrays.asList(4, 2) : Arrays.asList(3), .4f, .2f, 0);
    }

    static void pic(String label, Picture p, int max) {
        cell(label);
        float s = Math.min((float) max / p.getWidth(), 145f / p.getHeight());
        c.scale(s, s);
        c.translate(-p.getWidth() / 2f, -p.getHeight() / 2f);
        p.draw(c);
        end();
    }

    public static void main(String[] args) {
        try {
            run(args);
            System.exit(0);
        } catch (Throwable t) {
            t.printStackTrace();
            System.exit(1);
        }
    }

    static Bitmap raster(Drawable d) {
        Bitmap image = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888);
        d.setBounds(0, 0, 128, 128);
        d.draw(new Canvas(image));
        return image;
    }

    static StackedTypeLabels.Labeled labeled(int style) {
        return StackedTypeLabels.INSTANCE.picture(
                art(style, true),
                bars(style, true),
                Arrays.asList("5G", "4G"),
                null,
                null,
                new MobileTypeTypography(),
                true,
                false,
                .1f);
    }

    static void checkLabels() {
        for (int style = 0; style < 3; style++) {
            var labels = labeled(style);
            RectF a = labels.getLabelBounds().get(0), b = labels.getLabelBounds().get(1);
            if (a.bottom > b.top || Math.abs(a.height() - b.height()) > .025f)
                throw new AssertionError("Misaligned network labels " + a + " " + b);
            for (int row = 0; row < 2; row++) {
                var bounds = art(style, true).getBounds().get(row);
                float middle =
                        (bounds.getTop() + bounds.getBottom()) / (2 * art(style, true).getHeight());
                if (Math.abs(labels.getLabelBounds().get(row).centerY() - middle) > .015f)
                    throw new AssertionError("Row centre mismatch");
            }
        }
    }

    static void run(String[] args) throws Exception {
        android.os.Looper.prepareMainLooper();
        Typeface.class.getDeclaredMethod("loadPreinstalledSystemFontMap").invoke(null);
        Class<?> at = Class.forName("android.app.ActivityThread");
        Object main = at.getMethod("systemMain").invoke(null);
        Context sy = (Context) at.getMethod("getSystemContext").invoke(main);
        ctx = new ProbeResources(sy, args[0]);
        res = ctx.getResources();
        checkLabels();
        c.drawColor(0xff10151e);
        text("HyperTweak   /   图标总览", 90, 130, 78, 700, white, false);
        text("ANDROID CANVAS     •     84 项", 1610, 126, 30, 550, accent, false);
        section(244, "01    蜂窝信号", "单卡 3 格    /    双卡 4 格与 2 格");
        for (int i = 0; i < 3; i++)
            for (int j = 0; j < 2; j++)
                pic(
                        new String[] {"HyperOS 3", "iOS 27", "胶囊"}[i]
                                + (j == 0 ? " · 单卡" : " · 双卡"),
                        bars(i, j == 1),
                        172);
        section(604, "02    Duo 组合图标", "Wi-Fi 使用自绘备用图形");
        String[] names = {
            "Wi-Fi · 单卡",
            "Wi-Fi · 双卡",
            "充电 · 闪电",
            "充电 · 电量",
            "低电量",
            "省电模式",
            "5G · 单卡",
            "5G · 双卡",
            "双卡圆点",
            "5GA · 小 A",
            "飞行模式",
            "电量环",
            "默认格 · 单卡",
            "默认格 · 双卡"
        };
        for (int i = 0; i < 14; i++) {
            boolean dual = i == 1 || i == 7 || i == 8 || i == 13, air = i == 10;
            DuoDrawable d =
                    new DuoDrawable(
                            ctx, i == 11 ? DuoRenderLayer.POWER_TRACK : DuoRenderLayer.COMPOSITE);
            d.setContent(
                    new DuoContent(
                            new DuoBattery(i == 4 ? 13 : 76, i == 2 || i == 3, i == 5, null),
                            i < 6 ? Integer.valueOf(3) : null,
                            i >= 6 && i < 10 ? (i == 9 ? "5GA" : "5G") : null,
                            3,
                            false,
                            false,
                            air,
                            dual ? Arrays.asList(4, 2) : Arrays.asList(3),
                            Arrays.asList(new DuoSignalRow(1, 0, 3), new DuoSignalRow(2, 1, 2)),
                            1,
                            true,
                            new MobileTypeTypography()));
            d.setDualSignalDots(dual);
            d.setShowTopPercent(i != 2 && i != 0);
            d.setDualCenterDots(i == 8);
            d.setSmall5GaEnabled(true);
            if (i >= 6 && i < 10) d.setCellularSignalPicture(bars(0, dual));
            if (i == 12 || i == 13) {
                Bitmap actual = raster(d);
                d.setCellularSignalPicture(
                        SignalGlyphs.Companion.getDefault()
                                .picture(d.getContent().getCellularSignalLevels(), 0));
                if (!actual.sameAs(raster(d)))
                    throw new AssertionError("Duo default differs from generated " + names[i]);
                d.setCellularSignalPicture(null);
            }
            item(names[i], d, 164);
        }
        cell("下方百分比");
        DuoIconView v = new DuoIconView(ctx);
        v.setSourceIconSidePx(240);
        android.widget.TextView val = new android.widget.TextView(ctx);
        val.setText("76");
        val.setTextColor(white);
        val.setTextSize(0, 84);
        android.widget.TextView mark = new android.widget.TextView(ctx);
        mark.setText("%");
        mark.setTextColor(white);
        mark.setTextSize(0, 56);
        v.setPercent(true, true, null, val, mark, null, false);
        c.translate(-120, -201.6f);
        v.drawBelowPercent(c);
        end();
        DuoDrawable dots = new DuoDrawable(ctx, DuoRenderLayer.COMPOSITE);
        dots.setContent(
                new DuoContent(
                        new DuoBattery(76, false, false, null),
                        3,
                        null,
                        4,
                        false,
                        false,
                        false,
                        Arrays.asList(4),
                        Arrays.asList(new DuoSignalRow(1, 0, 4)),
                        1,
                        true,
                        new MobileTypeTypography()));
        dots.setBounds(0, 0, 128, 128);
        dots.signalDotsPicture();
        RectF crop = new RectF();
        dots.signalDotsBounds(crop, new RectF(), 0);
        var morph = dots.signalDotMorph(0, DuoSignalBars.Companion.fromArtwork(art(0, false)));
        for (int j = 0; j < 3; j++) {
            cell("点转格 · " + (j * 50) + "%");
            new DuoDotHandoverRenderer()
                    .drawMorph(
                            c,
                            morph,
                            crop,
                            new RectF(-72, -12, 72, 12),
                            new RectF(-96, -60, 96, 60),
                            .5f * j);
            end();
        }
        section(1495, "03    图标与标记", "控制中心、音量面板、通知与模块界面");
        pic("双卡制式 · 胶囊", labeled(2).getPicture(), 244);
        cell("网络制式");
        Bitmap b =
                MobileTypeRenderer.INSTANCE.render(
                        new MobileTypeOutput("5GA", true, false, false),
                        new MobileTypeConfig(
                                false,
                                false,
                                false,
                                14f,
                                630,
                                400,
                                80,
                                2,
                                2,
                                0,
                                0,
                                new MobileTypeTypography(),
                                true),
                        128,
                        0,
                        1,
                        false,
                        null,
                        null,
                        null);
        c.drawBitmap(b, -b.getWidth() / 2, -b.getHeight() / 2, paint(white));
        end();
        for (int i = 1; i < 3; i++) {
            cell("SIM " + i + " 角标");
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(20);
            g.setStroke(10, white);
            g.setBounds(-49, -62, 49, 62);
            g.draw(c);
            text("" + i, 0, 32, 90, 500, white, true);
            end();
        }
        item("充电闪电", IconCatalog.BOLT.drawable(ctx), 124);
        item("5G 磁贴", IconCatalog.FIVE_G.drawable(ctx), 154);
        item("分应用音量", IconCatalog.MIXER.drawable(ctx), 155);
        item("音量面板勿扰", IconCatalog.DND.drawable(ctx), 158);
        for (int i = 0; i < 3; i++)
            item(
                    new String[] {"相机隐私", "麦克风隐私", "定位隐私"}[i],
                    new PrivacyCircleDrawable(
                            stat(new String[] {"camera", "micphone", "location"}[i]),
                            new int[] {0xff34c759, 0xffff9f0a, 0xff0a84ff}[i]),
                    125);
        item("隐私详情箭头", IconCatalog.CHEVRON.drawable(ctx), 105);
        item("下载完成", IconCatalog.DOWNLOAD_DONE.drawable(ctx), 146);
        item("模块已激活", IconCatalog.ACTIVE.drawable(ctx), 148);
        item(
                "HyperTweak",
                res.getDrawable(res.getIdentifier("ic_launcher", "mipmap", pkg), null),
                145);
        item("InstallerX", resource("ic_shortcut_installerx"), 125);
        item("LSPosed", resource("ic_shortcut_lsposed"), 125);
        item("屏幕隐私示例", new PrivacyCircleDrawable(stat("pc"), 0xffaf52de), 125);
        section(2385, "04    状态栏矢量与模块前景", "40 个矢量资源    /    双卡排版测试    /    模块前景");
        item("飞行模式", stat("airplane"), 150);
        item("闹钟", stat("alarm_clock"), 150);
        item("蓝牙", stat("bluetooth"), 150);
        item("蓝牙耳机电量", stat("bluetooth_handsfree_battery"), 150);
        item("相机", stat("camera"), 150);
        item("车机", stat("car"), 150);
        item("分布式计算", stat("dist_compute"), 150);
        item("智能眼镜", stat("glasses"), 150);
        item("手柄电量", stat("handle_battery"), 150);
        item("有线耳机", stat("headset"), 150);
        item("热点", stat("hotspot"), 150);
        item("定位", stat("location"), 150);
        item("工作资料", stat("managed_profile"), 150);
        item("麦克风", stat("micphone"), 150);
        item("移动信号", stat("mobile"), 150);
        item("实时网速", stat("net_speed"), 150);
        item("NFC", stat("nfc"), 150);
        item("无SIM卡", stat("no_sim"), 150);
        item("平板", stat("pad"), 150);
        item("电脑", stat("pc"), 150);
        item("手机", stat("phone"), 150);
        item("隐私提示", stat("privacy_notice"), 150);
        item("旋转锁·iOS", stat("rotation_lock_ios"), 150);
        item("手机分身", stat("second_space"), 150);
        item("SIM卡1", stat("single_sim1"), 150);
        item("SIM卡2", stat("single_sim2"), 150);
        item("音箱", stat("sound_box"), 150);
        item("音箱组", stat("sound_box_group"), 150);
        item("带屏音箱", stat("sound_box_screen"), 150);
        item("高清通话", stat("speech_hd"), 150);
        pic("双卡制式 · 测试", labeled(0).getPicture(), 226);
        item("隐身模式", stat("stealth"), 150);
        item("立体声", stat("stereo"), 150);
        item("TTY", stat("tty"), 150);
        item("电视", stat("tv"), 150);
        item("未知占位符", stat("unknown"), 150);
        item("音量", stat("volume"), 150);
        item("VPN", stat("vpn"), 150);
        item("Wi-Fi", stat("wifi"), 150);
        item("无线耳机", stat("wireless_headset"), 150);
        item("勿扰模式", stat("zen"), 150);
        item("模块前景图", resource("ic_launcher_foreground"), 180);
        text("隐私圆底使用示例图标。HyperOS 双卡制式仅用于排版测试，设置中逐卡制式限胶囊样式。", 90, 4335, 29, 400, 0xffa9b5c3, false);
        try (FileOutputStream out = new FileOutputStream(args[1])) {
            page.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        System.out.println("Atlas OK");
    }
}
