package dev.skyborne.entity;

import java.util.List;

import dev.skyborne.block.FeedingTroughBlock;
import dev.skyborne.block.FishTrapBlock;
import dev.skyborne.progress.Achievements;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.block.BeehiveBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * What a dragon with a home does with its day. Nobody asks it to. A Cinderhorn walks over to the furnace and breathes on it, a
 * Tidewyrm waters the beans or sees to the fish trap, a Nightglide can't stand things lying about. It never touches what you built; it only helps with
 * what you've already started.
 */
final class HomeWork {
    private static final int NEAR = 11;

    private final DragonEntity d;
    private @Nullable BlockPos at;
    private @Nullable ItemEntity tidying;
    private int left, wait = 500;
    /** It has set out, and got as far as a path will take it. */
    private boolean walked;
    /** Out of the trap, and on their way to the trough. */
    private int fish;

    HomeWork(DragonEntity d) {
        this.d = d;
    }

    /** Server, while it's awake, on the ground and has nothing else on. True while it is busy. */
    boolean tick(ServerLevel level, BlockPos home) {
        if (this.at == null) {
            if (--this.wait > 0) return false;
            this.wait = 500 + this.d.getRandom().nextInt(700);
            if (!home.closerToCenterThan(this.d.position(), 26)) return false;
            this.at = this.look(level, home);
            if (this.at == null) return false;
            this.left = 300;
            this.walked = false;
        }
        Vec3 there = this.tidying != null && this.tidying.isAlive() ? this.tidying.position() : Vec3.atCenterOf(this.at);
        this.d.getLookControl().setLookAt(there);
        if (this.fish > 0 && this.d.tickCount % 6 == 0) { // its mouth is full, and dripping
            Vec3 m = this.d.mouthPos();
            level.sendParticles(ParticleTypes.FALLING_WATER, m.x, m.y - 0.1, m.z, 2, 0.15, 0.05, 0.15, 0);
        }
        double reach = this.d.getBbWidth() * 0.5 + 2.6;
        if (this.d.position().distanceToSqr(there) > reach * reach) {
            if (--this.left <= 0) {
                if (this.fish > 0) this.spill(level);
                this.stop();
            } else if (this.d.getNavigation().isDone()) {
                // a path for something this wide tends to stop just short. The last few steps it can see for itself
                if (this.walked && this.d.position().distanceToSqr(there) < 6 * 6) this.d.getMoveControl().setWantedPosition(there.x, there.y, there.z, 0.95);
                else this.d.getNavigation().moveTo(there.x, there.y, there.z, 0.95);
                this.walked = true;
            }
            return this.at != null;
        }
        if (this.fish > 0 && this.left > 260) { // up it comes first, dripping
            this.left--;
            this.d.getNavigation().stop();
            return true;
        }
        this.d.getNavigation().stop();
        BlockPos target = this.at;
        if (this.work(level, home, target)) {
            if (this.fish > 0) { // that was only the first half
                this.left = 300;
                this.walked = false;
                return true;
            }
            this.d.remember("work_" + this.d.getSpecies().id);
            this.d.addTrust(1);
            this.wait = 1600 + this.d.getRandom().nextInt(2400);
            if (this.d.getOwner() instanceof net.minecraft.server.level.ServerPlayer p && p.distanceToSqr(this.d) < 40 * 40) Achievements.grant(p, "many_claws");
        }
        this.stop();
        return false;
    }

    private void stop() {
        this.at = null;
        this.tidying = null;
    }

    /** Something here that is its sort of thing. */
    private @Nullable BlockPos look(ServerLevel level, BlockPos home) {
        return switch (this.d.getSpecies()) {
            case CINDERHORN -> this.nearest(level, home, p -> cooking(level, p) != null);
            case TIDEWYRM -> this.wet(level, home);
            case RIMEBACK -> this.trough(level, home, FeedingTroughBlock.MAX_FOOD - 1);
            case THORNQUILL -> this.nearest(level, home, p -> level.getBlockState(p).getBlock() instanceof CropBlock c && !c.isMaxAge(level.getBlockState(p)));
            case LUMENMOTH -> this.nearest(level, home, p -> {
                BlockState s = level.getBlockState(p);
                return s.is(BlockTags.SMALL_FLOWERS) || s.getBlock() instanceof BeehiveBlock && s.getValue(BeehiveBlock.HONEY_LEVEL) < 5;
            });
            case DUNESKATE, MIREHOOD -> this.somewhere(level, home);
            case NIGHTGLIDE -> this.mess(level, home);
            case TWINSTORM -> null; // works nights
        };
    }

