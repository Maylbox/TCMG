package space.girlboss.tcmg.core.debug;

import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;

public interface DebugTweakController {
    /** Called from DebugInput when window is open; return true if consumed. */
    boolean keyDown(int keycode);

    /** Called from DebugOverlay to draw tweak UI inside the debug window. */
    void render(SpriteBatch batch, BitmapFont font, float x, float y, float lineH);
}
