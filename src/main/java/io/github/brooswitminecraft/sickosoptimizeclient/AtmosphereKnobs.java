package io.github.brooswitminecraft.sickosoptimizeclient;

import java.lang.reflect.Method;
import java.util.List;
import java.util.TreeSet;
import net.neoforged.fml.ModList;

/** Optional V1 client-only visual distance lease. No config-file mutation or hard dependency. */
final class AtmosphereKnobs {
    static final String ID="atmosphere_distance";
    private static final String API="io.github.brooswitminecraft.dynamicatmosphere.DynamicAtmosphereClientConfig";

    interface Port {
        long acquire();
        double value(long token);
        boolean set(long token,double value);
        void release(long token);
        default boolean supportsCommit(){return false;}
        default boolean commit(long token){return false;}
    }

    static List<Knob> discover(double max) {
        if(!ModList.get().isLoaded("dynamicatmosphere"))return List.of();
        try {
            Class<?> api=Class.forName(API);
            Method acquire=api.getMethod("acquireOptimizerDistanceV1");
            Method value=api.getMethod("optimizerDistanceValueV1",long.class);
            Method set=api.getMethod("setOptimizerDistanceV1",long.class,double.class);
            Method release=api.getMethod("releaseOptimizerDistanceV1",long.class);
            Method commit=OptionalCommit.find(api,"commitOptimizerDistanceV1",long.class);
            return acquire(new Port(){
                public long acquire(){return (long) invoke(acquire);}
                public double value(long token){return (double) invoke(value,token);}
                public boolean set(long token,double v){return (boolean) invoke(set,token,v);}
                public void release(long token){invoke(release,token);}
                public boolean supportsCommit(){return commit!=null;}
                public boolean commit(long token){return commit!=null&&(boolean)invoke(commit,token);}
            },max);
        } catch(ReflectiveOperationException | LinkageError | RuntimeException unavailable){return List.of();}
    }

    private static Object invoke(Method method,Object...args){
        try{return method.invoke(null,args);}
        catch(ReflectiveOperationException | RuntimeException e){throw new IllegalStateException("Atmosphere optimizer lease unavailable",e);}
    }

    static List<Knob> acquire(Port port,double max){
        if(!Double.isFinite(max)||max<0.25||max>4.0)return List.of();
        long token=0;
        try {
            token=port.acquire();
            if(token<=0)return List.of();
            if(!Double.isFinite(port.value(token))){port.release(token);return List.of();}
            return List.of(new Lease(port,token,max));
        } catch(RuntimeException | LinkageError unavailable){
            if(token>0)try{port.release(token);}catch(RuntimeException | LinkageError ignored){}
            return List.of();
        }
    }

    private static final class Lease implements Knob {
        private final Port port;
        private final long token;
        private final TreeSet<Double> choices=new TreeSet<>(List.of(0.25,0.5,0.75,1.0,1.25,1.5,2.0,2.5,3.0,3.5,4.0));
        private double max;
        private boolean lost;
        private String acceptedSessionValue;
        Lease(Port port,long token,double max){this.port=port;this.token=token;this.max=max;choices.add(max);}
        private double current(){
            if(lost)return Double.NaN;
            try {
                double value=port.value(token);
                if(!Double.isFinite(value)||value<0.25||value>4.0){release();return Double.NaN;}
                return value;
            } catch(RuntimeException | LinkageError unavailable){release();return Double.NaN;}
        }
        public String id(){return ID;}
        public boolean persisted(){return false;}
        public int settleSeconds(){return 6;}
        public boolean available(){return Double.isFinite(current());}
        public boolean manuallyChanged(){return !available();}
        public String get(){return Double.toString(current());}
        public String next(String value,TrialPolicy.Direction direction){
            if(!available()||direction==TrialPolicy.Direction.HOLD)return null;
            try{
                double v=Double.parseDouble(value);
                if(!Double.isFinite(v)||v<0.25||v>4.0)return null;
                Double target=direction==TrialPolicy.Direction.UP?choices.higher(v):choices.lower(v);
                if(target==null||(direction==TrialPolicy.Direction.UP&&target>max))return null;
                return Double.toString(target);
            }catch(NumberFormatException invalid){return null;}
        }
        // Restoration accepts arbitrary bounded pretrial values, not just the ordered rungs.
        public boolean set(String value){
            if(!available())return false;
            try {
                double v=Double.parseDouble(value);
                if(!Double.isFinite(v)||v<0.25||v>4.0)return false;
                if(!port.set(token,v)){release();return false;}
                return Double.compare(current(),v)==0;
            } catch(RuntimeException | LinkageError unavailable){release();return false;}
        }
        public void updateLimit(double max){if(Double.isFinite(max)&&max>=0.25&&max<=4.0){this.max=max;choices.add(max);}}
        public boolean commitAccepted(){
            if(!available())return false;
            String accepted=get();
            try {
                if(port.supportsCommit()) {
                    if(!port.commit(token)||!accepted.equals(get()))return false;
                    acceptedSessionValue=null; // provider durably saved the new baseline
                } else acceptedSessionValue=accepted; // legacy provider: retain owned override in this session
                return true;
            }catch(RuntimeException|LinkageError unavailable){return false;}
        }
        public boolean freezeAccepted(){
            return acceptedSessionValue!=null&&!manuallyChanged()
                &&(acceptedSessionValue.equals(get())||restore(acceptedSessionValue));
        }
        public void release(){
            try{port.release(token);}catch(RuntimeException | LinkageError ignored){}
            lost=true;
        }
    }
}
