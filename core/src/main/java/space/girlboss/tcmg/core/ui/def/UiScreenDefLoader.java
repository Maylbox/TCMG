package space.girlboss.tcmg.core.ui.def;

import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import space.girlboss.tcmg.registries.ResourceId;

public final class UiScreenDefLoader {

    public UiScreenDef load(FileHandle file) {
        if (file == null) throw new IllegalArgumentException("file null");
        JsonValue root = new JsonReader().parse(file);

        UiScreenDef def = new UiScreenDef();
        def.id = ResourceId.parse(reqString(root, "id", file));

        JsonValue layers = root.get("layers");
        if (layers != null) {
            if (!layers.isArray()) throw new IllegalArgumentException("'layers' must be an array in " + file.path());
            for (JsonValue l = layers.child; l != null; l = l.next) {
                def.layers.add(parseLayer(l, file));
            }
        }

        return def;
    }

    private UiLayerDef parseLayer(JsonValue l, FileHandle file) {
        UiLayerDef ld = new UiLayerDef();
        ld.id = reqString(l, "id", file);
        ld.z = optInt(l, "z", 0, file);

        JsonValue widgets = l.get("widgets");
        if (widgets != null) {
            if (!widgets.isArray()) throw new IllegalArgumentException("'widgets' must be an array in " + file.path());
            for (JsonValue w = widgets.child; w != null; w = w.next) {
                ld.widgets.add(parseWidget(w, file));
            }
        }

        return ld;
    }

    private UiWidgetDef parseWidget(JsonValue w, FileHandle file) {
        String type = reqString(w, "type", file);

        return switch (type) {
            case "hex_button" -> parseHexButton(w, file);
            case "hex_strip"  -> parseHexStrip(w, file);
            default -> throw new IllegalArgumentException("Unknown widget type '" + type + "' in " + file.path());
        };
    }

    private HexStripDef parseHexStrip(JsonValue w, FileHandle file) {
        HexStripDef d = new HexStripDef();
        d.type = "hex_strip";

        d.id = reqString(w, "id", file);
        d.z  = optInt(w, "z", 0, file);

        d.hex = reqString(w, "hex", file); // keep as String, your factory resolves regions by string

        float[] pos  = reqFloat2(w, "pos", file);
        float[] size = reqFloat2(w, "size", file);
        d.x = pos[0];  d.y = pos[1];
        d.w = size[0]; d.h = size[1];

        // iconSize optional
        JsonValue iconSizeV = w.get("iconSize");
        if (iconSizeV != null) {
            if (!iconSizeV.isArray() || iconSizeV.size < 2) {
                throw new IllegalArgumentException("'iconSize' must be [w,h] in " + file.path());
            }
            JsonValue iw = iconSizeV.get(0);
            JsonValue ih = iconSizeV.get(1);
            if (!iw.isNumber() || !ih.isNumber()) {
                throw new IllegalArgumentException("'iconSize' values must be numbers in " + file.path());
            }
            d.iconSize = new int[] { iw.asInt(), ih.asInt() };
        }

        d.spacing = optInt(w, "spacing", d.spacing, file);

        JsonValue centeredV = w.get("centered");
        if (centeredV != null) {
            if (!centeredV.isBoolean()) {
                throw new IllegalArgumentException("'centered' must be a boolean in " + file.path());
            }
            d.centered = centeredV.asBoolean();
        }
        d.visibleSlots = optInt(w, "visibleSlots", d.visibleSlots, file);
        // items optional
        JsonValue itemsV = w.get("items");
        if (itemsV != null) {
            if (!itemsV.isArray()) {
                throw new IllegalArgumentException("'items' must be an array in " + file.path());
            }

            d.items = new HexStripDef.StaticItemDef[itemsV.size];

            int i = 0;
            for (JsonValue it = itemsV.child; it != null; it = it.next) {
                HexStripDef.StaticItemDef sid = new HexStripDef.StaticItemDef();

                sid.id = reqString(it, "id", file);
                sid.icon = optString(it, "icon", null, file);
                sid.tooltip = optString(it, "tooltip", "", file);

                JsonValue act = it.get("action");
                if (act != null) {
                    sid.action = parseAction(act, file);
                }

                d.items[i++] = sid;
            }
        }

        // source optional (for later dynamic lists)
        JsonValue srcV = w.get("source");
        if (srcV != null) {
            if (!srcV.isObject()) {
                throw new IllegalArgumentException("'source' must be an object in " + file.path());
            }
            HexStripDef.SourceDef src = new HexStripDef.SourceDef();
            src.type = optString(srcV, "type", null, file);
            src.category = optString(srcV, "category", null, file);
            d.source = src;
        }

        return d;
    }



