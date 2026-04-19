package space.girlboss.tcmg.core.debug;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.Arrays;

public final class ThreadCpuSampler {

    private final ThreadMXBean bean = ManagementFactory.getThreadMXBean();

    // sampled once per interval
    private long lastSampleNs = 0;
    private long[] lastIds = new long[0];
    private long[] lastCpuNs = new long[0];

    // results
    public int liveThreads = 0;
    public int daemonThreads = 0;
    public String[] topLines = new String[0];

    // config
    private final int topN;
    private final long sampleIntervalNs;

    public ThreadCpuSampler(int topN, float sampleIntervalSec) {
        this.topN = Math.max(1, topN);
        this.sampleIntervalNs = (long)(Math.max(0.05f, sampleIntervalSec) * 1_000_000_000L);

        // enable cpu time if supported
        if (bean.isThreadCpuTimeSupported() && !bean.isThreadCpuTimeEnabled()) {
            try { bean.setThreadCpuTimeEnabled(true); } catch (Throwable ignored) {}
        }
    }

    public void update(long nowNs) {
        if (nowNs - lastSampleNs < sampleIntervalNs) return;
        lastSampleNs = nowNs;

        long[] ids = bean.getAllThreadIds();
        liveThreads = ids.length;

        // daemon count (ThreadMXBean doesn't give directly; use Thread.getAllStackTraces)
        // but that's heavier; we’ll skip daemon count unless you really want it
        daemonThreads = -1;

        if (!bean.isThreadCpuTimeSupported() || !bean.isThreadCpuTimeEnabled()) {
            topLines = new String[] { "Thread CPU time: unsupported/disabled" };
            return;
        }

        // map current ids -> cpu
        long[] cpu = new long[ids.length];
        for (int i = 0; i < ids.length; i++) {
            long t = bean.getThreadCpuTime(ids[i]); // ns, or -1 if dead
            cpu[i] = Math.max(0L, t);
        }

        // compute deltas vs last sample
        long dtNs = sampleIntervalNs;
        long[] delta = new long[ids.length];

        for (int i = 0; i < ids.length; i++) {
            long id = ids[i];
            long prev = findPrevCpu(id);
            delta[i] = cpu[i] - prev;
            if (delta[i] < 0) delta[i] = 0;
        }

        // sort indices by delta desc
        Integer[] order = new Integer[ids.length];
        for (int i = 0; i < ids.length; i++) order[i] = i;

        Arrays.sort(order, (a, b) -> Long.compare(delta[b], delta[a]));

        int n = Math.min(topN, order.length);
        String[] lines = new String[n];

        for (int k = 0; k < n; k++) {
            int i = order[k];
            long id = ids[i];
            long d = delta[i];
            float ms = d / 1_000_000f;

            // estimate "one core usage" over interval (can exceed 100% across multiple threads)
            float pct = (dtNs > 0) ? (100f * (float)d / (float)dtNs) : 0f;

            String name = threadName(id);
            lines[k] = String.format(java.util.Locale.ROOT,
                "%s | +%.2fms | %.0f%%",
                name, ms, pct
            );
        }

        topLines = lines;

        // store last
        lastIds = ids;
        lastCpuNs = cpu;
    }

    private long findPrevCpu(long id) {
        for (int i = 0; i < lastIds.length; i++) {
            if (lastIds[i] == id) return lastCpuNs[i];
        }
        return 0L;
    }

    private String threadName(long id) {
        var info = bean.getThreadInfo(id);
        if (info == null) return "tid=" + id;
        String n = info.getThreadName();
        return (n == null || n.isBlank()) ? ("tid=" + id) : n;
    }
}
