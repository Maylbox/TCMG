package space.girlboss.tcmg.core.debug;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryUsage;
import java.util.List;

public final class PerfProbe {

    public enum Stage {
        FRAME,
        TICK,
        RENDER_TOTAL,
        BG,
        ORBITS,
        BELTS_BEHIND,
        DECOR_BEHIND,
        BELTS_BETWEEN,
        PLANETS,
        DECOR_FRONT,
        BODIES,
        BELTS_FRONT,
        UI,
        DEBUG_TEXT,

        // --- LocationScene breakdown (ADD) ---
        LOC_VOID_GROUND,
        LOC_TILES,
        LOC_GHOSTS,
        LOC_PLACEABLES,
        LOC_GPU_RESOLVE,
        LOC_HUD
    }

    private final long[] startNs = new long[Stage.values().length];
    private final float[] lastMs = new float[Stage.values().length];

    // moving avg (simple EMA)
    private final float[] emaMs = new float[Stage.values().length];
    private static final float EMA_A = 0.12f;

    // counts
    public int drawCalls;
    public int spritesInBatchPeak;
    public int shaderSwitches; // (optional if you track it)
    public int textureBinds;   // (optional if you track it)

    // GC / mem (desktop JVM)
    private final boolean jvmStatsAvailable;
    private final List<GarbageCollectorMXBean> gcBeans;
    private long lastGcCount = 0;
    private long lastGcTimeMs = 0;
    public long gcCountDelta = 0;
    public long gcTimeDeltaMs = 0;
    public long usedHeapMB = 0;
    public long heapMaxMB = 0;

    public int planetsDrawn;
    public int decosDrawn;
    public int decoAsteroidsDrawn;
    public int beltAsteroidsDrawn;

    public PerfProbe() {
        boolean ok;
        List<GarbageCollectorMXBean> beans = null;
        try {
            beans = ManagementFactory.getGarbageCollectorMXBeans();
            ok = (beans != null);
        } catch (Throwable t) {
            ok = false;
        }
        jvmStatsAvailable = ok;
        gcBeans = beans;
    }

    public void begin(Stage s) {
        startNs[s.ordinal()] = now();
    }

    public void end(Stage s) {
        long dt = now() - startNs[s.ordinal()];
        float ms = dt / 1_000_000f;
        lastMs[s.ordinal()] = ms;
        emaMs[s.ordinal()] = (emaMs[s.ordinal()] == 0f) ? ms : (emaMs[s.ordinal()] + (ms - emaMs[s.ordinal()]) * EMA_A);
    }

    public float ms(Stage s) { return lastMs[s.ordinal()]; }
    public float avgMs(Stage s) { return emaMs[s.ordinal()]; }

    public void resetPerFrameCounters() {
        drawCalls = 0;
        spritesInBatchPeak = 0;
        shaderSwitches = 0;
        textureBinds = 0;
        gcCountDelta = 0;
        gcTimeDeltaMs = 0;

        planetsDrawn = 0;
        decosDrawn = 0;
        decoAsteroidsDrawn = 0;
        beltAsteroidsDrawn = 0;
    }

    public void sampleSpriteBatch(SpriteBatch batch) {
        // LibGDX SpriteBatch exposes:
        // - renderCalls (draw call count)
        // - maxSpritesInBatch
        try {
            drawCalls = batch.renderCalls;
            spritesInBatchPeak = batch.maxSpritesInBatch;
        } catch (Throwable ignored) {}
    }

    public void sampleJvm() {
        if (!jvmStatsAvailable) return;

        long gcCount = 0;
        long gcTime = 0;
        for (GarbageCollectorMXBean b : gcBeans) {
            long c = b.getCollectionCount();
            long t = b.getCollectionTime();
            if (c >= 0) gcCount += c;
            if (t >= 0) gcTime += t;
        }
        gcCountDelta = gcCount - lastGcCount;
        gcTimeDeltaMs = gcTime - lastGcTimeMs;
        lastGcCount = gcCount;
        lastGcTimeMs = gcTime;

        try {
            MemoryUsage heap = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();
            usedHeapMB = heap.getUsed() / (1024 * 1024);
            heapMaxMB = heap.getMax() / (1024 * 1024);
        } catch (Throwable ignored) {}
    }

    private static long now() {
        // TimeUtils.nanoTime is fine too, but keep it local
        return System.nanoTime();
    }
}
