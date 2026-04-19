package space.girlboss.tcmg.core.ui.runtime;

import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import space.girlboss.tcmg.core.ui.action.UiNavigator;
import space.girlboss.tcmg.registries.ResourceId;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

public final class UiStack implements UiNavigator {

    private final UiScreens screens;
    private UiScreenFactory factory;

    private static final class Entry {
        final ResourceId id;
        UiOverlay overlay;

        Entry(ResourceId id, UiOverlay overlay) {
            this.id = id;
            this.overlay = overlay;
        }
    }
    private static final class HexPosPatch {
        float x, y; // DESIGN coords
        HexPosPatch(float x, float y) { this.x = x; this.y = y; }
    }

    // screenId -> widgetId -> patch
    private final Map<ResourceId, Map<String, HexPosPatch>> hexPosPatches = new HashMap<>();

    /** Icon patch persisted across screen rebuilds (resize) and re-opens. */
    private static final class HexIconPatch {
        TextureRegion icon;   // may be null to represent "clear"
        float w, h;
        float scale;
        float tiltDeg;

        HexIconPatch(TextureRegion icon, float w, float h, float scale, float tiltDeg) {
            this.icon = icon;
            this.w = w;
            this.h = h;
            this.scale = scale;
            this.tiltDeg = tiltDeg;
        }
    }
    public boolean setHexButtonPos(ResourceId screenId, String widgetId, float x, float y) {
        if (screenId == null) return false;
        if (widgetId == null || widgetId.isBlank()) return false;

        // store persisted patch
        hexPosPatches
            .computeIfAbsent(screenId, k -> new HashMap<>())
            .put(widgetId, new HexPosPatch(x, y));

        // apply live to open overlays
        boolean changed = false;
        for (Entry e : stack) {
            if (!screenId.equals(e.id)) continue;
            if (e.overlay == null) continue;
            changed |= e.overlay.setHexButtonPos(widgetId, x, y);
        }
        return changed;
    }

    public boolean clearHexButtonPos(ResourceId screenId, String widgetId) {
        if (screenId == null) return false;
        if (widgetId == null || widgetId.isBlank()) return false;

        // remove persisted
        Map<String, HexPosPatch> byWidget = hexPosPatches.get(screenId);
        if (byWidget != null) {
            byWidget.remove(widgetId);
            if (byWidget.isEmpty()) hexPosPatches.remove(screenId);
        }

        // clear live
        boolean changed = false;
        for (Entry e : stack) {
            if (!screenId.equals(e.id)) continue;
            if (e.overlay == null) continue;
            changed |= e.overlay.clearHexButtonPos(widgetId);
        }
        return changed;
    }

    // screenId -> widgetId -> patch
    private final Map<ResourceId, Map<String, HexIconPatch>> hexIconPatches = new HashMap<>();

    private final Deque<Entry> stack = new ArrayDeque<>();
    private int w = 1, h = 1;

    public UiStack(UiScreens screens, UiScreenFactory factory) {
        if (screens == null) throw new IllegalArgumentException("screens null");
        this.screens = screens;
        this.factory = factory;
    }

    public void setFactory(UiScreenFactory factory) {
        this.factory = factory;
    }

    private ResourceId topId() {
        Entry e = stack.peekLast();
        return (e == null) ? null : e.id;
    }

    public boolean isEmpty() {
        return stack.isEmpty();
    }

    public void clear() {
        System.out.println("[UI] clear stack (was size=" + stack.size() + ")");
        stack.clear();
    }

    public void resize(int w, int h) {
        this.w = Math.max(1, w);
        this.h = Math.max(1, h);

        if (factory == null) return;

        // Rebuild every overlay for new size and re-apply patches
        for (Entry e : stack) {
            var def = screens.getOrLoad(e.id);
            UiOverlay rebuilt = factory.build(def, this.w, this.h);
            rebuilt.setSize(this.w, this.h);
            e.overlay = rebuilt;

            applyAllPatchesToOverlay(e.id, rebuilt);
        }
    }

    public void render(SpriteBatch batch, float dt) {
        for (Entry e : stack) {
            if (e.overlay != null) e.overlay.render(batch, dt);
        }
    }

    public void openScreen(ResourceId id) {
        if (id == null) throw new IllegalArgumentException("id null");
        if (factory == null) throw new IllegalStateException("UiStack factory not set");

        if (id.equals(topId())) {
            System.out.println("[UI] openScreen ignored (already top): " + id);
            return;
        }

        System.out.println("[UI] openScreen -> " + id);

        var def = screens.getOrLoad(id);
        UiOverlay overlay = factory.build(def, w, h);
        overlay.setSize(w, h);

        // Apply any previously stored patches for this screen
        applyAllPatchesToOverlay(id, overlay);

        stack.addLast(new Entry(id, overlay));
        System.out.println("[UI] stack size now = " + stack.size());
    }

    @Override
    public void closeTop() {
        if (stack.isEmpty()) return;
        Entry removed = stack.removeLast();
        System.out.println("[UI] closeTop removed: " + removed.id + " (stack size now=" + stack.size() + ")");
    }

