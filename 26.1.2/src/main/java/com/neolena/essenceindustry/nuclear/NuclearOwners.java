package com.neolena.essenceindustry.nuclear;

import java.lang.ref.WeakReference;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Chunk-local broad phase with exact member ownership; queries never load chunks. */
public final class NuclearOwners {
 private record Bounds(BlockPos min,BlockPos max){
  boolean has(BlockPos p){return p.getX()>=min.getX()&&p.getX()<=max.getX()&&p.getY()>=min.getY()&&p.getY()<=max.getY()&&p.getZ()>=min.getZ()&&p.getZ()<=max.getZ();}
  boolean intersects(Bounds b){return min.getX()<=b.max.getX()&&max.getX()>=b.min.getX()&&min.getY()<=b.max.getY()&&max.getY()>=b.min.getY()&&min.getZ()<=b.max.getZ()&&max.getZ()>=b.min.getZ();}
 }
 private record Registration(Bounds bounds,WeakReference<BlockEntity> owner){}
 private static final Comparator<BlockPos> ORDER=Comparator.comparingInt((BlockPos p)->p.getX()).thenComparingInt(p->p.getY()).thenComparingInt(p->p.getZ());
 private static final Map<Level,Map<BlockPos,Registration>> OWNERS=new WeakHashMap<>();
 private static final Map<Level,Map<Long,Set<BlockPos>>> INDEX=new WeakHashMap<>();
 public static synchronized void register(Level level,BlockPos controller,BlockPos min,BlockPos max){
  // A replaced tile must explicitly register its own footprint; stale bounds cannot bind to it.
  var tile=loadedTile(level,controller);
  if(!(tile instanceof NuclearHost)||tile.isRemoved()||tile.getLevel()!=level){unregister(level,controller);return;}
  var bounds=new Bounds(min.immutable(),max.immutable());var old=OWNERS.getOrDefault(level,Map.of()).get(controller);
  if(old!=null&&old.bounds().equals(bounds)&&old.owner().get()==tile)return;
  unregister(level,controller);
  OWNERS.computeIfAbsent(level,k->new HashMap<>()).put(controller.immutable(),new Registration(bounds,new WeakReference<>(tile)));
  var chunks=INDEX.computeIfAbsent(level,k->new HashMap<>());
  for(int x=min.getX()>>4;x<=max.getX()>>4;x++)for(int z=min.getZ()>>4;z<=max.getZ()>>4;z++)chunks.computeIfAbsent(ChunkPos.pack(x,z),k->new HashSet<>()).add(controller.immutable());
 }
 public static synchronized void unregister(Level level,BlockPos controller){
  var owners=OWNERS.get(level);var old=owners==null?null:owners.remove(controller);if(old==null)return;
  var bounds=old.bounds();var chunks=INDEX.get(level);
  if(chunks!=null)for(int x=bounds.min.getX()>>4;x<=bounds.max.getX()>>4;x++)for(int z=bounds.min.getZ()>>4;z<=bounds.max.getZ()>>4;z++){
   long key=ChunkPos.pack(x,z);var set=chunks.get(key);if(set!=null){set.remove(controller);if(set.isEmpty())chunks.remove(key);}
  }
  if(owners.isEmpty())OWNERS.remove(level);if(chunks!=null&&chunks.isEmpty())INDEX.remove(level);
 }
 /** Read existing instances only: Level.getBlockEntity may manufacture a replacement for a removed tile. */
 private static BlockEntity loadedTile(Level level,BlockPos controller){return level.hasChunkAt(controller)?level.getChunkAt(controller).getBlockEntities().get(controller):null;}
 private static NuclearHost host(Level level,BlockPos controller){
  var registration=OWNERS.getOrDefault(level,Map.of()).get(controller);
  var tile=registration==null?null:registration.owner().get();
  if(tile==null||tile.isRemoved()||tile.getLevel()!=level||loadedTile(level,controller)!=tile){unregister(level,controller);return null;}
  return tile instanceof NuclearHost h?h:null;
 }
 private static List<BlockPos> candidates(Level level,BlockPos position){
  return INDEX.getOrDefault(level,Map.of()).getOrDefault(ChunkPos.pack(position),Set.of()).stream().sorted(ORDER).toList();
 }
 public static synchronized NuclearHost at(Level level,BlockPos position){
  NuclearHost fallback=null;
  for(var controller:candidates(level,position)){
   var entry=OWNERS.getOrDefault(level,Map.of()).get(controller);if(entry==null||!entry.bounds().has(position))continue;
   var owner=host(level,controller);if(owner==null||!owner.contains(position))continue;
   if(owner.formed())return owner;if(fallback==null)fallback=owner;
  }
  return fallback;
 }
 public static synchronized void changed(Level level,BlockPos position){
  for(var controller:candidates(level,position)){var owner=host(level,controller);if(owner!=null&&owner.contains(position))owner.partChanged(position);}
 }
 /** Keep the existing conservative reserved-volume policy; exact membership governs transfers only. */
 public static synchronized boolean conflict(Level level,BlockPos controller,BlockPos min,BlockPos max){
  var candidate=new Bounds(min,max);
  for(var entry:List.copyOf(OWNERS.getOrDefault(level,Map.of()).entrySet()))if(!entry.getKey().equals(controller)&&entry.getValue().bounds().intersects(candidate)){
   var owner=host(level,entry.getKey());if(owner!=null&&owner.formed())return true;
  }
  return false;
 }
 private NuclearOwners(){}
}
