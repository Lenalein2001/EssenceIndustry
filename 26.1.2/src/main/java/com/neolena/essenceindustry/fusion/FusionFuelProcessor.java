package com.neolena.essenceindustry.fusion;
import com.google.gson.Gson;
import com.mojang.serialization.*;
import com.neolena.essenceindustry.item.InventoryRecovery;
import com.neolena.essenceindustry.process.*;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.neolena.essenceindustry.library.SeedDataSafety;
import com.neolena.essenceindustry.nuclear.*;
import net.minecraft.core.*;
import net.minecraft.core.component.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.*;
import net.neoforged.neoforge.transfer.*;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.transaction.*;

/** Pipe-accessible fuel acquisition. One durable batch; no work occurs from transfer queries. */
public final class FusionFuelProcessor extends BlockEntity {
 private static final Gson JSON=new Gson();
 private final FusionFuelWork batch;private Dynamic<?> recovery;private boolean unloaded;
 private final SnapshotJournal<OwnedBatch.Snapshot<ProcessResource>> journal=new SnapshotJournal<>(){
  protected OwnedBatch.Snapshot<ProcessResource> createSnapshot(){return batch.processSnapshot();}
  protected void revertToSnapshot(OwnedBatch.Snapshot<ProcessResource> s){batch.restore(s);}
  protected void onRootCommit(OwnedBatch.Snapshot<ProcessResource> before){setChanged();}
 };
 public FusionFuelProcessor(BlockPos p,BlockState s){super(FusionFuelProcessing.TILE.get(),p,s);batch=new FusionFuelWork(((FusionFuelProcessing.Machine)s.getBlock()).kind);}
 public FusionFuelWork batch(){return batch;}
 public boolean available(){return recovery==null&&com.neolena.essenceindustry.machine.MachineAvailability.liveServer(this,unloaded);}
 public boolean irradiated(){if(!available())return false;for(var direction:Direction.values()){var p=worldPosition.relative(direction);if(!level.hasChunkAt(p))continue;var host=NuclearOwners.at(level,p);if(host instanceof ReactorTile r&&r.available()&&r.formed()&&r.running()&&r.core().enabled()&&!r.core().tripped()&&r.core().rods()<100&&reactorLoaded(r))return true;}return false;}
 private boolean reactorLoaded(ReactorTile r){var a=r.minimum();var b=r.maximum();for(int x=a.getX()>>4;x<=b.getX()>>4;x++)for(int z=a.getZ()>>4;z<=b.getZ()>>4;z++)if(!level.hasChunkAt(new BlockPos(x<<4,a.getY(),z<<4)))return false;return true;}
 public void tick(){if(!available()||Transaction.getCurrentOpenedTransaction()!=null)return;var before=batch.snapshot();batch.tick((ServerLevel)level,batch.kind()==FusionFuelBatch.Kind.IRRADIATOR&&irradiated());if(!before.equals(batch.snapshot()))setChanged();}
 public String status(){if(recovery!=null)return "Stored fuel batch needs recovery; contents preserved";var s=batch.snapshot();return batch.reason()+" | "+s.progress()+"/"+batch.duration()+" ticks | "+s.output()+" mB "+(batch.kind()==FusionFuelBatch.Kind.SEPARATOR?"deuterium":"tritium")+" | "+s.energy()+" FE";}
 private FluidResource output(){return FluidResource.of(FusionFluids.fluid(batch.kind()==FusionFuelBatch.Kind.SEPARATOR?"deuterium":"tritium"));}
 public ResourceHandler<FluidResource> fluids(){return fluids;}
 private final ResourceHandler<FluidResource> fluids=new ResourceHandler<>(){
  private boolean valid(int i){return available()&&i>=0&&i<size();}private boolean water(int i){return batch.kind()==FusionFuelBatch.Kind.SEPARATOR&&i==0;}
  public int size(){return batch.kind()==FusionFuelBatch.Kind.SEPARATOR?2:1;}
  public FluidResource getResource(int i){return valid(i)&&getAmountAsLong(i)>0?(water(i)?FluidResource.of(Fluids.WATER):output()):FluidResource.EMPTY;}
  public long getAmountAsLong(int i){return valid(i)?(water(i)?batch.snapshot().water():batch.snapshot().output()):0;}
  public long getCapacityAsLong(int i,FluidResource r){return valid(i)?(water(i)?FusionFuelBatch.WATER_CAPACITY:FusionFuelBatch.OUTPUT_CAPACITY):0;}
  public boolean isValid(int i,FluidResource r){return valid(i)&&(water(i)?FluidResource.of(Fluids.WATER):output()).equals(r);}
  public int insert(int i,FluidResource r,int n,TransactionContext tx){TransferPreconditions.checkNonEmptyNonNegative(r,n);if(!isValid(i,r)||!water(i))return 0;journal.updateSnapshots(tx);return (int)batch.addWater(n);}
  public int extract(int i,FluidResource r,int n,TransactionContext tx){TransferPreconditions.checkNonEmptyNonNegative(r,n);if(!isValid(i,r)||water(i))return 0;journal.updateSnapshots(tx);return (int)batch.takeOutput(n);}
 };
 public ResourceHandler<ItemResource> items(){return items;}
 private final ResourceHandler<ItemResource> items=new ResourceHandler<>(){
  private boolean valid(int i){return i==0&&available()&&batch.kind()!=FusionFuelBatch.Kind.SEPARATOR;}
  public int size(){return 1;}public ItemResource getResource(int i){return valid(i)&&batch.snapshot().lithium()>0?ItemResource.of(FusionFuelProcessing.LITHIUM.get()):ItemResource.EMPTY;}
  public long getAmountAsLong(int i){return valid(i)?batch.snapshot().lithium():0;}
  public long getCapacityAsLong(int i,ItemResource r){return valid(i)?FusionFuelBatch.LITHIUM_CAPACITY:0;}
  public boolean isValid(int i,ItemResource r){return valid(i)&&r.equals(ItemResource.of(FusionFuelProcessing.LITHIUM.get()));}
  public int insert(int i,ItemResource r,int n,TransactionContext tx){TransferPreconditions.checkNonEmptyNonNegative(r,n);if(!isValid(i,r))return 0;journal.updateSnapshots(tx);return (int)batch.addLithium(n);}
  public int extract(int i,ItemResource r,int n,TransactionContext tx){TransferPreconditions.checkNonEmptyNonNegative(r,n);if(!isValid(i,r))return 0;journal.updateSnapshots(tx);return (int)batch.takeLithium(n);}
 };
 public EnergyHandler energy(){return energy;}
 private final EnergyHandler energy=new EnergyHandler(){
  public long getAmountAsLong(){return available()?batch.snapshot().energy():0;}public long getCapacityAsLong(){return batch.kind()==FusionFuelBatch.Kind.IRRADIATOR?0:FusionFuelBatch.ENERGY_CAPACITY;}
  public int insert(int n,TransactionContext tx){TransferPreconditions.checkNonNegative(n);if(!available())return 0;journal.updateSnapshots(tx);return (int)batch.addEnergy(n);}
  public int extract(int n,TransactionContext tx){TransferPreconditions.checkNonNegative(n);return 0;}
 };
 private record Saved(String kind,OwnedBatch.Snapshot<ProcessResource> process) {
  static final Codec<Saved> CODEC=RecordCodecBuilder.create(i->i.group(Codec.STRING.fieldOf("kind").forGetter(Saved::kind),ProcessCodecs.SNAPSHOT.fieldOf("process").forGetter(Saved::process)).apply(i,Saved::new));
 }
 private Dynamic<?> payload(){
  if(recovery!=null)return recovery;
  var ops=SeedDataSafety.ops(level==null?SeedDataSafety.builtinLookup():level.registryAccess());
  return new Dynamic<>(ops,Saved.CODEC.encodeStart(ops,new Saved(batch.kind().name(),batch.processSnapshot())).getOrThrow());
 }
 private void readPayload(Dynamic<?> raw){try{
  if(raw.asString().result().isPresent())batch.restoreLegacy(JSON.fromJson(raw.asString().getOrThrow(),FusionFuelBatch.State.class));
  else {
   var ops=SeedDataSafety.ops(level==null?SeedDataSafety.builtinLookup():level.registryAccess());
   var saved=Saved.CODEC.parse(ops,raw.convert(ops).getValue()).getOrThrow();
   if(!saved.kind().equals(batch.kind().name()))throw new IllegalArgumentException("Fuel machine kind mismatch");
   batch.restore(saved.process());
  }
  recovery=null;
 }catch(RuntimeException e){recovery=raw;}}
 public boolean hasContents(){return recovery!=null||!batch.empty();}
 public boolean safeToMove(){return Transaction.getCurrentOpenedTransaction()==null&&InventoryRecovery.safe(payload());}
 @Override protected void collectImplicitComponents(DataComponentMap.Builder data){super.collectImplicitComponents(data);InventoryRecovery.collect(data,"fusionFuel",payload());}
 @Override protected void applyImplicitComponents(DataComponentGetter data){super.applyImplicitComponents(data);var raw=InventoryRecovery.read(data,"fusionFuel",level==null?SeedDataSafety.builtinLookup():level.registryAccess());if(raw!=null)readPayload(raw);}
 @Override protected void saveAdditional(ValueOutput out){super.saveAdditional(out);out.store("fusionFuel",Codec.PASSTHROUGH,payload());}
 @Override public void onLoad(){super.onLoad();unloaded=false;}
 @Override public void onChunkUnloaded(){unloaded=true;super.onChunkUnloaded();}
 @Override protected void loadAdditional(ValueInput in){super.loadAdditional(in);in.read("fusionFuel",Codec.PASSTHROUGH).ifPresent(this::readPayload);}
}
