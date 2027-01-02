package com.neolena.essenceindustry.wireless;

import net.minecraft.core.*;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.*;

import java.util.*;

final class PowerNodeBlock extends WirelessBlock {
    enum Mode implements StringRepresentable {
        OFF, COLLECT, SUPPLY;
        public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
    }

    static final Direction[] SIDES = Direction.values();
    static final Mode[] MODES = Mode.values();
    static final List<EnumProperty<Mode>> FACES = Arrays.stream(SIDES)
            .map(d -> EnumProperty.create(d.getSerializedName(), Mode.class)).toList();
    private static final VoxelShape[] SHAPES = new VoxelShape[64];
    static {
        for (int mask = 0; mask < 64; mask++) {
            VoxelShape shape = box(4,4,4,12,12,12);
            for (var side : SIDES) {
                if ((mask & (1 << side.ordinal())) == 0) continue;
                int x = side.getStepX(), y = side.getStepY(), z = side.getStepZ();
                shape = Shapes.or(shape, box(x < 0 ? 0 : x > 0 ? 12 : 5, y < 0 ? 0 : y > 0 ? 12 : 5,
                        z < 0 ? 0 : z > 0 ? 12 : 5, x > 0 ? 16 : x < 0 ? 4 : 11,
                        y > 0 ? 16 : y < 0 ? 4 : 11, z > 0 ? 16 : z < 0 ? 4 : 11));
            }
            SHAPES[mask] = shape;
        }
    }

    final boolean collector;

    PowerNodeBlock(Properties props, boolean collector) {
        super(props.noOcclusion());
        this.collector = collector;
        var state = defaultBlockState();
        for (var face : FACES) state = state.setValue(face, Mode.OFF);
        registerDefaultState(state);
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        FACES.forEach(builder::add);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        int mask = 0;
        for (int i = 0; i < 6; i++) if (state.getValue(FACES.get(i)) != Mode.OFF) mask |= 1 << i;
        return SHAPES[mask];
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        var result = state;
        for (var side : SIDES) result = result.setValue(FACES.get(rotation.rotate(side).ordinal()), state.getValue(FACES.get(side.ordinal())));
        return result;
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        var result = state;
        for (var side : SIDES) result = result.setValue(FACES.get(mirror.mirror(side).ordinal()), state.getValue(FACES.get(side.ordinal())));
        return result;
    }

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block changed,
            net.minecraft.world.level.redstone.Orientation orientation, boolean piston) {
        super.neighborChanged(state, level, pos, changed, orientation, piston);
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof PowerNode node) node.neighborChanged();
    }
}
