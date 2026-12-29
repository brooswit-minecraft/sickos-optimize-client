package io.github.brooswitminecraft.sickosoptimizeclient;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static io.github.brooswitminecraft.sickosoptimizeclient.MotionTracker.State.*;

class FastTravelGuardTest {
    @Test void oneReductionUntilSustainedStillnessEvenAcrossStateFlapping() {
        var g = new FastTravelGuard();
        assertFalse(g.enter(WARMING)); assertFalse(g.enter(GROUND_SPEED)); assertFalse(g.enter(FLIGHT_SPEED));
        assertTrue(g.enter(HIGH_SPEED)); assertFalse(g.enter(TRANSIT)); assertFalse(g.enter(WARMING));
        assertFalse(g.enter(HIGH_SPEED)); assertFalse(g.enter(GROUND_SPEED)); assertFalse(g.enter(STILL));
        assertTrue(g.enter(TRANSIT)); assertFalse(g.enter(TRANSIT));
        g.reset(); assertTrue(g.enter(TRANSIT));
    }
    @Test void onlyLowerValidQualityNeverOverrideLowerManualValue() {
        assertEquals("1.0", FastTravelGuard.cap("2.0",1.0));
        assertNull(FastTravelGuard.cap("1.0",1.0)); assertNull(FastTravelGuard.cap("0.5",1.0));
        assertNull(FastTravelGuard.cap("3.0",4.0)); assertNull(FastTravelGuard.cap("NaN",1.0));
        assertNull(FastTravelGuard.cap(null,1.0)); assertNull(FastTravelGuard.cap("2.0",0.1));
        assertNull(FastTravelGuard.cap("2.0",Double.POSITIVE_INFINITY));
    }
    @Test void temporaryGuardLeaseReleasesToManualConfigAndManualEditsWin() {
        var port=new AtmosphereKnobsTest.Fake();
        var k=AtmosphereKnobs.acquire(port,4.0).getFirst();var g=new FastTravelGuard();
        assertTrue(g.enter(TRANSIT)); assertTrue(k.set(FastTravelGuard.cap(k.get(),1.0)));
        assertEquals(1.0,port.effective);assertEquals(2.0,port.manual);assertFalse(k.persisted());
        assertFalse(g.enter(STILL));assertEquals(1.0,port.effective); // recovery needs a measured trial
        k.release();assertEquals(2.0,port.effective);
        var next=AtmosphereKnobs.acquire(port,4.0).getFirst();assertTrue(g.enter(HIGH_SPEED));
        assertTrue(next.set(FastTravelGuard.cap(next.get(),1.0)));port.manual(3.0);
        assertFalse(next.available());next.release();assertEquals(3.0,port.effective);
    }
}
