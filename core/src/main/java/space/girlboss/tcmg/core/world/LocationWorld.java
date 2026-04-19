package space.girlboss.tcmg.core.world;

public final class LocationWorld {
    public final TileGrid tiles;
    public final PlaceableLayer placeables;

    public LocationWorld(TileGrid tiles) {
        this.tiles = tiles;
        this.placeables = new PlaceableLayer(tiles.width, tiles.height);
    }
}
