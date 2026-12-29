package io.github.brooswitminecraft.sickosoptimizeclient;

import java.util.Locale;
import java.util.Set;

/** Pure, conservative decisions; no external telemetry and no game API. */
final class TrialPolicy {
    enum Direction { DOWN, HOLD, UP }
    record Sample(double fps, double p95Millis, int frames) {
        boolean valid() { return frames >= 20 && Double.isFinite(fps) && fps > 0 && Double.isFinite(p95Millis) && p95Millis > 0; }
        String summary() { return String.format(Locale.ROOT,"%.2f fps, p95 %.1f ms, n=%d",fps,p95Millis,frames); }
    }
    static Direction direction(Sample s, int target) {
        if (!s.valid()) return Direction.HOLD;
        double budget = 1000.0 / target;
        if (s.fps < target - 0.5 || s.p95Millis > budget * 1.8) return Direction.DOWN;
        if (s.fps >= target * 1.12 && s.p95Millis <= budget * 1.3) return Direction.UP;
        return Direction.HOLD;
    }
    /** Far below target, probe two lower rungs in one reversible setting trial.
     * Upscales stay single-step. A rejected larger candidate falls back to one rung. */
    static String candidate(Knob knob,String before,Direction direction,Sample baseline,int target,Set<String> rejected) {
        if(!baseline.valid() || direction==Direction.HOLD)return null;
        String narrow=knob.next(before,direction);
        if(narrow==null || narrow.equals(before))return null;
        if(direction==Direction.DOWN && baseline.fps<target*.65){
            String broad=knob.next(narrow,direction);
            if(broad!=null&&!broad.equals(narrow)&&!broad.equals(before)&&!rejected.contains(trialKey(knob,before,broad)))return broad;
        }
        return rejected.contains(trialKey(knob,before,narrow))?null:narrow;
    }
    static String trialKey(Knob knob,String before,String after){return knob.id()+":"+before+"->"+after;}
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
