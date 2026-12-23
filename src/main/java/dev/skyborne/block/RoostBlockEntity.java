package dev.skyborne.block;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import dev.skyborne.aerie.AerieScore;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.entity.DragonSpecies;
import dev.skyborne.entity.Keepsakes;
import dev.skyborne.entity.LooksRound;
import dev.skyborne.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Remembers whose roost this is and keeps its aerie score fresh as you build around it. */
public class RoostBlockEntity extends BlockEntity {
    private static final int RESCAN_TICKS = 1200;
    /** What goes on in it while it's nobody's. */
    private final dev.skyborne.entity.SpareNest spare = new dev.skyborne.entity.SpareNest(this);

    private @Nullable UUID dragon;
    /** Whose dragon it is, so that nobody else can turn it out of bed. */
    private @Nullable UUID keeper;
    private AerieScore score = AerieScore.NONE;
    private int timer;
    /** What it has brought home, and how it goes about laying things out. */
    private final List<Keepsakes.Kept> kept = new ArrayList<>();
    private int ways, front;
    /** It moved in before anybody asked it what it thought. It's used to the place now, and it isn't going to start being difficult. */
    private boolean usedToIt;

    public RoostBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.ROOST.get(), pos, state);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, RoostBlockEntity roost) {
        roost.spare.tick((ServerLevel) level, pos);
        if (roost.dragon == null || ++roost.timer < RESCAN_TICKS) return;
        roost.timer = 0;
        AerieScore before = roost.score;
        AerieScore score = roost.rescan();
        DragonEntity d = roost.findDragon((ServerLevel) level);
        if (d == null) return;
        if (d.getHomePos() != null && !pos.equals(d.getHomePos())) roost.setDragon(null); // it has moved house
        else d.setDragonHome(pos, score.tier());
        LooksRound.notice(d, pos, before, score);
    }

    public dev.skyborne.entity.SpareNest spare() {
        return this.spare;
    }

    public AerieScore rescan() {
        if (this.level != null) {
            this.score = AerieScore.scan(this.level, this.worldPosition, this.kind());
            this.setChanged();
        }
        return this.score;
    }

    public AerieScore score() {
        return this.score;
    }

    /** Which kind sleeps here. It needn't be in for that. */
    private @Nullable DragonSpecies kind() {
        if (this.dragon == null) return null;
        DragonEntity d = this.level instanceof ServerLevel server ? this.findDragon(server) : null;
        return d != null ? d.getSpecies() : this.score.kind();
    }

    public void setDragon(@Nullable UUID id) {
        boolean moved = !java.util.Objects.equals(id, this.dragon);
        DragonEntity before = moved && this.level instanceof ServerLevel server ? this.findDragon(server) : null;
        if (before != null) before.keepsakes().pack(this); // and it takes its things with it
        this.dragon = id;
        if (moved) this.usedToIt = false;
        if (id == null) this.keeper = null;
        DragonEntity now = moved && this.level instanceof ServerLevel server ? this.findDragon(server) : null;
        if (now != null) now.keepsakes().unpack(this);
        this.setChanged();
    }

    public boolean usedToIt() {
        return this.usedToIt;
    }

    // ------------------------------------------------------------------ the things it has brought home

    public List<Keepsakes.Kept> kept() {
        return this.kept;
    }

    /** Which way it lays things out: the ordinal of its {@link dev.skyborne.entity.Personality}. */
    public int ways() {
        return this.ways;
    }

    /** The side of the bed that is the front, in degrees. */
    public int front() {
        return this.front;
    }

    public void lay(Keepsakes.Kept thing, DragonEntity by) {
        if (this.kept.isEmpty()) this.front = Math.round(by.getYRot());
        this.ways = by.getPersonality().ordinal();
        this.kept.add(thing);
        this.show();
    }

    public void show() {
        this.setChanged();
        if (this.level != null) this.level.sendBlockUpdated(this.worldPosition, this.getBlockState(), this.getBlockState(), 3);
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        super.preRemoveSideEffects(pos, state);
        if (this.level == null || this.level.isClientSide()) return;
        for (Keepsakes.Kept k : this.kept) Containers.dropItemStack(this.level, pos.getX(), pos.getY(), pos.getZ(), k.item().copy());
        this.kept.clear();
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return this.saveCustomOnly(registries);
    }

    /** What there is to say about it all: something about the place or one of the things by the bed, and one wish at the most. */
    public Component words(int turn) {
        if (this.kept.isEmpty() || Math.floorMod(turn, 2) == 0) return this.score.inWords(turn / 2);
        Component thing = Component.translatable(this.kept.get(Math.floorMod(turn / 2, this.kept.size())).words());
        return Component.empty().append(thing).append(" ").append(this.score.wish(turn / 2));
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
        this.spare.save(output);
        output.storeNullable("Dragon", UUIDUtil.CODEC, this.dragon);
        output.storeNullable("Keeper", UUIDUtil.CODEC, this.keeper);
        output.putIntArray("Score", this.score.parts());
        output.putInt("Tastes", this.score.tastes());
        if (this.score.kind() != null) output.putString("Kind", this.score.kind().id);
        output.putBoolean("UsedToIt", this.usedToIt);
        var things = output.list("Kept", Keepsakes.Kept.CODEC);
        for (Keepsakes.Kept k : this.kept) things.add(k);
        output.putInt("Ways", this.ways);
        output.putInt("Front", this.front);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        this.dragon = input.read("Dragon", UUIDUtil.CODEC).orElse(null);
        this.keeper = input.read("Keeper", UUIDUtil.CODEC).orElse(null);
        this.spare.load(input);
        int[] p = input.getIntArray("Score").orElse(new int[0]);
        String id = input.getStringOr("Kind", "");
        DragonSpecies kind = null;
        for (DragonSpecies sp : DragonSpecies.values()) if (sp.id.equals(id)) kind = sp;
        if (p.length == 7) this.score = new AerieScore(p[0], p[1], p[2], p[3], p[4], p[5], p[6], input.getIntOr("Tastes", 0), kind);
        this.usedToIt = input.getBooleanOr("UsedToIt", this.dragon != null);
        this.kept.clear();
        for (Keepsakes.Kept k : input.listOrEmpty("Kept", Keepsakes.Kept.CODEC)) this.kept.add(k);
        this.ways = input.getIntOr("Ways", 0);
        this.front = input.getIntOr("Front", 0);
    }
}
