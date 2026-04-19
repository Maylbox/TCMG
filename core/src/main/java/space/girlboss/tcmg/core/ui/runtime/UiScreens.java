package space.girlboss.tcmg.core.ui.runtime;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import space.girlboss.tcmg.core.ui.def.UiScreenDef;
import space.girlboss.tcmg.core.ui.def.UiScreenDefLoader;
import space.girlboss.tcmg.registries.ResourceId;

import java.util.HashMap;
import java.util.Map;

public final class UiScreens {

    private final UiScreenDefLoader loader = new UiScreenDefLoader();
    private final Map<ResourceId, UiScreenDef> defs = new HashMap<>();

    public void loadScreen(ResourceId id) {
        defs.put(id, loadFromDisk(id));
    }

    public UiScreenDef getOrLoad(ResourceId id) {
        UiScreenDef def = defs.get(id);
        if (def != null) return def;
        def = loadFromDisk(id);
        defs.put(id, def);
        return def;
    }

    private UiScreenDef loadFromDisk(ResourceId id) {
        String path = "ui/screens/" + id.namespace + "/" + id.path + ".json";
        FileHandle fh = Gdx.files.internal(path);
        if (!fh.exists()) {
            throw new IllegalArgumentException("UI screen not found: " + id + " -> " + path);
        }
        UiScreenDef def = loader.load(fh);
        // sanity check: file id must match requested id
        if (!id.equals(def.id)) {
            throw new IllegalArgumentException(
                "UI screen id mismatch. Requested " + id + " but file says " + def.id + " (" + path + ")"
            );
        }
        return def;
    }
}
