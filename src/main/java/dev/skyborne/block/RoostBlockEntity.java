package dev.skyborne.block;

import java.util.UUID;

import org.jspecify.annotations.Nullable;

import dev.skyborne.aerie.AerieScore;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Remembers whose roost this is and keeps its aerie score fresh as you build around it. */
public class RoostBlockEntity extends BlockEntity {
    private static final int RESCAN_TICKS = 1200;

    private @Nullable UUID dragon;
    /** Whose dragon it is, so that nobody else can turn it out of bed. */
    private @Nullable UUID keeper;
    private AerieScore score = AerieScore.NONE;
    private int timer;

    public RoostBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.ROOST.get(), pos, state);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, RoostBlockEntity roost) {
        if (roost.dragon == null || ++roost.timer < RESCAN_TICKS) return;
        roost.timer = 0;
        AerieScore score = roost.rescan();
        DragonEntity d = roost.findDragon((ServerLevel) level);
        if (d == null) return;
        if (d.getHomePos() != null && !pos.equals(d.getHomePos())) roost.setDragon(null); // it has moved house
        else d.setDragonHome(pos, score.tier());
    }

    public AerieScore rescan() {
        if (this.level != null) {
            this.score = AerieScore.scan(this.level, this.worldPosition);
            this.setChanged();
        }
        return this.score;
    }

    public AerieScore score() {
        return this.score;
    }

    public void setDragon(@Nullable UUID id) {
        this.dragon = id;
        if (id == null) this.keeper = null;
        this.setChanged();
    }

    public @Nullable UUID keeper() {
        return this.keeper;
    }

    public void setKeeper(@Nullable UUID player) {
        this.keeper = player;
        this.setChanged();
    }

    public @Nullable UUID dragonId() {
        return this.dragon;
    }

    public @Nullable DragonEntity findDragon(ServerLevel level) {
        if (this.dragon == null) return null;
        Entity e = level.getEntity(this.dragon);
        return e instanceof DragonEntity d ? d : null;
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.storeNullable("Dragon", UUIDUtil.CODEC, this.dragon);
        output.storeNullable("Keeper", UUIDUtil.CODEC, this.keeper);
        output.putIntArray("Score", this.score.parts());
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        this.dragon = input.read("Dragon", UUIDUtil.CODEC).orElse(null);
        this.keeper = input.read("Keeper", UUIDUtil.CODEC).orElse(null);
        int[] p = input.getIntArray("Score").orElse(new int[0]);
        if (p.length == 7) this.score = new AerieScore(p[0], p[1], p[2], p[3], p[4], p[5], p[6]);
    }
}
