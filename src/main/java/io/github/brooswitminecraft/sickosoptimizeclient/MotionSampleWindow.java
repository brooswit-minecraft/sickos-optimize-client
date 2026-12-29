package io.github.brooswitminecraft.sickosoptimizeclient;

import java.util.Arrays;

/** Diagnostic frame windows for measured motion categories. Never changes quality or retains positions. */
final class MotionSampleWindow {
    private static final int CAPACITY = 8192;
    private static final long MAX_GAP_NS = 5_000_000_000L;
    private final double[] gaps = new double[CAPACITY];
    private MotionTracker.State state = MotionTracker.State.WARMING;
    private boolean started;
    private long start, previous;
    private int count;
    private double sum;

    void state(MotionTracker.State next) {
        if (next == state) return;
        state = next;
        clear();
    }

    MotionTracker.State state() { return state; }

    void clear() { started = false; count = 0; sum = 0; }

    TrialPolicy.Sample frame(long now, int windowSeconds) {
        if (state == MotionTracker.State.WARMING || state == MotionTracker.State.STILL) return null;
        if (!started) { begin(now); return null; }
        long elapsed = now - previous;
        if (elapsed <= 0 || elapsed > MAX_GAP_NS || count == gaps.length) {
            begin(now);
            return null;
        }
        previous = now;
        double ms = elapsed / 1_000_000.0;
        gaps[count++] = ms;
        sum += ms;
        // The cold transit interval is only eight seconds. Capture its own shorter window.
        int seconds = state == MotionTracker.State.TRANSIT ? Math.min(5, windowSeconds) : windowSeconds;
        if (now - start < seconds * 1_000_000_000L) return null;
        double[] sorted = Arrays.copyOf(gaps, count);
        Arrays.sort(sorted);
        TrialPolicy.Sample result = new TrialPolicy.Sample(count * 1000.0 / sum,
            sorted[Math.max(0, (int)Math.ceil(count * .95) - 1)], count);
        begin(now);
        return result.valid() ? result : null;
    }

    private void begin(long now) { clear(); started = true; start = previous = now; }
}
