package com.neolena.essenceindustry.renewable;

import java.util.EnumMap;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.*;
import net.neoforged.neoforge.capabilities.*;
import net.neoforged.neoforge.transfer.energy.*;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

public final class GeneratorTile extends BlockEntity {
    private static final Direction[] SIDES = Direction.values();
    private final EnumMap<Direction, BlockCapabilityCache<EnergyHandler, Direction>> neighbors = new EnumMap<>(Direction.class);
    private final BlockState[] adjacent = new BlockState[SIDES.length];
    private boolean checkNeighbors = true;
    private final int peak;
    final SimpleEnergyHandler output;
    final SolarBus bus;
    int rate;
    private int countdown, firstSide;
    private boolean refreshEdges = true;
    private String reason = "starting";

    public GeneratorTile(BlockPos pos, BlockState state) {
        super(Renewables.TILE.get(), pos, state);
        peak = ((GeneratorBlock)state.getBlock()).peak;
        bus = state.getBlock() instanceof SolarPanel ? new SolarBus(this) : null;
        output = new SimpleEnergyHandler(peak * 200, 0, peak * 4) {
            @Override protected void onEnergyChanged(int previous) { setChanged(); }
            @Override public int extract(int amount, TransactionContext tx) {
                if (isRemoved() || !(level instanceof ServerLevel) || !level.hasChunkAt(worldPosition)
                        || level.getBlockEntity(worldPosition) != GeneratorTile.this) return 0;
                return super.extract(amount, tx);
            }
        };
    }

    EnergyHandler externalOutput(Direction side) {
        if (bus != null) return bus;
        return side == getBlockState().getValue(GeneratorBlock.FACING) ? output : null;
    }

    @Override public void onLoad() {
        super.onLoad();
        if (bus == null || !(level instanceof ServerLevel world)) return;
        refreshEdges = true;
        for (var side : Direction.Plane.HORIZONTAL) {
            var next = worldPosition.relative(side);
            if (world.hasChunkAt(next) && world.getBlockState(next).getBlock() instanceof SolarPanel
                    && world.getBlockEntity(next) instanceof GeneratorTile neighbor && neighbor.bus != null) {
                neighbor.bus.invalidate();
                neighbor.refreshEdges = true;
            }
        }
    }

    @Override public void setRemoved() {
        if (bus != null) bus.invalidate();
        super.setRemoved();
    }

    @Override public void onChunkUnloaded() {
        if (bus != null) bus.invalidate();
        super.onChunkUnloaded();
    }

    @Override public void setBlockState(BlockState state) {
        var old = getBlockState();
        if (bus != null && old != state && old.cycle(GeneratorBlock.ACTIVE) != state) bus.invalidate();
        super.setBlockState(state);
        if (level != null && bus == null && old.getValue(GeneratorBlock.FACING) != state.getValue(GeneratorBlock.FACING))
            invalidateCapabilities();
    }

    private int stopped(String cause) { reason = cause; return 0; }

    private int sample(ServerLevel world, BlockPos pos, BlockState state) {
        if (!world.canHaveWeather()) return stopped("no_sky");
        boolean wind = state.is(Renewables.WIND.get());
        if (world.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ()) > pos.getY() + (wind ? 5 : 1))
            return stopped("covered");
        if (wind) {
            for (int i = 1; i <= 4; i++)
                if (!WindMast.matches(world.getBlockState(pos.above(i)), i)) return stopped("incomplete");
            if (!WindMast.clear(world, pos, state.getValue(GeneratorBlock.FACING), state.getValue(GeneratorBlock.Turbine.LARGE))) return stopped("obstructed");
            reason = "wind";
            return 512 + 4 * Math.clamp(pos.getY() + 4 - world.getSeaLevel(), 0, 128);
        }
        long time = Math.floorMod(world.getOverworldClockTime(), 24000L);
        if (time >= 12000) return stopped("night");
        reason = world.isThundering() ? "storm" : world.isRaining() ? "rain" : "sun";
        return world.isThundering() ? peak / 4 : world.isRaining() ? peak / 2 : peak;
    }

    public static void tick(ServerLevel world, BlockPos pos, BlockState state, GeneratorTile tile) {
        if (tile.bus != null && tile.refreshEdges) {
            tile.refreshEdges = false;
            var joined = SolarPanel.refresh(state, world, pos);
            if (joined != state) {
                world.setBlock(pos, joined, 2);
                state = joined;
            }
        }
        if (tile.countdown-- <= 0) {
            tile.countdown = 9;
            tile.rate = tile.sample(world, pos, state);
            if (state.getValue(GeneratorBlock.ACTIVE) != (tile.rate > 0))
                world.setBlock(pos, state.setValue(GeneratorBlock.ACTIVE, tile.rate > 0), 2);
        }
        if (tile.rate > 0) tile.output.set((int)Math.min(tile.output.getCapacityAsLong(), tile.output.getAmountAsLong() + tile.rate));
        if (tile.bus != null || tile.output.getAmountAsLong() > 0) tile.export(world, pos);
    }

    void neighborsChanged() { checkNeighbors = true; }

    private void export(ServerLevel world, BlockPos pos) {
        // A cable without a block entity can replace a cached empty side.
        // Rebuild only changed sides, once per tick even during redstone updates.
        if (checkNeighbors) {
            checkNeighbors = false;
            for (var side : SIDES) {
                var target = pos.relative(side);
                var state = world.hasChunkAt(target) ? world.getBlockState(target) : null;
                if (state != adjacent[side.ordinal()]) {
                    adjacent[side.ordinal()] = state;
                    neighbors.remove(side);
                }
            }
        }
        int remaining = bus == null ? peak * 4 : -1;
        for (int i = 0; i < SIDES.length && remaining != 0; i++) {
            var side = SIDES[(firstSide + i) % SIDES.length];
            var source = externalOutput(side);
            if (source == null) continue;
            var cache = neighbors.get(side);
            if (cache == null) {
                cache = BlockCapabilityCache.create(Capabilities.Energy.BLOCK, world, pos.relative(side), side.getOpposite());
                neighbors.put(side, cache);
            }
            var destination = cache.getCapability();
            if (destination == null || destination == output || destination instanceof SolarBus) continue;
            if (remaining < 0) remaining = bus.transferLimit();
            remaining -= EnergyHandlerUtil.move(source, destination, remaining, null);
        }
        firstSide = (firstSide + 1) % SIDES.length;
    }

    void inspect(Player player) {
        if (bus != null && bus.size() > 1) {
            player.sendOverlayMessage(Component.translatable("message.essenceindustry.solar_array",
                    bus.size(), bus.rate(), bus.getAmountAsLong(), bus.getCapacityAsLong(),
                    Component.translatable("message.essenceindustry.generator." + reason)));
            return;
        }
        player.sendOverlayMessage(Component.translatable("message.essenceindustry.generator",
                Component.translatable("message.essenceindustry.generator." + reason), rate,
                output.getAmountAsLong(), output.getCapacityAsLong()));
    }

    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        output.serialize(out);
    }

    @Override protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        output.deserialize(in);
        countdown = 0;
    }
}
