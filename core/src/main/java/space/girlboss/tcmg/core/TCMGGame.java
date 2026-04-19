package space.girlboss.tcmg.core;

import com.badlogic.gdx.*;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import space.girlboss.tcmg.api.render.RenderPass;
import space.girlboss.tcmg.core.scene.Scene;
import space.girlboss.tcmg.core.sim.SimulationClock;
import space.girlboss.tcmg.registries.ResourceId;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Main LibGDX application entry.
 *
 * Conventions:
 * - SceneManager renders the active scene (it may use its own SpriteBatch).
 * - RenderPasses are invoked AFTER the active scene renders, using a shared batch
 *   that is already begun (passes must NOT call begin/end).
 */
public final class TCMGGame extends ApplicationAdapter {

    private GameContext ctx;

    // Shared batch for render passes / overlays.
    private SpriteBatch passBatch;

    private int lastBw = -1;
    private int lastBh = -1;

    private final List<RenderPass> cachedPasses = new ArrayList<>();
    private boolean passesDirty = true;

    @Override
    public void create() {

        // keep whatever your game already sets up
        ctx = new GameContext();
        passBatch = new SpriteBatch();

        // ---- fullscreen hotkey that doesn't steal input ----
        InputProcessor existing = Gdx.input.getInputProcessor();

        InputAdapter f11 = new InputAdapter() {
            @Override
            public boolean keyDown(int keycode) {
                if (keycode == Input.Keys.F11) {
                    toggleFullscreen();
                    return true;
                }
                return false;
            }
        };

        if (existing == null) {
            Gdx.input.setInputProcessor(f11);
        } else if (existing instanceof InputMultiplexer mux) {
            // Add ours FIRST so it gets first shot at keys
            mux.addProcessor(0, f11);
        } else {
            InputMultiplexer mux = new InputMultiplexer();
            mux.addProcessor(f11);
            mux.addProcessor(existing);
            Gdx.input.setInputProcessor(mux);
        }

        // initialize cached backbuffer size
        lastBw = Gdx.graphics.getBackBufferWidth();
        lastBh = Gdx.graphics.getBackBufferHeight();

        ctx.ui().resize(lastBw, lastBh);

        Scene active = ctx.scenes().getActive();
        if (active != null) active.resize(ctx, lastBw, lastBh);
    }

    private void toggleFullscreen() {

        if (Gdx.graphics.isFullscreen()) {
            Gdx.graphics.setWindowedMode(1280, 720);
        } else {
            Graphics.DisplayMode mode = Gdx.graphics.getDisplayMode();
            Gdx.graphics.setFullscreenMode(mode);

        }
    }
    private void rebuildRenderPassCache() {
        cachedPasses.clear();

        var reg = ctx.registries().view(RenderPass.class);
        for (ResourceId id : reg.ids()) {
            cachedPasses.add(reg.get(id));
        }

        cachedPasses.sort(Comparator.comparingInt(RenderPass::order));
        passesDirty = false;
    }
    private void syncBackbufferResizeIfNeeded() {
        int winW = Gdx.graphics.getWidth();
        int winH = Gdx.graphics.getHeight();
        int bw = Gdx.graphics.getBackBufferWidth();
        int bh = Gdx.graphics.getBackBufferHeight();

        if (bw == lastBw && bh == lastBh) return;

        System.out.println("[SIZE] win=" + winW + "x" + winH + " bb=" + bw + "x" + bh);

        lastBw = bw;
        lastBh = bh;

        ctx.ui().resize(bw, bh);

        Scene active = ctx.scenes().getActive();
        if (active != null) active.resize(ctx, bw, bh);
    }

    @Override
    public void render() {
        if (ctx == null) return;

        syncBackbufferResizeIfNeeded();
        // --- Fixed-step simulation ---
        float frameDelta = Gdx.graphics.getDeltaTime();
        SimulationClock clock = ctx.clock();

        int ticks = clock.consumeTicks(frameDelta);
        for (int i = 0; i < ticks; i++) {
            clock.stepTick();          // advance time for THIS tick
            ctx.scenes().tickAll(ctx); // scenes can read ctx.clock().nowTick()
        }

        float alpha = clock.alpha();

        // --- Clear frame ---
        Gdx.gl.glClearColor(0.05f, 0.05f, 0.08f, 1f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);

        // --- Render active scene ---
        Scene active = ctx.scenes().getActive();
        ctx.scenes().renderActive(ctx, alpha);

        // --- Render passes (overlays, debug, UI, etc.) ---
        if (active != null) {
            if (passesDirty) rebuildRenderPassCache();

            passBatch.begin();
            for (RenderPass p : cachedPasses) {
                // Passes must NOT call begin()/end() — batch is already begun.
                p.render(ctx, active, passBatch, alpha);
            }
            passBatch.end();
        }
    }

    @Override
    public void resize(int width, int height) {
        // Do nothing. render() will pick up the real backbuffer size once it settles.
    }




    @Override
    public void dispose() {
        if (ctx == null) return;

        if (passBatch != null) {
            passBatch.dispose();
            passBatch = null;
        }

        // Cleanly exit all loaded scenes.
        for (Scene s : ctx.scenes().getLoadedScenes()) {
            try {
                s.onExit(ctx);
            } catch (Throwable ignored) {
                // Avoid crashing on shutdown
            }
        }
        try { ctx.worldSprites().close(); } catch (Throwable ignored) {}

        ctx = null;
        cachedPasses.clear();
        passesDirty = true;
    }
}