    /** Whatever is dry comes first. Where somebody has done all that properly, there's the trap to empty, and leaves to rinse. */
    private @Nullable BlockPos wet(ServerLevel level, BlockPos home) {
        BlockPos dry = this.nearest(level, home, p -> {
            BlockState s = level.getBlockState(p);
            return s.is(Blocks.CAULDRON) || s.is(Blocks.WATER_CAULDRON) && s.getValue(LayeredCauldronBlock.LEVEL) < 3
                    || s.getBlock() instanceof FarmlandBlock && s.getValue(FarmlandBlock.MOISTURE) < 5;
        });
        if (dry != null) return dry;
        BlockPos crops = this.nearest(level, home, p -> level.getBlockState(p).getBlock() instanceof CropBlock);
        if (crops != null && this.d.getRandom().nextBoolean()) return crops;
        // no use fetching them if the trough is full already. With no trough at all, the bank will do
        boolean room = this.trough(level, home, FeedingTroughBlock.MAX_FOOD) != null || this.trough(level, home, FeedingTroughBlock.MAX_FOOD + 1) == null;
        BlockPos trap = room ? this.nearest(level, home, p -> trap(level.getBlockState(p))) : null;
        return trap != null ? trap : crops;
    }

    private static boolean trap(BlockState s) {
        return s.getBlock() instanceof FishTrapBlock && s.getValue(FishTrapBlock.WATERLOGGED);
    }

    /** The nearest trough with fewer fish in it than that. */
    private @Nullable BlockPos trough(ServerLevel level, BlockPos home, int fewer) {
        return this.nearest(level, home, p -> level.getBlockState(p).getBlock() instanceof FeedingTroughBlock && level.getBlockState(p).getValue(FeedingTroughBlock.FOOD) < fewer);
    }

    private interface Test {
        boolean at(BlockPos p);
    }

    private @Nullable BlockPos nearest(ServerLevel level, BlockPos home, Test test) {
        BlockPos best = null;
        for (BlockPos p : BlockPos.betweenClosed(home.offset(-NEAR, -4, -NEAR), home.offset(NEAR, 5, NEAR))) {
            if (level.getBlockState(p).isAir() || !test.at(p)) continue;
            if (best == null || p.distToCenterSqr(this.d.position()) < best.distToCenterSqr(this.d.position())) best = p.immutable();
        }
        return best;
    }

    private @Nullable BlockPos somewhere(ServerLevel level, BlockPos home) {
        RandomSource r = this.d.getRandom();
        for (int i = 0; i < 12; i++) {
            BlockPos p = home.offset(r.nextInt(17) - 8, 2, r.nextInt(17) - 8);
            for (int k = 0; k < 6; k++, p = p.below()) {
                BlockState s = level.getBlockState(p);
                if (s.isAir()) continue;
                if (s.is(BlockTags.SUBSTRATE_OVERWORLD) || s.is(BlockTags.SAND) || s.is(Blocks.GRAVEL)) return p.above();
                break;
            }
        }
        return null;
    }

    private @Nullable BlockPos mess(ServerLevel level, BlockPos home) {
        if (this.chest(level, home, ItemStack.EMPTY) == null) return null;
        for (ItemEntity it : level.getEntitiesOfClass(ItemEntity.class, new net.minecraft.world.phys.AABB(home).inflate(NEAR, 5, NEAR), i -> i.isAlive() && i.onGround() && i.getAge() > 400 && Keepsakes.from(i.getItem()) == null)) {
            this.tidying = it;
            return it.blockPosition();
        }
        return null;
    }

    private @Nullable Container chest(ServerLevel level, BlockPos home, ItemStack fits) {
        for (BlockPos p : BlockPos.betweenClosed(home.offset(-NEAR, -4, -NEAR), home.offset(NEAR, 5, NEAR))) {
            if (!level.getBlockState(p).hasBlockEntity()) continue;
            var be = level.getBlockEntity(p);
            if ((be instanceof ChestBlockEntity || be instanceof BarrelBlockEntity) && ((RandomizableContainerBlockEntity) be).getLootTable() == null) {
                Container c = (Container) be;
                if (fits.isEmpty()) return c;
                for (int i = 0; i < c.getContainerSize(); i++) {
                    ItemStack in = c.getItem(i);
                    if (in.isEmpty() || ItemStack.isSameItemSameComponents(in, fits) && in.getCount() < in.getMaxStackSize()) return c;
                }
            }
        }
        return null;
    }

