package io.github.brooswitminecraft.sickosoptimizeclient;

/** One conservative transition, then ordinary measured recovery. Never a moving experiment. */
final class FastTravelGuard {
    private boolean latched;

    void reset() { latched = false; }

    boolean enter(MotionTracker.State state) {
        if (state == MotionTracker.State.STILL) {
            reset();
            return false;
        }
        if (state != MotionTracker.State.TRANSIT && state != MotionTracker.State.HIGH_SPEED) return false;
        if (latched) return false;
        latched = true;
        return true;
    }

    /** Only decrease a valid visual distance; never raise it or disable rendering. */
    static String cap(String current, double ceiling) {
        if (!Double.isFinite(ceiling) || ceiling < 0.25 || ceiling > 4.0) return null;
        try {
            double v = Double.parseDouble(current);
            if (!Double.isFinite(v) || v < 0.25 || v > 4.0 || v <= ceiling) return null;
            return Double.toString(ceiling);
        } catch (NumberFormatException | NullPointerException invalid) { return null; }
    }
}
