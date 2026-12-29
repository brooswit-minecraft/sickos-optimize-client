package io.github.brooswitminecraft.sickosoptimizeclient;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class TrialEvidenceTest {
    private static final TrialPolicy.Direction DOWN=TrialPolicy.Direction.DOWN, UP=TrialPolicy.Direction.UP;
    private static TrialPolicy.Sample s(double fps,double p95){return new TrialPolicy.Sample(fps,p95,180);}
    private static Knob k(String id){return new Knob(){
        public String id(){return id;}
        public String get(){throw new AssertionError("evidence does not query settings");}
        public String next(String v,TrialPolicy.Direction d){throw new AssertionError("evidence does not select values");}
        public boolean set(String v){throw new AssertionError("evidence cannot mutate settings");}
    };}
    @Test void matchedEvidencePrioritizesGainAndDefersFailure(){
        var e=new TrialEvidence();var fog=k("fog");var dh=k("dh");
        e.record(fog,DOWN,"2","1.5",20,s(14,80),s(17,64),s(14.1,81));
        e.record(dh,DOWN,"256","224",20,s(14,80),s(14.1,79),s(14.2,81));
        assertEquals(1,e.priority(fog,DOWN,"2","1.5",20,s(14,81)));
        assertEquals(-1,e.priority(dh,DOWN,"256","224",20,s(14,81)));
        assertEquals(0,e.priority(k("unknown"),DOWN,"2","1.5",20,s(14,81)));
    }
    @Test void onlyComparableControlsAndSameExactTransitionCount(){
        var e=new TrialEvidence();var fog=k("fog");
        e.record(fog,DOWN,"2","1.5",20,s(14,80),s(17,64),s(25,42));
        assertEquals(0,e.priority(fog,DOWN,"2","1.5",20,s(14,81)));
        e.record(fog,DOWN,"2","1.5",20,s(14,80),s(17,64),s(14.1,81));
        assertEquals(0,e.priority(fog,DOWN,"2","1",20,s(14,81)));
        assertEquals(0,e.priority(fog,DOWN,"2","1.5",30,s(14,81)));
        assertEquals(0,e.priority(fog,UP,"2","1.5",20,s(14,81)));
        assertEquals(0,e.priority(fog,DOWN,"2","1.5",20,s(25,42)));
        e.clear();assertEquals(0,e.priority(fog,DOWN,"2","1.5",20,s(14,81)));
    }
    @Test void latestComparableEvidenceWinsAndHistoryIsBounded(){
        var e=new TrialEvidence();var fog=k("fog");
        e.record(fog,DOWN,"2","1.5",20,s(14,80),s(17,64),s(14.1,81));
        e.record(fog,DOWN,"2","1.5",20,s(14,80),s(14,79),s(14.1,81));
        assertEquals(-1,e.priority(fog,DOWN,"2","1.5",20,s(14,81)));
        for(int i=0;i<128;i++)e.record(k("test"+i),DOWN,"2","1",20,s(14,80),s(17,64),s(14.1,81));
        assertEquals(0,e.priority(fog,DOWN,"2","1.5",20,s(14,81)));
        assertEquals(1,e.priority(k("test127"),DOWN,"2","1",20,s(14,81)));
    }
    private static Knob candidate(String id, boolean available) { return new Knob() {
        public String id(){return id;}
        public String get(){return "2";}
        public String next(String v,TrialPolicy.Direction d){return v.equals("2") && d==DOWN ? "1" : null;}
        public boolean available(){return available;}
        public boolean set(String v){throw new AssertionError("ordering may not apply a setting");}
    }; }
    @Test void selectionPrefersEvidenceButStillTriesUnknownAndDeferredCandidates(){
        var e=new TrialEvidence();var fog=candidate("fog",true);var dh=candidate("dh",true);var other=candidate("other",true);
        var list=List.of(dh,other,fog,candidate("unavailable",false));var current=s(14,81);
        e.record(fog,DOWN,"2","1",20,s(14,80),s(17,64),s(14.1,81));
        e.record(dh,DOWN,"2","1",20,s(14,80),s(14.1,79),s(14.2,81));
        assertEquals("fog",e.choose(list,0,Set.of(),Set.of(),DOWN,current,20).knob().id());
        assertEquals("other",e.choose(list,0,Set.of("fog"),Set.of(),DOWN,current,20).knob().id());
        assertEquals("dh",e.choose(list,0,Set.of("fog","other"),Set.of(),DOWN,current,20).knob().id());
        assertEquals("other",e.choose(list,0,Set.of(),Set.of("fog:2->1"),DOWN,current,20).knob().id());
        assertNull(e.choose(list,0,Set.of("fog","dh","other"),Set.of(),DOWN,current,20));
        e.clear();assertEquals("other",e.choose(list,1,Set.of(),Set.of(),DOWN,current,20).knob().id());
        assertEquals("dh",e.choose(list,3,Set.of(),Set.of(),DOWN,current,20).knob().id());
    }
}
