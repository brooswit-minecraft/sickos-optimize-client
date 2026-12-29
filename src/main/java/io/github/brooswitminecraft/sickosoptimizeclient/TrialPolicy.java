package io.github.brooswitminecraft.sickosoptimizeclient;

/** Pure, conservative decisions; no external telemetry and no game API. */
final class TrialPolicy {
    enum Direction { DOWN, HOLD, UP }
    record Sample(double fps, double p95Millis, int frames) {
        boolean valid() { return frames >= 20 && Double.isFinite(fps) && fps > 0 && Double.isFinite(p95Millis) && p95Millis > 0; }
    }
    static Direction direction(Sample s, int target) {
        if (!s.valid()) return Direction.HOLD;
        double budget = 1000.0 / target;
        if (s.fps < target - 0.5 || s.p95Millis > budget * 1.8) return Direction.DOWN;
        if (s.fps >= target * 1.12 && s.p95Millis <= budget * 1.3) return Direction.UP;
        return Direction.HOLD;
    }
    static boolean comparable(Sample a, Sample b) {
        return a.valid() && b.valid() && Math.abs(b.fps-a.fps)/a.fps <= .12
                && Math.abs(b.p95Millis-a.p95Millis)/a.p95Millis <= .25;
    }
    static boolean confirm(Direction d, Sample before, Sample candidate, Sample control, int target) {
        return comparable(before,control) && accept(d,before,candidate,target) && accept(d,control,candidate,target);
    }
    static boolean accept(Direction d, Sample before, Sample after, int target) {
        if (!before.valid() || !after.valid()) return false;
        double budget = 1000.0 / target;
        if (d == Direction.UP) return after.fps >= target && after.p95Millis <= budget * 1.5
                && after.p95Millis <= Math.max(before.p95Millis * 1.35, budget);
        if (d == Direction.DOWN) {
            // A useful reduction can move an underpowered machine towards the target without reaching it in one step.
            boolean gain = after.fps >= before.fps * 1.05 || after.p95Millis <= before.p95Millis * .88;
            return gain && after.fps >= before.fps * .96 && after.p95Millis <= before.p95Millis * 1.15;
        }
        return false;
    }
}
