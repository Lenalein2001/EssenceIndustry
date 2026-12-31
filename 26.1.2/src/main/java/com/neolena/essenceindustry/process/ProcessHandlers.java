package com.neolena.essenceindustry.process;

import java.util.*;
import java.util.function.*;
import net.neoforged.neoforge.transfer.*;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.*;

/** Transactional pipe adapters for a consuming machine's owned batch. Reserved resources are hidden. */
public final class ProcessHandlers {
    private record Slot(ProcessResource key,boolean output){}
    private final OwnedBatch<ProcessResource> batch;
    private final BooleanSupplier available;
    private final SnapshotJournal<OwnedBatch.Snapshot<ProcessResource>> journal;
    private final ResourceHandler<ItemResource> items;
    private final ResourceHandler<FluidResource> fluids;
    private final EnergyHandler energy;

    public ProcessHandlers(OwnedBatch<ProcessResource> batch,List<ProcessResource> inputKeys,
            List<ProcessResource> outputKeys,Runnable changed,BooleanSupplier available) {
        this.batch=Objects.requireNonNull(batch);this.available=Objects.requireNonNull(available);
        Objects.requireNonNull(changed);
        var slots=new ArrayList<Slot>();
        addSlots(slots,inputKeys,batch.inputCapacities(),false);
        addSlots(slots,outputKeys,batch.outputCapacities(),true);
        journal=new SnapshotJournal<>(){
            protected OwnedBatch.Snapshot<ProcessResource> createSnapshot(){return batch.snapshot();}
            protected void revertToSnapshot(OwnedBatch.Snapshot<ProcessResource> snapshot){batch.restore(snapshot);}
            protected void onRootCommit(OwnedBatch.Snapshot<ProcessResource> before){changed.run();}
        };
        items=new Adapter<>(slots.stream().filter(s->s.key().isItem()).toList(),ItemResource.EMPTY,ProcessResource::item,ProcessResource::item);
        fluids=new Adapter<>(slots.stream().filter(s->!s.key().isItem()).toList(),FluidResource.EMPTY,ProcessResource::fluid,ProcessResource::fluid);
        energy=new EnergyHandler(){
            public long getAmountAsLong(){return available.getAsBoolean()?batch.snapshot().energy():0;}
            public long getCapacityAsLong(){return available.getAsBoolean()?batch.energyCapacity():0;}
            public int insert(int amount,TransactionContext transaction){
                TransferPreconditions.checkNonNegative(amount);
                if(amount==0||!available.getAsBoolean())return 0;
                journal.updateSnapshots(transaction);return (int)batch.insertEnergy(amount);
            }
            public int extract(int amount,TransactionContext transaction){TransferPreconditions.checkNonNegative(amount);return 0;}
        };
    }
    private static void addSlots(List<Slot> slots,List<ProcessResource> keys,Map<ProcessResource,Long> capacities,boolean output){
        var unique=new HashSet<ProcessResource>();
        for(var key:keys){
            if(!capacities.containsKey(key)||!unique.add(key))throw new IllegalArgumentException("Unknown or duplicate resource slot");
            slots.add(new Slot(key,output));
        }
    }
    public ResourceHandler<ItemResource> items(){return items;}
    public ResourceHandler<FluidResource> fluids(){return fluids;}
    public EnergyHandler energy(){return energy;}
    private final class Adapter<T extends net.neoforged.neoforge.transfer.resource.Resource> implements ResourceHandler<T> {
        private final List<Slot> slots;
        private final T empty;
        private final Function<ProcessResource,T> unwrap;
        private final Function<T,ProcessResource> wrap;
        Adapter(List<Slot> slots,T empty,Function<ProcessResource,T> unwrap,Function<T,ProcessResource> wrap){this.slots=slots;this.empty=empty;this.unwrap=unwrap;this.wrap=wrap;}
        private boolean valid(int index){return available.getAsBoolean()&&index>=0&&index<slots.size();}
        public int size(){return slots.size();}
        public T getResource(int index){return valid(index)&&getAmountAsLong(index)>0?unwrap.apply(slots.get(index).key()):empty;}
        public long getAmountAsLong(int index){
            if(!valid(index))return 0;var slot=slots.get(index);
            return (slot.output()?batch.snapshot().outputs():batch.snapshot().inputs()).getOrDefault(slot.key(),0L);
        }
        public long getCapacityAsLong(int index,T resource){
            if(!valid(index))return 0;var slot=slots.get(index);
            return (slot.output()?batch.outputCapacities():batch.inputCapacities()).getOrDefault(slot.key(),0L);
        }
        public boolean isValid(int index,T resource){return valid(index)&&!resource.isEmpty()&&slots.get(index).key().equals(wrap.apply(resource));}
        public int insert(int index,T resource,int amount,TransactionContext transaction){
            TransferPreconditions.checkNonEmptyNonNegative(resource,amount);
            if(amount==0||!isValid(index,resource)||slots.get(index).output())return 0;
            journal.updateSnapshots(transaction);return (int)batch.insert(slots.get(index).key(),amount);
        }
        public int extract(int index,T resource,int amount,TransactionContext transaction){
            TransferPreconditions.checkNonEmptyNonNegative(resource,amount);
            if(amount==0||!isValid(index,resource))return 0;
            journal.updateSnapshots(transaction);var slot=slots.get(index);
            return (int)(slot.output()?batch.extractOutput(slot.key(),amount):batch.extractInput(slot.key(),amount));
        }
    }
}
