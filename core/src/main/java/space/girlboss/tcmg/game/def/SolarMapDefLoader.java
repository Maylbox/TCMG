package space.girlboss.tcmg.game.def;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.google.gson.Gson;

public final class SolarMapDefLoader {
    private static final Gson GSON = new Gson();

    public static SolarMapDef load(String id) {
        FileHandle fh = Gdx.files.internal("locations/" + id + ".json");
        return GSON.fromJson(fh.readString("UTF-8"), SolarMapDef.class);
    }

    private SolarMapDefLoader() {}
}
