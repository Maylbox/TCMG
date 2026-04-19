package space.girlboss.tcmg.core.debug;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;

public final class DebugOverlay {

    private static final BitmapFont FONT = new BitmapFont();

    // Panel layout (screen-space, bottom-left origin)
    private static final float PAD = 10f;
    private static final float LINE_H = 18f;

    private static final float PANEL_X = 12f;
    private static final float PANEL_Y = 12f;
    private static final float PANEL_W = 280f;

    // We compute height dynamically based on lines
    private static float panelH() {
        int lines = 1 /*title*/ + 1 /*separator-ish*/ + 4 /*items*/;
        return PAD * 2f + lines * LINE_H + 6f;
    }

    // Clickable line bounds for “Hitboxes”
    // (keep these aligned with render() positions)
    private static float hitboxesLineX0() { return PANEL_X + PAD; }
    private static float hitboxesLineY0() {
        // Title at top. We render from top down.
        float top = PANEL_Y + panelH() - PAD;
        float y = top - (LINE_H * 2f); // line index where hitboxes is drawn
        return y - LINE_H + 3f;
    }
    private static float hitboxesLineW() { return PANEL_W - PAD * 2f; }
    private static float hitboxesLineH() { return LINE_H; }

    private static Texture px; // optional 1x1 for panel background

    private DebugOverlay() {}

    /** Call once somewhere (or lazily) if you want a filled panel background. */
    public static void ensurePx(Texture oneByOnePx) {
        px = oneByOnePx;
    }

    public static boolean hitTestHitboxes(float x, float y) {
        float x0 = hitboxesLineX0();
        float y0 = hitboxesLineY0();
        return x >= x0 && x <= x0 + hitboxesLineW()
            && y >= y0 && y <= y0 + hitboxesLineH();
    }

    public static void render(SpriteBatch batch) {
        if (!DebugFlags.windowOpen) return;

        batch.begin();

        // Panel background (optional)
        if (px != null) {
            // dark translucent
            batch.setColor(0f, 0f, 0f, 0.65f);
            batch.draw(px, PANEL_X, PANEL_Y, PANEL_W, panelH());
            batch.setColor(1f, 1f, 1f, 1f);
        }

        float x = PANEL_X + PAD;
        float y = PANEL_Y + panelH() - PAD;

        FONT.draw(batch, "DEBUG WINDOW (F3)", x, y); y -= LINE_H;
        FONT.draw(batch, "Toggle options:", x, y); y -= LINE_H;
        FONT.draw(batch, "[T] Solar tour: " + (DebugFlags.solarTour ? "ON" : "off") + "  (R = reset)", x, y); y -= LINE_H;

        // Items (keep ordering consistent with hit-test math)
        FONT.draw(batch, "[H] Hitboxes: " + (DebugFlags.showHitboxes ? "ON" : "off"), x, y); y -= LINE_H;
        FONT.draw(batch, "Grid: " + (DebugFlags.showGrid ? "ON" : "off"), x, y); y -= LINE_H;
        FONT.draw(batch, "Chunk bounds: " + (DebugFlags.showChunkBounds ? "ON" : "off"), x, y); y -= LINE_H;
        FONT.draw(batch, "Perf: " + (DebugFlags.showPerf ? "ON" : "off"), x, y); y -= LINE_H;
        FONT.draw(batch, "[Y] Tweaks: " + (DebugFlags.showTweaks ? "ON" : "off"), x, y); y -= LINE_H;

        if (DebugFlags.showTweaks && DebugHooks.tweaks != null) {
            DebugHooks.tweaks.render(batch, FONT, x, y, LINE_H);
            // IMPORTANT: the tweak controller will return the updated y by drawing downward,
            // OR you just let it assume it can draw a fixed block.
        }

        batch.end();
    }
}
