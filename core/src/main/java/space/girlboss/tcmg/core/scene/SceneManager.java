package space.girlboss.tcmg.core.scene;

import com.badlogic.gdx.Gdx;
import space.girlboss.tcmg.core.GameContext;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Owns all currently loaded scenes.
 * All loaded scenes tick; exactly one scene renders.
 * Scene mutations are deferred until after ticking.
 *
 * Global UI (ctx.ui()) renders AFTER the active scene and receives input first via GameContext.rebuildInput().
 */
public final class SceneManager {

    private final List<Scene> scenes = new ArrayList<>();
    private final List<Runnable> pendingOps = new ArrayList<>();
    private Scene active;

    // NEW: remember which Scene instances have been onEnter()'d
    private final java.util.IdentityHashMap<Scene, Boolean> entered = new java.util.IdentityHashMap<>();

    public void add(GameContext ctx, Scene scene) {
        pendingOps.add(() -> {
            if (scene == null) return;

            // Don't double-load the same instance
            if (!scenes.contains(scene)) {
                scenes.add(scene);
            }

            // Only initialize once per instance
            if (!Boolean.TRUE.equals(entered.get(scene))) {
                scene.onEnter(ctx);
                entered.put(scene, Boolean.TRUE);
            }

            // If this becomes the first active scene, focus it
            if (active == null) {
                active = scene;
                active.onFocus(ctx);

                ctx.ui().resize(Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
                ctx.rebuildInput();
            }
        });
    }
    public void replaceActive(GameContext ctx, Scene next) {
        pendingOps.add(() -> {
            if (next == null) return;

            Scene old = active;

            // If replacing with the same instance, just focus it (ensure it’s loaded)
            if (old == next) {
                if (!scenes.contains(next)) scenes.add(next);
                if (!Boolean.TRUE.equals(entered.get(next))) {
                    next.onEnter(ctx);
                    entered.put(next, Boolean.TRUE);
                }
                next.onFocus(ctx);
                ctx.ui().resize(Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
                ctx.rebuildInput();
                return;
            }

            // Blur old (no dispose yet)
            if (old != null) old.onBlur(ctx);

            // Ensure next is loaded + entered once
            if (!scenes.contains(next)) scenes.add(next);
            if (!Boolean.TRUE.equals(entered.get(next))) {
                next.onEnter(ctx);
                entered.put(next, Boolean.TRUE);
            }

            // Switch active + focus
            active = next;
            active.onFocus(ctx);

            // Remove & dispose old scene (THIS is the "replace" part)
            if (old != null) {
                scenes.remove(old);
                old.onExit(ctx);
                entered.remove(old);
            }

            ctx.ui().resize(Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
            ctx.rebuildInput();
        });
    }

    public void remove(GameContext ctx, Scene scene) {
        pendingOps.add(() -> {
            if (scene == null) return;
            if (!scenes.remove(scene)) return;

            boolean wasActive = (scene == active);

            if (wasActive) {
                scene.onBlur(ctx);
                active = null;
            }

            // Only here do we actually dispose
            scene.onExit(ctx);
            entered.remove(scene);

            if (wasActive) {
                active = scenes.isEmpty() ? null : scenes.get(0);
                if (active != null) active.onFocus(ctx);

                ctx.ui().resize(Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
                ctx.rebuildInput();
            }
        });
    }

    public void setActive(GameContext ctx, Scene scene) {
        pendingOps.add(() -> {
            if (scene == active) return;
            if (scene == null) return;
            if (!scenes.contains(scene)) return;

            if (active != null) active.onBlur(ctx);

            active = scene;
            active.onFocus(ctx);

            ctx.ui().resize(Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
            ctx.rebuildInput();
        });
    }

    public void tickAll(GameContext ctx) {
        for (int i = 0; i < scenes.size(); i++) {
            scenes.get(i).tick(ctx);
        }
        flushOps();
    }

    /**
     * Renders the active scene, then renders global UI on top.
     *
     * NOTE: UI uses its own SpriteBatch inside UiSystem.render(...),
     * so it will not interfere with scene batches.
     */
    public void renderActive(GameContext ctx, float alpha) {
        if (active != null) {
            active.render(ctx, alpha);
        }

        // ---- NEW: allow one-frame UI suppression (for screenshots) ----
        if (space.girlboss.tcmg.core.debug.DebugFlags.hideUiOnce) {
            space.girlboss.tcmg.core.debug.DebugFlags.hideUiOnce = false; // consume
            return; // skip UI this frame
        }

        // Render UI last (overlay).
        ctx.ui().render(ctx, Gdx.graphics.getDeltaTime());
    }


    public Scene getActive() {
        return active;
    }

    public List<Scene> getLoadedScenes() {
        return Collections.unmodifiableList(scenes);
    }

    private void flushOps() {
        if (pendingOps.isEmpty()) return;

        for (int i = 0; i < pendingOps.size(); i++) {
            pendingOps.get(i).run();
        }
        pendingOps.clear();
    }

    public void flushNow() {
        flushOps();
    }
}
