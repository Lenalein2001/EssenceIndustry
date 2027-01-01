package com.neolena.essenceindustry.renewable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.*;

final class SolarPanel extends GeneratorBlock {
    private static final BooleanProperty LEFT = BooleanProperty.create("left");
    private static final BooleanProperty RIGHT = BooleanProperty.create("right");
    private static final BooleanProperty FRONT = BooleanProperty.create("front");
    private static final BooleanProperty BACK = BooleanProperty.create("back");
    private static final VoxelShape[] PROFILES = new VoxelShape[4];

    static {
        for (var facing : Direction.Plane.HORIZONTAL) {
            VoxelShape profile = box(2, 0, 2, 14, 3.5, 14);
            for (int step = 0; step < 8; step++) {
                int start = (facing == Direction.NORTH || facing == Direction.WEST ? step : 7 - step) * 2;
                double top = 4 + (step + 1) * .375;
                var slice = facing.getAxis() == Direction.Axis.Z
                        ? box(0, 2, start, 16, top, start + 2)
                        : box(start, 2, 0, start + 2, top, 16);
                profile = Shapes.or(profile, slice);
            }
            PROFILES[facing.get2DDataValue()] = profile.optimize();
        }
    }

    SolarPanel(Properties properties, int peak) {
        super(properties, peak);
        registerDefaultState(defaultBlockState().setValue(LEFT, false).setValue(RIGHT, false)
                .setValue(FRONT, false).setValue(BACK, false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(LEFT, RIGHT, FRONT, BACK);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return PROFILES[state.getValue(FACING).get2DDataValue()];
    }

    private static BooleanProperty edge(Direction face, Direction side) {
        if (side == face) return FRONT;
        if (side == face.getOpposite()) return BACK;
        return side == face.getCounterClockWise() ? LEFT : RIGHT;
    }

    static boolean connects(BlockState state, BlockState other) {
        return other.getBlock() instanceof SolarPanel && other.getValue(FACING) == state.getValue(FACING);
    }

    static BlockState refresh(BlockState state, LevelReader world, BlockPos pos) {
        var face = state.getValue(FACING);
        for (var side : Direction.Plane.HORIZONTAL) {
            var next = pos.relative(side);
            if (world.hasChunkAt(next))
                state = state.setValue(edge(face, side), connects(state, world.getBlockState(next)));
        }
        return state;
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var world = context.getLevel();
        var pos = context.getClickedPos();
        var facing = context.getHorizontalDirection().getOpposite();
        // Prefer the clicked panel, then the best existing row if building on the ground.
        int best = 0;
        for (var side : Direction.Plane.HORIZONTAL) {
            var next = pos.relative(side);
            if (!world.hasChunkAt(next)) continue;
            var adjacent = world.getBlockState(next);
            if (!(adjacent.getBlock() instanceof SolarPanel)) continue;
            var candidate = adjacent.getValue(FACING);
            int score = side == context.getClickedFace().getOpposite() ? 3 :
                    side.getAxis() != candidate.getAxis() ? 2 : 1;
            if (score > best) {
                best = score;
                facing = candidate;
            }
        }
        return refresh(defaultBlockState().setValue(FACING, facing), world, pos);
    }

    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks,
            BlockPos pos, Direction side, BlockPos next, BlockState other, RandomSource random) {
        if (!side.getAxis().isHorizontal()) return state;
        return state.setValue(edge(state.getValue(FACING), side), connects(state, other));
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        if (mirror == Mirror.NONE) return state;
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)))
                .setValue(LEFT, state.getValue(RIGHT)).setValue(RIGHT, state.getValue(LEFT));
    }
}
