package space.girlboss.tcmg.api.content;

import space.girlboss.tcmg.registries.ResourceId;
import java.util.List;

public final class BiomeDef {
    public final double threshold;

    // Optional: keep tilesets if your renderer still uses them
    public final ResourceId groundTileset;
    public final ResourceId obstacleTileset; // nullable allowed

    // New: palettes
    public final List<WeightedId> groundPalette;   // tile ids
    public final List<WeightedId> obstaclePalette; // tile ids (optional)
    public final List<WeightedId> objectPalette;   // placeable ids (sprites + footprint)

    // Optional knobs (recommended)
    public final double objectChance; // 0..1 per tile attempt

    public BiomeDef(
        double threshold,
        ResourceId groundTileset,
        ResourceId obstacleTileset,
        List<WeightedId> groundPalette,
        List<WeightedId> obstaclePalette,
        List<WeightedId> objectPalette,
        double objectChance
    ) {
        this.threshold = threshold;
        this.groundTileset = groundTileset;
        this.obstacleTileset = obstacleTileset;
        this.groundPalette = groundPalette;
        this.obstaclePalette = obstaclePalette;
        this.objectPalette = objectPalette;
        this.objectChance = objectChance;
    }
}
