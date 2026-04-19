package space.girlboss.tcmg.core.sim;

public final class SimulationClock {

    public static final int TPS = 20;
    public static final float STEP = 1f / TPS;

    private float accumulator = 0f;

    // NEW: absolute tick counter (monotonic)
    private long tick = 0;

    public int consumeTicks(float frameDelta) {
        float clamped = Math.min(frameDelta, 0.25f);
        accumulator += clamped;

        int ticks = (int) (accumulator / STEP);
        accumulator -= ticks * STEP;

        return ticks;
    }

    /** Call exactly once per fixed tick you execute. */
    public void stepTick() {
        tick++;
    }

    /** Absolute simulation tick since start. */
    public long nowTick() {
        return tick;
    }

    public float alpha() {
        return accumulator / STEP;
    }
}
