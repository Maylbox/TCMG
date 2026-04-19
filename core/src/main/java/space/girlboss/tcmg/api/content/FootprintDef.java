package space.girlboss.tcmg.api.content;

/**
 * Tile-space occupancy mask.
 * Anchor tile placement uses (anchorX + originX, anchorY + originY) as the
 * lower-left of the footprint bounding box by default (originX/Y can be negative).
 */
public final class FootprintDef {
    public final int w, h;

    /** Local origin offset (in tiles) relative to anchor tile. */
    public final int originX, originY;

    /** Row-major mask, length = w*h. true means occupied. */
    public final boolean[] mask;

    public FootprintDef(int w, int h, int originX, int originY, boolean[] mask) {
        if (w <= 0 || h <= 0) throw new IllegalArgumentException("footprint w/h <= 0");
        if (mask == null || mask.length != w * h)
            throw new IllegalArgumentException("footprint mask length must be w*h");
        this.w = w;
        this.h = h;
        this.originX = originX;
        this.originY = originY;
        this.mask = mask;
    }
    public static FootprintDef full(int w, int h, int originX, int originY) {
        boolean[] filled = new boolean[w * h];
        java.util.Arrays.fill(filled, true);
        return new FootprintDef(w, h, originX, originY, filled);
    }

    public static FootprintDef rectangle(int w, int h) {
        return full(w, h, 0, 0);
    }

    public static FootprintDef bottomHalf(int w, int h, int originX, int originY) {
        boolean[] filled = new boolean[w * h];
        int half = h / 2;
        for (int y = 0; y < half; y++) {
            for (int x = 0; x < w; x++) {
                filled[y * w + x] = true;
            }
        }
        return new FootprintDef(w, h, originX, originY, filled);
    }


    public boolean filled(int lx, int ly) {
        if (lx < 0 || ly < 0 || lx >= w || ly >= h) return false;
        return mask[lx + ly * w];
    }

}
