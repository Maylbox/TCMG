package space.girlboss.tcmg.core.ui.runtime;

import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.utils.viewport.Viewport;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class UiLayer {
    private final String id;
    private final int z;
    private final List<UiWidget> widgets = new ArrayList<>();

    public UiLayer(String id, int z) {
        this.id = id;
        this.z = z;
    }

    public String id() { return id; }
    public int z() { return z; }

    public void add(UiWidget w) {
        widgets.add(w);
        widgets.sort(Comparator.comparingInt(UiWidget::z)); // render low->high, hit high->low
    }

    /** NEW: find a widget by authored id. */
    public UiWidget findWidgetById(String widgetId) {
        if (widgetId == null || widgetId.isBlank()) return null;
        for (UiWidget w : widgets) {
            if (widgetId.equals(w.id())) return w;
        }
        return null;
    }

    public void update(float dt) {
        for (UiWidget w : widgets) w.update(dt);
    }

    public void render(SpriteBatch batch, Camera uiCam, Viewport viewport, float uiScale, float pivotX, float pivotY) {
        for (UiWidget w : widgets) {
            w.render(batch, uiCam, viewport, uiScale, pivotX, pivotY);
        }
    }

    public boolean touchDown(float uiX, float uiY, int button, float uiScale, float pivotX, float pivotY) {
        for (int i = widgets.size() - 1; i >= 0; i--) {
            UiWidget w = widgets.get(i);
            if (!w.hit(uiX, uiY, uiScale, pivotX, pivotY)) continue;
            if (w.touchDown(uiX, uiY, button, uiScale, pivotX, pivotY)) return true;
        }
        return false;
    }

    public boolean mouseMoved(float uiX, float uiY, float uiScale, float pivotX, float pivotY) {
        for (int i = widgets.size() - 1; i >= 0; i--) {
            UiWidget w = widgets.get(i);
            if (!w.hit(uiX, uiY, uiScale, pivotX, pivotY)) continue;

            if (w instanceof UiHoverable h) {
                return h.mouseMoved(uiX, uiY, uiScale, pivotX, pivotY);
            }
            return false;
        }
        return false;
    }

    public boolean scrolled(float amountX, float amountY) {
        for (int i = widgets.size() - 1; i >= 0; i--) {
            UiWidget w = widgets.get(i);
            if (w instanceof UiScrollable s) {
                if (s.scrolled(amountX, amountY)) return true;
            }
        }
        return false;
    }
}
