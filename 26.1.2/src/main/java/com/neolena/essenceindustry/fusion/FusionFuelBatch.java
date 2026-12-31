package com.neolena.essenceindustry.fusion;

import com.neolena.essenceindustry.process.BatchClock;

/** A loaded-tick batch ledger. No elapsed-time catch-up, partial products or discarded outputs. */
public final class FusionFuelBatch {
 public enum Kind { SEPARATOR, ACTIVATOR, IRRADIATOR }
 public static final long WATER_CAPACITY=64_000, OUTPUT_CAPACITY=16_000, ENERGY_CAPACITY=20_000_000, LITHIUM_CAPACITY=64;
 public record State(int version,long water,long lithium,long energy,long output,int progress,long paid,boolean held,long completed) {
  public State {if(version!=1||water<0||water>WATER_CAPACITY||lithium<0||lithium>LITHIUM_CAPACITY||energy<0||energy>ENERGY_CAPACITY||output<0||output>OUTPUT_CAPACITY||progress<0||progress>=400||paid<0||paid>2_000_000||completed<0||(!held&&(progress!=0||paid!=0))||held&&progress==0)throw new IllegalArgumentException("Invalid fuel batch state");}
  public static State empty(){return new State(1,0,0,0,0,0,0,false,0);}
 }
 private final Kind kind;private final BatchClock.Definition clock;private State state=State.empty();private String reason="Supply ingredients";
 public FusionFuelBatch(Kind kind){this.kind=java.util.Objects.requireNonNull(kind);clock=new BatchClock.Definition(duration(),cost());}
 public Kind kind(){return kind;}public State snapshot(){return state;}public String reason(){return reason;}
 public int duration(){return kind==Kind.SEPARATOR?200:400;}
 public long cost(){return kind==Kind.SEPARATOR?400_000:kind==Kind.ACTIVATOR?2_000_000:0;}
 public long outputPerBatch(){return kind==Kind.SEPARATOR?10:1000;}
 public void restore(State s){java.util.Objects.requireNonNull(s);BatchClock.validate(clock,new BatchClock.State(s.progress,s.paid));if(kind==Kind.SEPARATOR&&s.lithium!=0||kind!=Kind.SEPARATOR&&s.water!=0)throw new IllegalArgumentException("Mismatched fuel batch");state=s;}
 private static long clamp(long amount,long room){if(amount<0)throw new IllegalArgumentException("Negative transfer");return Math.min(amount,room);}
 public long addWater(long n){n=clamp(n,kind==Kind.SEPARATOR?WATER_CAPACITY-state.water:0);set(state.water+n,state.lithium,state.energy,state.output);return n;}
 public long addLithium(long n){n=clamp(n,kind!=Kind.SEPARATOR?LITHIUM_CAPACITY-state.lithium:0);set(state.water,state.lithium+n,state.energy,state.output);return n;}
 public long takeLithium(long n){n=clamp(n,state.lithium);set(state.water,state.lithium-n,state.energy,state.output);return n;}
 public long addEnergy(long n){n=clamp(n,kind!=Kind.IRRADIATOR?ENERGY_CAPACITY-state.energy:0);set(state.water,state.lithium,state.energy+n,state.output);return n;}
 public long takeOutput(long n){n=clamp(n,state.output);set(state.water,state.lithium,state.energy,state.output-n);return n;}
 private void set(long w,long l,long e,long o){state=new State(1,w,l,e,o,state.progress,state.paid,state.held,state.completed);}
 public void tick(boolean irradiation){
  var s=state;if(s.completed==Long.MAX_VALUE){reason="Batch counter limit reached";return;}if(OUTPUT_CAPACITY-s.output<outputPerBatch()){reason="Extract "+(kind==Kind.SEPARATOR?"deuterium":"tritium");return;}
  if(kind==Kind.IRRADIATOR&&!irradiation){reason="Place against an operating fission reactor";return;}
  if(!s.held&&(kind==Kind.SEPARATOR?s.water<1000:s.lithium<1)){reason=kind==Kind.SEPARATOR?"Supply water":"Supply lithium feedstock";return;}
  var step=BatchClock.advance(clock,new BatchClock.State(s.progress,s.paid),s.energy,true,true);if(step.status()==BatchClock.Status.NEEDS_ENERGY){reason="Supply FE";return;}
  long w=s.water-(!s.held&&kind==Kind.SEPARATOR?1000:0),l=s.lithium-(!s.held&&kind!=Kind.SEPARATOR?1:0);
  boolean done=step.status()==BatchClock.Status.COMPLETE;state=new State(1,w,l,s.energy-step.energyUsed(),s.output+(done?outputPerBatch():0),step.state().progress(),step.state().paid(),!done,done?Math.addExact(s.completed,1):s.completed);reason=done?"Batch complete":"Processing";
 }
}
