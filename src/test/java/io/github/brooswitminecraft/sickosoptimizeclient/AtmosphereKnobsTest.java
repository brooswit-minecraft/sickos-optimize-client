package io.github.brooswitminecraft.sickosoptimizeclient;

import org.junit.jupiter.api.Test;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class AtmosphereKnobsTest {
    static final class Fake implements AtmosphereKnobs.Port {
        double manual=2.0,effective=manual;long token,sequence;boolean fail;
        public long acquire(){if(token!=0)return 0;token=++sequence;return token;}
        public double value(long t){return t!=0&&t==token?effective:Double.NaN;}
        public boolean set(long t,double v){if(t!=token||t==0)return false;effective=v;if(fail)throw new IllegalStateException();return true;}
        public void release(long t){if(t!=0&&t==token){token=0;effective=manual;}}
        void manual(double v){manual=effective=v;token=0;}
    }
    @Test void reversibleTrialAndCap() {
        var p=new Fake();var k=AtmosphereKnobs.acquire(p,2.0).getFirst();
        assertFalse(k.persisted());assertEquals("2.0",k.get());
        assertNull(k.next("2.0",TrialPolicy.Direction.UP));
        assertEquals("1.5",k.next("2.0",TrialPolicy.Direction.DOWN));
        assertTrue(k.set("1.5"));assertEquals(1.5,p.effective);
        assertTrue(k.restore("2.0"));assertEquals(2.0,p.effective);
        assertTrue(k.set("1.0"));assertTrue(k.available());
        k.release();assertEquals(2.0,p.effective);assertFalse(k.available());
    }
    @Test void manualEditRevokesTokenAndCannotBeOverwritten() {
        var p=new Fake();var k=AtmosphereKnobs.acquire(p,4.0).getFirst();
        assertTrue(k.set("0.75"));p.manual(3.25);
        assertTrue(k.manuallyChanged());assertFalse(k.restore("2.0"));
        k.release();assertEquals(3.25,p.effective);
    }
    @Test void nonDefaultManualValueRestoresAndFailedWriteNeverStrandsOverride(){
        var p=new Fake();p.manual(2.25);var k=AtmosphereKnobs.acquire(p,2.0).getFirst();
        assertNull(k.next("2.25",TrialPolicy.Direction.UP));
        assertEquals("2.0",k.next("2.25",TrialPolicy.Direction.DOWN));
        assertTrue(k.set("1.0"));assertTrue(k.restore("2.25"));
        assertFalse(k.set("NaN"));assertFalse(k.set("0.0"));assertFalse(k.set("4.01"));
        p.fail=true;assertFalse(k.set("1.0"));
        assertEquals(2.25,p.effective);assertFalse(k.available());assertEquals(0,p.token);
    }
    @Test void missingOrBusyPortAndLargeDownwardTrial(){
        var p=new Fake();
        assertTrue(AtmosphereKnobs.acquire(p,Double.NaN).isEmpty());
        var k=AtmosphereKnobs.acquire(p,4.0).getFirst();
        assertTrue(AtmosphereKnobs.acquire(p,4.0).isEmpty());
        assertEquals("1.25",TrialPolicy.candidate(k,"2.0",TrialPolicy.Direction.DOWN,
            new TrialPolicy.Sample(11,100,100),20,Set.of()));
        assertEquals("1.5",TrialPolicy.candidate(k,"2.0",TrialPolicy.Direction.DOWN,
            new TrialPolicy.Sample(11,100,100),20,Set.of("atmosphere_distance:2.0->1.25")));
    }
}
