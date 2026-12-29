package io.github.brooswitminecraft.sickosoptimizeclient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;
class TrialPolicyTest {
    static TrialPolicy.Sample s(double fps,double p95){return new TrialPolicy.Sample(fps,p95,180);}
    @Test void targetsAndNoise(){assertEquals(TrialPolicy.Direction.DOWN,TrialPolicy.direction(s(12,110),20));assertEquals(TrialPolicy.Direction.UP,TrialPolicy.direction(s(30,42),20));assertEquals(TrialPolicy.Direction.HOLD,TrialPolicy.direction(s(20,65),20));assertEquals(TrialPolicy.Direction.HOLD,TrialPolicy.direction(new TrialPolicy.Sample(100,1,1),20));}
    @Test void improveEvenIfStillSlow(){assertTrue(TrialPolicy.accept(TrialPolicy.Direction.DOWN,s(9,220),s(12,160),20));assertFalse(TrialPolicy.accept(TrialPolicy.Direction.DOWN,s(9,220),s(9.1,215),20));assertFalse(TrialPolicy.accept(TrialPolicy.Direction.DOWN,s(9,220),s(12,400),20));}
    @Test void increaseOnlyWhileTargetHolds(){assertTrue(TrialPolicy.accept(TrialPolicy.Direction.UP,s(34,45),s(24,54),20));assertFalse(TrialPolicy.accept(TrialPolicy.Direction.UP,s(34,45),s(19,54),20));assertFalse(TrialPolicy.accept(TrialPolicy.Direction.UP,s(34,45),s(25,150),20));}
    @Test void matchedControlRejectsSceneDrift(){assertTrue(TrialPolicy.confirm(TrialPolicy.Direction.DOWN,s(9,220),s(12,160),s(9.2,210),20));assertFalse(TrialPolicy.confirm(TrialPolicy.Direction.DOWN,s(6.24,457.61),s(9.82,311.76),s(10,300),20));}
    private static Knob renderDistance() {
        return new Knob(){
            public String id(){return "render_distance";}
            public String get(){return "12";}
            public boolean set(String v){throw new AssertionError("selection must not mutate settings");}
            public String next(String v,TrialPolicy.Direction d){
                int old=Integer.parseInt(v);int n=Math.max(2,Math.min(24,old+(d==TrialPolicy.Direction.UP?2:-2)));
                return old==n?null:Integer.toString(n);
            }
        };
    }
    @Test void severeDeficitTestsTwoRungsThenNarrowFallback(){
        Knob k=renderDistance();var rejected=new HashSet<String>();var d=TrialPolicy.Direction.DOWN;
        assertEquals("8",TrialPolicy.candidate(k,"12",d,s(7,160),20,rejected));
        rejected.add(TrialPolicy.trialKey(k,"12","8"));
        assertEquals("10",TrialPolicy.candidate(k,"12",d,s(7,160),20,rejected));
        rejected.add(TrialPolicy.trialKey(k,"12","10"));
        assertNull(TrialPolicy.candidate(k,"12",d,s(7,160),20,rejected));
        assertEquals("6",TrialPolicy.candidate(k,"10",d,s(7,160),20,rejected));
        assertEquals("12",k.get());
    }
    @Test void normalAndHigherQualityStayOneRung(){
        Knob k=renderDistance();assertEquals("10",TrialPolicy.candidate(k,"12",TrialPolicy.Direction.DOWN,s(17,70),20,Set.of()));
        assertEquals("14",TrialPolicy.candidate(k,"12",TrialPolicy.Direction.UP,s(60,20),20,Set.of()));
        assertNull(TrialPolicy.candidate(k,"12",TrialPolicy.Direction.HOLD,s(20,50),20,Set.of()));
        assertNull(TrialPolicy.candidate(k,"12",TrialPolicy.Direction.DOWN,new TrialPolicy.Sample(2,500,1),20,Set.of()));
        assertEquals("2",TrialPolicy.candidate(k,"4",TrialPolicy.Direction.DOWN,s(7,160),20,Set.of()));
        assertNull(TrialPolicy.candidate(k,"2",TrialPolicy.Direction.DOWN,s(7,160),20,Set.of()));
    }
    @Test void binaryKnobNeverInventsAnotherRung(){
        Knob k=new Knob(){public String id(){return "shadows";}public String get(){return "true";}
            public boolean set(String v){throw new AssertionError("selection must not mutate settings");}
            public String next(String v,TrialPolicy.Direction d){return v.equals("true")&&d==TrialPolicy.Direction.DOWN?"false":null;}};
        assertEquals("false",TrialPolicy.candidate(k,"true",TrialPolicy.Direction.DOWN,s(7,160),20,Set.of()));
        assertNull(TrialPolicy.candidate(k,"true",TrialPolicy.Direction.DOWN,s(7,160),20,Set.of(TrialPolicy.trialKey(k,"true","false"))));
    }
    @Test void completeSampleDiagnosticsAreLocalAndPrecise(){
        assertEquals("7.25 fps, p95 180.5 ms, n=180",s(7.25,180.5).summary());
    }
    @Test void atomicPending(@TempDir Path tmp)throws Exception{var j=new TrialJournal(tmp.resolve("pending"));assertNull(j.read());var p=new TrialJournal.Pending("render_distance","8","10");j.write(p);assertEquals(p,j.read());j.clear();assertNull(j.read());}
}
