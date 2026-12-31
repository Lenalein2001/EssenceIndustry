package com.neolena.essenceindustry.fusion;
import com.neolena.essenceindustry.nuclear.NuclearOwners;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
public final class FusionPort extends BlockEntity {
 private boolean unloaded;
 public FusionPort(BlockPos p,BlockState s){super(FusionReactor.PORT_TILE.get(),p,s);}
 public FusionController host(){return com.neolena.essenceindustry.machine.MachineAvailability.liveServer(this,unloaded)&&NuclearOwners.at(level,worldPosition) instanceof FusionController h&&h.available()&&h.contains(worldPosition)&&h.formed()?h:null;}
 @Override public void onChunkUnloaded(){unloaded=true;if(level!=null)level.invalidateCapabilities(worldPosition);super.onChunkUnloaded();}
 @Override public void onLoad(){unloaded=false;super.onLoad();if(level!=null)level.invalidateCapabilities(worldPosition);}
 public final net.neoforged.neoforge.transfer.energy.EnergyHandler energy=com.neolena.essenceindustry.machine.PortHandlers.energy(()->{var h=host();return h==null?null:h.energyPort(role());});
 public final net.neoforged.neoforge.transfer.ResourceHandler<net.neoforged.neoforge.transfer.fluid.FluidResource> fluids=com.neolena.essenceindustry.machine.PortHandlers.resource(net.neoforged.neoforge.transfer.fluid.FluidResource.EMPTY,()->{var h=host();return h==null?null:h.fluidPort(role());});
 @Override public void setRemoved(){unloaded=true;super.setRemoved();}
 public String role(){return ((FusionPart)getBlockState().getBlock()).kind;}
}