    @Override
    public void closeScreen(ResourceId id) {
        if (id == null) return;
        if (stack.isEmpty()) return;

        boolean removedAny = false;

        for (Iterator<Entry> it = stack.iterator(); it.hasNext();) {
            Entry e = it.next();
            if (id.equals(e.id)) {
                it.remove();
                removedAny = true;
            }
        }

        if (removedAny) {
            System.out.println("[UI] closeScreen removed: " + id + " (stack size now=" + stack.size() + ")");
        } else {
            System.out.println("[UI] closeScreen no-op (not found): " + id);
        }
    }

    public boolean touchDown(int screenX, int screenY, int button) {
        for (Iterator<Entry> it = stack.descendingIterator(); it.hasNext();) {
            Entry e = it.next();
            if (e.overlay != null && e.overlay.touchDownScreen(screenX, screenY, button)) {
                return true;
            }
        }
        return false;
    }

    public boolean mouseMoved(int screenX, int screenY) {
        for (Iterator<Entry> it = stack.descendingIterator(); it.hasNext();) {
            Entry e = it.next();
            if (e.overlay != null && e.overlay.mouseMovedScreen(screenX, screenY)) {
                return true;
            }
        }
        return false;
    }

    public boolean scrolled(float amountX, float amountY) {
        for (Iterator<Entry> it = stack.descendingIterator(); it.hasNext();) {
            Entry e = it.next();
            if (e.overlay != null && e.overlay.scrolled(amountX, amountY)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Sets/overrides the icon (and its render params) for a hex widget on a screen.
     * - Persists across resize/rebuilds and future openScreen calls via hexIconPatches.
     * - If icon == null: clears the patch and clears it live on any currently open matching overlays.
     */
    public boolean setHexButtonIcon(
        ResourceId screenId,
        String widgetId,
        TextureRegion icon,
        float w,
        float h,
        float scale,
        float tiltDeg
    ) {
        if (screenId == null) return false;
        if (widgetId == null || widgetId.isBlank()) return false;

        if (icon == null) {
            // Remove persisted patch
            Map<String, HexIconPatch> byWidget = hexIconPatches.get(screenId);
            if (byWidget != null) {
                byWidget.remove(widgetId);
                if (byWidget.isEmpty()) hexIconPatches.remove(screenId);
            }

            // Clear live on open overlays
            boolean changed = false;
            for (Entry e : stack) {
                if (!screenId.equals(e.id)) continue;
                if (e.overlay == null) continue;
                // use sane defaults for non-icon values; overlay can ignore them when icon is null
                changed |= e.overlay.setHexButtonIcon(widgetId, null, 0f, 0f, 1f, Float.NaN);
            }
            return changed;
        }

        // Store persisted patch
        hexIconPatches
            .computeIfAbsent(screenId, k -> new HashMap<>())
            .put(widgetId, new HexIconPatch(icon, w, h, scale, tiltDeg));

        // Apply live
        boolean changed = false;
        for (Entry e : stack) {
            if (!screenId.equals(e.id)) continue;
            if (e.overlay == null) continue;
            changed |= e.overlay.setHexButtonIcon(widgetId, icon, w, h, scale, tiltDeg);
        }
        return changed;
    }

    /**
     * Overrides the sizing for an already-patched widget (if present), and applies live to open overlays.
     * If no patch exists yet for the widget, this is a live-only call (no persisted data),
     * because there is nothing to override until an icon is set.
     */
    public boolean setHexButtonIconOverride(ResourceId screenId, String widgetId, float w, float h, float scale) {
        if (screenId == null) return false;
        if (widgetId == null || widgetId.isBlank()) return false;

        Map<String, HexIconPatch> byWidget = hexIconPatches.get(screenId);
        if (byWidget != null) {
            HexIconPatch p = byWidget.get(widgetId);
            if (p != null) {
                p.w = w;
                p.h = h;
                p.scale = scale;
            }
        }

        boolean applied = false;
        for (Entry e : stack) {
            if (!screenId.equals(e.id)) continue;
            if (e.overlay == null) continue;
            applied |= e.overlay.setHexButtonIconOverride(widgetId, w, h, scale);
        }
        return applied;
    }
    public boolean screenToUi(ResourceId screenId, int screenX, int screenY, com.badlogic.gdx.math.Vector2 out) {
        if (screenId == null || out == null) return false;

        for (Entry e : stack) {
            if (!screenId.equals(e.id)) continue;
            if (e.overlay == null) continue;
            e.overlay.screenToUi(screenX, screenY, out);
            return true;
        }
        return false;
    }

    private void applyAllPatchesToOverlay(ResourceId screenId, UiOverlay overlay) {
        // icon patches (existing)
        Map<String, HexIconPatch> byWidget = hexIconPatches.get(screenId);
        if (byWidget != null && !byWidget.isEmpty()) {
            for (Map.Entry<String, HexIconPatch> it : byWidget.entrySet()) {
                String widgetId = it.getKey();
                HexIconPatch p = it.getValue();
                if (p == null) continue;
                overlay.setHexButtonIcon(widgetId, p.icon, p.w, p.h, p.scale, p.tiltDeg);
            }
        }

        // NEW: pos patches
        Map<String, HexPosPatch> byPos = hexPosPatches.get(screenId);
        if (byPos != null && !byPos.isEmpty()) {
            for (Map.Entry<String, HexPosPatch> it : byPos.entrySet()) {
                String widgetId = it.getKey();
                HexPosPatch p = it.getValue();
                if (p == null) continue;
                overlay.setHexButtonPos(widgetId, p.x, p.y);
            }
        }
    }
}
