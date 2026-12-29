package io.github.brooswitminecraft.sickosoptimizeclient;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AtmosphereLightingKnobsTest {
    static final class Fake implements AtmosphereLightingKnobs.Port {
        int manual=4,effective=manual;long token,sequence;boolean fail,mismatch;int pending;boolean pendingFailed;
        public int pending(){if(pendingFailed)throw new IllegalStateException();return pending;}
        public long acquire(){if(token!=0)return 0;return token=++sequence;}
        public int value(long t){return t!=0&&t==token?effective:-1;}
        public boolean set(long t,int v){
            if(t==0||t!=token)return false;
            effective=mismatch?3:v;
            if(fail)throw new IllegalStateException();
            return true;
        }
        public void release(long t){if(t!=0&&t==token){token=0;effective=manual;}}
        void manual(int v){manual=effective=v;token=0;}
    }
    @Test void boundedRungsAndExactManualRestoration() {
        var p=new Fake();p.manual(5);var k=AtmosphereLightingKnobs.acquire(p,7).getFirst();
        assertEquals("5",k.get());assertFalse(k.persisted());assertEquals(12,k.settleSeconds());
        assertEquals("6",k.next("5",TrialPolicy.Direction.UP));assertEquals("4",k.next("5",TrialPolicy.Direction.DOWN));
        assertEquals("7",k.next("6",TrialPolicy.Direction.UP));assertNull(k.next("7",TrialPolicy.Direction.UP));
        assertEquals("24",k.next("32",TrialPolicy.Direction.DOWN));assertNull(k.next("1",TrialPolicy.Direction.DOWN));
        assertNull(k.next("4",TrialPolicy.Direction.HOLD));assertTrue(k.set("2"));assertTrue(k.restore("5"));
        assertFalse(k.set("0"));assertFalse(k.set("33"));assertFalse(k.set("1.5"));
        assertTrue(k.set("6"));k.release();assertEquals(5,p.effective);assertFalse(k.available());
    }
    @Test void pendingUnknownAndUnreachableAreNotValidSamples() {
        var p=new Fake();var k=AtmosphereLightingKnobs.acquire(p,16).getFirst();
        assertTrue(k.sampleReady());p.pending=1;assertFalse(k.sampleReady());
        p.pending=-1;assertFalse(k.sampleReady());p.pending=0;p.pendingFailed=true;assertFalse(k.sampleReady());
        p.pendingFailed=false;assertTrue(k.sampleReady());k.release();assertFalse(k.sampleReady());
    }
    @Test void busyMissingAndRevocationWin() {
        var p=new Fake();assertTrue(AtmosphereLightingKnobs.acquire(p,0).isEmpty());
        var k=AtmosphereLightingKnobs.acquire(p,16).getFirst();assertTrue(AtmosphereLightingKnobs.acquire(p,16).isEmpty());
        assertTrue(k.set("2"));p.manual(8);assertTrue(k.manuallyChanged());assertFalse(k.restore("4"));
        k.release();assertEquals(8,p.effective);
    }
    @Test void failedWriteOrUnexpectedReadbackNeverStrandsAnOverride() {
        var p=new Fake();var k=AtmosphereLightingKnobs.acquire(p,16).getFirst();
        p.fail=true;assertFalse(k.set("2"));assertEquals(4,p.effective);assertEquals(0,p.token);
        p.fail=false;p.mismatch=true;var next=AtmosphereLightingKnobs.acquire(p,16).getFirst();
        assertFalse(next.set("8"));assertEquals(4,p.effective);assertEquals(0,p.token);
    }
}
