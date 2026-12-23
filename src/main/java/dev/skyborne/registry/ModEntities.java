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

    /** A trapper's net on its way to somebody. */
    public static final DeferredHolder<EntityType<?>, EntityType<dev.skyborne.entity.NetEntity>> NET = ENTITIES.registerEntityType(
            "net", dev.skyborne.entity.NetEntity::new, MobCategory.MISC,
            builder -> builder.sized(1.1F, 0.5F).clientTrackingRange(6).updateInterval(2));

    /** Wool, wound tight, on its way somewhere. */
    public static final DeferredHolder<EntityType<?>, EntityType<dev.skyborne.entity.BallEntity>> BALL = ENTITIES.registerEntityType(
            "ball", dev.skyborne.entity.BallEntity::new, MobCategory.MISC,
            builder -> builder.sized(0.4F, 0.4F).clientTrackingRange(6).updateInterval(2));

    /** Paper and a candle, going up. */
    public static final DeferredHolder<EntityType<?>, EntityType<dev.skyborne.entity.SkyLanternEntity>> SKY_LANTERN = ENTITIES.registerEntityType(
            "sky_lantern", dev.skyborne.entity.SkyLanternEntity::new, MobCategory.MISC,
            builder -> builder.sized(0.8F, 1.0F).clientTrackingRange(14).updateInterval(10).noSave().fireImmune());

    /** Catches dragons for a living. */
    public static final DeferredHolder<EntityType<?>, EntityType<dev.skyborne.entity.TrapperEntity>> TRAPPER = ENTITIES.registerEntityType(
            "trapper", dev.skyborne.entity.TrapperEntity::new, MobCategory.MISC,
            builder -> builder.sized(0.6F, 1.85F).eyeHeight(1.65F).clientTrackingRange(8));

    /** Maren, Tobb, Isla, Oren and Pip. */
    public static final DeferredHolder<EntityType<?>, EntityType<dev.skyborne.entity.HavenFolkEntity>> HAVEN_FOLK = ENTITIES.registerEntityType(
            "haven_folk", dev.skyborne.entity.HavenFolkEntity::new, MobCategory.MISC,
            builder -> builder.sized(0.6F, 1.8F).eyeHeight(1.6F).clientTrackingRange(8));

    /** The way between here and the Hollow. */
    public static final DeferredHolder<EntityType<?>, EntityType<dev.skyborne.entity.SkyGateEntity>> SKY_GATE = ENTITIES.registerEntityType(
            "sky_gate", dev.skyborne.entity.SkyGateEntity::new, MobCategory.MISC,
            builder -> builder.sized(2.0F, 2.0F).clientTrackingRange(16).updateInterval(20).noSave().fireImmune());

    /** What is lying at the foot of the crystal. */
    public static final DeferredHolder<EntityType<?>, EntityType<dev.skyborne.entity.TyrantEntity>> TYRANT = ENTITIES.registerEntityType(
            "tyrant", dev.skyborne.entity.TyrantEntity::new, MobCategory.MISC,
            builder -> builder.sized(10.0F, 8.0F).eyeHeight(6F).clientTrackingRange(20).updateInterval(1).fireImmune());

    /** Hundreds of them, going over at dawn. */
    public static final DeferredHolder<EntityType<?>, EntityType<dev.skyborne.entity.CrossingEntity>> CROSSING = ENTITIES.registerEntityType(
            "crossing", dev.skyborne.entity.CrossingEntity::new, MobCategory.MISC,
            builder -> builder.sized(2.0F, 2.0F).clientTrackingRange(32).updateInterval(1).noSave().noSummon().fireImmune());

    @SubscribeEvent
    static void registerAttributes(EntityAttributeCreationEvent event) {
        event.put(DRAGON.get(), DragonEntity.createAttributes().build());
        event.put(TRAPPER.get(), dev.skyborne.entity.TrapperEntity.createAttributes().build());
        event.put(HAVEN_FOLK.get(), dev.skyborne.entity.HavenFolkEntity.createAttributes().build());
        event.put(TYRANT.get(), dev.skyborne.entity.TyrantEntity.createAttributes().build());
    }

    @SubscribeEvent
    static void registerSpawns(net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent event) {
        event.register(DRAGON.get(), net.minecraft.world.entity.SpawnPlacementTypes.ON_GROUND,
                net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, DragonEntity::checkDragonSpawn,
                net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent.Operation.REPLACE);
    }

    private ModEntities() {}
}
