package com.neolena.essenceindustry.fusion;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;

/** Server-owned telemetry and bounded commands; no client simulation or hidden inventory slots. */
public final class FusionMenu extends AbstractContainerMenu {
 private static final int LONG_BASE=24,TEXT_BASE=128,TEXT_LIMIT=160;
 private final FusionController controller;
 private final BlockPos position;
 private final ContainerData data=new SimpleContainerData(TEXT_BASE+TEXT_LIMIT);
 private int syncTicks;
 public FusionMenu(int id,Inventory inventory,RegistryFriendlyByteBuf buffer){this(id,inventory,buffer.readBlockPos());}
 public FusionMenu(int id,Inventory inventory,BlockPos position){
  super(FusionReactor.MENU.get(),id);this.position=position.immutable();
  controller=!inventory.player.level().isClientSide()&&inventory.player.level().getBlockEntity(position) instanceof FusionController c?c:null;
  if(!inventory.player.level().isClientSide()&&controller==null)throw new IllegalArgumentException("Fusion menu requires a live controller");
  addDataSlots(data);if(controller!=null)sync();
 }
 private void scalar(int index,int value){data.set(index*2,value&65535);data.set(index*2+1,value>>>16);}
 private int scalar(int index){return (data.get(index*2)&65535)|(data.get(index*2+1)&65535)<<16;}
 private void amount(int index,long value){for(int i=0;i<4;i++)data.set(LONG_BASE+index*4+i,(int)(value>>>(16*i))&65535);}
 private long amount(int index){long value=0;for(int i=0;i<4;i++)value|=(data.get(LONG_BASE+index*4+i)&65535L)<<(16*i);return value;}
 private void sync(){
  var process=controller.process();var s=process.snapshot();var r=process.rules();scalar(0,controller.formed()?1:0);scalar(1,process.status().ordinal());
  scalar(2,s.targetPercent());scalar(3,s.warmupRemaining());scalar(4,controller.canStart()?1:0);scalar(6,s.requested()?1:0);scalar(7,controller.isStellarator()?1:0);
  long[] values={s.deuteriumUnits(),s.tritiumUnits(),s.waterMb(),s.steamMb(),s.heliumUnits(),s.energyFE(),r.fuelCapacityMb()*1000,r.waterCapacityMb(),r.steamCapacityMb(),r.heliumCapacityMb()*1000,r.energyCapacityFE(),r.ignitionFE(),r.supportFEPerCycle(),r.heatHUPerCycle(),r.boilerMbPerTick(),r.heatHUPerSteamMb(),s.totalBurnUnits(),s.totalHeatGenerated(),s.heatHU(),r.heatCapacityHU(),r.burnUnitsPerCycle(),s.totalHeatConverted(),controller.formed()?process.steamRateUnits():0};
  for(int i=0;i<values.length;i++)amount(i,values[i]);
  String issue=controller.issue().getString();
  if(controller.formed()&&!s.requested()){
   String blocker=process.startBlocker();
   if(blocker!=null)issue=blocker;
  }
  int length=Math.min(issue.length(),TEXT_LIMIT);if(length>0&&Character.isHighSurrogate(issue.charAt(length-1)))length--;
  scalar(5,length);for(int i=0;i<TEXT_LIMIT;i++)data.set(TEXT_BASE+i,i<length?issue.charAt(i):0);
 }
 public boolean stellarator(){return scalar(7)!=0;}
 public boolean formed(){return scalar(0)!=0;}public int phase(){return Math.clamp(scalar(1),0,6);}public int target(){return Math.clamp(scalar(2),1,100);}public int warmup(){return Math.max(0,scalar(3));}public boolean canStart(){return scalar(4)!=0;}
 public long deuterium(){return amount(0);}public long tritium(){return amount(1);}public long water(){return amount(2);}public long steam(){return amount(3);}public long helium(){return amount(4);}public long energy(){return amount(5);}
 public long fuelCapacity(){return amount(6);}public long waterCapacity(){return amount(7);}public long steamCapacity(){return amount(8);}public long heliumCapacity(){return amount(9);}public long energyCapacity(){return amount(10);}
 public long ignitionCost(){return amount(11);}public long supportPerCycle(){return amount(12);}public long heatPerCycle(){return amount(13);}public long boilerCapacity(){return amount(14);}public long heatPerSteamMb(){return amount(15);}public long totalCycles(){return amount(16);}public long totalHeat(){return amount(17);}
 public boolean requested(){return scalar(6)!=0;}public long storedHeat(){return amount(18);}public long heatCapacity(){return amount(19);}public long burnUnitsPerCycle(){return amount(20);}public long totalHeatConverted(){return amount(21);}
 public long steamRateUnits(){return amount(22);}
 public Component issue(){int length=Math.clamp(scalar(5),0,TEXT_LIMIT);var out=new StringBuilder(length);for(int i=0;i<length;i++)out.append((char)(data.get(TEXT_BASE+i)&65535));return Component.literal(out.toString());}
 public BlockPos position(){return position;}
 @Override public void broadcastChanges(){if(controller!=null&&++syncTicks>=5){syncTicks=0;sync();}super.broadcastChanges();}
 @Override public boolean clickMenuButton(Player player,int id){
  if(controller==null||!stillValid(player)||!player.mayBuild())return false;
  switch(id){case 0->controller.start();case 1->controller.stop();case 2->controller.targetIntensity(Math.max(1,target()-1));case 3->controller.targetIntensity(Math.min(100,target()+1));case 4->controller.targetIntensity(Math.max(1,target()-10));case 5->controller.targetIntensity(Math.min(100,target()+10));case 10->{if(player instanceof net.minecraft.server.level.ServerPlayer server)controller.openPlanner(server);}default->{return false;}}
  sync();super.broadcastChanges();return true;
 }
 @Override public boolean stillValid(Player player){return !player.isRemoved()&&player.level().hasChunkAt(position)&&player.level().getBlockEntity(position) instanceof FusionController actual&&(controller==null||actual==controller)&&!actual.isRemoved()&&player.distanceToSqr(position.getX()+.5,position.getY()+.5,position.getZ()+.5)<=64;}
 @Override public ItemStack quickMoveStack(Player player,int index){return ItemStack.EMPTY;}
}
