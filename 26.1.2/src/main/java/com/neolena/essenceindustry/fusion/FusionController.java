package com.neolena.essenceindustry.fusion;

import com.google.gson.Gson;
import com.mojang.serialization.*;
import com.neolena.essenceindustry.blueprint.*;
import com.neolena.essenceindustry.item.InventoryRecovery;
import com.neolena.essenceindustry.library.SeedDataSafety;
import com.neolena.essenceindustry.nuclear.*;
import com.neolena.essenceindustry.machine.BudgetedValidationQueue;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.component.*;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.*;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.*;
import net.neoforged.neoforge.transfer.*;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.transaction.*;

/** One loaded server ticker owns the reactor ledger; ports never simulate a reaction. */
public final class FusionController extends BlockEntity implements NuclearHost,BlueprintHost {
 private static final Gson JSON=new Gson();
 private static final Map<Level,Set<FusionController>> CLIENTS=new WeakHashMap<>();
 private final FusionProcess process;
 private final boolean stellarator;
 private boolean formed,dirty=true,removed,visualFormed;private long nextAudit,nextSync;private Set<BlockPos> membership=Set.of();private Direction indexedFacing;
 private boolean validationPending;private long structureRevision,validationRetryAt;private Direction validationFacing;
 private String issue="Complete the tokamak using Construction",visualPhase="idle";
 private long visualSteam;
 public long visualSteam(){return visualSteam;}
 private double intensity;private Dynamic<?> recovery;
 private final SnapshotJournal<FusionProcess.State> journal=new SnapshotJournal<>(){
  protected FusionProcess.State createSnapshot(){return process.snapshot();}
  protected void revertToSnapshot(FusionProcess.State s){process.rollback(s);}
  protected void onRootCommit(FusionProcess.State before){setChanged();}
 };
 public FusionController(BlockPos p,BlockState s){super(FusionReactor.TILE.get(),p,s);
  stellarator=s.getBlock() instanceof FusionPart.Stellarator;
  var rules=FusionConfig.rules();
  process=new FusionProcess(stellarator?rules.stellarator():rules);
  if(stellarator)issue="Open Construction to complete the Stellarator";
 }
 public boolean isStellarator(){return stellarator;}
 private List<FusionLayout.Cell> cells(){return stellarator?FusionLayout.stellaratorCells():FusionLayout.cells();}
 private FusionPart part(FusionLayout.Cell c){return stellarator?FusionReactor.stellaratorBlock(c.kind()):FusionReactor.block(c.kind());}
 public FusionProcess process(){return process;}
 public Direction facing(){return getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING);}
 public BlockPos position(BlockPos local){return stellarator?FusionLayout.stellaratorPosition(worldPosition,facing(),local):FusionLayout.position(worldPosition,facing(),local);}
 public BlockPos minimum(){var a=position(stellarator?new BlockPos(2,0,-3):new BlockPos(-1,0,-1));var b=position(stellarator?new BlockPos(40,14,36):new BlockPos(25,8,25));return new BlockPos(Math.min(a.getX(),b.getX()),Math.min(a.getY(),b.getY()),Math.min(a.getZ(),b.getZ()));}
 public BlockPos maximum(){var a=position(stellarator?new BlockPos(2,0,-3):new BlockPos(-1,0,-1));var b=position(stellarator?new BlockPos(40,14,36):new BlockPos(25,8,25));return new BlockPos(Math.max(a.getX(),b.getX()),Math.max(a.getY(),b.getY()),Math.max(a.getZ(),b.getZ()));}
 private boolean loaded(){if(level==null||removed)return false;var a=minimum();var b=maximum();for(int x=a.getX()>>4;x<=b.getX()>>4;x++)for(int z=a.getZ()>>4;z<=b.getZ()>>4;z++)if(!level.hasChunkAt(new BlockPos(x<<4,a.getY(),z<<4)))return false;return true;}
 public boolean available(){return recovery==null&&!removed&&level instanceof ServerLevel&&level.getBlockEntity(worldPosition)==this;}
 @Override public boolean formed(){return formed&&!dirty&&recovery==null&&!removed;}
 @Override public boolean contains(BlockPos p){if(indexedFacing!=facing()){var positions=new HashSet<BlockPos>();for(var c:cells())positions.add(position(c.pos()));membership=Set.copyOf(positions);indexedFacing=facing();}return membership.contains(p);}
 @Override public void partChanged(BlockPos p){if(contains(p)){invalidateStructure();validate();}}
 private void invalidateStructure(){dirty=true;structureRevision++;validationPending=false;validationRetryAt=0;StructureValidationQueue.cancel(this);}
 public boolean validationPending(){return validationPending;}
 public Component issue(){return Component.literal(recovery!=null?"Stored fusion data needs recovery; contents preserved":dirty&&validationPending?"Checking structure":!formed()?issue:process.reason());}
 public boolean canStart(){return available()&&formed()&&loaded()&&process.canStart();}
 public void start(){if(canStart()&&Transaction.getCurrentOpenedTransaction()==null){process.start();setChanged();sync();}}
 public void stop(){if(available()&&Transaction.getCurrentOpenedTransaction()==null){process.stop();setChanged();sync();}}
 public void targetIntensity(int n){if(available()&&n>=1&&n<=100&&Transaction.getCurrentOpenedTransaction()==null){process.targetIntensity(n);setChanged();sync();}}
 @Override public void open(Player p){if(p instanceof ServerPlayer who)who.openMenu(new SimpleMenuProvider((id,inv,player)->new FusionMenu(id,inv,worldPosition),Component.literal(stellarator?"Stellarator":"Tokamak")),b->b.writeBlockPos(worldPosition));}
 public void openPlanner(ServerPlayer p){BlueprintStorage.open(p,this);}
 @Override public BlueprintSettings blueprintSettings(){return stellarator?BlueprintSettings.DEFAULT.type(7,39,40,15):BlueprintSettings.DEFAULT.type(6,27,27,9);}
 @Override public Direction blueprintFacing(){return facing();}
 @Override public boolean blueprintIdle(){return available()&&!process.snapshot().requested()&&process.snapshot().heatHU()==0;}
 @Override public void blueprintChanged(){invalidateStructure();validate();}
 public static List<FusionController> clientTiles(Level l){return List.copyOf(CLIENTS.getOrDefault(l,Set.of()));}
 public double visualIntensity(){return intensity;}
 public String visualPhase(){return visualPhase;}
 private void registerOwner(){if(level!=null&&!level.isClientSide())NuclearOwners.register(level,worldPosition,minimum(),maximum());}
 public void validate(){
  if(validationPending||!available()||!loaded()||level.getGameTime()<validationRetryAt)return;
  registerOwner();validationPending=true;validationFacing=facing();
  long revision=structureRevision;Direction direction=validationFacing;
  StructureValidationQueue.request(this,new BudgetedValidationQueue.Task(){
   private int cursor;private boolean valid=true,aborted;private String why="Ready";
   public BudgetedValidationQueue.Progress step(int allowance){
    if(revision!=structureRevision||!available()||!loaded()||facing()!=direction){aborted=true;return new BudgetedValidationQueue.Progress(0,true);}
    int used=0;
    while(used<allowance&&cursor<cells().size()){
     var c=cells().get(cursor++);var p=position(c.pos());used++;
     if(!level.getBlockState(p).is(part(c))){valid=false;why="Missing "+c.kind().replace('_',' ')+" at "+p.getX()+", "+p.getY()+", "+p.getZ();break;}
    }
    return new BudgetedValidationQueue.Progress(used,!valid||cursor==cells().size());
   }
   public void complete(){
    if(revision!=structureRevision)return;
    validationPending=false;
    if(aborted||!available()||!loaded()||facing()!=direction){dirty=true;return;}
    if(valid&&NuclearOwners.conflict(level,worldPosition,minimum(),maximum())){valid=false;why="Overlaps another formed multiblock";}
    publishValidation(valid,why);
   }
   public void failed(RuntimeException failure){
    if(revision!=structureRevision)return;
    validationPending=false;dirty=true;validationRetryAt=level==null?0:level.getGameTime()+100;
    nextAudit=validationRetryAt;issue="Structure check failed; retrying shortly";
    sync();
   }
  });
 }
 private void publishValidation(boolean valid,String why){
  boolean updateVisual=visualFormed!=valid||(valid&&dirty);
  formed=valid;dirty=false;issue=why;nextAudit=level.getGameTime()+100;
  if(updateVisual){for(var c:cells()){var p=position(c.pos());var s=level.getBlockState(p);if(s.is(part(c))){var next=s.setValue(FusionPart.FORMED,valid);if(valid&&!stellarator)next=next.setValue(FusionPart.SHAPE,c.shape());if(valid)next=next.setValue(BlockStateProperties.HORIZONTAL_FACING,facing());if(next!=s){level.setBlock(p,next,Block.UPDATE_CLIENTS);level.invalidateCapabilities(p);}else if(visualFormed!=valid)level.invalidateCapabilities(p);}}visualFormed=valid;}
  sync();
 }
 public void tick(){
  if(!available()||Transaction.getCurrentOpenedTransaction()!=null)return;
  if(validationFacing!=null&&validationFacing!=facing()){invalidateStructure();validationFacing=facing();}
  if(!loaded()){if(!dirty||validationPending)invalidateStructure();process.tick(false,false);issue="Waiting for reactor chunks";if(level.getGameTime()>=nextSync)sync();return;}
  if(dirty||level.getGameTime()>=nextAudit)validate();
  var before=process.snapshot();process.tick(formed(),true);if(!before.equals(process.snapshot()))setChanged();
  if(level.getGameTime()>=nextSync)sync();
 }
 private boolean transferReady(){return available()&&formed()&&loaded();}
 @Override public EnergyDirection energyDirection(String role){return EnergyDirection.INPUT;}
 @Override public ResourceHandler<ItemResource> itemPort(String role){return null;}
 private final EnergyHandler energy=new EnergyHandler(){
  public long getAmountAsLong(){return process.snapshot().energyFE();}public long getCapacityAsLong(){return process.rules().energyCapacityFE();}
  public int insert(int n,TransactionContext tx){TransferPreconditions.checkNonNegative(n);if(!transferReady())return 0;journal.updateSnapshots(tx);return (int)process.addEnergy(n);}
  public int extract(int n,TransactionContext tx){TransferPreconditions.checkNonNegative(n);return 0;}
 };
 @Override public EnergyHandler energyPort(String role){return role.equals("igniter")?energy:null;}
 private FluidResource resource(int slot){return FluidResource.of(switch(slot){case 0->FusionFluids.fluid("deuterium");case 1->FusionFluids.fluid("tritium");case 2->Fluids.WATER;case 3->NuclearSteam.STEAM.get();default->FusionFluids.fluid("helium");});}
 private long amount(int slot){var s=process.snapshot();return switch(slot){case 0->s.deuteriumUnits()/1000;case 1->s.tritiumUnits()/1000;case 2->s.waterMb();case 3->s.steamMb();default->s.heliumUnits()/1000;};}
 private long capacity(int slot){var r=process.rules();return switch(slot){case 0,1->r.fuelCapacityMb();case 2->r.waterCapacityMb();case 3->r.steamCapacityMb();default->r.heliumCapacityMb();};}
 @Override public ResourceHandler<FluidResource> fluidPort(String role){if(!role.equals("injector")&&!role.equals("thermal_port"))return null;int first=role.equals("injector")?0:2,count=role.equals("injector")?2:3;
  return new ResourceHandler<>(){
   private boolean valid(int i){return i>=0&&i<count&&transferReady();}public int size(){return count;}
   public FluidResource getResource(int i){return valid(i)&&amount(first+i)>0?resource(first+i):FluidResource.EMPTY;}
   public long getAmountAsLong(int i){return valid(i)?amount(first+i):0;}
   public long getCapacityAsLong(int i,FluidResource r){return valid(i)?capacity(first+i):0;}
   public boolean isValid(int i,FluidResource r){return valid(i)&&resource(first+i).equals(r);}
   public int insert(int i,FluidResource r,int n,TransactionContext tx){TransferPreconditions.checkNonEmptyNonNegative(r,n);if(!isValid(i,r)||first+i>2)return 0;journal.updateSnapshots(tx);return (int)switch(first+i){case 0->process.addDeuterium(n);case 1->process.addTritium(n);default->process.addWater(n);};}
   public int extract(int i,FluidResource r,int n,TransactionContext tx){TransferPreconditions.checkNonEmptyNonNegative(r,n);if(!isValid(i,r)||first+i<3)return 0;journal.updateSnapshots(tx);return (int)(first+i==3?process.extractSteam(n):process.extractHelium(n));}
  };
 }
 private Dynamic<?> payload(){return recovery!=null?recovery:new Dynamic<>(NbtOps.INSTANCE,StringTag.valueOf(JSON.toJson(process.snapshot())));}
 private void readPayload(Dynamic<?> raw){try{process.restore(JSON.fromJson(raw.asString().getOrThrow(),FusionProcess.State.class));recovery=null;}catch(RuntimeException ex){recovery=raw;}invalidateStructure();}
 public boolean safeToMove(){return BlueprintStorage.safeToMove(this)&&Transaction.getCurrentOpenedTransaction()==null&&InventoryRecovery.safe(payload());}
 public boolean hasContents(){return recovery!=null||!process.snapshot().equals(FusionProcess.State.empty());}
 @Override protected void collectImplicitComponents(DataComponentMap.Builder data){super.collectImplicitComponents(data);InventoryRecovery.collect(data,"fusion",payload());}
 @Override protected void applyImplicitComponents(DataComponentGetter data){super.applyImplicitComponents(data);var raw=InventoryRecovery.read(data,"fusion",level==null?SeedDataSafety.builtinLookup():level.registryAccess());if(raw!=null)readPayload(raw);}
 @Override protected void saveAdditional(ValueOutput out){super.saveAdditional(out);out.store("fusion",Codec.PASSTHROUGH,payload());}
 @Override protected void loadAdditional(ValueInput in){super.loadAdditional(in);if(in.getBooleanOr("visual",false)){formed=in.getBooleanOr("formed",false);dirty=false;visualSteam=in.getLongOr("steamRate",0);intensity=in.getDoubleOr("intensity",0);visualPhase=in.getStringOr("phase","idle");return;}in.read("fusion",Codec.PASSTHROUGH).ifPresent(this::readPayload);}
 @Override public CompoundTag getUpdateTag(HolderLookup.Provider lookup){var t=new CompoundTag();t.putBoolean("visual",true);if(stellarator)t.putLong("steamRate",process.steamRateUnits()/1000);t.putBoolean("formed",visualFormed);var status=process.status();String phase=switch(status){case RUNNING->"running";case STARTING->"starting";case PAUSED->"warning";case COOLING->"shutdown";default->"idle";};double glow=switch(status){case RUNNING->process.snapshot().targetPercent()/100d;case STARTING->1-process.snapshot().warmupRemaining()/(double)Math.max(1,process.rules().warmupTicks());case COOLING->Math.min(1,process.snapshot().heatHU()/(double)process.rules().heatCapacityHU());default->0;};t.putString("phase",phase);t.putDouble("intensity",glow);return t;}
 @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this);}
 private void sync(){if(level!=null&&!level.isClientSide()){level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),Block.UPDATE_CLIENTS);nextSync=level.getGameTime()+5;}}
 @Override public void onLoad(){super.onLoad();removed=false;if(level!=null&&level.isClientSide())CLIENTS.computeIfAbsent(level,k->Collections.newSetFromMap(new WeakHashMap<>())).add(this);else{registerOwner();BlueprintAutomation.loaded(this);}}
 private void unload(){removed=true;invalidateStructure();BlueprintAutomation.unloaded(this);if(level!=null){NuclearOwners.unregister(level,worldPosition);var c=CLIENTS.get(level);if(c!=null)c.remove(this);}}
 @Override public void onChunkUnloaded(){unload();super.onChunkUnloaded();}
 @Override public void setRemoved(){unload();super.setRemoved();}
 @Override public void preRemoveSideEffects(BlockPos p,BlockState s){BlueprintStorage.drop(this);if(visualFormed&&level!=null&&!level.isClientSide())for(var c:cells()){var q=position(c.pos());if(level.hasChunkAt(q)){var state=level.getBlockState(q);if(state.is(part(c)))level.setBlock(q,state.setValue(FusionPart.FORMED,false),Block.UPDATE_CLIENTS);}}super.preRemoveSideEffects(p,s);}
}
