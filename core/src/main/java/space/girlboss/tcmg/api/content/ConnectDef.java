package space.girlboss.tcmg.api.content;

/**
 * Visual-only connection (stitching) rule.
 * Backend still stores separate PlaceableInstances.
 */
public final class ConnectDef {

    public enum Mode {
        HORIZONTAL_RUN
    }

    /** Only connect to other placeables that share the same group. */
    public final String group;

    public final Mode mode;

    /** The three sprites used to stitch. All are single images. */
    public final SpriteDef left;
    public final SpriteDef mid;
    public final SpriteDef right;

    /** If true, only the run-owner draws (others are visually hidden). */
    public final boolean hideNonOwner;

    public ConnectDef(String group, Mode mode, SpriteDef left, SpriteDef mid, SpriteDef right, boolean hideNonOwner) {
        if (group == null || group.isBlank()) throw new IllegalArgumentException("group blank");
        if (mode == null) throw new IllegalArgumentException("mode null");
        if (left == null || mid == null || right == null) throw new IllegalArgumentException("sprites null");
        this.group = group;
        this.mode = mode;
        this.left = left;
        this.mid = mid;
        this.right = right;
        this.hideNonOwner = hideNonOwner;
    }

    public static ConnectDef horizontalRun(String group, SpriteDef left, SpriteDef mid, SpriteDef right) {
        return new ConnectDef(group, Mode.HORIZONTAL_RUN, left, mid, right, true);
    }
}
