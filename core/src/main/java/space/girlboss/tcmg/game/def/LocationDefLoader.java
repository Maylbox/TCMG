package space.girlboss.tcmg.game.def;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.google.gson.Gson;

public final class LocationDefLoader {
    private static final Gson GSON = new Gson();

    public static LocationDef load(String locationId) {
        FileHandle fh = Gdx.files.internal("locations/" + locationId + ".json");
        return GSON.fromJson(fh.readString("UTF-8"), LocationDef.class);
    }

    private LocationDefLoader() {}
}
