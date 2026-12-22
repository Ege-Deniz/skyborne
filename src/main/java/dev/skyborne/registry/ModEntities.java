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

    /** A star on its way down, on starfall nights. */
    public static final DeferredHolder<EntityType<?>, EntityType<dev.skyborne.entity.FallingStarEntity>> FALLING_STAR = ENTITIES.registerEntityType(
            "falling_star", dev.skyborne.entity.FallingStarEntity::new, MobCategory.MISC,
            builder -> builder.sized(0.8F, 0.8F).clientTrackingRange(20).updateInterval(20).noSave().fireImmune());

    /** The giant that crosses the sky above the clouds. */
    public static final DeferredHolder<EntityType<?>, EntityType<dev.skyborne.entity.ElderEntity>> ELDER = ENTITIES.registerEntityType(
            "elder", dev.skyborne.entity.ElderEntity::new, MobCategory.MISC,
            builder -> builder.sized(8.0F, 6.0F).clientTrackingRange(32).updateInterval(1).noSave().fireImmune());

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
