package space.girlboss.tcmg.core.debug;

public final class DebugFlags {
    private DebugFlags() {}

    /** Is the debug window visible? (F3) */
    public static boolean windowOpen = false;

    /** Debug render toggles */
    public static boolean showHitboxes = false;
    /** Solar map tour demo */
    public static boolean solarTour = false;
    public static boolean solarTourReset = false;
    public static boolean showTweaks = true; // or false by default

    // future toggles
    public static boolean showGrid = false;
    public static boolean showChunkBounds = false;
    public static boolean showPerf = false;
    public static boolean showMouseWorld = true;
    public static boolean hideUiOnce = false;     // suppress UI for one frame
    public static boolean hideDebugHudOnce = false; // suppress in-scene debug text for one frame

}
