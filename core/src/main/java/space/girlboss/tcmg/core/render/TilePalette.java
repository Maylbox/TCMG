package space.girlboss.tcmg.core.render;

import space.girlboss.tcmg.registries.ResourceId;

/**
 * Resolves the tile palette index (per biome) to a tile texture id.
 * Think: biome palette in Minecraft.
 */
public interface TilePalette {
    ResourceId groundTileId(int biomeIndex, int paletteIndex);
    ResourceId obstacleTileId(int biomeIndex, int paletteIndex); // return null if none
}
