package space.girlboss.tcmg.api.content;

public final class TilesetDef {
    public final String texturePath; // e.g. "tiles/minecraft.png" (internal asset path for now)
    public final int tileSize;

    public TilesetDef(String texturePath, int tileSize) {
        if (texturePath == null || texturePath.isBlank()) throw new IllegalArgumentException("texturePath blank");
        if (tileSize <= 0) throw new IllegalArgumentException("tileSize must be > 0");
        this.texturePath = texturePath;
        this.tileSize = tileSize;
    }
}
