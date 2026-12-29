package io.github.brooswitminecraft.sickosoptimizeclient;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import java.util.Set;

/** Session-local ordering hints, earned only by comparable A/B/A measurements.
 * They never accept a setting, skip an eligible trial, or cross a world change. */
final class TrialEvidence {
    private static final int LIMIT = 128;
    private record Key(String knob, TrialPolicy.Direction direction, String before, String after, int target) {}
    private record Result(TrialPolicy.Sample baseline, boolean confirmed) {}
    private final Map<Key, Result> results = new LinkedHashMap<>();

    void record(Knob knob, TrialPolicy.Direction direction, String before, String after,
                int target, TrialPolicy.Sample baseline, TrialPolicy.Sample candidate, TrialPolicy.Sample control) {
        if (!TrialPolicy.comparable(baseline, control) || !candidate.valid() ||
                direction == TrialPolicy.Direction.HOLD) return;
        var key = new Key(knob.id(), direction, before, after, target);
        results.remove(key);
        results.put(key, new Result(baseline, TrialPolicy.confirm(direction, baseline, candidate, control, target)));
        if (results.size() > LIMIT) results.remove(results.keySet().iterator().next());
    }

    int priority(Knob knob, TrialPolicy.Direction direction, String before, String after,
                 int target, TrialPolicy.Sample current) {
        var result = results.get(new Key(knob.id(), direction, before, after, target));
        if (result == null || !TrialPolicy.comparable(result.baseline(), current)) return 0;
        return result.confirmed() ? 1 : -1;
    }

    record Choice(Knob knob, String before, String after, int index, int priority) {}

    Choice choose(List<Knob> knobs, int cursor, Set<String> skipped, Set<String> rejected,
                  TrialPolicy.Direction direction, TrialPolicy.Sample sample, int target) {
        return choose(knobs,cursor,skipped,rejected,direction,sample,target,Set.of());
    }

    Choice choose(List<Knob> knobs, int cursor, Set<String> skipped, Set<String> rejected,
                  TrialPolicy.Direction direction, TrialPolicy.Sample sample, int target, Set<String> invalidWindow) {
        Choice choice = null;
        for (int i = 0; i < knobs.size(); i++) {
            int index = Math.floorMod(cursor + i, knobs.size());
            Knob knob = knobs.get(index);
            if (skipped.contains(knob.id()) || invalidWindow.contains(knob.id()) || !knob.available()) continue;
            String before = knob.get();
            String after = TrialPolicy.candidate(knob, before, direction, sample, target, rejected);
            if (after == null) continue;
            int priority = priority(knob, direction, before, after, target, sample);
            if (choice == null || priority > choice.priority()) choice = new Choice(knob, before, after, index, priority);
        }
        return choice;
    }

    void clear() { results.clear(); }
}
