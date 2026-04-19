package space.girlboss.tcmg.core.ui.runtime;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.utils.viewport.FitViewport;
import com.badlogic.gdx.utils.viewport.Viewport;
import space.girlboss.tcmg.core.ui.runtime.widgets.HexButtonWidget;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class UiOverlay {

    private static final int DESIGN_W = 1280;
    private static final int DESIGN_H = 720;

    private final OrthographicCamera cam = new OrthographicCamera();
    private final Viewport viewport = new FitViewport(DESIGN_W, DESIGN_H, cam);

    private final List<UiLayer> layers = new ArrayList<>();

    private int bbW = 1, bbH = 1;

    // scales widget geometry (NOT camera)
    private float uiScale = 1.0f;

    // pivot point in DESIGN units (what stays "fixed" while scaling)
    private float pivotX = DESIGN_W * 0.5f;
    private float pivotY = DESIGN_H * 0.5f;

    // keep this if you want letterbox pinned
    private boolean anchorBottom = true;

    private boolean integerFit = true;
    public void setIntegerFit(boolean v) { this.integerFit = v; setSize(bbW, bbH); }

    public UiOverlay() {
        cam.setToOrtho(false, DESIGN_W, DESIGN_H);
        cam.position.set(DESIGN_W * 0.5f, DESIGN_H * 0.5f, 0f);
        cam.update();
    }
    public boolean setHexButtonPos(String widgetId, float x, float y) {
        if (widgetId == null || widgetId.isBlank()) return false;

        boolean changed = false;
        for (UiLayer layer : layers) { // adapt to your actual field name
            UiWidget w = layer.findWidgetById(widgetId);
            if (w instanceof space.girlboss.tcmg.core.ui.runtime.widgets.HexButtonWidget hb) {
                hb.setPos(x, y);
                changed = true;
            }
        }
        return changed;
    }

    public boolean clearHexButtonPos(String widgetId) {
        if (widgetId == null || widgetId.isBlank()) return false;

        boolean changed = false;
        for (UiLayer layer : layers) {
            UiWidget w = layer.findWidgetById(widgetId);
            if (w instanceof space.girlboss.tcmg.core.ui.runtime.widgets.HexButtonWidget hb) {
                hb.clearPosOverride();
                changed = true;
            }
        }
        return changed;
    }
    // UiOverlay.java
    private final com.badlogic.gdx.math.Vector2 tmpV2 = new com.badlogic.gdx.math.Vector2();

    /**
     * Convert window/screen coords (Gdx input: top-left origin) -> UI DESIGN coords (0..1280, 0..720),
     * respecting your integerFit + letterbox + anchorBottom rules.
     *
     * Returns false if pointer is in the letterbox area.
     */
    public boolean screenToUi(int winX, int winY, com.badlogic.gdx.math.Vector2 out) {
        return screenToDesign(winX, winY, out);
    }


    public OrthographicCamera camera() { return cam; }

    public void setUiScale(float s) {
        this.uiScale = Math.max(0.1f, s);
    }

    public float uiScale() { return uiScale; }

    /** Center pivot prevents “drift” when uiScale != 1. */
    public void setPivotCenter() {
        this.pivotX = DESIGN_W * 0.5f;
        this.pivotY = DESIGN_H * 0.5f;
    }

    /** Useful if you want the UI to “grow upward” from the bottom. */
    public void setPivotBottomCenter() {
        this.pivotX = DESIGN_W * 0.5f;
        this.pivotY = 0f;
    }

    public void setPivot(float pivotX, float pivotY) {
        this.pivotX = pivotX;
        this.pivotY = pivotY;
    }

    public void setAnchorBottom(boolean anchorBottom) {
        this.anchorBottom = anchorBottom;
        setSize(bbW, bbH);
    }
    private boolean screenToDesign(int winX, int winY, com.badlogic.gdx.math.Vector2 out) {
        // window -> framebuffer (top-left origin)
        int fbX = Math.round(winX * (bbW / (float) Gdx.graphics.getWidth()));
        int fbY_top = Math.round(winY * (bbH / (float) Gdx.graphics.getHeight()));

        // framebuffer -> OpenGL coords (bottom-left origin)
        int fbY = bbH - fbY_top;

        int vpX = viewport.getScreenX();
        int vpY = viewport.getScreenY();
        int vpW = viewport.getScreenWidth();
        int vpH = viewport.getScreenHeight();

        int localX = fbX - vpX;
        int localY = fbY - vpY;

        // outside the fitted viewport (letterbox area)
        if (localX < 0 || localY < 0 || localX >= vpW || localY >= vpH) return false;

        // map viewport pixels -> DESIGN world units
        out.x = (localX / (float) vpW) * DESIGN_W;
        out.y = (localY / (float) vpH) * DESIGN_H;
        return true;
    }

    public void setSize(int backbufferW, int backbufferH) {
        this.bbW = Math.max(1, backbufferW);
        this.bbH = Math.max(1, backbufferH);

        if (!integerFit) {
            viewport.update(bbW, bbH, true);

            if (anchorBottom) {
                int vpW = viewport.getScreenWidth();
                int vpH = viewport.getScreenHeight();
                int vpX = (bbW - vpW) / 2;
                int vpY = 0;
                viewport.setScreenBounds(vpX, vpY, vpW, vpH);
            }
        } else {
            // --- INTEGER PIXEL-PERFECT FIT ---
            int s = Math.max(1, Math.min(bbW / DESIGN_W, bbH / DESIGN_H));

            int vpW = DESIGN_W * s;
            int vpH = DESIGN_H * s;

            int vpX = (bbW - vpW) / 2;
            int vpY = anchorBottom ? 0 : (bbH - vpH) / 2;

            viewport.setWorldSize(DESIGN_W, DESIGN_H);
            viewport.setScreenBounds(vpX, vpY, vpW, vpH);
        }

        cam.setToOrtho(false, DESIGN_W, DESIGN_H);
        cam.position.set(DESIGN_W * 0.5f, DESIGN_H * 0.5f, 0f);
        cam.zoom = 1f;
        cam.update();
    }
    public boolean setHexButtonIcon(String widgetId, TextureRegion icon) {
        return setHexButtonIcon(widgetId, icon, 0f, 0f, 0f);
    }
    public boolean setHexButtonIcon(
        String widgetId,
        TextureRegion icon,
        float w, float h, float scale
    ) {
        return setHexButtonIcon(widgetId, icon, w, h, scale, Float.NaN);
    }

    public boolean setHexButtonIcon(
        String widgetId,
        TextureRegion icon,
        float w, float h, float scale,
        float tiltDeg
    ) {
        if (widgetId == null || widgetId.isBlank()) return false;

        for (UiLayer layer : layers) {
            UiWidget ww = layer.findWidgetById(widgetId);
            if (ww == null) continue;

            if (ww instanceof HexButtonWidget hb) {

                if (Float.isNaN(tiltDeg)) {
                    // don't override, keep authored tilt
                    hb.setIcon(icon, Float.NaN);
                    hb.clearIconTiltDeg();
                } else {
                    hb.setIcon(icon, tiltDeg);
                }

                if (w > 0f || h > 0f || scale > 0f) hb.setIconOverride(w, h, scale);
                else hb.clearIconOverride();

                return true;
            }
        }
        return false;
    }

    public boolean setHexButtonIconOverride(String widgetId, float w, float h, float scale) {
        if (widgetId == null || widgetId.isBlank()) return false;

        for (UiLayer layer : layers) {
            UiWidget ww = layer.findWidgetById(widgetId);
            if (ww == null) continue;

            if (ww instanceof HexButtonWidget hb) {
                hb.setIconOverride(w, h, scale);
                return true;
            }

            return false; // id found but not a hex button
        }
        return false;
    }

    public void clear() { layers.clear(); }

    public void addLayer(UiLayer layer) {
        layers.add(layer);
        layers.sort(Comparator.comparingInt(UiLayer::z));
    }

    private void update(float dt) {
        for (UiLayer l : layers) l.update(dt);
    }

    public void render(SpriteBatch batch, float dt) {
        update(dt);

        batch.flush();
        viewport.apply(true);

        batch.setProjectionMatrix(cam.combined);

        for (UiLayer l : layers) {
            l.render(batch, cam, viewport, uiScale, pivotX, pivotY);
        }

        batch.flush();
        Gdx.gl.glViewport(0, 0, bbW, bbH);
    }

    private boolean touchDownUi(float uiX, float uiY, int button) {
        for (int i = layers.size() - 1; i >= 0; i--) {
            if (layers.get(i).touchDown(uiX, uiY, button, uiScale, pivotX, pivotY)) return true;
        }
        return false;
    }

    private boolean mouseMovedUi(float uiX, float uiY) {
        for (int i = layers.size() - 1; i >= 0; i--) {
            if (layers.get(i).mouseMoved(uiX, uiY, uiScale, pivotX, pivotY)) return true;
        }
        return false;
    }

    public boolean touchDownScreen(int winX, int winY, int button) {
        if (!screenToDesign(winX, winY, tmpV2)) return false;
        return touchDownUi(tmpV2.x, tmpV2.y, button);
    }

    public boolean mouseMovedScreen(int winX, int winY) {
        if (!screenToDesign(winX, winY, tmpV2)) return false;
        return mouseMovedUi(tmpV2.x, tmpV2.y);
    }

    public boolean scrolled(float amountX, float amountY) {
        for (int i = layers.size() - 1; i >= 0; i--) {
            if (layers.get(i).scrolled(amountX, amountY)) return true;
        }
        return false;
    }
}