    /** A furnace with something in it, and what that would turn into. */
    private static @Nullable ItemStack cooking(ServerLevel level, BlockPos p) {
        if (!level.getBlockState(p).hasBlockEntity() || !(level.getBlockEntity(p) instanceof AbstractFurnaceBlockEntity f)) return null;
        ItemStack raw = f.getItem(0);
        if (raw.isEmpty()) return null;
        SingleRecipeInput in = new SingleRecipeInput(raw);
        var recipes = level.recipeAccess();
        BlockState s = level.getBlockState(p);
        ItemStack out = s.is(Blocks.BLAST_FURNACE) ? recipes.getRecipeFor(RecipeType.BLASTING, in, level).map(r -> r.value().assemble(in)).orElse(ItemStack.EMPTY)
                : s.is(Blocks.SMOKER) ? recipes.getRecipeFor(RecipeType.SMOKING, in, level).map(r -> r.value().assemble(in)).orElse(ItemStack.EMPTY)
                : recipes.getRecipeFor(RecipeType.SMELTING, in, level).map(r -> r.value().assemble(in)).orElse(ItemStack.EMPTY);
        ItemStack done = f.getItem(2);
        if (out.isEmpty() || !done.isEmpty() && (!ItemStack.isSameItemSameComponents(done, out) || done.getCount() + out.getCount() > done.getMaxStackSize())) return null;
        return out;
    }

    // ================================================================ doing it

