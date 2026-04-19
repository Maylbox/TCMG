package space.girlboss.tcmg.core.ui.runtime;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.InputAdapter;
import com.badlogic.gdx.InputProcessor;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import space.girlboss.tcmg.core.GameContext;
import space.girlboss.tcmg.core.ui.action.BaseUiActions;
import space.girlboss.tcmg.core.ui.action.UiActionContext;
import space.girlboss.tcmg.core.ui.action.UiActionRegistry;
import space.girlboss.tcmg.core.ui.gfx.UiSpriteCache;
import space.girlboss.tcmg.registries.ResourceId;


public final class UiSystem implements AutoCloseable {

    private UiSpriteCache sprites;
    private UiActionRegistry actions;
    private UiScreens screens;

    private UiStack stack;
    private UiScreenFactory factory;

    private SpriteBatch batch;
    private InputProcessor input;

    private boolean initialized = false;

    // Remember last requested framebuffer size even before init
    private int pendingW = -1;
    private int pendingH = -1;

    // Debug: log empty transitions
    private boolean wasEmpty = true;

    public UiSystem() {}

    public boolean isInitialized() {
        return initialized;
    }

    public void init(GameContext ctx) {
        if (initialized) return;
        if (ctx == null) throw new IllegalArgumentException("ctx null");

        sprites = new UiSpriteCache();
        actions = new UiActionRegistry();
        screens = new UiScreens();

        stack = new UiStack(screens, null);

        UiActionContext actionCtx = new UiActionContext(ctx, stack);
        factory = new UiScreenFactory(sprites, actions, actionCtx);
        stack.setFactory(factory);

        BaseUiActions.registerAll(actions);

        batch = new SpriteBatch();

        input = new InputAdapter() {
            @Override public boolean touchDown(int screenX, int screenY, int pointer, int button) {
                return stack != null && stack.touchDown(screenX, screenY, button);
            }
            @Override public boolean mouseMoved(int screenX, int screenY) {
                return stack != null && stack.mouseMoved(screenX, screenY);
            }
            @Override public boolean scrolled(float amountX, float amountY) {
                return stack != null && stack.scrolled(amountX, amountY);
            }
        };

        initialized = true;

        // Apply latest known size (prefer pending, else current backbuffer)
        int w = (pendingW > 0) ? pendingW : Gdx.graphics.getBackBufferWidth();
        int h = (pendingH > 0) ? pendingH : Gdx.graphics.getBackBufferHeight();
        pendingW = Math.max(1, w);
        pendingH = Math.max(1, h);

        stack.resize(pendingW, pendingH);

        // initialize empty-state debug correctly
        wasEmpty = stack.isEmpty();
    }
    public boolean screenToUi(ResourceId screenId, int screenX, int screenY, com.badlogic.gdx.math.Vector2 out) {
        ensureInit();
        return stack.screenToUi(screenId, screenX, screenY, out);
    }

    public InputProcessor inputProcessor(GameContext ctx) {
        if (!initialized) init(ctx);
        return input;
    }
    public void setHexButtonPos(ResourceId screenId, String widgetId, float x, float y) {
        ensureInit();
        boolean ok = stack.setHexButtonPos(screenId, widgetId, x, y);
        if (!ok) System.out.println("[UI] setHexButtonPos failed: screen=" + screenId + " widget=" + widgetId);
    }

    public void clearHexButtonPos(ResourceId screenId, String widgetId) {
        ensureInit();
        stack.clearHexButtonPos(screenId, widgetId);
    }

    public void resize(int w, int h) {
        pendingW = Math.max(1, Gdx.graphics.getBackBufferWidth());
        pendingH = Math.max(1, Gdx.graphics.getBackBufferHeight());

        if (!initialized || stack == null) return;
        stack.resize(pendingW, pendingH);
    }

    public void render(GameContext ctx, float dt) {
        if (!initialized) init(ctx);
        if (batch == null || stack == null) return;

        boolean empty = stack.isEmpty();
        if (empty && !wasEmpty) System.out.println("[UI] stack is now EMPTY");
        wasEmpty = empty;

        batch.begin();
        stack.render(batch, dt);
        batch.end();
    }

    // -------------------------------------------------------------------------
    // Factory configuration
    // -------------------------------------------------------------------------

