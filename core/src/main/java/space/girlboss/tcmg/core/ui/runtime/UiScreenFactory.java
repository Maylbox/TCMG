package space.girlboss.tcmg.core.ui.runtime;

import com.badlogic.gdx.math.Rectangle;
import space.girlboss.tcmg.core.ui.def.HexStripDef;
import space.girlboss.tcmg.core.ui.runtime.widgets.HexStripWidget;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import space.girlboss.tcmg.core.ui.action.UiAction;
import space.girlboss.tcmg.core.ui.action.UiActionContext;
import space.girlboss.tcmg.core.ui.action.UiActionRegistry;
import space.girlboss.tcmg.core.ui.def.HexButtonDef;
import space.girlboss.tcmg.core.ui.def.UiLayerDef;
import space.girlboss.tcmg.core.ui.def.UiScreenDef;
import space.girlboss.tcmg.core.ui.def.UiWidgetDef;
import space.girlboss.tcmg.core.ui.gfx.UiSpriteCache;
import space.girlboss.tcmg.core.ui.runtime.widgets.HexButtonWidget;

public final class UiScreenFactory {
    private static final int DESIGN_W = 1280;
    private static final int DESIGN_H = 720;

    private final UiSpriteCache sprites;
    private final UiActionRegistry actions;
    private final UiActionContext actionCtx;

    // config you can set from outside
    private float uiScale = 1.5f;
    private float pivotX = DESIGN_W * 0.5f;
    private float pivotY = 0f;

    public void setUiScale(float s) { uiScale = Math.max(0.1f, s); }
    public void setScalePivot(float x, float y) { pivotX = x; pivotY = y; }

    public UiScreenFactory(UiSpriteCache sprites, UiActionRegistry actions, UiActionContext actionCtx) {
        this.sprites = sprites;
        this.actions = actions;
        this.actionCtx = actionCtx;
    }

    public UiOverlay build(UiScreenDef def, int screenW, int screenH) {
        UiOverlay overlay = new UiOverlay();
        overlay.setUiScale(uiScale);
        overlay.setPivot(pivotX, pivotY);
        overlay.setAnchorBottom(true);
        overlay.setIntegerFit(true);
        overlay.setSize(screenW, screenH);

        for (UiLayerDef ld : def.layers) {
            UiLayer layer = new UiLayer(ld.id, ld.z);
            for (UiWidgetDef wd : ld.widgets) layer.add(buildWidget(wd));
            overlay.addLayer(layer);
        }
        return overlay;
    }

    private UiWidget buildWidget(UiWidgetDef wd) {
        return switch (wd.type) {
            case "hex_button" -> buildHexButton((HexButtonDef) wd);
            case "hex_strip"  -> buildHexStrip((HexStripDef) wd);
            default -> throw new IllegalArgumentException("Unknown widget type: " + wd.type);
        };
    }

    private UiWidget buildHexButton(HexButtonDef d) {
        TextureRegion hex = sprites.region(d.hex);
        TextureRegion icon = (d.icon == null) ? null : sprites.region(d.icon);

        UiAction action = null;
        if (d.action != null) {
            action = actions.create(d.action.type, actionCtx, d.action.args);
        }

        return new HexButtonWidget(
            d.id, d.z,
            d.x, d.y, d.w, d.h,
            hex, icon,
            d.iconScale,
            d.iconW, d.iconH,
            d.iconTiltDeg,
            action
        );
    }
    private UiWidget buildHexStrip(HexStripDef d) {
        TextureRegion hex = sprites.region(d.hex);

        HexStripWidget.Item[] items = null;
        if (d.items != null) {
            items = new HexStripWidget.Item[d.items.length];
            for (int i = 0; i < d.items.length; i++) {
                var it = d.items[i];

                TextureRegion icon = sprites.regionOrNull(it.icon);

                UiAction action = null;
                if (it.action != null) {
                    action = actions.create(it.action.type, actionCtx, it.action.args);
                }

                items[i] = new HexStripWidget.Item(
                    it.id,
                    icon,
                    it.tooltip,
                    action
                );
            }
        }

        int iconW = (d.iconSize != null && d.iconSize.length > 0) ? d.iconSize[0] : 64;
        int iconH = (d.iconSize != null && d.iconSize.length > 1) ? d.iconSize[1] : iconW;

        return new HexStripWidget(
            d.id, d.z,
            d.x, d.y, d.w, d.h,
            hex,
            iconW, iconH,
            d.spacing,
            d.centered,
            d.visibleSlots,
            items
        );
    }

}
