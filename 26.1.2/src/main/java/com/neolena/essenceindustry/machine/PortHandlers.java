package com.neolena.essenceindustry.machine;

import java.util.function.Supplier;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.TransferPreconditions;
import net.neoforged.neoforge.transfer.resource.Resource;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

/** Stable port endpoints. Resolve the current owner on every call, including cached handles. */
public final class PortHandlers {
    public static <R extends Resource> ResourceHandler<R> resource(R empty, Supplier<ResourceHandler<R>> resolve) {
        return new ResourceHandler<>() {
            private boolean valid(ResourceHandler<R> target, int slot) { return target != null && slot >= 0 && slot < target.size(); }
            public int size() { var t=resolve.get(); return t==null?0:t.size(); }
            public R getResource(int slot) { var t=resolve.get(); return valid(t,slot)?t.getResource(slot):empty; }
            public long getAmountAsLong(int slot) { var t=resolve.get(); return valid(t,slot)?t.getAmountAsLong(slot):0; }
            public long getCapacityAsLong(int slot,R resource) { var t=resolve.get(); return valid(t,slot)?t.getCapacityAsLong(slot,resource):0; }
            public boolean isValid(int slot,R resource) { var t=resolve.get(); return valid(t,slot)&&t.isValid(slot,resource); }
            public int insert(int slot,R resource,int amount,TransactionContext tx) {
                TransferPreconditions.checkNonEmptyNonNegative(resource,amount);var t=resolve.get();return valid(t,slot)?t.insert(slot,resource,amount,tx):0;
            }
            public int extract(int slot,R resource,int amount,TransactionContext tx) {
                TransferPreconditions.checkNonEmptyNonNegative(resource,amount);var t=resolve.get();return valid(t,slot)?t.extract(slot,resource,amount,tx):0;
            }
        };
    }
    public static EnergyHandler energy(Supplier<EnergyHandler> resolve) {
        return new EnergyHandler() {
            public long getAmountAsLong(){var t=resolve.get();return t==null?0:t.getAmountAsLong();}
            public long getCapacityAsLong(){var t=resolve.get();return t==null?0:t.getCapacityAsLong();}
            public int insert(int amount,TransactionContext tx){TransferPreconditions.checkNonNegative(amount);var t=resolve.get();return t==null?0:t.insert(amount,tx);}
            public int extract(int amount,TransactionContext tx){TransferPreconditions.checkNonNegative(amount);var t=resolve.get();return t==null?0:t.extract(amount,tx);}
        };
    }
    private PortHandlers() {}
}
