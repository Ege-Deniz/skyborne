package dev.skyborne.block;

import java.util.UUID;

import org.jspecify.annotations.Nullable;

import dev.skyborne.registry.ModBlockEntities;
import dev.skyborne.registry.ModDataComponents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Keeps what an egg inherited while it sits in the world, and who put it there. An egg without a lineage (from a wild nest) is a surprise. */
public class DragonEggBlockEntity extends BlockEntity {
    private @Nullable EggLineage lineage;
    /** Whose it is. Nobody's, if it was laid here. */
    private @Nullable UUID placer;

    public DragonEggBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.DRAGON_EGG.get(), pos, state);
    }

    public @Nullable EggLineage lineage() {
        return this.lineage;
    }

    public void setLineage(@Nullable EggLineage lineage) {
        this.lineage = lineage;
        this.setChanged();
    }

    public @Nullable UUID placer() {
        return this.placer;
    }

    public void setPlacer(@Nullable UUID placer) {
        this.placer = placer;
        this.setChanged();
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.storeNullable("lineage", EggLineage.CODEC, this.lineage);
        output.storeNullable("placer", UUIDUtil.CODEC, this.placer);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        this.lineage = input.read("lineage", EggLineage.CODEC).orElse(null);
        this.placer = input.read("placer", UUIDUtil.CODEC).orElse(null);
    }

    @Override
    protected void applyImplicitComponents(DataComponentGetter components) {
        super.applyImplicitComponents(components);
        this.lineage = components.get(ModDataComponents.EGG_LINEAGE.get());
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        if (this.lineage != null) components.set(ModDataComponents.EGG_LINEAGE.get(), this.lineage);
    }

    @Override
    public void removeComponentsFromTag(ValueOutput output) {
        super.removeComponentsFromTag(output);
        output.discard("lineage");
    }
}
