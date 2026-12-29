package io.github.brooswitminecraft.sickosoptimizeclient;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** A missing or pending-work sample invalidates the entire window for that knob only. */
final class WindowEligibility {
    private final Set<String> invalid = new HashSet<>();
    void frame(List<Knob> knobs) {
        for (Knob knob : knobs) if (!knob.sampleReady()) invalid.add(knob.id());
    }
    Set<String> snapshot() { return Set.copyOf(invalid); }
    void reset() { invalid.clear(); }
}
