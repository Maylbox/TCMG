package space.girlboss.tcmg.api.content;

import space.girlboss.tcmg.registries.ResourceId;

/**
 * Sprite drawn relative to an anchor tile.
 * Supports either:
 *  - single image (frameW/frameH <= 0) OR
 *  - sprite sheet (frameW/frameH > 0, frames = number of frames)
 *
 * drawW/drawH (optional) controls how big it is drawn in-world.
 * If <= 0, defaults to the region's pixel size.
 */
public final class SpriteDef {
    public final ResourceId texture;

    public final int frameW;
    public final int frameH;
    public final int frames;

    public final int offsetPxX;
    public final int offsetPxY;

    /** Optional draw size override (in pixels). */
    public final int drawW;
    public final int drawH;

    public SpriteDef(ResourceId texture,
                     int frameW, int frameH, int frames,
                     int offsetPxX, int offsetPxY,
                     int drawW, int drawH) {
        if (texture == null) throw new IllegalArgumentException("texture null");
        this.texture = texture;
        this.frameW = frameW;
        this.frameH = frameH;
        this.frames = frames;
        this.offsetPxX = offsetPxX;
        this.offsetPxY = offsetPxY;
        this.drawW = drawW;
        this.drawH = drawH;
    }

    // --- factories ---

    public static SpriteDef single(ResourceId texture) {
        return new SpriteDef(texture, 0, 0, 1, 0, 0, 0, 0);
    }

    public static SpriteDef single(ResourceId texture, int offsetPxX, int offsetPxY) {
        return new SpriteDef(texture, 0, 0, 1, offsetPxX, offsetPxY, 0, 0);
    }

    /** Single image with explicit draw size. */
    public static SpriteDef singleSized(ResourceId texture,
                                        int drawW, int drawH,
                                        int offsetPxX, int offsetPxY) {
        return new SpriteDef(texture, 0, 0, 1, offsetPxX, offsetPxY, drawW, drawH);
    }

    /** Sheet with explicit frame size + explicit draw size (often same as frame). */
    public static SpriteDef sheetSized(ResourceId texture,
                                       int frameW, int frameH, int frames,
                                       int drawW, int drawH,
                                       int offsetPxX, int offsetPxY) {
        return new SpriteDef(texture, frameW, frameH, frames, offsetPxX, offsetPxY, drawW, drawH);
    }
}
