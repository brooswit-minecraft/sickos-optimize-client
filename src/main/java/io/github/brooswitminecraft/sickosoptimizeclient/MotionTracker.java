package io.github.brooswitminecraft.sickosoptimizeclient;

/** Local-only workload classifier. Never records positions outside this in-memory tracker.
 * Speed levels describe rendering workload, not the player's game mode or input devices. */
final class MotionTracker {
    enum State { WARMING, STILL, GROUND_SPEED, FLIGHT_SPEED, HIGH_SPEED, TRANSIT }
    static final long BUCKET_NS = 250_000_000L;
    static final long GAP_NS = 1_500_000_000L;
    static final long COLD_NS = 8_000_000_000L;
    static final double STILL_SPEED = 0.25, GROUND_SPEED = 7.0, FLIGHT_SPEED = 22.0, HIGH_SPEED = 60.0;
    private static final double DISCONTINUITY = 32.0, STILL_STEP = 0.06;
    private boolean positioned, cold;
    private double x, y, z, distance;
    private long previous, bucketStart, candidateSince, coldSince;
    private State candidate = State.WARMING;

    void reset() {
        positioned = false;
        distance = 0;
        candidate = State.WARMING;
        cold = false;
    }

    State observe(long now, double nx, double ny, double nz, int sustainedSeconds) {
        if (!Double.isFinite(nx) || !Double.isFinite(ny) || !Double.isFinite(nz)) {
            reset();
            return State.WARMING;
        }
        if (!positioned) {
            begin(now, nx, ny, nz);
            return State.WARMING;
        }
        long elapsed = now - previous;
        double step = Math.hypot(Math.hypot(nx-x, ny-y), nz-z);
        if (elapsed <= 0 || elapsed > GAP_NS || step >= DISCONTINUITY || !Double.isFinite(step)) {
            begin(now, nx, ny, nz);
            cold = true;
            coldSince = now;
            return State.TRANSIT;
        }
        previous = now;
        x = nx; y = ny; z = nz;
        distance += step;

        // A stationary experiment must yield as soon as real movement starts;
        // don't wait for the next full speed bucket or the sustained-state timer.
        if (candidate == State.STILL && step > STILL_STEP) {
            candidate = State.WARMING;
            candidateSince = now;
        }
        if (now - bucketStart >= BUCKET_NS) {
            double speed = distance * 1e9 / (now - bucketStart);
            distance = 0;
            bucketStart = now;
            State observed = classify(speed);
            if (observed == State.TRANSIT) {
                cold = true;
                coldSince = now;
                candidate = State.WARMING;
                candidateSince = now;
            } else if (observed != candidate) {
                candidate = observed;
                candidateSince = now;
            }
        }
        if (cold && now - coldSince < COLD_NS) return State.TRANSIT;
        cold = false;
        if (candidate == State.WARMING || now - candidateSince < sustainedSeconds * 1_000_000_000L) {
            return State.WARMING;
        }
        return candidate;
    }

    private void begin(long now, double nx, double ny, double nz) {
        positioned = true;
        x=nx; y=ny; z=nz;
        previous=bucketStart=candidateSince=now;
        distance=0;
        candidate=State.WARMING;
    }

    private static State classify(double speed) {
        if (speed <= STILL_SPEED) return State.STILL;
        if (speed <= GROUND_SPEED) return State.GROUND_SPEED;
        if (speed <= FLIGHT_SPEED) return State.FLIGHT_SPEED;
        if (speed <= HIGH_SPEED) return State.HIGH_SPEED;
        return State.TRANSIT;
    }
}
