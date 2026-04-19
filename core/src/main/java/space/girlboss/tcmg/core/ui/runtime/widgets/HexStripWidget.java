package space.girlboss.tcmg.core.ui.runtime.widgets;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.scenes.scene2d.utils.ScissorStack;
import com.badlogic.gdx.utils.viewport.Viewport;
import space.girlboss.tcmg.core.ui.action.UiAction;
import space.girlboss.tcmg.core.ui.runtime.UiHoverable;
import space.girlboss.tcmg.core.ui.runtime.UiScrollable;
import space.girlboss.tcmg.core.ui.runtime.UiWidget;

public final class HexStripWidget implements UiWidget, UiHoverable, UiScrollable {

    public static final class Item {
        public final String id;
        public final TextureRegion icon;
        public final String tooltip;
        public final UiAction action;

        public Item(String id, TextureRegion icon, String tooltip, UiAction action) {
            this.id = id;
            this.icon = icon;
            this.tooltip = tooltip;
            this.action = action;
        }
    }

    private final String id;
    private final int z;

    // authored in DESIGN coords
    private final float x, y, w, h;

    private final TextureRegion hex;
    private final int iconW, iconH;
    private final int spacing;
    private final boolean centered;

    /** how many items visible; 0 = show all (no clip/no scroll) */
    private final int visibleSlots;

    private final Item[] items;

    private boolean hovered = false;

    // scroll is in DESIGN units (not scaled)
    private float scrollX = 0f;

    // derived
    private float contentW = 0f;

    private final Rectangle clipRect = new Rectangle();
    private final Rectangle scissor = new Rectangle();

    public HexStripWidget(
        String id, int z,
        float x, float y, float w, float h,
        TextureRegion hex,
        int iconW, int iconH,
        int spacing,
        boolean centered,
        int visibleSlots,
        Item[] items
    ) {
        this.id = id;
        this.z = z;
        this.x = x;
        this.y = y;
        this.w = w;     // treat as item size (can be ignored; we use h)
        this.h = h;     // item size (hex is square)
        this.hex = hex;
        this.iconW = iconW;
        this.iconH = iconH;
        this.spacing = spacing;
        this.centered = centered;
        this.visibleSlots = Math.max(0, visibleSlots);
        this.items = (items == null) ? new Item[0] : items;

        rebuildContentWidth();
        clampScroll();
    }

    @Override public String id() { return id; }
    @Override public int z() { return z; }
    @Override public void update(float dt) {}

    private static float snap(float v) { return Math.round(v); }

    private static float scaleAround(float v, float pivot, float s) {
        return (v - pivot) * s + pivot;
    }

    private float sx(float s, float px) { return snap(scaleAround(x, px, s)); }
    private float sy(float s, float py) { return snap(scaleAround(y, py, s)); }

    private float itemSizeDesign() { return h; }

    private void rebuildContentWidth() {
        if (items.length == 0) { contentW = 0f; return; }
        float itemSize = itemSizeDesign();
        contentW = (items.length - 1) * (float) spacing + itemSize;
    }

    /** visible width in DESIGN units (based on visibleSlots). */
    private float visibleWDesign() {
        if (visibleSlots <= 0) return contentW; // show all
        if (visibleSlots == 1) return itemSizeDesign();
        return itemSizeDesign() + (visibleSlots - 1) * (float) spacing;
    }

    private boolean hasOverflow() {
        if (visibleSlots <= 0) return false; // showing all, no scroll
        return contentW > visibleWDesign() + 0.01f;
    }

    private float maxScroll() {
        if (!hasOverflow()) return 0f;
        return Math.max(0f, contentW - visibleWDesign());
    }

    private void clampScroll() {
        float m = maxScroll();
        if (scrollX < 0f) scrollX = 0f;
        if (scrollX > m) scrollX = m;
    }

    @Override
    public void render(SpriteBatch batch, Camera uiCam, Viewport viewport, float uiScale, float pivotX, float pivotY) {
        if (items.length == 0) return;

        // Where the strip starts (top-left-ish) in SCALED coords
        float rx = sx(uiScale, pivotX);
        float ry = sy(uiScale, pivotY);

        float itemSize = snap(itemSizeDesign() * uiScale);
        float spacingScaled = snap(spacing * uiScale);

        float contentScaledW = snap(contentW * uiScale);
        float visibleScaledW = snap(visibleWDesign() * uiScale);

        float startX = rx;

        // If centered, center within the VISIBLE window, not within "w"
        if (centered) {
            float pad = (visibleScaledW - Math.min(visibleScaledW, contentScaledW)) * 0.5f;
            startX = snap(rx + pad);
        }

        float scrollScaled = hasOverflow() ? snap(scrollX * uiScale) : 0f;

        // If no clipping requested, just draw.
        if (visibleSlots <= 0 || uiCam == null) {
            renderItems(batch, uiScale, pivotX, pivotY, startX, ry, itemSize, spacingScaled, scrollScaled);
            return;
        }

        // Clip to visible window width (derived from visibleSlots)
        clipRect.set(rx, ry, visibleScaledW, itemSize);

        batch.flush();
        viewport.calculateScissors(batch.getTransformMatrix(), clipRect, scissor);

        if (!ScissorStack.pushScissors(scissor)) {
            renderItems(batch, uiScale, pivotX, pivotY, startX, ry, itemSize, spacingScaled, scrollScaled);
            return;
        }

        renderItems(batch, uiScale, pivotX, pivotY, startX, ry, itemSize, spacingScaled, scrollScaled);

        batch.flush();
        ScissorStack.popScissors();
    }

