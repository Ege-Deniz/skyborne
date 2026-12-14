package dev.skyborne.block;

import dev.skyborne.flight.WindMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Client-side presence of a gale ring or updraft vent: draws its wind and tells the flight physics where it is.
 * Holds no data.
 */
public class WindBlockEntity extends BlockEntity {
    public WindBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public static void clientTickVent(Level level, BlockPos pos, BlockState state, WindBlockEntity be) {
        WindMap.VENTS.add(pos.immutable());
        if (!state.getValue(UpdraftVentBlock.LIT)) return;
        RandomSource r = level.getRandom();
        for (int i = 0; i < 2; i++) {
            double h = r.nextDouble() * 14;
            level.addParticle(ParticleTypes.WHITE_ASH, pos.getX() + 0.5 + (r.nextDouble() - 0.5) * 2.6, pos.getY() + 0.6 + h,
                    pos.getZ() + 0.5 + (r.nextDouble() - 0.5) * 2.6, 0, 0.4, 0);
        }
        if (r.nextInt(3) == 0) {
            level.addParticle(ParticleTypes.CLOUD, pos.getX() + 0.5 + (r.nextDouble() - 0.5), pos.getY() + 0.8,
                    pos.getZ() + 0.5 + (r.nextDouble() - 0.5), 0, 0.25 + r.nextDouble() * 0.2, 0);
        }
    }

    public static void clientTickRing(Level level, BlockPos pos, BlockState state, WindBlockEntity be) {
        WindMap.RINGS.add(pos.immutable());
        Direction facing = state.getValue(GaleRingBlock.FACING);
        Vec3 axis = Vec3.atLowerCornerOf(facing.getUnitVec3i());
        Vec3 a = Math.abs(axis.y) > 0.5 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 b = axis.cross(a);
        Vec3 c = Vec3.atCenterOf(pos);
        double radius = WindMap.RING_RADIUS;
        double spin = (level.getGameTime() % 80) / 80.0 * Math.PI * 2;
        for (int i = 0; i < 4; i++) {
            double t = spin + i * Math.PI / 2;
            Vec3 p = c.add(a.scale(Math.cos(t) * radius)).add(b.scale(Math.sin(t) * radius));
            level.addParticle(ParticleTypes.END_ROD, p.x, p.y, p.z, 0, 0, 0);
        }
        if (level.getRandom().nextInt(4) == 0) {
            double t = level.getRandom().nextDouble() * Math.PI * 2;
            Vec3 p = c.add(a.scale(Math.cos(t) * radius * 0.9)).add(b.scale(Math.sin(t) * radius * 0.9));
            level.addParticle(ParticleTypes.CLOUD, p.x, p.y, p.z, axis.x * 0.2, axis.y * 0.2, axis.z * 0.2);
        }
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        WindMap.RINGS.remove(this.worldPosition);
        WindMap.VENTS.remove(this.worldPosition);
    }
}