    private boolean work(ServerLevel level, BlockPos home, BlockPos p) {
        RandomSource r = this.d.getRandom();
        BlockState s = level.getBlockState(p);
        switch (this.d.getSpecies()) {
            case CINDERHORN -> {
                int did = 0;
                for (ItemStack out = cooking(level, p); out != null && did < 8; out = cooking(level, p)) {
                    AbstractFurnaceBlockEntity f = (AbstractFurnaceBlockEntity) level.getBlockEntity(p);
                    if (f == null) break;
                    ItemStack done = f.getItem(2);
                    if (done.isEmpty()) f.setItem(2, out.copy());
                    else done.grow(out.getCount());
                    f.getItem(0).shrink(1);
                    f.setChanged();
                    did++;
                }
                if (did == 0) return false;
                this.show(level, "blast", p, ParticleTypes.FLAME, 30, SoundEvents.FIRECHARGE_USE);
                level.sendParticles(ParticleTypes.LAVA, p.getX() + 0.5, p.getY() + 1, p.getZ() + 0.5, 5, 0.3, 0.1, 0.3, 0);
            }
            case TIDEWYRM -> {
                if (this.fish > 0) return this.deliver(level, p);
                if (trap(s)) return this.empty(level, home, p);
                int did = 0;
                for (BlockPos q : BlockPos.betweenClosed(p.offset(-4, -1, -4), p.offset(4, 1, 4))) {
                    BlockState t = level.getBlockState(q);
                    if (t.getBlock() instanceof FarmlandBlock && t.getValue(FarmlandBlock.MOISTURE) < 7) {
                        level.setBlock(q, t.setValue(FarmlandBlock.MOISTURE, 7), Block.UPDATE_CLIENTS);
                        level.sendParticles(ParticleTypes.SPLASH, q.getX() + 0.5, q.getY() + 1.1, q.getZ() + 0.5, 4, 0.3, 0.05, 0.3, 0.1);
                        did++;
                    } else if (t.is(Blocks.CAULDRON) || t.is(Blocks.WATER_CAULDRON) && t.getValue(LayeredCauldronBlock.LEVEL) < 3) {
                        level.setBlockAndUpdate(q, Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3));
                        did++;
                    } else if (t.is(Blocks.FIRE) && !level.getBlockState(q.below()).isFireSource(level, q.below(), Direction.UP)) { // one that never goes out is there on purpose
                        level.removeBlock(q, false);
                        level.sendParticles(ParticleTypes.CLOUD, q.getX() + 0.5, q.getY() + 0.4, q.getZ() + 0.5, 6, 0.2, 0.2, 0.2, 0.02);
                        did++;
                    } else if (t.getBlock() instanceof CropBlock c) { // the dust off the leaves. They like that, a little
                        level.sendParticles(ParticleTypes.SPLASH, q.getX() + 0.5, q.getY() + 0.7, q.getZ() + 0.5, 5, 0.3, 0.2, 0.3, 0.1);
                        if (!c.isMaxAge(t) && r.nextInt(6) == 0) level.setBlock(q, c.getStateForAge(c.getAge(t) + 1), Block.UPDATE_CLIENTS);
                        did++;
                    }
                }
                if (did == 0) return false;
                this.show(level, "blast", p, ParticleTypes.FALLING_WATER, 50, SoundEvents.PLAYER_SPLASH);
            }
            case RIMEBACK -> {
                int did = 0;
                while (did < 3 && FeedingTroughBlock.addFood(level, p)) did++;
                if (did == 0) return false;
                this.show(level, "blast", p, ParticleTypes.SNOWFLAKE, 30, SoundEvents.PLAYER_HURT_FREEZE);
            }
            case THORNQUILL -> {
                int did = 0;
                for (BlockPos q : BlockPos.betweenClosed(p.offset(-3, -1, -3), p.offset(3, 1, 3))) {
                    BlockState t = level.getBlockState(q);
                    if (!(t.getBlock() instanceof CropBlock c) || c.isMaxAge(t) || r.nextInt(3) == 0) continue;
                    level.setBlock(q, c.getStateForAge(Math.min(c.getMaxAge(), c.getAge(t) + 1 + r.nextInt(2))), Block.UPDATE_CLIENTS);
                    level.sendParticles(ParticleTypes.HAPPY_VILLAGER, q.getX() + 0.5, q.getY() + 0.4, q.getZ() + 0.5, 3, 0.3, 0.2, 0.3, 0);
                    did++;
                }
                if (did == 0) return false;
                this.show(level, "shake", p, ParticleTypes.HAPPY_VILLAGER, 8, SoundEvents.BONE_MEAL_USE);
            }
            case LUMENMOTH -> {
                if (s.getBlock() instanceof BeehiveBlock) {
                    level.setBlockAndUpdate(p, s.setValue(BeehiveBlock.HONEY_LEVEL, Math.min(5, s.getValue(BeehiveBlock.HONEY_LEVEL) + 2)));
                } else if (s.is(BlockTags.SMALL_FLOWERS)) {
                    this.drop(level, p, new ItemStack(s.getBlock(), 1 + r.nextInt(3)));
                } else return false;
                this.show(level, "nuzzle", p, ParticleTypes.CHERRY_LEAVES, 24, SoundEvents.BEE_POLLINATE);
            }
            case DUNESKATE -> {
                ItemStack[] finds = {new ItemStack(Items.CLAY_BALL, 4 + r.nextInt(6)), new ItemStack(Items.FLINT, 2 + r.nextInt(4)), new ItemStack(Items.SAND, 6 + r.nextInt(8)),
                        new ItemStack(Items.GOLD_NUGGET, 2 + r.nextInt(5)), new ItemStack(Items.COAL, 1 + r.nextInt(3)), new ItemStack(Items.FRIEND_POTTERY_SHERD)};
                int k = r.nextInt(26);
                this.drop(level, p, finds[k == 25 ? 5 : k % 5]);
                this.show(level, "shake", p, new BlockParticleOption(ParticleTypes.BLOCK, level.getBlockState(p.below())), 50, SoundEvents.SAND_BREAK);
            }
            case MIREHOOD -> {
                ItemStack[] finds = {new ItemStack(Items.BROWN_MUSHROOM, 2 + r.nextInt(3)), new ItemStack(Items.RED_MUSHROOM, 1 + r.nextInt(3)), new ItemStack(Items.SLIME_BALL, 1 + r.nextInt(3)),
                        new ItemStack(Items.MOSS_BLOCK, 2 + r.nextInt(3)), new ItemStack(Items.GLOW_BERRIES, 2 + r.nextInt(4))};
                this.drop(level, p, finds[r.nextInt(finds.length)]);
                this.show(level, "blast", p, ParticleTypes.SPORE_BLOSSOM_AIR, 40, SoundEvents.FUNGUS_PLACE);
            }
            case NIGHTGLIDE -> {
                int did = 0;
                for (ItemEntity it : level.getEntitiesOfClass(ItemEntity.class, new net.minecraft.world.phys.AABB(p).inflate(4, 2, 4), i -> i.isAlive() && i.getAge() > 400 && Keepsakes.from(i.getItem()) == null)) {
                    Container c = this.chest(level, home, it.getItem());
                    if (c == null) continue;
                    ItemStack rest = HopperBlockEntity.addItem(null, c, it.getItem().copy(), null);
                    if (rest.getCount() == it.getItem().getCount()) continue;
                    level.sendParticles(ParticleTypes.POOF, it.getX(), it.getY() + 0.2, it.getZ(), 4, 0.1, 0.1, 0.1, 0.01);
                    if (rest.isEmpty()) it.discard();
                    else it.setItem(rest);
                    did++;
                }
                if (did == 0) return false;
                this.show(level, "nuzzle", p, ParticleTypes.POOF, 4, SoundEvents.CHEST_CLOSE);
            }
            case TWINSTORM -> {
                return false;
            }
        }
        return true;
    }

    /** Head under, a good deal of bubbling, and up it comes with a mouthful. Then it's off to the trough. */
    private boolean empty(ServerLevel level, BlockPos home, BlockPos trap) {
        this.fish = 1 + this.d.getRandom().nextInt(3);
        this.show(level, "nuzzle", trap, ParticleTypes.SPLASH, 40, SoundEvents.FISHING_BOBBER_SPLASH);
        level.sendParticles(ParticleTypes.BUBBLE_COLUMN_UP, trap.getX() + 0.5, trap.getY() + 0.6, trap.getZ() + 0.5, 12, 0.3, 0.2, 0.3, 0.05);
        BlockPos to = this.trough(level, home, FeedingTroughBlock.MAX_FOOD);
        if (to != null) this.at = to;
        else this.spill(level);
        return true;
    }

    private boolean deliver(ServerLevel level, BlockPos p) {
        int in = 0;
        while (this.fish > 0 && FeedingTroughBlock.addFood(level, p)) {
            this.fish--;
            in++;
        }
        if (this.fish > 0) this.spill(level); // somebody has filled it up in the meantime
        if (in > 0) this.show(level, "nuzzle", p, ParticleTypes.SPLASH, 20, SoundEvents.FISH_SWIM);
        return true;
    }

    /** Never mind the trough, then. It leaves them where it stands. */
    private void spill(ServerLevel level) {
        this.drop(level, this.d.blockPosition(), new ItemStack(this.d.getRandom().nextBoolean() ? Items.COD : Items.SALMON, this.fish));
        this.fish = 0;
    }

    private void show(ServerLevel level, String act, BlockPos p, ParticleOptions what, int n, SoundEvent sound) {
        this.d.act(act);
        this.d.playSound(sound, 0.9F, 0.8F + this.d.getRandom().nextFloat() * 0.2F);
        level.sendParticles(what, p.getX() + 0.5, p.getY() + 0.9, p.getZ() + 0.5, n, 0.6, 0.4, 0.6, 0.03);
    }

    private void drop(ServerLevel level, BlockPos p, ItemStack it) {
        ItemEntity e = new ItemEntity(level, p.getX() + 0.5, p.getY() + 0.4, p.getZ() + 0.5, it);
        e.setDefaultPickUpDelay();
        level.addFreshEntity(e);
    }

    /** A Twinstorm never sleeps with both heads at once. */
    void watch(ServerLevel level, BlockPos home) {
        if (this.d.tickCount % 50 != 0 || this.d.getSpecies() != DragonSpecies.TWINSTORM || !home.closerToCenterThan(this.d.position(), 12)) return;
        List<LivingEntity> about = level.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(home).inflate(18, 8, 18),
                e -> e instanceof Enemy && e.isAlive() && this.d.hasLineOfSight(e) && e.distanceToSqr(this.d) > 9);
        if (about.isEmpty()) return;
        LivingEntity foe = about.get(this.d.getRandom().nextInt(about.size()));
        if (this.d.fireBlast(level, foe.getBoundingBox().getCenter().subtract(this.d.mouthPos()).normalize())) this.d.remember("work_twinstorm");
    }
}
