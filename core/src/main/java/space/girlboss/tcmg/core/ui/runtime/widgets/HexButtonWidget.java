package space.girlboss.tcmg.core.ui.runtime.widgets;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.utils.viewport.Viewport;
import space.girlboss.tcmg.core.ui.action.UiAction;
import space.girlboss.tcmg.core.ui.runtime.UiWidget;
import java.util.function.IntConsumer;

public final class HexButtonWidget implements UiWidget {

    private static final int ICON_BASE_PX = 32;

    private final String id;
    private final int z;

    // authored in DESIGN coords
    // in HexButtonWidget

    // authored in DESIGN coords
    private final float x, y, w, h;

    // runtime override (NaN = none)
    private float rtX = Float.NaN;
    private float rtY = Float.NaN;

    public void setPos(float x, float y) {
        this.rtX = x;
        this.rtY = y;
    }
    public void clearPosOverride() {
        this.rtX = Float.NaN;
        this.rtY = Float.NaN;
    }

    private float px() { return Float.isNaN(rtX) ? x : rtX; }
    private float py() { return Float.isNaN(rtY) ? y : rtY; }

    // then in render()/hit() use px()/py() instead of x/y:
    private float sx(float s, float pxPivot) { return snap(scaleAround(px(), pxPivot, s)); }
    private float sy(float s, float pyPivot) { return snap(scaleAround(py(), pyPivot, s)); }


    private final TextureRegion hex;
    private TextureRegion icon; // <-- MUTABLE now

    private final float iconScale;
    private final float iconW;
    private final float iconH;

    private float rtIconScale = 0f;
    private float rtIconW = 0f;
    private float rtIconH = 0f;
    private float iconTiltDeg;      // authored/default
    private float rtIconTiltDeg = Float.NaN; // runtime override (NaN = none)

    private final UiAction action; // nullable
    private IntConsumer onClick; // nullable

    public void setOnClick(IntConsumer onClick) {
        this.onClick = onClick;
    }
    public HexButtonWidget(
        String id, int z,
        float x, float y, float w, float h,
        TextureRegion hex,
        TextureRegion icon,
        float iconScale,
        float iconW,
        float iconH,
        float iconTiltDeg,
        UiAction action
    ) {
        this.id = id;
        this.z = z;
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;

        this.hex = hex;
        this.icon = icon;

        this.iconScale = (iconScale <= 0f) ? 1.0f : iconScale;
        this.iconW = iconW;
        this.iconH = iconH;
        this.iconTiltDeg = iconTiltDeg;

        this.action = action;
    }

    @Override public String id() { return id; }
    @Override public int z() { return z; }
    @Override public void update(float dt) {}

    /** Runtime: swap the icon region. */
    public void setIcon(TextureRegion icon, float tiltDeg) {
        this.icon = icon;
        this.rtIconTiltDeg = tiltDeg;
    }

    private static float snap(float v) { return Math.round(v); }

    private static float scaleAround(float v, float pivot, float s) {
        return (v - pivot) * s + pivot;
    }

    private float sw(float s) { return snap(w * s); }
    private float sh(float s) { return snap(h * s); }

    /** Runtime: override icon sizing (pass <=0 to clear that override). */
    public void setIconOverride(float w, float h, float scale) {
        this.rtIconW = w;
        this.rtIconH = h;
        this.rtIconScale = scale;
    }

    /** Runtime: clear sizing override. */
    public void clearIconOverride() {
        this.rtIconW = 0f;
        this.rtIconH = 0f;
        this.rtIconScale = 0f;
    }

    @Override
    public void render(SpriteBatch batch, Camera uiCam, Viewport viewport, float uiScale, float pivotX, float pivotY) {
        float rx = sx(uiScale, pivotX);
        float ry = sy(uiScale, pivotY);
        float rw = sw(uiScale);
        float rh = sh(uiScale);

        batch.draw(hex, rx, ry, rw, rh);

        if (icon != null) {
            // choose base size (runtime override wins, else authored, else ICON_BASE_PX)
            float baseW = (rtIconW > 0f) ? rtIconW : ((iconW > 0f) ? iconW : ICON_BASE_PX);
            float baseH = (rtIconH > 0f) ? rtIconH : ((iconH > 0f) ? iconH : ICON_BASE_PX);

            // choose scale (runtime override wins, else authored)
            float s = (rtIconScale > 0f) ? rtIconScale : iconScale;

            float iw = snap(baseW * s * uiScale);
            float ih = snap(baseH * s * uiScale);

            float ix = snap(rx + (rw - iw) * 0.5f);
            float iy = snap(ry + (rh - ih) * 0.5f);

            float rot = Float.isNaN(rtIconTiltDeg) ? iconTiltDeg : rtIconTiltDeg;

            batch.draw(
                icon,
                ix, iy,
                iw * 0.5f, ih * 0.5f,
                iw, ih,
                1f, 1f,
                rot
            );
        }
    }

    @Override
    public boolean hit(float uiX, float uiY, float uiScale, float pivotX, float pivotY) {
        float rx = sx(uiScale, pivotX);
        float ry = sy(uiScale, pivotY);
        float rw = sw(uiScale);
        float rh = sh(uiScale);

        if (uiX < rx || uiY < ry || uiX >= rx + rw || uiY >= ry + rh) return false;

        float lx = (uiX - rx) / rw;
        float ly = (uiY - ry) / rh;

        return pointInFlatTopHex(lx, ly);
    }

    @Override
    public boolean touchDown(float uiX, float uiY, int button, float uiScale, float pivotX, float pivotY) {
        if (!hit(uiX, uiY, uiScale, pivotX, pivotY)) return false;

        if (action != null) {
            if (button == Input.Buttons.LEFT) {
                action.runWithInt("dir", +1);
                return true;
            }
            if (button == Input.Buttons.RIGHT) {
                action.runWithInt("dir", -1);
                return true;
            }
        }
        return false;
    }
    /** Runtime: set icon tilt override (degrees). */
    public void setIconTiltDeg(float deg) {
        this.rtIconTiltDeg = deg;
    }

    /** Runtime: clear icon tilt override (falls back to authored tilt). */
    public void clearIconTiltDeg() {
        this.rtIconTiltDeg = Float.NaN;
    }


    private static boolean pointInFlatTopHex(float x, float y) {
        float cx = x - 0.5f;
        float cy = y - 0.5f;
        float ax = Math.abs(cx);
        float ay = Math.abs(cy);

        if (ax > 0.5f || ay > 0.5f) return false;
        return (ax + ay) <= 0.75f;
    }
}
