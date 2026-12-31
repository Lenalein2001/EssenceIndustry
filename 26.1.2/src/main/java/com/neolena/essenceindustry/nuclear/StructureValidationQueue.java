package com.neolena.essenceindustry.nuclear;
import java.util.*;
import com.neolena.essenceindustry.machine.BudgetedValidationQueue;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
/** Per-server structural work. Legacy Runnable callbacks are coalesced but remain unsliced. */
public final class StructureValidationQueue {
 private static final org.slf4j.Logger LOGGER=com.mojang.logging.LogUtils.getLogger();
 private static final Map<MinecraftServer,BudgetedValidationQueue<BlockEntity>> QUEUES=new WeakHashMap<>();
 public static final int WORK_PER_TICK=4096,WORK_PER_TASK=256;
 public static void request(BlockEntity tile,BudgetedValidationQueue.Task validation){
  if(!(tile.getLevel() instanceof ServerLevel level))return;
  queue(level.getServer()).request(tile,validation,()->!tile.isRemoved()&&tile.getLevel()==level
   &&level.hasChunkAt(tile.getBlockPos())&&level.getBlockEntity(tile.getBlockPos())==tile);
 }
 /** Compatibility: one callback costs one scheduling unit, not a bounded amount of CPU. */
 public static void request(BlockEntity tile,Runnable validation){
  Objects.requireNonNull(validation);
  request(tile,new BudgetedValidationQueue.Task(){public BudgetedValidationQueue.Progress step(int allowance){validation.run();return new BudgetedValidationQueue.Progress(1,true);}});
 }
 public static void cancel(BlockEntity tile){for(var queue:QUEUES.values())queue.cancel(tile);}
 private static BudgetedValidationQueue<BlockEntity> queue(MinecraftServer server){
  return QUEUES.computeIfAbsent(server,k->new BudgetedValidationQueue<>((tile,error)->LOGGER.error("Structure validation failed at {}",tile.getBlockPos(),error)));
 }
 public static void drain(MinecraftServer server){var queue=QUEUES.get(server);if(queue!=null)queue.drain(WORK_PER_TICK,WORK_PER_TASK);}
 /** Compatibility hook; server tick events drain only their own server. */
 public static void drain(){for(var server:List.copyOf(QUEUES.keySet()))drain(server);}
 public static void register(){var bus=net.neoforged.neoforge.common.NeoForge.EVENT_BUS;
  bus.addListener((net.neoforged.neoforge.event.tick.ServerTickEvent.Post e)->drain(e.getServer()));
  bus.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e)->QUEUES.remove(e.getServer()));
 }
 private StructureValidationQueue(){}
}