    private void renderItems(
        SpriteBatch batch,
        float uiScale,
        float pivotX, float pivotY,
        float startX, float ry,
        float itemSize,
        float spacingScaled,
        float scrollScaled
    ) {
        for (int i = 0; i < items.length; i++) {
            float cx = snap(startX + i * spacingScaled - scrollScaled);
            float cy = ry;

            batch.draw(hex, cx, cy, itemSize, itemSize);

            Item it = items[i];
            if (it.icon != null) {
                float iw = snap(iconW * uiScale);
                float ih = snap(iconH * uiScale);

                float ix = snap(cx + (itemSize - iw) * 0.5f);
                float iy = snap(cy + (itemSize - ih) * 0.5f);

                batch.draw(it.icon, ix, iy, iw, ih);
            }
        }
    }

    @Override
    public boolean hit(float uiX, float uiY, float uiScale, float pivotX, float pivotY) {
        // First: quick reject on vertical bounds (one row)
        float ry = sy(uiScale, pivotY);
        float itemSize = snap(itemSizeDesign() * uiScale);

        if (uiY < ry || uiY >= ry + itemSize) return false;

        // Horizontal: if visibleSlots set, restrict to visible window
        float rx = sx(uiScale, pivotX);
        float visibleW = snap(visibleWDesign() * uiScale);

        if (visibleSlots > 0) {
            if (uiX < rx || uiX >= rx + visibleW) return false;
        } else {
            // show all: allow anywhere across content
            float contentWScaled = snap(contentW * uiScale);
            if (uiX < rx || uiX >= rx + contentWScaled) return false;
        }
        return true;
    }

    private static boolean pointInFlatTopHex(float x, float y) {
        float cx = x - 0.5f;
        float cy = y - 0.5f;
        float ax = Math.abs(cx);
        float ay = Math.abs(cy);
        if (ax > 0.5f || ay > 0.5f) return false;
        return (ax + ay) <= 0.75f;
    }

    private int hitIndex(float uiX, float uiY, float uiScale, float pivotX, float pivotY) {
        if (!hit(uiX, uiY, uiScale, pivotX, pivotY)) return -1;
        if (items.length == 0) return -1;

        float rx = sx(uiScale, pivotX);
        float ry = sy(uiScale, pivotY);

        float itemSize = snap(itemSizeDesign() * uiScale);
        float spacingScaled = snap(spacing * uiScale);

        float visibleScaledW = snap(visibleWDesign() * uiScale);
        float contentScaledW = snap(contentW * uiScale);

        float startX = rx;
        if (centered) {
            float pad = (visibleScaledW - Math.min(visibleScaledW, contentScaledW)) * 0.5f;
            startX = snap(rx + pad);
        }

        float scrollScaled = hasOverflow() ? snap(scrollX * uiScale) : 0f;

        float localX = (uiX - startX) + scrollScaled;
        if (localX < 0f) return -1;

        int idx = (int) Math.floor(localX / spacingScaled);
        if (idx < 0 || idx >= items.length) return -1;

        float left = idx * spacingScaled;
        float inCellX = localX - left;
        if (inCellX < 0f || inCellX >= itemSize) return -1;

        // hex shape hit inside the cell
        float lx = inCellX / itemSize;
        float ly = (uiY - ry) / itemSize;
        if (!pointInFlatTopHex(lx, ly)) return -1;

        return idx;
    }

    @Override
    public boolean touchDown(float uiX, float uiY, int button, float uiScale, float pivotX, float pivotY) {
        if (button != Input.Buttons.LEFT) return false;

        int idx = hitIndex(uiX, uiY, uiScale, pivotX, pivotY);
        if (idx < 0) return false;

        Item it = items[idx];
        if (it.action != null) {
            it.action.run();
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseMoved(float uiX, float uiY, float uiScale, float pivotX, float pivotY) {
        hovered = hit(uiX, uiY, uiScale, pivotX, pivotY);
        return false;
    }

    @Override
    public boolean scrolled(float amountX, float amountY) {
        if (!hovered) return false;
        if (!hasOverflow()) return false;

        float step = spacing * 0.75f; // DESIGN units
        scrollX += amountY * step;
        clampScroll();
        return true;
    }
}
