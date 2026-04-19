package space.girlboss.tcmg.game.def;

import java.util.List;

public final class LocationDef {
    public String id;
    public String solarSystem;
    public String parent;
    public int index;
    public int width;
    public int height;
    public GeneratorDef generator;
    public List<BiomeDef> biomes;

    public static final class GeneratorDef {
        public String type;
        public double scale;
        public int octaves;
        public double persistence;
    }

    public VoidBiomeDef voidBiome;

    public static final class VoidBiomeDef {
        public java.util.List<WeightedTile> groundPalette;
        public java.util.List<WeightedPlaceable> objectPalette;
        public double objectChance = 0.0;
    }

    public static final class BiomeDef {
        public String id;
        public double threshold;

        public java.util.List<WeightedTile> groundPalette;
        public java.util.List<WeightedTile> obstaclePalette;

        // NEW:
        public java.util.List<WeightedPlaceable> objectPalette;
        public double objectChance = 0.0; // per tile
    }

    public static final class WeightedPlaceable {
        public String placeable; // "base:test_machine"
        public int weight;
    }

    public static final class WeightedTile {
        public String tile;
        public int weight;
    }

    public static final class TilesetRef {
        public String path;
        public int tileSize;
    }
}
