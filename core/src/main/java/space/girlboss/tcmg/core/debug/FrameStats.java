package space.girlboss.tcmg.core.debug;

import com.badlogic.gdx.Gdx;

public final class FrameStats {
    // frame timing
    private float accSec = 0f;
    private int frames = 0;

    private int ticksThisSecond = 0;
    private int ticksLastSecond = 0;

    private float renderMsLast = 0f;
    private float tickMsLast = 0f;

    // optional: track dt spikes
    private float dtMax = 0f;

    // call at top of render()
    public void beginFrame() {
        frames++;
        float dt = Gdx.graphics.getDeltaTime();
        if (dt > dtMax) dtMax = dt;

        accSec += dt;
        if (accSec >= 1f) {
            accSec -= 1f;
            ticksLastSecond = ticksThisSecond;
            ticksThisSecond = 0;
            frames = 0;
            dtMax = 0f;
        }
    }

    // call each time your Scene.tick() runs
    public void onTick() {
        ticksThisSecond++;
    }

    public void setTickMsLast(float ms) {
        tickMsLast = ms;
    }

    public void setRenderMsLast(float ms) {
        renderMsLast = ms;
    }

    public int getTicksLastSecond() {
        return ticksLastSecond;
    }

    public float getRenderMsLast() {
        return renderMsLast;
    }

    public float getTickMsLast() {
        return tickMsLast;
    }

    public float getDtMax() {
        return dtMax;
    }
}
