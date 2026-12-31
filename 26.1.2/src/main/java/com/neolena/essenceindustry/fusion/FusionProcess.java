package com.neolena.essenceindustry.fusion;

/** Server-owned, deterministic fusion/boiler ledger. No world, rendering or clock dependency.
 * Every tick must be driven once by a loaded controller. Restoration never performs catch-up.
 * Heat is useful turbine work: 100 HU per mB steam matches the existing turbine/boiler contract.
 */
public final class FusionProcess {
    public static final int SCHEMA = 1;
    public static final long UNITS_PER_MB = 1_000;
    public static final long MAX_AMOUNT = 1_000_000_000_000_000L;
    public enum Status { IDLE, STARTING, RUNNING, PAUSED, COOLING, SUSPENDED, UNFORMED }

    public record Rules(long fuelCapacityMb, long waterCapacityMb, long steamCapacityMb,
                        long heliumCapacityMb, long energyCapacityFE, long heatCapacityHU,
                        long ignitionFE, long supportFEPerCycle, long burnUnitsPerCycle,
                        long heatHUPerCycle, long boilerMbPerTick, long heatHUPerSteamMb,
                        int warmupTicks) {
        public Rules {
            if (fuelCapacityMb<1 || fuelCapacityMb>MAX_AMOUNT/UNITS_PER_MB
                    || heliumCapacityMb<1 || heliumCapacityMb>MAX_AMOUNT/UNITS_PER_MB
                    || !positive(waterCapacityMb) || !positive(steamCapacityMb)
                    || !positive(energyCapacityFE) || !positive(heatCapacityHU)
                    || ignitionFE<0 || ignitionFE>energyCapacityFE
                    || supportFEPerCycle<1 || supportFEPerCycle>energyCapacityFE-ignitionFE
                    || burnUnitsPerCycle<1 || burnUnitsPerCycle>fuelCapacityMb*UNITS_PER_MB
                    || burnUnitsPerCycle>heliumCapacityMb*UNITS_PER_MB/2
                    || heatHUPerCycle<1 || heatHUPerCycle>heatCapacityHU
                    || !positive(boilerMbPerTick) || !positive(heatHUPerSteamMb)
                    || boilerMbPerTick>MAX_AMOUNT/heatHUPerSteamMb
                    || warmupTicks<0 || warmupTicks>1_000_000)
                throw new IllegalArgumentException("Invalid fusion rules");
        }
        /** Initial large-tokamak balance, configurable by its host; not a turbine output promise.
         * 128M HU/t yields up to 1.28M mB/t steam at 100%, before downstream turbine losses.
         * D/T consumption is 0.1 mB each per full-intensity tick (2 mB/s at 20 TPS).
         */
        public static Rules defaults() {
            return new Rules(64_000,32_000_000,32_000_000,64_000,256_000_000,
                    2_560_000_000L,64_000_000,128_000,100,128_000_000,
                    1_280_000,100,200);
        }
        /** Five-period continuous field. Double the boiler, 50% more fuel and a longer cold start. */
        public Rules stellarator() {
            return new Rules(2*fuelCapacityMb,2*waterCapacityMb,2*steamCapacityMb,2*heliumCapacityMb,
                    2*energyCapacityFE,2*heatCapacityHU,2*ignitionFE,supportFEPerCycle*3/2,
                    (burnUnitsPerCycle*3+1)/2,2*heatHUPerCycle,2*boilerMbPerTick,heatHUPerSteamMb,
                    warmupTicks*3/2);
        }
    }
    /** Complete durable data. Status text and validation flags are reconstructed, never trusted from disk. */
    public record State(int schema, long deuteriumUnits, long tritiumUnits, long heliumUnits,
                        long waterMb, long steamMb, long energyFE, long heatHU,
                        boolean requested, int warmupRemaining, int targetPercent, int workRemainder,
                        long totalBurnUnits, long totalHeatGenerated, long totalHeatConverted,
                        long totalSupportFE, long totalIgnitionFE) {
        public State {
            if(schema!=SCHEMA || !amount(deuteriumUnits)||!amount(tritiumUnits)||!amount(heliumUnits)
                    ||!amount(waterMb)||!amount(steamMb)||!amount(energyFE)||!amount(heatHU)
                    ||warmupRemaining<0||warmupRemaining>1_000_000||targetPercent<1||targetPercent>100
                    ||workRemainder<0||workRemainder>=100||totalBurnUnits<0||totalHeatGenerated<0
                    ||totalHeatConverted<0||totalSupportFE<0||totalIgnitionFE<0
                    ||totalHeatConverted>totalHeatGenerated||totalHeatGenerated-totalHeatConverted!=heatHU
                    ||!requested&&(warmupRemaining!=0||workRemainder!=0))
                throw new IllegalArgumentException("Invalid fusion state");
        }
        public static State empty() { return new State(SCHEMA,0,0,0,0,0,0,0,false,0,100,0,0,0,0,0,0); }
    }
    public record TickResult(Status status, long producedSteam, long heatGenerated,
                             long fuelUnitsBurned, long supportFE) {}
    private final Rules rules;
    private State state=State.empty();
    private boolean validated;
    private Status status=Status.SUSPENDED;
    private String reason="Waiting for structure validation";
    private final long[] steamSamples=new long[20];
    private long steamSum;
    private int steamCursor,steamCount;
    public FusionProcess() { this(Rules.defaults()); }
    public FusionProcess(Rules rules) { this.rules=java.util.Objects.requireNonNull(rules); }
    public Rules rules() { return rules; }
    public State snapshot() { return state; }
    public Status status() { return status; }
    public String reason() { return reason; }
    /** A rolling rate in thousandths of a mB per tick. Resets on unload or loss of the structure. */
    public long steamRateUnits() {
        return steamCount==0?0:steamSum/steamCount*UNITS_PER_MB
                +(steamSum%steamCount)*UNITS_PER_MB/steamCount;
    }
    private void sampleSteam(long produced) {
        steamSum+=produced-steamSamples[steamCursor];
        steamSamples[steamCursor]=produced;
        steamCursor=(steamCursor+1)%steamSamples.length;
        steamCount=Math.min(steamSamples.length,steamCount+1);
    }
    private void clearSteamRate() {
        if(steamCount==0)return;
        java.util.Arrays.fill(steamSamples,0);
        steamSum=0;
        steamCursor=steamCount=0;
    }
    public void restore(State saved) {
        rollback(saved);
        clearSteamRate();
        validated=false;status=Status.SUSPENDED;reason="Waiting for structure validation";
    }
    /** Transaction rollback only: transfer simulation must not invalidate an already checked structure. */
    public void rollback(State saved) {
        java.util.Objects.requireNonNull(saved);
        // Reconstruct to validate even callers using nonstandard record deserialization.
        state=new State(saved.schema,saved.deuteriumUnits,saved.tritiumUnits,saved.heliumUnits,
                saved.waterMb,saved.steamMb,saved.energyFE,saved.heatHU,saved.requested,
                saved.warmupRemaining,saved.targetPercent,saved.workRemainder,saved.totalBurnUnits,
                saved.totalHeatGenerated,saved.totalHeatConverted,saved.totalSupportFE,saved.totalIgnitionFE);
    }

