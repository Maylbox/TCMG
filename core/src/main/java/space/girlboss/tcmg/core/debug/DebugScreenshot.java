package space.girlboss.tcmg.core.debug;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.utils.ScreenUtils;
import com.badlogic.gdx.utils.TimeUtils;
import com.badlogic.gdx.utils.viewport.Viewport;

import java.util.Locale;

public final class DebugScreenshot {

    private static boolean requested = false;

    private DebugScreenshot() {}

    /** Called from input thread (same thread anyway), lightweight. */
    public static void request() {
        requested = true;
        // also request UI suppression for ONE frame (your UI system needs to honor this)
        DebugFlags.hideUiOnce = true;
    }
    private static void flipY(Pixmap pm) {
        final int w = pm.getWidth();
        final int h = pm.getHeight();

        Pixmap row = new Pixmap(w, 1, pm.getFormat());
        Pixmap row2 = new Pixmap(w, 1, pm.getFormat());
        try {
            for (int y = 0; y < h / 2; y++) {
                int y2 = h - 1 - y;

                row.drawPixmap(pm, 0, y, w, 1, 0, 0, w, 1);
                row2.drawPixmap(pm, 0, y2, w, 1, 0, 0, w, 1);

                pm.drawPixmap(row2, 0, 0, w, 1, 0, y, w, 1);
                pm.drawPixmap(row, 0, 0, w, 1, 0, y2, w, 1);
            }
        } finally {
            row.dispose();
            row2.dispose();
        }
    }

    /** Returns true once (consumes the request). */
    public static boolean consumeRequested() {
        if (!requested) return false;
        requested = false;
        return true;
    }
    private static void forceOpaque(Pixmap pm) {
        int w = pm.getWidth(), h = pm.getHeight();
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int c = pm.getPixel(x, y);
                pm.drawPixel(x, y, (c & 0xFFFFFF00) | 0x000000FF); // A=255
            }
        }
    }
    /**
     * Capture the current backbuffer to a PNG.
     * Call this AFTER you rendered the world (and after any flush/end),
     * but before UI is drawn (or with UI suppressed).
     */
    public static void captureNow(String bodyId, float zoom, Viewport viewport) {
        FileHandle dir = Gdx.files.local("screenshots");
        if (!dir.exists()) dir.mkdirs();

        String safeBody = (bodyId == null || bodyId.isBlank()) ? "none" : bodyId.replace(':', '_');
        long ts = TimeUtils.millis();

        String name = String.format(Locale.ROOT, "solar_%s_z%.2f_%d.png", safeBody, zoom, ts);
        FileHandle out = dir.child(name);

        int w = Gdx.graphics.getBackBufferWidth();
        int h = Gdx.graphics.getBackBufferHeight();

        Pixmap pm = ScreenUtils.getFrameBufferPixmap(0, 0, w, h);
        try {
            flipY(pm);        // always correct orientation
            forceOpaque(pm);  // avoid viewer/compositing color shifts
            com.badlogic.gdx.graphics.PixmapIO.writePNG(out, pm);
            Gdx.app.log("DebugScreenshot", "Saved: " + out.file().getAbsolutePath());
        } finally {
            pm.dispose();
        }
    }

}