    public void setUiScale(float s) {
        if (!initialized) return; // keep it simple; caller can set after init
        if (factory == null || stack == null) return;

        factory.setUiScale(s);

        // Force rebuild with same size so all widgets get new scale
        int w = (pendingW > 0) ? pendingW : Gdx.graphics.getBackBufferWidth();
        int h = (pendingH > 0) ? pendingH : Gdx.graphics.getBackBufferHeight();
        pendingW = Math.max(1, w);
        pendingH = Math.max(1, h);

        stack.resize(pendingW, pendingH);
    }

    public void setUiPivotBottomCenter() {
        if (!initialized) return;
        if (factory == null || stack == null) return;

        // 1280 is your "design width" reference; keep as-is unless you move to dynamic design metrics
        factory.setScalePivot(1280f * 0.5f, 0f);

        int w = (pendingW > 0) ? pendingW : Gdx.graphics.getBackBufferWidth();
        int h = (pendingH > 0) ? pendingH : Gdx.graphics.getBackBufferHeight();
        pendingW = Math.max(1, w);
        pendingH = Math.max(1, h);

        stack.resize(pendingW, pendingH);
    }

    // -------------------------------------------------------------------------
    // Screen lifecycle
    // -------------------------------------------------------------------------

    public void loadScreen(ResourceId id) {
        ensureInit();
        screens.loadScreen(id);
    }

    public void openScreen(ResourceId id) {
        ensureInit();
        stack.openScreen(id);
    }

    public void closeScreen(ResourceId id) {
        if (id == null) return;
        if (!initialized || stack == null) return;
        stack.closeScreen(id);
    }


    public void clear() {
        if (!initialized || stack == null) return;
        stack.clear();
    }

    // -------------------------------------------------------------------------
    // Hex icon helpers
    // -------------------------------------------------------------------------

    /**
     * iconRef can be:
     * - "base:..." ResourceId
     * - "textures/....png" internal path
     * - null/blank to clear the icon
     */
    public boolean setHexButtonIcon(
        ResourceId screenId,
        String widgetId,
        String iconRef,
        float w,
        float h,
        float scale,
        float tiltDeg
    ) {
        ensureInit();
        if (screenId == null) throw new IllegalArgumentException("screenId null");
        if (widgetId == null || widgetId.isBlank()) throw new IllegalArgumentException("widgetId blank");

        TextureRegion reg = (iconRef == null || iconRef.isBlank())
            ? null
            : sprites.regionIdOrPath(iconRef);

        return stack.setHexButtonIcon(screenId, widgetId, reg, w, h, scale, tiltDeg);
    }

    public void setHexButtonIcon(
        ResourceId screenId,
        String widgetId,
        ResourceId iconId,
        float w,
        float h,
        float scale,
        float tiltDeg
    ) {
        ensureInit();
        if (screenId == null) throw new IllegalArgumentException("screenId null");
        if (widgetId == null || widgetId.isBlank()) throw new IllegalArgumentException("widgetId blank");

        TextureRegion region = (iconId == null) ? null : sprites.region(iconId);

        boolean ok = stack.setHexButtonIcon(screenId, widgetId, region, w, h, scale, tiltDeg);
        if (!ok) {
            System.out.println("[UI] setHexButtonIcon failed: screen=" + screenId
                + " widget=" + widgetId + " icon=" + iconId);
        }
    }

    public void setHexButtonIconOverride(ResourceId screenId, String widgetId, float w, float h, float scale) {
        ensureInit();
        if (screenId == null) throw new IllegalArgumentException("screenId null");
        if (widgetId == null || widgetId.isBlank()) throw new IllegalArgumentException("widgetId blank");

        boolean ok = stack.setHexButtonIconOverride(screenId, widgetId, w, h, scale);
        if (!ok) {
            System.out.println("[UI] setHexButtonIconOverride failed: screen=" + screenId + " widget=" + widgetId);
        }
    }

    // -------------------------------------------------------------------------
    // Cleanup
    // -------------------------------------------------------------------------

    @Override
    public void close() {
        if (batch != null) batch.dispose();
        batch = null;

        if (sprites != null) sprites.close();
        sprites = null;

        actions = null;
        screens = null;
        stack = null;
        factory = null;
        input = null;

        initialized = false;
        pendingW = pendingH = -1;
        wasEmpty = true;
    }

    private void ensureInit() {
        if (!initialized) {
            throw new IllegalStateException("UiSystem not initialized yet");
        }
    }
}
