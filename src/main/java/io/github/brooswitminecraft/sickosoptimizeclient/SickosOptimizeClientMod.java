package io.github.brooswitminecraft.sickosoptimizeclient;

import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.ParticleStatus;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.event.GameShuttingDownEvent;
import org.slf4j.Logger;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.TimeUnit;

@Mod(value=SickosOptimizeClientMod.MODID, dist=Dist.CLIENT)
public final class SickosOptimizeClientMod {
    public static final String MODID="sickosoptimizeclient";
    private static final Logger LOG=LogUtils.getLogger();
    private static final ModConfigSpec SPEC;
    private static final ModConfigSpec.BooleanValue ENABLE, EMINUS, EMINUS_DETAIL, DH, CLOUDS, DH_RENDERER, DH_HORIZONTAL, ATMOSPHERE, ATMOSPHERE_SLICES, ATMOSPHERE_LIGHTING, ATMOSPHERE_MODE, ATMOSPHERE_RAY_QUALITY;
    private static final ModConfigSpec.DoubleValue MAX_ATMOSPHERE_DISTANCE, FAST_ATMOSPHERE_CAP;
    private static final ModConfigSpec.IntValue MAX_EMINUS_CELLS, MAX_EMINUS_DETAIL, TARGET, WINDOW, COOLDOWN, MAX_VIEW, MAX_DH, SCENE_DRIFT, SUSTAINED, MAX_ATMOSPHERE_SLICES, MAX_ATMOSPHERE_LIGHTING, MAX_RAY_GRID, MAX_RAY_STEPS;
    static {
        var b=new ModConfigSpec.Builder();
        ENABLE=b.comment("Adaptive local-only graphics adjustments. Disable to stop trials and retain last accepted settings. Incomplete trials roll back. DH accepted overrides remain in this client session only.").define("enabled",true);
        TARGET=b.comment("Target average FPS; performance is measured, never guaranteed.").defineInRange("targetFps",20,10,240);
        WINDOW=b.comment("Active render sample seconds, after settling.").defineInRange("windowSeconds",12,5,30);
        COOLDOWN=b.comment("Seconds before revisiting a completed search.").defineInRange("cooldownSeconds",90,20,600);
        MAX_VIEW=b.comment("Maximum vanilla render distance optimizer may select.").defineInRange("maxVanillaViewDistance",24,2,32);
        EMINUS=b.comment("Tune native Eminus 0.12.1 via its own config service when installed. Range verified on a native GPU; disable to preserve your current setting.").define("eminus",true);
        MAX_EMINUS_CELLS=b.comment("Maximum Eminus far-distance radius in 32-chunk cells. Conservative two-cell default; raise manually if additional reach matters.").defineInRange("maxEminusFarRenderCells",2,1,64);
        EMINUS_DETAIL=b.comment("Allow experimental Eminus detail distance trials; opt in for additional quality tuning.").define("optimizeEminusDetailDistance",false);
        MAX_EMINUS_DETAIL=b.comment("Maximum detail distance rank: 0 minimal, 1 low, 2 medium, 3 high, 4 ultra.").defineInRange("maxEminusDetailDistance",2,0,4);
        DH=b.comment("Tune Distant Horizons 3.4.1 through its public session API. Accepted overrides freeze on disable; no DH config file writes.").define("distantHorizons",true);
        MAX_DH=b.defineInRange("maxDistantHorizonsRadius",256,16,1024);
        DH_HORIZONTAL=b.comment("Allow temporary DH horizontal detail falloff trials with a 30-second settling period. Does not write DH settings.").define("optimizeDhHorizontalQuality",true);
        ATMOSPHERE=b.comment("Allow Atmosphere fog distance trials, never disabling fog or changing simulation. Accepted settings use the provider persistence API where supported.").define("optimizeAtmosphereDistance",true);
        MAX_ATMOSPHERE_DISTANCE=b.defineInRange("maxAtmosphereDistanceMultiplier",4.0,0.25,4.0);
        ATMOSPHERE_SLICES=b.comment("Allow Atmosphere slice detail trials through its optional public client lease; accepted settings use provider persistence where supported.").define("optimizeAtmosphereSlices",true);
        MAX_ATMOSPHERE_SLICES=b.comment("Maximum slice detail optimizer may increase to.").defineInRange("maxAtmosphereSlices",16,1,64);
        ATMOSPHERE_LIGHTING=b.comment("Experimental illumination scheduling trials, opt-in until verified in real gameplay. Reject windows with unfinished lighting work.").define("optimizeAtmosphereLightingWork",false);
        MAX_ATMOSPHERE_LIGHTING=b.defineInRange("maxAtmosphereLightingWork",32,1,32);
        ATMOSPHERE_MODE=b.comment("Experimental fog renderer mode trials; the raymarch backend must provide a ready frame before acceptance.").define("optimizeAtmosphereRenderMode",false);
        ATMOSPHERE_RAY_QUALITY=b.comment("Experimental raymarch grid and step trials; only eligible while raymarch is effective and ready.").define("optimizeAtmosphereRaymarchQuality",false);
        MAX_RAY_GRID=b.defineInRange("maxAtmosphereRayGrid",64,32,96);
        MAX_RAY_STEPS=b.defineInRange("maxAtmosphereRaySteps",128,32,256);
        FAST_ATMOSPHERE_CAP=b.comment("Temporary maximum fog distance on high-speed or cold travel; 4 disables the guard. Never increases quality mid-travel. Restores the accepted value before still-scene experiments. Requires Atmosphere tuning.").defineInRange("fastTravelAtmosphereDistanceCap",1.0,0.25,4.0);
        CLOUDS=b.comment("Allow cloud toggling trials; off preserves the player’s cloud selection.").define("optimizeClouds",false);
        DH_RENDERER=b.comment("Allow turning the DH renderer on/off; off preserves the player’s renderer selection.").define("optimizeDhRenderer",false);
        SCENE_DRIFT=b.comment("Maximum displacement from a sample/paired trial origin; larger changes invalidate trials.").defineInRange("maxSceneDriftBlocks",16,2,64);
        SUSTAINED=b.comment("Seconds a motion state must be sustained before it is considered stable. Moving workloads are diagnostic-only until comparable moving trials are verified.").defineInRange("minimumSustainedSeconds",4,2,15);
        SPEC=b.build();
    }
    private final TrialJournal journal=new TrialJournal(FMLPaths.CONFIGDIR.get().resolve("sickosoptimizeclient-pending.properties"));
    private final double[] gaps=new double[8192];
    private int count; private double sum; private long lastFrame, start, notBefore;
    private Object world; private boolean recovered, failed, previouslyActive, dhDiscovered, dhHorizontalDiscovered, atmosphereDiscovered, atmosphereSlicesDiscovered, atmosphereLightingDiscovered;
    private final MotionTracker motion = new MotionTracker();
    private final FastTravelGuard fastTravelGuard = new FastTravelGuard();
    private final FrozenOptional frozenOptional = new FrozenOptional();
    private record GuardOverride(Knob knob,String before,String after) {}
    private GuardOverride guardOverride;
    private final MotionSampleWindow motionSamples = new MotionSampleWindow();
    private final TrialEvidence evidence = new TrialEvidence();
    private MotionTracker.State lastStableMotion = MotionTracker.State.WARMING;
    private double atmosphereMax;
    private boolean dhRendererAllowed;
    private int dhRadiusMax; private long nextDhDiscovery;
    private boolean eminusDiscovered,eminusDetailAllowed; private int eminusCellsMax,eminusDetailMax; private long nextEminusDiscovery,nextEminusRecovery;
    private int atmosphereSlicesMax, atmosphereLightingMax, rayGridMax, rayStepsMax;
    private boolean atmosphereModeDiscovered, atmosphereRayDiscovered;
    private final WindowEligibility windowEligibility=new WindowEligibility();
    private List<Knob> knobs=List.of(); private final Map<String,String> remembered=new HashMap<>(); private final Set<String> skipped=new HashSet<>(); private final Set<String> rejected=new HashSet<>(); private int cursor;
    private Trial trial; private TrialPolicy.Sample candidate, exhausted; private Scene windowScene; private boolean sceneChanged; private TrialPolicy.Direction lastDirection=TrialPolicy.Direction.HOLD;
    private record Scene(double x,double y,double z,float yaw,float pitch) {
        boolean near(Scene other,int max){if(other==null)return false; double dx=x-other.x,dy=y-other.y,dz=z-other.z;return dx*dx+dy*dy+dz*dz<=max*max && Math.abs(Math.IEEEremainder(yaw-other.yaw,360))<=35 && Math.abs(pitch-other.pitch)<=25;}
    }
    private static Scene scene(Minecraft mc){return mc.player==null?null:new Scene(mc.player.getX(),mc.player.getY(),mc.player.getZ(),mc.player.getYRot(),mc.player.getXRot());}
    private record Trial(Knob knob,String before,String after,TrialPolicy.Direction direction,TrialPolicy.Sample baseline,Scene scene) {}
    public SickosOptimizeClientMod(ModContainer container) {
        container.registerConfig(ModConfig.Type.CLIENT,SPEC,"sickosoptimizeclient-client.toml");
        container.registerExtensionPoint(net.neoforged.neoforge.client.gui.IConfigScreenFactory.class,
            net.neoforged.neoforge.client.gui.ConfigurationScreen::new);
        NeoForge.EVENT_BUS.addListener(this::tick); NeoForge.EVENT_BUS.addListener(this::frame); NeoForge.EVENT_BUS.addListener(this::shutdown);
    }
    private void frame(RenderFrameEvent.Post ignored){
        Minecraft mc=Minecraft.getInstance();
        if(mc.screen!=null || !mc.isWindowActive() || mc.level==null || mc.player==null || mc.isPaused()) {motionSamples.clear();lastFrame=0;return;}
        if(motionSamples.state()!=MotionTracker.State.WARMING){
            var diagnostic=motionSamples.frame(System.nanoTime(),WINDOW.get());
            if(diagnostic!=null)LOG.info("Optimizer motion sample {} [{}]; diagnostic only",motionSamples.state(),diagnostic.summary());
        }
        if(!previouslyActive) {lastFrame=0;return;}
        long now=System.nanoTime(); if(now<notBefore){lastFrame=0;return;} Scene here=scene(mc);if(here==null)return;if(windowScene==null)windowScene=here;if(!windowScene.near(here,SCENE_DRIFT.get())||(trial!=null&&!trial.scene.near(here,SCENE_DRIFT.get()))){sceneChanged=true;lastFrame=0;return;} windowEligibility.frame(knobs); if(lastFrame!=0){double ms=(now-lastFrame)/1_000_000.0;if(ms>0 && ms<=5000 && count<gaps.length){gaps[count++]=ms;sum+=ms;}else if(ms>5000){resetWindow(now);}}
        lastFrame=now;
    }
    private void resetWindow(long now){count=0;sum=0;lastFrame=0;start=now;windowScene=null;sceneChanged=false;windowEligibility.reset();}
    private void settle(long now,int seconds){notBefore=now+TimeUnit.SECONDS.toNanos(seconds);resetWindow(notBefore);}
    private TrialPolicy.Sample sample(){double[] a=Arrays.copyOf(gaps,count);Arrays.sort(a);return new TrialPolicy.Sample(count==0?0:count*1000.0/sum,count==0?0:a[Math.max(0,(int)Math.ceil(count*.95)-1)],count);}
    private void tick(ClientTickEvent.Post ignored){
        if(!SPEC.isLoaded()||failed)return;
        Minecraft mc=Minecraft.getInstance();long now=System.nanoTime();
        try {
            if(!recovered){knobs=vanilla(mc.options);recover(mc.options);recovered=true;}
            frozenOptional.validate();
            if(trial==null&&now>=nextEminusRecovery){
                EminusKnobs.recover(FMLPaths.CONFIGDIR.get());
                nextEminusRecovery=now+TimeUnit.SECONDS.toNanos(10);
            }
            boolean inWorld=ENABLE.get() && mc.level!=null && mc.player!=null && mc.screen==null && !mc.isPaused() && mc.isWindowActive();
            if(mc.options.framerateLimit().get()>0 && mc.options.framerateLimit().get()<TARGET.get()){inWorld=false;}
            boolean worldChanged=world!=mc.level;
            if(worldChanged || !inWorld){if(trial!=null)rollback(mc.options,"interrupted");restoreFastAtmosphereGuard();fastTravelGuard.reset();motion.reset();motionSamples.state(MotionTracker.State.WARMING);lastStableMotion=MotionTracker.State.WARMING;if(worldChanged||!ENABLE.get()){freezeOptional();eminusDiscovered=false;dhDiscovered=false;dhHorizontalDiscovered=false;atmosphereDiscovered=false;atmosphereSlicesDiscovered=false;atmosphereLightingDiscovered=false;atmosphereModeDiscovered=false;atmosphereRayDiscovered=false;knobs=vanilla(mc.options);remembered.clear();skipped.clear();rejected.clear();evidence.clear();exhausted=null;cursor=0;}if(previouslyActive||worldChanged)settle(now,8);previouslyActive=false;world=mc.level;return;}
            MotionTracker.State workload=motion.observe(now,mc.player.getX(),mc.player.getY(),mc.player.getZ(),SUSTAINED.get());
            if(eminusDiscovered&&(!EMINUS.get()||eminusDetailAllowed!=EMINUS_DETAIL.get()||eminusCellsMax!=MAX_EMINUS_CELLS.get()||eminusDetailMax!=MAX_EMINUS_DETAIL.get())){
                if(trial!=null)rollback(mc.options,"Eminus optimizer settings changed");removeOptional(EminusKnobs.PREFIX);
                eminusDiscovered=false;motionSamples.clear();settle(now,30);return;
            }
            if(EMINUS.get()&&!eminusDiscovered&&now>=nextEminusDiscovery){
                eminusCellsMax=MAX_EMINUS_CELLS.get();eminusDetailMax=MAX_EMINUS_DETAIL.get();eminusDetailAllowed=EMINUS_DETAIL.get();
                var added=EminusKnobs.discover(FMLPaths.CONFIGDIR.get(),eminusCellsMax,eminusDetailMax,eminusDetailAllowed);
                nextEminusDiscovery=now+TimeUnit.SECONDS.toNanos(10);
                if(!added.isEmpty()){
                    if(trial!=null)rollback(mc.options,"Eminus integration available");
                    addKnobs(added);eminusDiscovered=true;settle(now,30);return;
                }
            }
            if(!DH.get()&&(dhDiscovered||dhHorizontalDiscovered)){if(trial!=null)rollback(mc.options,"DH disabled");removeOptional("dh_");motionSamples.clear();dhDiscovered=false;dhHorizontalDiscovered=false;settle(now,6);return;}
            if(atmosphereDiscovered&&(!ATMOSPHERE.get()||Double.compare(atmosphereMax,MAX_ATMOSPHERE_DISTANCE.get())!=0)){if(trial!=null)rollback(mc.options,"Atmosphere optimizer settings changed");removeOptional(AtmosphereKnobs.ID);motionSamples.clear();atmosphereDiscovered=false;settle(now,6);return;}
            if(dhDiscovered&&(dhRendererAllowed!=DH_RENDERER.get()||dhRadiusMax!=MAX_DH.get())){if(trial!=null)rollback(mc.options,"DH renderer tuning changed");removeOptional("dh_");dhDiscovered=false;dhHorizontalDiscovered=false;settle(now,6);return;}
            if(DH.get()&&!dhDiscovered&&now>=nextDhDiscovery){
                dhRendererAllowed=DH_RENDERER.get();dhRadiusMax=MAX_DH.get();
                addKnobs(frozenOptional.resume("dh_radius",MAX_DH.get()));
                if(DH_RENDERER.get())addKnobs(frozenOptional.resume("dh_renderer",1));
                var dh=DhKnobs.discover(MAX_DH.get(),DH_RENDERER.get());addKnobs(dh);
                dhDiscovered=hasKnob("dh_radius")||hasKnob("dh_renderer");
                nextDhDiscovery=now+TimeUnit.SECONDS.toNanos(5);
            }
            if(dhHorizontalDiscovered&&!DH_HORIZONTAL.get()){if(trial!=null)rollback(mc.options,"DH horizontal quality disabled");removeOptional(DhKnobs.HORIZONTAL_ID);motionSamples.clear();dhHorizontalDiscovered=false;settle(now,6);return;}
            if(DH.get()&&DH_HORIZONTAL.get()&&!dhHorizontalDiscovered){addKnobs(frozenOptional.resume(DhKnobs.HORIZONTAL_ID,0));addKnobs(DhKnobs.discoverHorizontalQuality());dhHorizontalDiscovered=true;}
            if(ATMOSPHERE.get()&&!atmosphereDiscovered){atmosphereMax=MAX_ATMOSPHERE_DISTANCE.get();addKnobs(frozenOptional.resume(AtmosphereKnobs.ID,atmosphereMax));if(!hasKnob(AtmosphereKnobs.ID))addKnobs(AtmosphereKnobs.discover(atmosphereMax));atmosphereDiscovered=true;}
            if(atmosphereSlicesDiscovered&&(!ATMOSPHERE_SLICES.get()||atmosphereSlicesMax!=MAX_ATMOSPHERE_SLICES.get())){if(trial!=null)rollback(mc.options,"Atmosphere slice settings changed");removeOptional(AtmosphereSliceKnobs.ID);motionSamples.clear();atmosphereSlicesDiscovered=false;settle(now,8);return;}
            if(ATMOSPHERE_SLICES.get()&&!atmosphereSlicesDiscovered){atmosphereSlicesMax=MAX_ATMOSPHERE_SLICES.get();addKnobs(frozenOptional.resume(AtmosphereSliceKnobs.ID,atmosphereSlicesMax));if(!hasKnob(AtmosphereSliceKnobs.ID))addKnobs(AtmosphereSliceKnobs.discover(atmosphereSlicesMax));atmosphereSlicesDiscovered=true;}
            if(atmosphereLightingDiscovered&&(!ATMOSPHERE_LIGHTING.get()||atmosphereLightingMax!=MAX_ATMOSPHERE_LIGHTING.get())){if(trial!=null)rollback(mc.options,"Atmosphere lighting work settings changed");removeOptional(AtmosphereLightingKnobs.ID);motionSamples.clear();atmosphereLightingDiscovered=false;settle(now,12);return;}
            if(ATMOSPHERE_LIGHTING.get()&&!atmosphereLightingDiscovered){atmosphereLightingMax=MAX_ATMOSPHERE_LIGHTING.get();var added=frozenOptional.resume(AtmosphereLightingKnobs.ID,atmosphereLightingMax);if(added.isEmpty())added=AtmosphereLightingKnobs.discover(atmosphereLightingMax);atmosphereLightingDiscovered=true;if(!added.isEmpty()){if(trial!=null)rollback(mc.options,"Lighting quality integration changed");addKnobs(added);settle(now,12);return;}}
            if(atmosphereModeDiscovered&&!ATMOSPHERE_MODE.get()){if(trial!=null)rollback(mc.options,"Fog mode tuning disabled");removeOptional(AtmosphereFogKnobs.MODE_ID);atmosphereModeDiscovered=false;settle(now,12);return;}
            if(ATMOSPHERE_MODE.get()&&!atmosphereModeDiscovered){addKnobs(AtmosphereFogKnobs.discover(AtmosphereFogKnobs.MODE,1));atmosphereModeDiscovered=true;}
            if(atmosphereRayDiscovered&&(!ATMOSPHERE_RAY_QUALITY.get()||rayGridMax!=MAX_RAY_GRID.get()||rayStepsMax!=MAX_RAY_STEPS.get())){
                if(trial!=null)rollback(mc.options,"Raymarch quality tuning changed");removeOptional(AtmosphereFogKnobs.GRID_ID);removeOptional(AtmosphereFogKnobs.STEPS_ID);atmosphereRayDiscovered=false;settle(now,12);return;
            }
            if(ATMOSPHERE_RAY_QUALITY.get()&&!atmosphereRayDiscovered){rayGridMax=MAX_RAY_GRID.get();rayStepsMax=MAX_RAY_STEPS.get();
                if(!hasKnob(AtmosphereFogKnobs.GRID_ID))addKnobs(AtmosphereFogKnobs.discover(AtmosphereFogKnobs.GRID,rayGridMax));
                if(!hasKnob(AtmosphereFogKnobs.STEPS_ID))addKnobs(AtmosphereFogKnobs.discover(AtmosphereFogKnobs.STEPS,rayStepsMax));
                atmosphereRayDiscovered=true;
            }
            // A manual edit makes a new baseline. Never overwrite it as part of an old trial,
            // but continue learning from it while enabled instead of permanently skipping that setting.
            for(Knob k:knobs){boolean changed=k.manuallyChanged();
                if(changed || (remembered.containsKey(k.id())&&!Objects.equals(remembered.get(k.id()),k.get()))){
                    if(trial!=null){if(trial.knob==k){journal.clear();trial=null;candidate=null;}else rollback(mc.options,"manual baseline changed");}
                    if(guardOverride!=null&&guardOverride.knob()==k)guardOverride=null;
                    remembered.remove(k.id());skipped.remove(k.id());rejected.clear();motionSamples.clear();evidence.clear();exhausted=null;
                    if(changed&&!k.persisted()){removeOptional(k.id());resetDiscovery(k.id());}
                    settle(now,5);LOG.info("Optimizer rebasing {} after manual/provider change",k.id());return;
                }
            }
            // Roll back the interrupted trial before any new motion state may collect samples.
            // Moving bins are deliberately diagnostic-only until route/load matching is proven.
            if(workload!=MotionTracker.State.STILL){
                if(trial!=null)rollback(mc.options,"motion state changed; inconclusive");
                if(previouslyActive){rejected.clear();exhausted=null;settle(now,5);}
                previouslyActive=false;motionSamples.state(workload);
                if(fastTravelGuard.enter(workload)) applyFastAtmosphereGuard(workload);
                noteMotion(workload);return;
            }
            fastTravelGuard.enter(workload);
            if(guardOverride!=null){restoreFastAtmosphereGuard();settle(now,6);return;}
            motionSamples.state(MotionTracker.State.WARMING);
            noteMotion(workload);
            if(!previouslyActive){previouslyActive=true;settle(now,6);return;}
            if(sceneChanged){if(trial!=null)rollback(mc.options,"scene changed; inconclusive");settle(now,5);return;}
            if(now<notBefore || now-start<TimeUnit.SECONDS.toNanos(WINDOW.get()))return;
            Scene sampledScene=windowScene;TrialPolicy.Sample s=sample();Set<String> invalidWindow=windowEligibility.snapshot();resetWindow(now);if(!s.valid()){if(trial!=null)rollback(mc.options,"invalid window");settle(now,5);return;}
            if(trial!=null){Trial t=trial;
                if(invalidWindow.contains(t.knob.id())){
                    rejected.add(TrialPolicy.trialKey(t.knob,t.before,t.after));
                    rollback(mc.options,"unfinished or unavailable mod work; inconclusive");settle(now,t.knob.settleSeconds());return;
                }
                if(candidate==null){
                    if(!TrialPolicy.accept(t.direction,t.baseline,s,TARGET.get())){
                        rejected.add(TrialPolicy.trialKey(t.knob,t.before,t.after));
                        LOG.info("Optimizer rejected {} {} -> {} before matched control; baseline [{}], candidate [{}]",t.knob.id(),t.before,t.after,t.baseline.summary(),s.summary());
                        rollback(mc.options,"measured trial rejected");settle(now,t.knob.settleSeconds());return;}
                    // A/B/A: revert and measure the original under the same bounded view before committing any improvement.
                    if(!t.knob.restore(t.before)||!Objects.equals(t.knob.get(),t.before))throw new IOException("matched control rollback refused");
                    remembered.put(t.knob.id(),t.before);candidate=s;settle(now,t.knob.settleSeconds());return;
                }
                boolean confirmed=TrialPolicy.confirm(t.direction,t.baseline,candidate,s,TARGET.get());
                evidence.record(t.knob,t.direction,t.before,t.after,TARGET.get(),t.baseline,candidate,s);
                if(confirmed){ // Journal stays until accepted setting is saved; a crash before clear restores conservatively.
                    if(!t.knob.set(t.after)||!Objects.equals(t.knob.get(),t.after))throw new IOException("confirmed change refused");
                    if(!t.knob.commitAccepted()){
                        rejected.add(TrialPolicy.trialKey(t.knob,t.before,t.after));
                        rollback(mc.options,"provider refused to commit accepted setting");settle(now,t.knob.settleSeconds());return;
                    }
                    if(t.knob.persisted())mc.options.save();remembered.put(t.knob.id(),t.after);journal.clear();
                    rejected.clear();exhausted=null; // A committed setting changes the baseline for other knobs.
                    LOG.info("Optimizer accepted {} {} -> {} after matched A/B/A ({} / {} / {} fps); baseline [{}], candidate [{}], control [{}]",t.knob.id(),t.before,t.after,Math.round(t.baseline.fps()),Math.round(candidate.fps()),Math.round(s.fps()),t.baseline.summary(),candidate.summary(),s.summary());
                }else{
                    rejected.add(TrialPolicy.trialKey(t.knob,t.before,t.after));journal.clear();
                    String reason=TrialPolicy.comparable(t.baseline,s)?"no repeatable gain":"baseline drift";
                    LOG.info("Optimizer rejected {} {} -> {} after matched control ({}); baseline [{}], candidate [{}], control [{}]",t.knob.id(),t.before,t.after,reason,t.baseline.summary(),candidate.summary(),s.summary());}
                trial=null;candidate=null;settle(now,t.knob.settleSeconds());return;
            }
            var direction=TrialPolicy.direction(s,TARGET.get());if(direction==TrialPolicy.Direction.HOLD){settle(now,COOLDOWN.get());return;}
            if(direction!=lastDirection){rejected.clear();exhausted=null;lastDirection=direction;}
            if(exhausted!=null){double fpsChange=Math.abs(s.fps()-exhausted.fps())/exhausted.fps();double p95Change=Math.abs(s.p95Millis()-exhausted.p95Millis())/exhausted.p95Millis();if(fpsChange<.15&&p95Change<.20){settle(now,COOLDOWN.get());return;}rejected.clear();exhausted=null;}
            var choice=evidence.choose(knobs,cursor,skipped,rejected,direction,s,TARGET.get(),invalidWindow);
            if(choice!=null){
                Knob k=choice.knob();String before=choice.before(),next=choice.after();
                cursor=choice.index()+1;
                if(k.persisted())journal.write(new TrialJournal.Pending(k.id(),before,next));
                if(sampledScene==null){journal.clear();settle(now,5);return;}trial=new Trial(k,before,next,direction,s,sampledScene);candidate=null;
                if(!k.set(next)||!Objects.equals(k.get(),next)){rollback(mc.options,"unsupported adapter change");skipped.add(k.id());settle(now,5);return;}
                remembered.put(k.id(),next);LOG.info("Optimizer trying {} {} -> {} from {} fps; baseline [{}]; evidence priority {}",k.id(),before,next,Math.round(s.fps()),s.summary(),choice.priority());settle(now,k.settleSeconds());return;}
            if(invalidWindow.isEmpty())LOG.info("Optimizer search exhausted at {} fps (target {}); cooldown; baseline [{}]",Math.round(s.fps()),TARGET.get(),s.summary());else LOG.info("Optimizer deferred unsettled or unavailable settings {}; cooldown; baseline [{}]",invalidWindow,s.summary());exhausted=invalidWindow.isEmpty()?s:null;settle(now,COOLDOWN.get());
        }catch(IOException|RuntimeException e){try{if(trial!=null)rollback(mc.options,"error");}catch(Exception ignoredFailure){}failed=true;motionSamples.state(MotionTracker.State.WARMING);restoreFastAtmosphereGuard();freezeOptional();LOG.warn("Optimizer disabled for this session; see pending journal if present ({})",e.getClass().getSimpleName());}
    }
    private void applyFastAtmosphereGuard(MotionTracker.State workload){
        if(!ATMOSPHERE.get())return;
        for(Knob k:knobs){
            if(!k.id().equals(AtmosphereKnobs.ID)||k.persisted()||skipped.contains(k.id())||!k.available())continue;
            String before=k.get(),after=FastTravelGuard.cap(before,FAST_ATMOSPHERE_CAP.get());
            if(after==null)return;
            if(k.set(after)&&Objects.equals(k.get(),after)){
                guardOverride=new GuardOverride(k,before,after);
                remembered.put(k.id(),after);rejected.clear();exhausted=null;motionSamples.clear();
                LOG.info("Optimizer fast-travel guard {} {} -> {} ({}); restore accepted baseline before still-scene trials",k.id(),before,after,workload);
            }else {k.release();skipped.add(k.id());remembered.remove(k.id());}
            return;
        }
    }
    private void restoreFastAtmosphereGuard(){
        GuardOverride guard=guardOverride;if(guard==null)return;guardOverride=null;
        Knob k=guard.knob();
        if(!k.manuallyChanged()&&Objects.equals(k.get(),guard.after())){
            if(k.restore(guard.before())&&Objects.equals(k.get(),guard.before()))remembered.put(k.id(),guard.before());
            else {k.release();skipped.add(k.id());remembered.remove(k.id());}
        }else remembered.remove(k.id());
        rejected.clear();exhausted=null;motionSamples.clear();evidence.clear();
    }
    private void noteMotion(MotionTracker.State workload){
        if(workload!=MotionTracker.State.WARMING && workload!=lastStableMotion){
            LOG.info("Optimizer motion workload: {} (learning only in sustained still scenes)",workload);
            lastStableMotion=workload;
        }
    }
    private void recover(Options options)throws IOException{
        TrialJournal.Pending p=journal.read();if(p==null)return;Knob k=knobs.stream().filter(q->q.id().equals(p.key())).findFirst().orElse(null);if(k==null&&p.key().equals("clouds"))k=ordered("clouds",options.cloudStatus(),List.of(CloudStatus.OFF,CloudStatus.FAST,CloudStatus.FANCY),6);if(k==null)throw new IOException("Unknown pending knob");
        if(Objects.equals(k.get(),p.after())){if(!k.restore(p.before())||!Objects.equals(k.get(),p.before()))throw new IOException("Pending restore refused");options.save();LOG.info("Optimizer restored interrupted {} trial",k.id());}journal.clear();
    }
    private void rollback(Options options,String reason)throws IOException{Trial t=trial;if(t==null)return;if(Objects.equals(t.knob.get(),t.after)&&!t.knob.manuallyChanged()){if(!t.knob.restore(t.before)||!Objects.equals(t.knob.get(),t.before))throw new IOException("rollback refused");if(t.knob.persisted())options.save();remembered.put(t.knob.id(),t.before);}else if(candidate==null||!Objects.equals(t.knob.get(),t.before)){skipped.add(t.knob.id());}journal.clear();trial=null;candidate=null;LOG.info("Optimizer rolled back {} ({})",t.knob.id(),reason);}
    private boolean hasKnob(String id){return knobs.stream().anyMatch(k->k.id().equals(id));}
    private void addKnobs(List<Knob> extra){
        var all=new ArrayList<>(knobs);for(Knob k:extra){if(all.stream().noneMatch(old->old.id().equals(k.id())))all.add(k);else k.release();}
        knobs=List.copyOf(all);
    }
    private void resetDiscovery(String id){
        if(id.equals(AtmosphereKnobs.ID))atmosphereDiscovered=false;
        else if(id.equals(AtmosphereSliceKnobs.ID))atmosphereSlicesDiscovered=false;
        else if(id.equals(AtmosphereLightingKnobs.ID))atmosphereLightingDiscovered=false;
        else if(id.equals(AtmosphereFogKnobs.MODE_ID))atmosphereModeDiscovered=false;
        else if(id.equals(AtmosphereFogKnobs.GRID_ID)||id.equals(AtmosphereFogKnobs.STEPS_ID))atmosphereRayDiscovered=false;
        else if(id.startsWith(EminusKnobs.PREFIX))eminusDiscovered=false;
        else if(id.equals(DhKnobs.HORIZONTAL_ID))dhHorizontalDiscovered=false;
        else if(id.startsWith("dh_"))dhDiscovered=false;
    }
    private void removeOptional(String prefix){
        var retained=new ArrayList<Knob>();
        for(Knob k:knobs){
            if(!k.persisted()&&k.id().startsWith(prefix)){
                if(guardOverride!=null&&guardOverride.knob()==k)restoreFastAtmosphereGuard();
                frozenOptional.freeze(k);remembered.remove(k.id());skipped.remove(k.id());
            }
            else retained.add(k);
        }
        knobs=List.copyOf(retained);rejected.clear();evidence.clear();exhausted=null;
    }
    private void freezeOptional(){removeOptional("");}
    private void releaseOptional(){for(Knob k:knobs)if(!k.persisted())k.release();frozenOptional.releaseAll();}
    private void shutdown(GameShuttingDownEvent ignored){try{rollback(Minecraft.getInstance().options,"shutdown");restoreFastAtmosphereGuard();}catch(Exception e){LOG.warn("Pending optimizer trial retained for recovery");}releaseOptional();}
    private List<Knob> vanilla(Options o){var result=new ArrayList<Knob>(List.of(
            numeric("render_distance",o.renderDistance(),2,MAX_VIEW.get(),2,12),numeric("biome_blend",o.biomeBlendRadius(),0,7,1,10),
            ordered("entity_distance",o.entityDistanceScaling(),List.of(.5,.75,1.0,1.25,1.5,2.0,3.0,4.0,5.0),6),
            ordered("particles",o.particles(),List.of(ParticleStatus.MINIMAL,ParticleStatus.DECREASED,ParticleStatus.ALL),5),
            ordered("entity_shadows",o.entityShadows(),List.of(false,true),5),ordered("ambient_occlusion",o.ambientOcclusion(),List.of(false,true),10)));
        if(CLOUDS.get())result.add(ordered("clouds",o.cloudStatus(),List.of(CloudStatus.OFF,CloudStatus.FAST,CloudStatus.FANCY),6));return List.copyOf(result);}
    private static Knob numeric(String id,OptionInstance<Integer> o,int min,int max,int step,int settle){return new Knob(){public String id(){return id;}public int settleSeconds(){return settle;}public String get(){return o.get().toString();}public String next(String s,TrialPolicy.Direction d){int v=Integer.parseInt(s);int n=d==TrialPolicy.Direction.UP?Math.min(max,v+step):Math.max(min,v-step);return n==v||(d==TrialPolicy.Direction.UP&&n<v)||(d==TrialPolicy.Direction.DOWN&&n>v)?null:String.valueOf(n);}public boolean set(String s){try{int v=Integer.parseInt(s);if(v<0||v>64)return false;o.set(v);return o.get()==v;}catch(RuntimeException e){return false;}}};}
    private static <T> Knob ordered(String id,OptionInstance<T> o,List<T> values,int settle){return new Knob(){public String id(){return id;}public int settleSeconds(){return settle;}public String get(){return o.get().toString();}public String next(String s,TrialPolicy.Direction d){for(int i=0;i<values.size();i++)if(values.get(i).toString().equals(s)){int n=i+(d==TrialPolicy.Direction.UP?1:-1);return n<0||n>=values.size()?null:values.get(n).toString();}return null;}public boolean set(String s){for(T v:values)if(v.toString().equals(s)){o.set(v);return Objects.equals(o.get(),v);}return false;}};}
}
