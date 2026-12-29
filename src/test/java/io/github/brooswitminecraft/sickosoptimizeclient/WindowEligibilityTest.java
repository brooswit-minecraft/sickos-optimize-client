package io.github.brooswitminecraft.sickosoptimizeclient;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class WindowEligibilityTest {
    private static final class Candidate implements Knob {
        final String id; boolean ready=true;
        Candidate(String id){this.id=id;}
        public String id(){return id;}
        public String get(){return "2";}
        public String next(String v,TrialPolicy.Direction direction){return v.equals("2") && direction==TrialPolicy.Direction.DOWN?"1":null;}
        public boolean set(String v){throw new AssertionError("selection must not mutate");}
        public boolean sampleReady(){return ready;}
    }
    @Test void onePendingFrameInvalidatesOnlyThatKnobUntilWindowResets(){
        var work=new Candidate("lighting");var ordinary=new Candidate("terrain");var knobs=List.<Knob>of(work,ordinary);var window=new WindowEligibility();
        window.frame(knobs);assertTrue(window.snapshot().isEmpty());
        work.ready=false;window.frame(knobs);work.ready=true;window.frame(knobs);
        var invalid=window.snapshot();assertEquals(Set.of("lighting"),invalid);
        window.reset();assertTrue(window.snapshot().isEmpty());assertEquals(Set.of("lighting"),invalid);
        var e=new TrialEvidence();var sample=new TrialPolicy.Sample(14,80,180);
        assertEquals("terrain",e.choose(knobs,0,Set.of(),Set.of(),TrialPolicy.Direction.DOWN,sample,20,invalid).knob().id());
        assertEquals("lighting",e.choose(knobs,0,Set.of(),Set.of(),TrialPolicy.Direction.DOWN,sample,20,window.snapshot()).knob().id());
    }
}
