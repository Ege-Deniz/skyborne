package dev.skyborne.block;

import org.jspecify.annotations.Nullable;

import dev.skyborne.registry.ModBlockEntities;
import dev.skyborne.registry.ModDataComponents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Keeps what an egg inherited while it sits in the world. An egg without one (from a wild nest) is a surprise. */
public class DragonEggBlockEntity extends BlockEntity {
    private @Nullable EggLineage lineage;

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

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.storeNullable("lineage", EggLineage.CODEC, this.lineage);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        this.lineage = input.read("lineage", EggLineage.CODEC).orElse(null);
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
