package io.github.brooswitminecraft.sickosoptimizeclient;

import java.util.*;

/** Paused session leases are not trial candidates. Keep only last accepted values we still own. */
final class FrozenOptional {
    private final Map<String,Knob> frozen=new LinkedHashMap<>();

    void freeze(Knob knob){
        if(knob.freezeAccepted()) {
            Knob previous=frozen.put(knob.id(),knob);
            if(previous!=null&&previous!=knob)previous.release();
        } else knob.release();
    }
    void validate(){
        var iterator=frozen.values().iterator();
        while(iterator.hasNext()){
            Knob knob=iterator.next();
            if(knob.manuallyChanged()){knob.release();iterator.remove();}
        }
    }
    List<Knob> resume(String id,double max){
        validate();
        Knob knob=frozen.remove(id);
        if(knob==null)return List.of();
        knob.updateLimit(max);
        return List.of(knob);
    }
    void releaseAll(){for(Knob knob:frozen.values())knob.release();frozen.clear();}
}
