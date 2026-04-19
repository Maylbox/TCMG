package space.girlboss.tcmg.api.content;

public final class TileDef {
    public final String texturePath; // e.g. "textures/tiles/grass.png"

    public TileDef(String texturePath) {
        if (texturePath == null || texturePath.isBlank())
            throw new IllegalArgumentException("texturePath blank");
        this.texturePath = texturePath;
    }
}
