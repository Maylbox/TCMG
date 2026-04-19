package space.girlboss.tcmg.core.debug;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL30;
import com.badlogic.gdx.utils.BufferUtils;
import com.badlogic.gdx.utils.IntArray;

import java.nio.IntBuffer;

public final class GpuTimerQuery {

    // LibGDX may not define these constants, so we hardcode the OpenGL enums.
    // (These values are stable across GL versions that support timer queries.)
    private static final int GL_TIME_ELAPSED = 0x88BF;
    private static final int GL_QUERY_RESULT = 0x8866;
    private static final int GL_QUERY_RESULT_AVAILABLE = 0x8867;

    private final boolean supported;
    private final IntArray queries = new IntArray();
    private int activeQuery = 0;

    private float lastGpuMs = -1f;

    private final IntBuffer tmp = BufferUtils.newIntBuffer(1);

    public GpuTimerQuery(int bufferedFrames) {
        boolean ok;
        try {
            ok = (Gdx.gl30 != null);
        } catch (Throwable t) {
            ok = false;
        }
        supported = ok;

        if (supported) {
            GL30 gl = Gdx.gl30;

            int n = Math.max(2, bufferedFrames);
            IntBuffer ids = BufferUtils.newIntBuffer(n);
            gl.glGenQueries(n, ids);

            ids.rewind();
            for (int i = 0; i < n; i++) {
                queries.add(ids.get());
            }
        }
    }

    public boolean supported() { return supported; }
    public float lastGpuMs() { return lastGpuMs; }

    public void begin() {
        if (!supported || queries.size == 0) return;

        activeQuery = (activeQuery + 1) % queries.size;
        int q = queries.get(activeQuery);
        Gdx.gl30.glBeginQuery(GL_TIME_ELAPSED, q);
    }

    public void end() {
        if (!supported) return;
        Gdx.gl30.glEndQuery(GL_TIME_ELAPSED);
    }

    /**
     * Call once per frame after end(). Reads a previous buffered query if available (min stall).
     */
    public void resolve() {
        if (!supported || queries.size == 0) return;

        int readIndex = (activeQuery + queries.size - 1) % queries.size;
        int q = queries.get(readIndex);

        // available?
        tmp.clear();
        Gdx.gl30.glGetQueryObjectuiv(q, GL_QUERY_RESULT_AVAILABLE, tmp);
        tmp.rewind();
        int available = tmp.get(0);
        if (available == 0) return;

        // result (nanoseconds). NOTE: this is returned as uint in GL; we treat it as signed int -> long.
        tmp.clear();
        Gdx.gl30.glGetQueryObjectuiv(q, GL_QUERY_RESULT, tmp);
        tmp.rewind();
        long ns = tmp.get(0) & 0xFFFF_FFFFL;

        lastGpuMs = ns / 1_000_000f;
    }

    public void dispose() {
        if (!supported || queries.size == 0) return;

        IntBuffer ids = BufferUtils.newIntBuffer(queries.size);
        for (int i = 0; i < queries.size; i++) ids.put(queries.get(i));
        ids.flip();

        Gdx.gl30.glDeleteQueries(queries.size, ids);
        queries.clear();
    }
}