    private HexButtonDef parseHexButton(JsonValue w, FileHandle file) {
        HexButtonDef d = new HexButtonDef();
        d.type = "hex_button";

        d.id = reqString(w, "id", file);
        d.z  = optInt(w, "z", 0, file);

        d.hex = ResourceId.parse(reqString(w, "hex", file));

        String iconStr = optString(w, "icon", null, file);
        d.icon = (iconStr == null || iconStr.isBlank()) ? null : ResourceId.parse(iconStr);

        float[] pos  = reqFloat2(w, "pos", file);
        float[] size = reqFloat2(w, "size", file);
        d.x = pos[0];  d.y = pos[1];
        d.w = size[0]; d.h = size[1];

        d.tooltip = optString(w, "tooltip", "", file);

        // action (optional)
        JsonValue act = w.get("action");
        if (act != null) {
            d.action = parseAction(act, file);
        }

        // iconScale (optional)
        JsonValue iconScaleV = w.get("iconScale");
        if (iconScaleV != null) {
            if (!iconScaleV.isNumber()) {
                throw new IllegalArgumentException("hex_button.iconScale must be a number in " + file.path());
            }
            d.iconScale = iconScaleV.asFloat();
        }
        JsonValue iconSizeV = w.get("iconSize");
        if (iconSizeV != null) {
            if (!iconSizeV.isArray() || iconSizeV.size < 2) {
                throw new IllegalArgumentException("'iconSize' must be [w,h] in " + file.path());
            }
            JsonValue iw = iconSizeV.get(0);
            JsonValue ih = iconSizeV.get(1);
            if (!iw.isNumber() || !ih.isNumber()) {
                throw new IllegalArgumentException("'iconSize' values must be numbers in " + file.path());
            }
            d.iconW = iw.asFloat();
            d.iconH = ih.asFloat();
        }

        return d;
    }

    private UiActionDef parseAction(JsonValue act, FileHandle file) {
        UiActionDef ad = new UiActionDef();
        ad.type = ResourceId.parse(reqString(act, "type", file));
        ad.args = act.get("args"); // may be null, and that's fine
        return ad;
    }

    // -------- helpers (CONSISTENT: all errors include file path) --------

    private static String reqString(JsonValue v, String key, FileHandle file) {
        JsonValue x = v.get(key);
        if (x == null) throw new IllegalArgumentException("Missing '" + key + "' in " + file.path());
        if (!x.isString()) throw new IllegalArgumentException("'" + key + "' must be a string in " + file.path());
        String s = x.asString();
        if (s == null || s.isBlank()) throw new IllegalArgumentException("'" + key + "' blank in " + file.path());
        return s;
    }

    private static String optString(JsonValue v, String key, String def, FileHandle file) {
        JsonValue x = v.get(key);
        if (x == null) return def;
        if (!x.isString()) throw new IllegalArgumentException("'" + key + "' must be a string in " + file.path());
        return x.asString();
    }

    private static int optInt(JsonValue v, String key, int def, FileHandle file) {
        JsonValue x = v.get(key);
        if (x == null) return def;
        if (!x.isNumber()) throw new IllegalArgumentException("'" + key + "' must be a number in " + file.path());
        return x.asInt();
    }

    private static float[] reqFloat2(JsonValue v, String key, FileHandle file) {
        JsonValue arr = v.get(key);
        if (arr == null) throw new IllegalArgumentException("Missing '" + key + "' in " + file.path());
        if (!arr.isArray() || arr.size < 2) {
            throw new IllegalArgumentException("'" + key + "' must be [x,y] in " + file.path());
        }
        JsonValue a0 = arr.get(0);
        JsonValue a1 = arr.get(1);
        if (!a0.isNumber() || !a1.isNumber()) {
            throw new IllegalArgumentException("'" + key + "' values must be numbers in " + file.path());
        }
        return new float[]{ a0.asFloat(), a1.asFloat() };
    }
}
