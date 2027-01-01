package com.neolena.essenceindustry.renewable;

import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;

class GeneratorBlock extends Block implements EntityBlock {
    static final EnumProperty<Direction> FACING = HorizontalDirectionalBlock.FACING;
    static final BooleanProperty ACTIVE = BooleanProperty.create("generating");
    private static final VoxelShape BASE = Shapes.or(box(0, 0, 0, 16, 1.8, 16), box(3.5, 1.8, 3, 12.5, 16, 12.5));
    private static final VoxelShape[] OUTLETS = new VoxelShape[4];
    static {
        for (var face : Direction.Plane.HORIZONTAL) {
            double x = face.getStepX() * 5.5, z = face.getStepZ() * 5.5;
            OUTLETS[face.get2DDataValue()] = Shapes.or(BASE, box(5.5+x, 5.5, 5.5+z, 10.5+x, 10.5, 10.5+z));
        }
    }
    final int peak;

    // Saves from 0.9.18 have no large_rotor property. Keep their original swept area.
    static final class Turbine extends GeneratorBlock {
        static final BooleanProperty LARGE = BooleanProperty.create("large_rotor");
        Turbine(Properties properties, int peak) {
            super(properties, peak);
            registerDefaultState(defaultBlockState().setValue(LARGE, false));
        }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(LARGE);
        }
    }

    GeneratorBlock(Properties properties, int peak) {
        super(properties.strength(3).sound(SoundType.METAL).noOcclusion().pushReaction(PushReaction.BLOCK));
        this.peak = peak;
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(ACTIVE, false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, ACTIVE);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return OUTLETS[state.getValue(FACING).get2DDataValue()];
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var face = context.getHorizontalDirection().getOpposite();
        if (this == Renewables.WIND.get() && !WindMast.room(context, face)) {
            if (context.getPlayer() != null && !context.getLevel().isClientSide())
                context.getPlayer().sendOverlayMessage(Component.translatable("message.essenceindustry.wind_clearance"));
            return null;
        }
        var result = defaultBlockState().setValue(FACING, face);
        return this instanceof Turbine ? result.setValue(Turbine.LARGE, true) : result;
    }

    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity by, ItemStack stack) {
        if (level.isClientSide() || this != Renewables.WIND.get()) return;
        for (int i = 1; i <= 4; i++) {
            var mast = Renewables.MAST.get().defaultBlockState().setValue(WindMast.PART, i)
                    .setValue(FACING, state.getValue(FACING));
            level.setBlock(pos.above(i), mast, UPDATE_ALL);
        }
    }

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block changed,
                                             net.minecraft.world.level.redstone.Orientation orientation, boolean piston) {
        super.neighborChanged(state, level, pos, changed, orientation, piston);
        if (level instanceof ServerLevel && level.getBlockEntity(pos) instanceof GeneratorTile tile) tile.neighborsChanged();
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        if (this == Renewables.WIND.get()) {
            for (int i = 1; i <= 4; i++)
                if (WindMast.matches(level.getBlockState(pos.above(i)), i)) level.removeBlock(pos.above(i), false);
        }
        super.affectNeighborsAfterRemoval(state, level, pos, moved);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                        Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel && level.getBlockEntity(pos) instanceof GeneratorTile tile) tile.inspect(player);
        return InteractionResult.SUCCESS;
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new GeneratorTile(pos, state); }

    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return !level.isClientSide() && type == Renewables.TILE.get()
                ? (world, pos, current, tile) -> GeneratorTile.tick((ServerLevel)world, pos, current, (GeneratorTile)tile) : null;
    }
}
