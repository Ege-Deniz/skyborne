package dev.skyborne.registry;

import dev.skyborne.Skyborne;
import dev.skyborne.entity.DragonBlastEntity;
import dev.skyborne.entity.DragonEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

@EventBusSubscriber(modid = Skyborne.MODID)
public final class ModEntities {
    public static final DeferredRegister.Entities ENTITIES = DeferredRegister.createEntities(Skyborne.MODID);

    public static final DeferredHolder<EntityType<?>, EntityType<DragonEntity>> DRAGON = ENTITIES.registerEntityType(
            "dragon", DragonEntity::new, MobCategory.CREATURE,
            builder -> builder.sized(1.6F, 1.5F).eyeHeight(1.3F).clientTrackingRange(10));

    public static final DeferredHolder<EntityType<?>, EntityType<DragonBlastEntity>> DRAGON_BLAST = ENTITIES.registerEntityType(
            "dragon_blast", DragonBlastEntity::new, MobCategory.MISC,
            builder -> builder.sized(0.6F, 0.6F).clientTrackingRange(8).updateInterval(1));

    @SubscribeEvent
    static void registerAttributes(EntityAttributeCreationEvent event) {
        event.put(DRAGON.get(), DragonEntity.createAttributes().build());
    }

    @SubscribeEvent
    static void registerSpawns(net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent event) {
        event.register(DRAGON.get(), net.minecraft.world.entity.SpawnPlacementTypes.ON_GROUND,
                net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, DragonEntity::checkDragonSpawn,
                net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent.Operation.REPLACE);
    }

    private ModEntities() {}
}
