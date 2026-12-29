package io.github.brooswitminecraft.sickosoptimizeclient;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Objects;
import net.neoforged.fml.ModList;

/** Optional version-scoped bridge to the documented public DH 7.3 config API.
 * Reflection is confined to these exact public interfaces for optional classloading; no internal config writes.
 * Overrides are a session lease and are released on shutdown/disable; user or other-mod overrides are not seized.
 */
final class DhKnobs {
    static List<Knob> discover(int maxRadius, boolean allowRenderer) {
        if (!ModList.get().getModContainerById("distanthorizons").map(c -> c.getModInfo().getVersion().toString().equals("3.4.1")).orElse(false)) return List.of();
        try {
            Class<?> delayed = Class.forName("com.seibel.distanthorizons.api.DhApi$Delayed");
            Object configs = delayed.getField("configs").get(null);
            if (configs == null) return List.of();
            Class<?> config = Class.forName("com.seibel.distanthorizons.api.interfaces.config.IDhApiConfig");
            Class<?> graphics = Class.forName("com.seibel.distanthorizons.api.interfaces.config.client.IDhApiGraphicsConfig");
            Object g = config.getMethod("graphics").invoke(configs);
            Object radius = graphics.getMethod("chunkRenderDistance").invoke(g);
            Object enabled = graphics.getMethod("renderingEnabled").invoke(g);
            Class<?> value = Class.forName("com.seibel.distanthorizons.api.interfaces.config.IDhApiConfigValue");
            var radiusLease=new Lease("dh_radius", value, radius, maxRadius, enabled);
            return allowRenderer ? List.of(radiusLease, new Lease("dh_renderer", value, enabled, 1, null)) : List.of(radiusLease);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) { return List.of(); }
    }
    private static final class Lease implements Knob {
        private final String id; private final Object value; private final Method active, truth, api, set, clear, allowed; private final int max;
        private final Object userValue, originalApi, renderer; private Object owned; private boolean lost;
        Lease(String id, Class<?> type, Object value, int max, Object renderer) throws ReflectiveOperationException {
            this.id=id;this.value=value;this.max=max;this.renderer=renderer;active=type.getMethod("getValue");truth=type.getMethod("getTrueValue");api=type.getMethod("getApiValue");set=type.getMethod("setValue",Object.class,String.class);clear=type.getMethod("clearValue");allowed=type.getMethod("getCanBeOverrodeByApi");
            userValue=truth.invoke(value);originalApi=api.invoke(value);
        }
        private Object call(Method m, Object... args) { try { return m.invoke(value,args); } catch(ReflectiveOperationException | RuntimeException e){ lost=true; return null; } }
        public String id(){return id;}
        public boolean persisted(){return false;}
        public int settleSeconds(){return 15;}
        public String get(){return String.valueOf(call(active));}
        public boolean available(){return !lost && originalApi==null && Boolean.TRUE.equals(call(allowed)) && (renderer==null || rendererEnabled()) && !manuallyChanged();}
        private boolean rendererEnabled(){try{return Boolean.TRUE.equals(active.invoke(renderer));}catch(ReflectiveOperationException|RuntimeException e){return false;}}
        public boolean manuallyChanged(){ Object t=call(truth), a=call(api); if(!Objects.equals(t,userValue)||!Objects.equals(a,owned)){ lost=true; } return lost; }
        public String next(String current, TrialPolicy.Direction direction){
            if (!available()) return null;
            if (id.equals("dh_renderer")) return direction==TrialPolicy.Direction.UP && current.equals("false") ? "true" : direction==TrialPolicy.Direction.DOWN && current.equals("true") ? "false" : null;
            try { int v=Integer.parseInt(current);int step=v>=128?32:v>=64?16:8;int n=direction==TrialPolicy.Direction.UP?Math.min(max,v+step):Math.max(16,v-step);return n==v || (direction==TrialPolicy.Direction.UP && n<v) || (direction==TrialPolicy.Direction.DOWN && n>v)?null:Integer.toString(n); }catch(NumberFormatException e){return null;}
        }
        public boolean set(String s){ if(!available())return false;Object v;try{v=id.equals("dh_renderer")?Boolean.valueOf(s):Integer.valueOf(s);}catch(RuntimeException e){return false;}if(!Boolean.TRUE.equals(call(set,v,"Sickos Optimize Client")))return false;owned=v;return get().equals(s); }
        public boolean restore(String s){if(!available())return false;if(Objects.equals(String.valueOf(userValue),s)){release();return get().equals(s);}return set(s);}
        public void release(){if(owned!=null && Objects.equals(call(api),owned)){call(clear);owned=null;}}
    }
}
