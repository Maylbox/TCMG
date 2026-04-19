package space.girlboss.tcmg.core.ui.runtime;

import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.utils.viewport.Viewport;

public interface UiWidget {
    String id();
    int z();

    void update(float dt);

    /** Draw using scaled geometry around pivot (in DESIGN units). */
    void render(SpriteBatch batch, Camera uiCam, Viewport viewport, float uiScale, float pivotX, float pivotY);

    /** Hit-test against what is actually drawn. uiX/uiY are in DESIGN units. */
    boolean hit(float uiX, float uiY, float uiScale, float pivotX, float pivotY);

    boolean touchDown(float uiX, float uiY, int button, float uiScale, float pivotX, float pivotY);
}
