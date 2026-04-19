package space.girlboss.tcmg.core.debug;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.InputAdapter;
import com.badlogic.gdx.math.Vector3;

public final class DebugInput extends InputAdapter {

    private final Vector3 tmp = new Vector3();

    @Override
    public boolean keyDown(int keycode) {
        if (keycode == Input.Keys.F3) {
            DebugFlags.windowOpen = !DebugFlags.windowOpen;
            return true;
        }
        if (keycode == Input.Keys.Y) { // pick a key
            DebugFlags.showTweaks = !DebugFlags.showTweaks;
            return true;
        }
        if (DebugFlags.windowOpen && keycode == Input.Keys.F12) {
            DebugFlags.hideDebugHudOnce = true; // hide your in-scene perf HUD for the capture frame
            DebugScreenshot.request();
            return true;
        }
        if (DebugFlags.showTweaks && DebugHooks.tweaks != null) {
            if (DebugHooks.tweaks.keyDown(keycode)) return true;
        }

        if (!DebugFlags.windowOpen) return false;

        // Optional hotkeys while window is open
        if (keycode == Input.Keys.H) {
            DebugFlags.showHitboxes = !DebugFlags.showHitboxes;
            return true;
        }
        if (keycode == Input.Keys.T) {
            DebugFlags.solarTour = !DebugFlags.solarTour;
            return true;
        }
        if (keycode == Input.Keys.R) {
            DebugFlags.solarTourReset = true;
            return true;
        }


        return false;
    }

    @Override
    public boolean touchDown(int screenX, int screenY, int pointer, int button) {
        if (!DebugFlags.windowOpen) return false;
        if (button != Input.Buttons.LEFT) return false;

        // If you want click-to-toggle in the window:
        // (screen coords: y is from top in UI drawing, but input gives y from top? libGDX input y is from top-left? actually input y is from top-left in screen coords? In libGDX, screenY is from top-left for input,
        // while SpriteBatch ortho2D uses bottom-left. We'll convert.)
        float yBottom = Gdx.graphics.getHeight() - screenY;

        if (DebugOverlay.hitTestHitboxes(screenX, yBottom)) {
            DebugFlags.showHitboxes = !DebugFlags.showHitboxes;
            return true;
        }

        return false;
    }
}
