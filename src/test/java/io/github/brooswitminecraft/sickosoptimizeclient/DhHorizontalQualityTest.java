package io.github.brooswitminecraft.sickosoptimizeclient;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DhHorizontalQualityTest {
    public enum Quality { LOWEST, LOW, MEDIUM, HIGH, EXTREME }
    public static final class Fake {
        Object manual, api;
        boolean allowed=true;
        int clears;
        Fake(Object manual){this.manual=manual;}
        public Object getValue(){return api==null?manual:api;}
        public Object getTrueValue(){return manual;}
        public Object getApiValue(){return api;}
        public boolean setValue(Object v,String name){if(!allowed)return false;api=v;return true;}
        public boolean clearValue(){api=null;clears++;return true;}
        public boolean getCanBeOverrodeByApi(){return allowed;}
    }
    private static Knob lease(Fake quality,Fake renderer)throws Exception{
        return new DhKnobs.Lease(DhKnobs.HORIZONTAL_ID,Fake.class,quality,0,renderer,DhKnobs.HORIZONTAL_RANKS);
    }
    @Test void acceptedSessionOverrideFreezesButIndependentOverridesWin()throws Exception{
        var q=new Fake(Quality.MEDIUM);var renderer=new Fake(true);var k=lease(q,renderer);var frozen=new FrozenOptional();
        assertTrue(k.set("HIGH"));assertTrue(k.commitAccepted());assertTrue(k.set("EXTREME"));
        renderer.manual=false;frozen.freeze(k);assertEquals(Quality.HIGH,q.getValue());
        assertSame(k,frozen.resume(k.id(),0).getFirst());frozen.freeze(k);q.api=Quality.LOW;
        frozen.validate();assertTrue(frozen.resume(k.id(),0).isEmpty());assertEquals(Quality.LOW,q.api);
    }
    @Test void oneStepOrderAndNoUnrecognizedEnum()throws Exception{
        assertEquals(java.util.List.of("LOWEST","LOW","MEDIUM","HIGH","EXTREME"),DhKnobs.HORIZONTAL_RANKS);
        var q=new Fake(Quality.MEDIUM);var k=lease(q,new Fake(true));
        assertTrue(k.available());assertFalse(k.persisted());assertEquals(30,k.settleSeconds());
        assertEquals("LOW",k.next("MEDIUM",TrialPolicy.Direction.DOWN));
        assertEquals("HIGH",k.next("MEDIUM",TrialPolicy.Direction.UP));
        assertNull(k.next("EXTREME",TrialPolicy.Direction.UP));
        assertNull(k.next("LOWEST",TrialPolicy.Direction.DOWN));
        assertNull(k.next("MEDIUM",TrialPolicy.Direction.HOLD));
        assertFalse(k.set("invented"));assertNull(q.api);
        assertTrue(k.set("LOW"));assertEquals(Quality.LOW,q.api);
        assertEquals(Quality.MEDIUM,q.manual);
        assertTrue(k.restore("MEDIUM"));assertNull(q.api);assertEquals(Quality.MEDIUM,q.getValue());
    }
    @Test void manualAndExternalOverridesWinImmediately()throws Exception{
        var q=new Fake(Quality.MEDIUM);var k=lease(q,new Fake(true));
        assertTrue(k.set("LOW"));q.manual=Quality.HIGH;
        assertTrue(k.manuallyChanged());assertEquals(Quality.HIGH,q.getValue());
        assertNull(q.api);assertFalse(k.available());assertEquals(1,q.clears);
        var fresh=lease(q,new Fake(true));assertTrue(fresh.set("MEDIUM"));
        q.api=Quality.EXTREME;assertTrue(fresh.manuallyChanged());fresh.release();
        assertEquals(Quality.EXTREME,q.api);assertEquals(1,q.clears);
    }
    @Test void doesNotSeizeExistingOverrideOrDisabledRenderer()throws Exception{
        var q=new Fake(Quality.MEDIUM);q.api=Quality.HIGH;
        var k=lease(q,new Fake(true));assertFalse(k.available());assertFalse(k.set("LOW"));k.release();assertEquals(Quality.HIGH,q.api);
        q.api=null;var renderer=new Fake(false);k=lease(q,renderer);assertFalse(k.available());assertNull(k.next("MEDIUM",TrialPolicy.Direction.DOWN));
        renderer.manual=true;q.allowed=false;assertFalse(k.available());
        q.allowed=true;assertTrue(k.available());assertTrue(k.set("LOW"));k.release();assertNull(q.api);
    }
}