    public long addDeuterium(long mb) { return transfer(0,mb,true); }
    public long addTritium(long mb) { return transfer(1,mb,true); }
    public long addWater(long mb) { return transfer(2,mb,true); }
    public long addEnergy(long fe) { return transfer(3,fe,true); }
    public long extractSteam(long mb) { return transfer(4,mb,false); }
    public long extractHelium(long mb) { return transfer(5,mb,false); }
    private long transfer(int resource,long requested,boolean insert) {
        if(requested<0)throw new IllegalArgumentException("Negative fusion transfer");
        var s=state;long[] values={s.deuteriumUnits,s.tritiumUnits,s.waterMb,s.energyFE,s.steamMb,s.heliumUnits};
        long[] caps={rules.fuelCapacityMb*UNITS_PER_MB,rules.fuelCapacityMb*UNITS_PER_MB,
                rules.waterCapacityMb,rules.energyCapacityFE,rules.steamCapacityMb,rules.heliumCapacityMb*UNITS_PER_MB};
        long scale=resource==0||resource==1||resource==5?UNITS_PER_MB:1;
        long available=insert?Math.max(0,caps[resource]-values[resource])/scale:values[resource]/scale;
        long accepted=Math.min(requested,available);values[resource]+=accepted*scale*(insert?1:-1);
        state=new State(SCHEMA,values[0],values[1],values[5],values[2],values[4],values[3],s.heatHU,
                s.requested,s.warmupRemaining,s.targetPercent,s.workRemainder,s.totalBurnUnits,
                s.totalHeatGenerated,s.totalHeatConverted,s.totalSupportFE,s.totalIgnitionFE);
        return accepted;
    }
    public void targetIntensity(int percent) {
        if(percent<1||percent>100)throw new IllegalArgumentException("Intensity must be 1..100 percent");
        var s=state;state=new State(SCHEMA,s.deuteriumUnits,s.tritiumUnits,s.heliumUnits,s.waterMb,s.steamMb,
                s.energyFE,s.heatHU,s.requested,s.warmupRemaining,percent,s.workRemainder,s.totalBurnUnits,
                s.totalHeatGenerated,s.totalHeatConverted,s.totalSupportFE,s.totalIgnitionFE);
    }
    /** The same checks drive the Start command and the console's readiness message. */
    public String startBlocker() {
        if(!validated)return "Waiting for structure validation";
        if(state.requested)return "Start already requested";
        String missing=prerequisite(state,true);
        if(missing!=null)return missing;
        return state.totalIgnitionFE>Long.MAX_VALUE-rules.ignitionFE?"Accounting limit reached":null;
    }
    public boolean canStart() { return startBlocker()==null; }
    public boolean start() {
        if(state.requested)return false;
        String missing=startBlocker();if(missing!=null){reason=missing;return false;}
        var s=state;
        state=new State(SCHEMA,s.deuteriumUnits,s.tritiumUnits,s.heliumUnits,s.waterMb,s.steamMb,
                s.energyFE-rules.ignitionFE,s.heatHU,true,rules.warmupTicks,s.targetPercent,0,s.totalBurnUnits,
                s.totalHeatGenerated,s.totalHeatConverted,s.totalSupportFE,s.totalIgnitionFE+rules.ignitionFE);
        status=rules.warmupTicks>0?Status.STARTING:Status.RUNNING;reason=rules.warmupTicks>0?"Warming magnetic confinement":"Running";
        return true;
    }
    /** Stops new fusion immediately; stored heat can still boil water while the structure is valid. */
    public void stop() {
        var s=state;state=new State(SCHEMA,s.deuteriumUnits,s.tritiumUnits,s.heliumUnits,s.waterMb,s.steamMb,
                s.energyFE,s.heatHU,false,0,s.targetPercent,0,s.totalBurnUnits,s.totalHeatGenerated,
                s.totalHeatConverted,s.totalSupportFE,s.totalIgnitionFE);
        if(validated){status=s.heatHU>=rules.heatHUPerSteamMb?Status.COOLING:Status.IDLE;reason=status==Status.COOLING?"Cooling stored heat":"Stopped";}
    }
    public TickResult tick(boolean formed,boolean chunksLoaded) {
        if(!chunksLoaded){clearSteamRate();validated=false;status=Status.SUSPENDED;reason="Waiting for reactor chunks";return result(0,0,0,0);}
        if(!formed){clearSteamRate();validated=false;stop();status=Status.UNFORMED;reason="Complete the reactor structure";return result(0,0,0,0);}
        validated=true;
        long produced=boil(rules.boilerMbPerTick),generated=0,burned=0,support=0;
        var s=state;
        if(s.requested){
            String missing=prerequisite(s,false);
            if(missing!=null){
                // No processing-time credit is accumulated during protection, unload or missing input.
                state=runtime(s,s.warmupRemaining,0);status=Status.PAUSED;reason=missing;
            }else if(s.warmupRemaining>0){
                state=runtime(s,s.warmupRemaining-1,0);status=state.warmupRemaining>0?Status.STARTING:Status.RUNNING;
                reason=state.warmupRemaining>0?"Warming magnetic confinement":"Running";
            }else{
                int remainder=s.workRemainder+s.targetPercent;
                if(remainder>=100){
                    if(s.totalBurnUnits>Long.MAX_VALUE-rules.burnUnitsPerCycle
                            ||s.totalHeatGenerated>Long.MAX_VALUE-rules.heatHUPerCycle
                            ||s.totalSupportFE>Long.MAX_VALUE-rules.supportFEPerCycle){
                        state=runtime(s,0,0);status=Status.PAUSED;reason="Accounting limit reached";
                        sampleSteam(produced);
                        return result(produced,0,0,0);
                    }
                    burned=rules.burnUnitsPerCycle;generated=rules.heatHUPerCycle;support=rules.supportFEPerCycle;
                    state=new State(SCHEMA,s.deuteriumUnits-burned,s.tritiumUnits-burned,s.heliumUnits+2*burned,
                            s.waterMb,s.steamMb,s.energyFE-support,s.heatHU+generated,true,0,s.targetPercent,
                            remainder-100,s.totalBurnUnits+burned,s.totalHeatGenerated+generated,s.totalHeatConverted,
                            s.totalSupportFE+support,s.totalIgnitionFE);
                }else state=runtime(s,0,remainder);
                status=Status.RUNNING;reason="Running";
            }
        }else{status=s.heatHU>=rules.heatHUPerSteamMb?Status.COOLING:Status.IDLE;reason=status==Status.COOLING?coolingReason():"Ready to start";}
        produced+=boil(rules.boilerMbPerTick-produced);
        sampleSteam(produced);
        if(!state.requested&&state.heatHU<rules.heatHUPerSteamMb){status=Status.IDLE;String missing=startBlocker();reason=missing==null?"Ready to start":missing;}
        return result(produced,generated,burned,support);
    }
    private State runtime(State s,int warmup,int remainder) {
        return new State(SCHEMA,s.deuteriumUnits,s.tritiumUnits,s.heliumUnits,s.waterMb,s.steamMb,
                s.energyFE,s.heatHU,s.requested,warmup,s.targetPercent,remainder,s.totalBurnUnits,
                s.totalHeatGenerated,s.totalHeatConverted,s.totalSupportFE,s.totalIgnitionFE);
    }
    private long boil(long budget) {
        if(budget<=0)return 0;var s=state;
        long mb=Math.min(budget,Math.min(s.waterMb,Math.min(Math.max(0,rules.steamCapacityMb-s.steamMb),s.heatHU/rules.heatHUPerSteamMb)));
        if(mb==0)return 0;long converted=mb*rules.heatHUPerSteamMb;
        // Converted heat cannot exceed generated heat, so this total is intrinsically bounded.
        state=new State(SCHEMA,s.deuteriumUnits,s.tritiumUnits,s.heliumUnits,s.waterMb-mb,s.steamMb+mb,
                s.energyFE,s.heatHU-converted,s.requested,s.warmupRemaining,s.targetPercent,s.workRemainder,
                s.totalBurnUnits,s.totalHeatGenerated,s.totalHeatConverted+converted,s.totalSupportFE,s.totalIgnitionFE);
        return mb;
    }
    private String prerequisite(State s,boolean ignition) {
        if(s.deuteriumUnits>rules.fuelCapacityMb*UNITS_PER_MB||s.tritiumUnits>rules.fuelCapacityMb*UNITS_PER_MB
                ||s.heliumUnits>rules.heliumCapacityMb*UNITS_PER_MB||s.waterMb>rules.waterCapacityMb
                ||s.steamMb>rules.steamCapacityMb||s.energyFE>rules.energyCapacityFE||s.heatHU>rules.heatCapacityHU)
            return "Stored resources exceed current limits";
        if(s.deuteriumUnits<rules.burnUnitsPerCycle)return "Supply deuterium";
        if(s.tritiumUnits<rules.burnUnitsPerCycle)return "Supply tritium";
        if(s.waterMb<1)return "Supply cooling water";
        if(s.steamMb>=rules.steamCapacityMb)return "Export steam to a turbine";
        if(s.heliumUnits>rules.heliumCapacityMb*UNITS_PER_MB-2*rules.burnUnitsPerCycle)return "Extract helium exhaust";
        if(s.heatHU>rules.heatCapacityHU-rules.heatHUPerCycle)return "Cool stored reactor heat";
        if(s.energyFE<rules.supportFEPerCycle+(ignition?rules.ignitionFE:0))return ignition?"Charge ignition reserve":"Supply confinement power";
        return null;
    }
    private String coolingReason() { return state.waterMb==0?"Supply cooling water":state.steamMb>=rules.steamCapacityMb?"Export steam to a turbine":"Cooling stored heat"; }
    private TickResult result(long steam,long heat,long fuel,long support) { return new TickResult(status,steam,heat,fuel,support); }
    private static boolean positive(long n){return n>0&&n<=MAX_AMOUNT;}
    private static boolean amount(long n){return n>=0&&n<=MAX_AMOUNT;}
}
