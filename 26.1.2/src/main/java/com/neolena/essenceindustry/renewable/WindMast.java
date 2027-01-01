package com.neolena.essenceindustry.renewable;

import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;

final class WindMast extends Block {
    static final IntegerProperty PART = IntegerProperty.create("part", 1, 4);
    private static final VoxelShape[] SHAPES = { Shapes.empty(), box(4,0,4,12,16,12),
            box(4.5,0,4.5,11.5,16,11.5), box(5,0,5,11,16,11), box(3.5,0,1,12.5,12,16) };

    WindMast(Properties properties) {
        super(properties.strength(3).sound(SoundType.METAL).noOcclusion().noLootTable().pushReaction(PushReaction.BLOCK));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(PART, GeneratorBlock.FACING);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        if (state.getValue(PART) == 4 && state.getValue(GeneratorBlock.FACING).getAxis() == Direction.Axis.X)
            return box(0,0,3.5,16,12,12.5);
        return SHAPES[state.getValue(PART)];
    }

    static boolean matches(BlockState state, int index) {
        return state.is(Renewables.MAST.get()) && state.getValue(PART) == index;
    }

    static boolean room(BlockPlaceContext context, Direction face) {
        var level = context.getLevel();
        var pos = context.getClickedPos();
        if (level.isOutsideBuildHeight(pos.above(7))) return false;
        for (int i = 1; i <= 4; i++) {
            var next = pos.above(i);
            if (!level.isEmptyBlock(next) || !level.getWorldBorder().isWithinBounds(next)) return false;
            if (context.getPlayer() != null && !context.getPlayer().mayUseItemAt(next, Direction.UP, context.getItemInHand()))
                return false;
        }
        // Include the neighboring rotor's reach even when its mast is outside our sweep.
        var side = face.getClockWise();
        for (int dx = -6; dx <= 6; dx++) {
            var other = pos.relative(side, dx);
            if (!level.hasChunkAt(other)) continue;
            for (int dy = -6; dy <= 6; dy++) {
                int distanceSquared = dx * dx + dy * dy;
                if (distanceSquared > 44) continue;
                var neighbor = level.getBlockState(other.above(dy));
                if (!neighbor.is(Renewables.WIND.get()) || neighbor.getValue(GeneratorBlock.FACING) != face) continue;
                // Two 53/16 blades reach 6.625 blocks together. A 38/16 legacy blade brings it down to 5.6875.
                if (neighbor.getValue(GeneratorBlock.Turbine.LARGE) || distanceSquared <= 32) return false;
            }
        }
        return clear(level, pos, face, true);
    }

    static boolean clear(Level level, BlockPos pos, Direction face, boolean large) {
        int reach = large ? 3 : 2;
        var side = face.getClockWise();
        for (int y = 4 - reach; y <= 4 + reach; y++) {
            for (int x = -reach; x <= reach; x++) {
                if (x == 0 && y <= 4) continue;
                if (large && Math.abs(x) == 3 && Math.abs(y - 4) == 3) continue;
                var cell = pos.above(y).relative(side, x);
                if (!level.hasChunkAt(cell) || !level.isEmptyBlock(cell)) return false;
            }
        }
        return true;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                        Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel && level.getBlockEntity(pos.below(state.getValue(PART))) instanceof GeneratorTile tile)
            tile.inspect(player);
        return InteractionResult.SUCCESS;
    }

    @Override public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        var base = pos.below(state.getValue(PART));
        if (!level.isClientSide() && player.getAbilities().instabuild && level.getBlockState(base).is(Renewables.WIND.get()))
            level.removeBlock(base, false);
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        var base = pos.below(state.getValue(PART));
        if (level.getBlockState(base).is(Renewables.WIND.get())) level.destroyBlock(base, true);
        super.affectNeighborsAfterRemoval(state, level, pos, moved);
    }

    @Override protected ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean data) {
        return new ItemStack(Renewables.WIND.get());
    }
}
