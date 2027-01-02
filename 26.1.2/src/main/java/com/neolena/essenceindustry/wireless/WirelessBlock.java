package com.neolena.essenceindustry.wireless;

import net.minecraft.core.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;

abstract class WirelessBlock extends Block implements EntityBlock {
    WirelessBlock(Properties props) {
        super(props.strength(3).sound(SoundType.METAL).pushReaction(PushReaction.BLOCK));
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new PowerNode(pos, state); }

    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        if (placer instanceof ServerPlayer player && level.getBlockEntity(pos) instanceof PowerNode node) {
            node.place(player.getUUID());
            if (node.network != null && node.network.owner.equals(player.getUUID())) {
                node.network.ownerName = player.getGameProfile().name();
                node.network.grid.setDirty();
            }
        }
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer sp && level.getBlockEntity(pos) instanceof PowerNode node)
            WirelessSession.open(sp, node);
        return InteractionResult.SUCCESS;
    }
}
