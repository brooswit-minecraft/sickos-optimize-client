package io.github.brooswitminecraft.sickosoptimizeclient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;
class TrialPolicyTest {
    static TrialPolicy.Sample s(double fps,double p95){return new TrialPolicy.Sample(fps,p95,180);}
    @Test void targetsAndNoise(){assertEquals(TrialPolicy.Direction.DOWN,TrialPolicy.direction(s(12,110),20));assertEquals(TrialPolicy.Direction.UP,TrialPolicy.direction(s(30,42),20));assertEquals(TrialPolicy.Direction.HOLD,TrialPolicy.direction(s(20,65),20));assertEquals(TrialPolicy.Direction.HOLD,TrialPolicy.direction(new TrialPolicy.Sample(100,1,1),20));}
    @Test void improveEvenIfStillSlow(){assertTrue(TrialPolicy.accept(TrialPolicy.Direction.DOWN,s(9,220),s(12,160),20));assertFalse(TrialPolicy.accept(TrialPolicy.Direction.DOWN,s(9,220),s(9.1,215),20));assertFalse(TrialPolicy.accept(TrialPolicy.Direction.DOWN,s(9,220),s(12,400),20));}
    @Test void increaseOnlyWhileTargetHolds(){assertTrue(TrialPolicy.accept(TrialPolicy.Direction.UP,s(34,45),s(24,54),20));assertFalse(TrialPolicy.accept(TrialPolicy.Direction.UP,s(34,45),s(19,54),20));assertFalse(TrialPolicy.accept(TrialPolicy.Direction.UP,s(34,45),s(25,150),20));}
    @Test void matchedControlRejectsSceneDrift(){assertTrue(TrialPolicy.confirm(TrialPolicy.Direction.DOWN,s(9,220),s(12,160),s(9.2,210),20));assertFalse(TrialPolicy.confirm(TrialPolicy.Direction.DOWN,s(6.24,457.61),s(9.82,311.76),s(10,300),20));}
    @Test void atomicPending(@TempDir Path tmp)throws Exception{var j=new TrialJournal(tmp.resolve("pending"));assertNull(j.read());var p=new TrialJournal.Pending("render_distance","8","10");j.write(p);assertEquals(p,j.read());j.clear();assertNull(j.read());}
}
