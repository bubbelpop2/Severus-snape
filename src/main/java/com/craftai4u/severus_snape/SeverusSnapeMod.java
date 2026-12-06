package com.craftai4u.severus_snape;

import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.goal.target.OwnerHurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.OwnerHurtTargetGoal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.SmallFireball;
import net.minecraft.world.item.*;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;

@Mod(SeverusSnapeMod.MOD_ID)
public class SeverusSnapeMod {
    public static final String MOD_ID = "severus_snape";

    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES =
            DeferredRegister.create(Registries.ENTITY_TYPE, MOD_ID);
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(Registries.ITEM, MOD_ID);

    public static final DeferredHolder<EntityType<?>, EntityType<SnapeEntity>> SNAPE_ENTITY_TYPE =
            ENTITY_TYPES.register("severus_snape", () ->
                    EntityType.Builder.of(SnapeEntity::new, MobCategory.CREATURE)
                            .sized(0.6f, 1.95f)
                            .clientTrackingRange(8)
                            .build(ResourceLocation.fromNamespaceAndPath(MOD_ID, "severus_snape").toString())
            );

    public static final DeferredHolder<Item, Item> SNAPE_SPAWN_EGG =
            ITEMS.register("severus_snape_spawn_egg", () ->
                    new SpawnEggItem(SNAPE_ENTITY_TYPE.get(), 0x1A1A1A, 0x6B6B6B, new Item.Properties())
            );

    public SeverusSnapeMod(IEventBus modEventBus) {
        ENTITY_TYPES.register(modEventBus);
        ITEMS.register(modEventBus);
        modEventBus.addListener(this::registerAttributes);
        NeoForge.EVENT_BUS.addListener(this::onServerTick);
    }

    private void registerAttributes(EntityAttributeCreationEvent event) {
        event.put(SNAPE_ENTITY_TYPE.get(), SnapeEntity.createAttributes().build());
    }

    private void onServerTick(ServerTickEvent.Post event) {
        ServerLevel world = event.getServer().overworld();
        if (world == null || world.getGameTime() % 20 != 0) return;

        SnapeWorldState state = SnapeWorldState.get(world);
        if (state.generated) return;

        BlockPos spawn = world.getSharedSpawnPos();
        int targetX = spawn.getX() + 128;
        int targetZ = spawn.getZ() + 128;

        boolean playerNearby = world.players().stream()
                .anyMatch(p -> p.distanceToSqr(targetX, p.getY(), targetZ) <= 96.0 * 96.0);

        if (playerNearby && world.isLoaded(new BlockPos(targetX, spawn.getY(), targetZ))) {
            generateSnapeHouseAndSpawn(world);
            state.generated = true;
            state.setDirty();
        }
    }


    private static Block getBlockOrFallback(String idStr, Block fallback) {
        ResourceLocation rl = ResourceLocation.tryParse(idStr);
        if (rl != null && BuiltInRegistries.BLOCK.containsKey(rl)) {
            Block b = BuiltInRegistries.BLOCK.get(rl);
            if (b != Blocks.AIR) return b;
        }
        return fallback;
    }

        private static void generateSnapeHouseAndSpawn(ServerLevel world) {
        BlockPos spawn = world.getSharedSpawnPos();
        BlockPos base = findBuildBase(world, spawn.offset(128, 0, 128));
        buildHouse(world, base);
        buildGarden(world, base);

        SnapeEntity snape = SNAPE_ENTITY_TYPE.get().create(world);
        if (snape != null) {
            snape.moveTo(base.getX() + 3.5, base.getY() + 1, base.getZ() + 3.5, 0, 0);
            snape.setCustomName(Component.literal("Severus Snape"));
            snape.setCustomNameVisible(true);
            snape.setPersistenceRequired();
            world.addFreshEntity(snape);
        }

        world.players().forEach(p -> p.sendSystemMessage(
                Component.literal("Severus Snape's cottage generated at X: " + base.getX() + ", Y: " + base.getY() + ", Z: " + base.getZ())
        ));
    }

       private static BlockPos findBuildBase(ServerLevel world, BlockPos near) {
        int startX = near.getX();
        int startZ = near.getZ();

        for (int radius = 0; radius <= 512; radius += 16) {
            for (int dx = -radius; dx <= radius; dx += 16) {
                for (int dz = -radius; dz <= radius; dz += 16) {
                    if (Math.abs(dx) != radius && Math.abs(dz) != radius) continue;
                    int x = startX + dx;
                    int z = startZ + dz;

                    // Load chunks covering the 7x12 footprint
                    world.getChunk(x >> 4, z >> 4);
                    world.getChunk((x + 6) >> 4, (z + 11) >> 4);

                    int y00 = world.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                    int y10 = world.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x + 6, z);
                    int y01 = world.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z + 11);
                    int y11 = world.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x + 6, z + 11);

                    int minY = Math.min(Math.min(y00, y10), Math.min(y01, y11));
                    int maxY = Math.max(Math.max(y00, y10), Math.max(y01, y11));

                    // Require reasonably flat terrain (no cliffs!)
                    if (maxY - minY > 2) continue;

                    // Verify all 4 corners are solid dry land (not ocean/river/lava)
                    BlockState s00 = world.getBlockState(new BlockPos(x, y00 - 1, z));
                    BlockState s10 = world.getBlockState(new BlockPos(x + 6, y10 - 1, z));
                    BlockState s01 = world.getBlockState(new BlockPos(x, y01 - 1, z + 11));
                    BlockState s11 = world.getBlockState(new BlockPos(x + 6, y11 - 1, z + 11));

                    boolean allDry = s00.getFluidState().isEmpty() && s00.isSolid()
                            && s10.getFluidState().isEmpty() && s10.isSolid()
                            && s01.getFluidState().isEmpty() && s01.isSolid()
                            && s11.getFluidState().isEmpty() && s11.isSolid();

                    if (allDry) {
                        int y = maxY;
                        // Fill a solid foundation down to natural ground (up to 20 blocks deep)
                        for (int bx = -1; bx <= 7; bx++) {
                            for (int bz = -1; bz <= 12; bz++) {
                                for (int by = -1; by >= -20; by--) {
                                    BlockPos below = new BlockPos(x + bx, y + by, z + bz);
                                    if (world.getBlockState(below).isSolid()) break;
                                    setBlock(world, below, (by == -1)
                                            ? Blocks.DIRT.defaultBlockState()
                                            : Blocks.COBBLESTONE.defaultBlockState());
                                }
                            }
                        }
                        return new BlockPos(x, y, z);
                    }
                }
            }
        }

        world.getChunk(startX >> 4, startZ >> 4);
        int y = world.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, startX, startZ);
        return new BlockPos(startX, y, startZ);
    }




    private static void setBlock(ServerLevel world, BlockPos pos, BlockState state) {
        world.setBlock(pos, state, Block.UPDATE_ALL);
    }

    private static void buildHouse(ServerLevel world, BlockPos base) {
        int width = 7;
        int depth = 7;
        int height = 4;
        Block floor = Blocks.SPRUCE_PLANKS;
        Block wall = Blocks.SPRUCE_PLANKS;
        Block corner = Blocks.STONE_BRICKS;
        Block glass = Blocks.GLASS_PANE;

        for (int dx = -1; dx <= width; dx++) {
            for (int dz = -1; dz <= depth + 5; dz++) {
                for (int dy = 1; dy <= height + 2; dy++) {
                    setBlock(world, base.offset(dx, dy, dz), Blocks.AIR.defaultBlockState());
                }
            }
        }

        for (int dx = 0; dx < width; dx++) {
            for (int dz = 0; dz < depth; dz++) {
                setBlock(world, base.offset(dx, 0, dz), floor.defaultBlockState());
                for (int dy = 1; dy <= height; dy++) {
                    BlockPos w = base.offset(dx, dy, dz);
                    boolean isEdge = dx == 0 || dz == 0 || dx == width - 1 || dz == depth - 1;
                    if (isEdge && dy <= 4) {

                        if (dx == width / 2 && dz == 0 && dy <= 2) {
                            setBlock(world, w, Blocks.AIR.defaultBlockState());
                        } else if ((dx == 1 || dx == width - 2) && (dz == depth - 1) && dy == 2) {
                            setBlock(world, w, glass.defaultBlockState());
                        } else if ((dz == 1 || dz == depth - 2) && (dx == 0 || dx == width - 1) && dy == 2) {
                            setBlock(world, w, glass.defaultBlockState());
                        } else {
                            setBlock(world, w, (dx % 2 == 0 && dz % 2 == 0) ? corner.defaultBlockState() : wall.defaultBlockState());
                        }
                    }
                }
            }
        }

        // Roof
        BlockState roofSlab = Blocks.SPRUCE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
        for (int dx = -1; dx <= width; dx++) {
            for (int dz = -1; dz <= depth; dz++) {
                setBlock(world, base.offset(dx, height + 1, dz), roofSlab);
            }
        }

        // Front Door
        BlockPos doorBase = base.offset(width / 2, 1, 0);
        setBlock(world, doorBase, Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.SOUTH).setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        setBlock(world, doorBase.above(), Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.SOUTH).setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));

        // Library & Black Bed
        setBlock(world, base.offset(1, 1, 1), Blocks.BOOKSHELF.defaultBlockState());
        setBlock(world, base.offset(1, 2, 1), Blocks.BOOKSHELF.defaultBlockState());
        setBlock(world, base.offset(1, 1, 2), Blocks.BOOKSHELF.defaultBlockState());
        setBlock(world, base.offset(1, 2, 2), Blocks.BOOKSHELF.defaultBlockState());
        setBlock(world, base.offset(5, 1, 1), Blocks.BOOKSHELF.defaultBlockState());
        setBlock(world, base.offset(5, 2, 1), Blocks.BOOKSHELF.defaultBlockState());
        BlockPos bedFoot = base.offset(1, 1, 4);
BlockPos bedHead = base.offset(1, 1, 5);
setBlock(world, bedFoot, Blocks.BLACK_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.SOUTH).setValue(BedBlock.PART, BedPart.FOOT));
setBlock(world, bedHead, Blocks.BLACK_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.SOUTH).setValue(BedBlock.PART, BedPart.HEAD));
// Alchemia Potions Lab
Block alchemyCauldron = getBlockOrFallback("alchemia:alchemical_cauldron", Blocks.WATER_CAULDRON);
Block alchemyMortar = getBlockOrFallback("alchemia:mortar", Blocks.BREWING_STAND);
Block alchemyCabinet = getBlockOrFallback("alchemia:alchemical_cabinet", Blocks.CHEST);
setBlock(world, base.offset(5, 1, 4), alchemyCauldron.defaultBlockState());
setBlock(world, base.offset(5, 1, 5), alchemyMortar.defaultBlockState());
setBlock(world, base.offset(4, 1, 5), alchemyCabinet.defaultBlockState());
setBlock(world, base.offset(2, 1, 5), Blocks.CRAFTING_TABLE.defaultBlockState());
setBlock(world, base.offset(3, 3, 3), Blocks.LANTERN.defaultBlockState());
                // Front door steps (doorway is at dx = 3, dz = 0)
        BlockState frontStep = Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.SOUTH);
        for (int dy = 0; dy <= 2; dy++) {
            setBlock(world, base.offset(3, dy, -1), Blocks.AIR.defaultBlockState());
            setBlock(world, base.offset(3, dy, -2), Blocks.AIR.defaultBlockState());
        }
        setBlock(world, base.offset(3, -1, -1), Blocks.COBBLESTONE.defaultBlockState());
        setBlock(world, base.offset(3, 0, -1), frontStep);

        if (!world.getBlockState(base.offset(3, -1, -2)).isSolid()) {
            setBlock(world, base.offset(3, -2, -2), Blocks.COBBLESTONE.defaultBlockState());
            setBlock(world, base.offset(3, -1, -2), frontStep);
        }

}
private static void buildGarden(ServerLevel world, BlockPos base) {
List<Block> alchemiaPlants = List.of(
getBlockOrFallback("alchemia:herb_bloodthorn_seed", Blocks.POPPY),
getBlockOrFallback("alchemia:herb_coldleaf_seed", Blocks.CORNFLOWER),
getBlockOrFallback("alchemia:herb_druids_rosemary_seed", Blocks.FERN),
getBlockOrFallback("alchemia:herb_flameweed_seed", Blocks.ORANGE_TULIP),
getBlockOrFallback("alchemia:herb_healers_heather_seed", Blocks.ALLIUM),
getBlockOrFallback("alchemia:herb_lifeleaf_seed", Blocks.LILY_OF_THE_VALLEY),
getBlockOrFallback("alchemia:herb_mageberry_seed", Blocks.BLUE_ORCHID),
getBlockOrFallback("alchemia:flower_spellbloom_seed", Blocks.OXEYE_DAISY),
getBlockOrFallback("alchemia:flower_boombloom_seed", Blocks.DANDELION)
);
int idx = 0;
        for (int dx = 0; dx < 7; dx++) {
            for (int dz = 7; dz <= 11; dz++) {
                for (int dy = 1; dy <= 4; dy++) {
                    setBlock(world, base.offset(dx, dy, dz), Blocks.AIR.defaultBlockState());
                }

                BlockPos ground = base.offset(dx, 0, dz);
                BlockPos above = base.offset(dx, 1, dz);
                boolean border = dx == 0 || dx == 6 || dz == 11;
                if (border) {
                    setBlock(world, ground, Blocks.GRASS_BLOCK.defaultBlockState());
                    if (dx == 3 && dz == 11) {
                        setBlock(world, above, Blocks.SPRUCE_FENCE_GATE.defaultBlockState());
                    } else {
                        setBlock(world, above, Blocks.SPRUCE_FENCE.defaultBlockState());
                    }
                } else if (dx == 3 && dz == 9) {
                    // Temporary placeholder for the center water hole (replaced by WATER below)
                    setBlock(world, ground.below(), Blocks.DIRT.defaultBlockState());
                    setBlock(world, ground, Blocks.DIRT.defaultBlockState());
                    setBlock(world, above, Blocks.AIR.defaultBlockState());
                } else {
                    Block plant = alchemiaPlants.get(idx % alchemiaPlants.size());
                    idx++;
                    setBlock(world, ground.below(), Blocks.DIRT.defaultBlockState());
                    setBlock(world, ground, Blocks.FARMLAND.defaultBlockState().setValue(net.minecraft.world.level.block.FarmBlock.MOISTURE, 7));
                    setBlock(world, above, plant.defaultBlockState());
                }
            }
        }

        // Replace the center placeholder with a single water source block flush with the farmland
        BlockPos waterPos = base.offset(3, 0, 9);
        world.setBlock(waterPos, Blocks.WATER.defaultBlockState(), Block.UPDATE_CLIENTS);

                boolean border = dx == 0 || dx == 6 || dz == 11;
                if (border) {
                    setBlock(world, ground, Blocks.GRASS_BLOCK.defaultBlockState());
                    if (dx == 3 && dz == 11) {
                        setBlock(world, above, Blocks.SPRUCE_FENCE_GATE.defaultBlockState());
                    } else {
                        setBlock(world, above, Blocks.SPRUCE_FENCE.defaultBlockState());
                    }
                } else if (dx == 3 && dz == 9) {
                    setBlock(world, ground.below(), Blocks.DIRT.defaultBlockState());
                    setBlock(world, ground, Blocks.SPRUCE_SLAB.defaultBlockState().setValue(SlabBlock.WATERLOGGED, true));
                    setBlock(world, above, Blocks.AIR.defaultBlockState());
                } else {

Block plant = alchemiaPlants.get(idx % alchemiaPlants.size());
idx++;
setBlock(world, ground, (plant instanceof CropBlock)
? Blocks.FARMLAND.defaultBlockState()
: Blocks.GRASS_BLOCK.defaultBlockState());
setBlock(world, above, plant.defaultBlockState());
}
}
}
}
public static class SnapeWorldState extends SavedData {
public boolean generated = false;
public static SnapeWorldState create() {
return new SnapeWorldState();
}
public static SnapeWorldState load(CompoundTag tag, HolderLookup.Provider registries) {
SnapeWorldState state = new SnapeWorldState();
state.generated = tag.getBoolean("Generated");
return state;
}
@Override
public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
tag.putBoolean("Generated", generated);
return tag;
}
public static SnapeWorldState get(ServerLevel world) {
return world.getDataStorage().computeIfAbsent(
new SavedData.Factory<>(SnapeWorldState::create, SnapeWorldState::load),
MOD_ID + "_world"
);
}
}
public static class SnapeEntity extends TamableAnimal implements RangedAttackMob {
public enum JobMode { NONE, GUARD, BREW, FARM, WOODCUT, FLOWERS, COLLECT_BLOCK }
        private static final EntityDataAccessor<Boolean> ROMANCED =
                SynchedEntityData.defineId(SnapeEntity.class, EntityDataSerializers.BOOLEAN);
        private static final EntityDataAccessor<Byte> MODE =
                SynchedEntityData.defineId(SnapeEntity.class, EntityDataSerializers.BYTE);
        private static final EntityDataAccessor<String> TARGET_BLOCK_ID =
                SynchedEntityData.defineId(SnapeEntity.class, EntityDataSerializers.STRING);
int workScanCooldown = 0;
int brewCooldown = 100;
private int kissCooldown = 0;
private int crouchSyncTicks = 0;
private BlockPos homePos = null;
public SnapeEntity(EntityType<? extends TamableAnimal> type, Level level) {
super(type, level);
}
public static AttributeSupplier.Builder createAttributes() {
return Mob.createMobAttributes()
.add(Attributes.MAX_HEALTH, 40.0)
.add(Attributes.MOVEMENT_SPEED, 0.30)
.add(Attributes.ATTACK_DAMAGE, 6.0)
.add(Attributes.FOLLOW_RANGE, 32.0);
}
@Override
protected void registerGoals() {
this.goalSelector.addGoal(0, new FloatGoal(this));
this.goalSelector.addGoal(1, new RangedAttackGoal(this, 1.15, 30, 18.0f));
this.goalSelector.addGoal(2, new SnapeSleepGoal(this));
this.goalSelector.addGoal(3, new FollowOwnerGoal(this, 1.15, 6.0f, 2.0f));
this.goalSelector.addGoal(4, new SnapeWorkGoal(this));
this.goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 0.85));
this.goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 8.0f));
this.goalSelector.addGoal(7, new RandomLookAroundGoal(this));
this.targetSelector.addGoal(1, new OwnerHurtByTargetGoal(this));
this.targetSelector.addGoal(2, new OwnerHurtTargetGoal(this));
this.targetSelector.addGoal(3, new HurtByTargetGoal(this));
this.targetSelector.addGoal(4, new NearestAttackableTargetGoal<>(this, Mob.class, 10, true, false,
entity -> entity instanceof Enemy));
}
@Override
protected void defineSynchedData(SynchedEntityData.Builder builder) {
super.defineSynchedData(builder);
builder.define(ROMANCED, false);
builder.define(MODE, (byte) JobMode.GUARD.ordinal());
builder.define(TARGET_BLOCK_ID, "");
}
@Override
public AgeableMob getBreedOffspring(ServerLevel level, AgeableMob otherParent) {
return null;
}
@Override
public boolean isFood(ItemStack stack) {
return isPotionIngredient(stack);
}
public boolean isRomanced() {
return this.entityData.get(ROMANCED);
}
public void setRomanced(boolean r) {
this.entityData.set(ROMANCED, r);
}
public JobMode getJobMode() {
int idx = this.entityData.get(MODE);
if (idx < 0 || idx >= JobMode.values().length) return JobMode.NONE;
return JobMode.values()[idx];
}
public void setJobMode(JobMode mode) {
this.entityData.set(MODE, (byte) mode.ordinal());
}
public void setTargetCollectBlock(Block block) {
ResourceLocation id = BuiltInRegistries.BLOCK.getKey(block);
this.entityData.set(TARGET_BLOCK_ID, id == null ? "" : id.toString());
}
public Block getTargetCollectBlock() {
String s = this.entityData.get(TARGET_BLOCK_ID);
if (s == null || s.isEmpty()) return null;
ResourceLocation rl = ResourceLocation.tryParse(s);
return rl == null ? null : BuiltInRegistries.BLOCK.get(rl);
}
public boolean hasNearbyHostiles(double radius) {
AABB box = this.getBoundingBox().inflate(radius, 6.0, radius);
List hostiles = this.level().getEntitiesOfClass(Mob.class, box,
m -> m.isAlive() && m instanceof Enemy);
return !hostiles.isEmpty();
}
public boolean isPlayerWithinOneBlock() {
Player nearest = this.level().getNearestPlayer(this, 1.5);
return nearest != null && this.distanceToSqr(nearest) <= 1.25;
}
@Override
public void addAdditionalSaveData(CompoundTag tag) {
super.addAdditionalSaveData(tag);
tag.putBoolean("Romanced", isRomanced());
tag.putByte("JobMode", (byte) getJobMode().ordinal());
tag.putString("TargetBlock", this.entityData.get(TARGET_BLOCK_ID));
if (homePos != null) {
tag.putInt("HomeX", homePos.getX());
tag.putInt("HomeY", homePos.getY());
tag.putInt("HomeZ", homePos.getZ());
}
}
@Override
public void readAdditionalSaveData(CompoundTag tag) {
super.readAdditionalSaveData(tag);
setRomanced(tag.getBoolean("Romanced"));
byte m = tag.getByte("JobMode");
if (m >= 0 && m < JobMode.values().length) setJobMode(JobMode.values()[m]);
this.entityData.set(TARGET_BLOCK_ID, tag.getString("TargetBlock"));
if (tag.contains("HomeX")) {
homePos = new BlockPos(tag.getInt("HomeX"), tag.getInt("HomeY"), tag.getInt("HomeZ"));
}
}
@Override
public boolean hurt(DamageSource source, float amount) {
boolean res = super.hurt(source, amount);
if (res && this.isAlive()) {
if (this.isSleeping()) this.stopSleeping();
}
return res;
}
@Override
public void tick() {
super.tick();
if (!this.level().isClientSide) {
if (kissCooldown > 0) kissCooldown--;
if (brewCooldown > 0) brewCooldown--;
if (crouchSyncTicks > 0) {
crouchSyncTicks--;
if (crouchSyncTicks == 0) {
this.setShiftKeyDown(false);
if (!this.isSleeping()) this.setPose(Pose.STANDING);
}
}
// Wake up immediately if hostile mobs appear at night or when day breaks
if (this.isSleeping()) {
if (this.level().isDay() || hasNearbyHostiles(20.0)) {
this.stopSleeping();
}
}
// Actively hunt nearby hostiles at night when staying at base
if (this.isOrderedToSit() && !this.level().isDay() && this.getTarget() == null && this.tickCount % 20 == 0) {
AABB box = this.getBoundingBox().inflate(20.0, 6.0, 20.0);
List<Mob> hostiles = this.level().getEntitiesOfClass(Mob.class, box,
m -> m.isAlive() && m instanceof Enemy);
hostiles.stream().min(Comparator.comparingDouble(this::distanceToSqr))
.ifPresent(this::setTarget);
}
if (this.getOwner() instanceof Player owner) {
// Crouch close when romanced -> Snape crouches, faces you, and spawns hearts
if (isRomanced() && owner.isShiftKeyDown() && this.distanceTo(owner) < 1.2 && kissCooldown == 0) {
if (this.isSleeping()) this.stopSleeping();
this.getNavigation().stop();
this.lookAt(EntityAnchorArgument.Anchor.EYES, owner.getEyePosition());
this.setShiftKeyDown(true);
this.setPose(Pose.CROUCHING);
crouchSyncTicks = 25;
kissCooldown = 80;
if (this.level() instanceof ServerLevel sw) {
sw.sendParticles(ParticleTypes.HEART,
(this.getX() + owner.getX()) / 2.0,
(this.getEyeY() + owner.getEyeY()) / 2.0,
(this.getZ() + owner.getZ()) / 2.0,
8, 0.25, 0.25, 0.25, 0.02);
sw.playSound(null, this.blockPosition(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 0.8f, 1.2f);
}
}
}
}
}
private static final String[] TONI_ATTACK_SPELLS = {
"toniwizardry:arcane_barrage", "toniwizardry:arcane_ray", "toniwizardry:blizzard",
"toniwizardry:fireball", "toniwizardry:frost_nova", "toniwizardry:life_drain",
"toniwizardry:lightning", "toniwizardry:magic_missile", "toniwizardry:meteor",
"toniwizardry:raise_dead", "toniwizardry:thunderstorm", "toniwizardry:arcane_flame",
"toniwizardry:arcane_pillars", "toniwizardry:arcane_volley", "toniwizardry:arcane_wave",
"toniwizardry:blood_nova", "toniwizardry:chain_storm", "toniwizardry:chaos_barrage",
"toniwizardry:chaos_bolt", "toniwizardry:chaos_storm", "toniwizardry:fire_barrage",
"toniwizardry:frost_siphon", "toniwizardry:frost_storm", "toniwizardry:hex",
"toniwizardry:meteor_swarm", "toniwizardry:soul_siphon", "toniwizardry:starfall",
"toniwizardry:void_bolt", "toniwizardry:void_collapse", "toniwizardry:void_rift",
"toniwizardry:void_volley"
};
private static final String[] TONI_SUPPORT_SPELLS = {
"toniwizardry:arcane_shield", "toniwizardry:blink", "toniwizardry:heal",
"toniwizardry:arcane_step", "toniwizardry:arcane_ward", "toniwizardry:chaos_ward",
"toniwizardry:frost_armor", "toniwizardry:frost_step", "toniwizardry:mending_step",
"toniwizardry:sanctuary", "toniwizardry:storm_step", "toniwizardry:thunder_ward",
"toniwizardry:void_step", "toniwizardry:void_ward"
};
                private boolean castToniSpell(String spellId, LivingEntity target) {
            try {
                Class<?> spellsCls = Class.forName("net.tonicarter.tonimagic.api.Spells");
                Object spellObj = null;
                for (var m : spellsCls.getMethods()) {
                    if (m.getParameterCount() == 1 && (m.getName().equals("get") || m.getName().equals("byId") || m.getName().equals("find"))) {
                        Class<?> p = m.getParameterTypes()[0];
                        Object arg = (p == String.class) ? spellId : ResourceLocation.tryParse(spellId);
                        spellObj = m.invoke(null, arg);
                        if (spellObj != null) break;
                    }
                }
                if (spellObj == null) return false;

                String[] helperClasses = {
                        "net.tonicarter.tonimagic.api.MobSpells",
                        "net.tonicarter.tonimagic.cast.Casting"
                };
                for (String clsName : helperClasses) {
                    Class<?> helper = Class.forName(clsName);
                    for (var m : helper.getMethods()) {
                        if (!m.getName().toLowerCase().contains("cast")) continue;
                        Class<?>[] params = m.getParameterTypes();
                        if (params.length == 3 && params[0].isInstance(this.level()) && params[1].isInstance(this) && params[2].isInstance(spellObj)) {
                            m.invoke(null, this.level(), this, spellObj);
                            return true;
                        }
                        if (params.length == 4 && params[0].isInstance(this.level()) && params[1].isInstance(this) && params[2].isInstance(target) && params[3].isInstance(spellObj)) {
                            m.invoke(null, this.level(), this, target, spellObj);
                            return true;
                        }
                        if (params.length == 2 && params[0].isInstance(this) && params[1].isInstance(spellObj)) {
                            m.invoke(null, this, spellObj);
                            return true;
                        }
                    }
                }
            } catch (Throwable ignored) {}
            return false;
        }

@Override
public void performRangedAttack(LivingEntity target, float distanceFactor) {
if (target == null || !this.hasLineOfSight(target)) return;
if (this.isSleeping()) this.stopSleeping();
Level world = this.level();
if (!world.isClientSide) {
this.lookAt(EntityAnchorArgument.Anchor.EYES, target.getEyePosition());
String spellId = (this.getHealth() < this.getMaxHealth() * 0.7f && this.random.nextFloat() < 0.25f)
? TONI_SUPPORT_SPELLS[this.random.nextInt(TONI_SUPPORT_SPELLS.length)]
: TONI_ATTACK_SPELLS[this.random.nextInt(TONI_ATTACK_SPELLS.length)];
if (!castToniSpell(spellId, target)) {
Vec3 from = this.getEyePosition();
Vec3 to = target.getEyePosition();
Vec3 dir = to.subtract(from).normalize();
SmallFireball fireball = new SmallFireball(world, this, dir);
fireball.setPos(from.x, from.y, from.z);
world.addFreshEntity(fireball);
}
}
}
@Override
public InteractionResult mobInteract(Player player, InteractionHand hand) {
ItemStack stack = player.getItemInHand(hand);
if (!this.level().isClientSide) {
// 1. Taming with any vanilla or Alchemia potion ingredient
if (!this.isTame()) {
if (isPotionIngredient(stack)) {
if (!player.getAbilities().instabuild) stack.shrink(1);
this.tame(player);
this.setOrderedToSit(false);
setJobMode(JobMode.GUARD);
if (this.level() instanceof ServerLevel sw) {
sw.sendParticles(ParticleTypes.HEART, this.getX(), this.getEyeY(), this.getZ(), 7, 0.3, 0.3, 0.3, 0.02);
}
player.sendSystemMessage(Component.literal("Severus Snape: Very well. I shall accompany you."));
return InteractionResult.SUCCESS;
} else {
player.sendSystemMessage(Component.literal("Severus Snape: Bring me a proper potion ingredient if you expect my cooperation."));
return InteractionResult.CONSUME;
}
}
// 2. Owner interactions once tamed
if (this.isOwnedBy(player)) {
// Pink Tulip starts romance ONLY if player's base has a library & potions lab
if (stack.is(Items.PINK_TULIP)) {
if (!playerHomeHasLabAndLibrary(player)) {
player.sendSystemMessage(Component.literal("Severus Snape: I cannot remain somewhere without a proper potions laboratory and library."));
return InteractionResult.CONSUME;
}
if (!isRomanced()) {
if (!player.getAbilities().instabuild) stack.shrink(1);
setRomanced(true);
this.homePos = findPlayerHome(player);
this.setOrderedToSit(true);
setJobMode(JobMode.BREW);
if (this.level() instanceof ServerLevel sw) {
sw.sendParticles(ParticleTypes.HEART, this.getX(), this.getEyeY(), this.getZ(), 12, 0.4, 0.4, 0.4, 0.02);
}
player.sendSystemMessage(Component.literal("Severus Snape: ...Unexpected. Very well, I will stay here and tend to the brewing."));
} else {
player.sendSystemMessage(Component.literal("Severus Snape: You have already given me one."));
}
return InteractionResult.SUCCESS;
}
// Empty hand toggles Staying at Base (defaults to BREW) vs Following
if (stack.isEmpty()) {
if (!isRomanced()) {
player.sendSystemMessage(Component.literal("Severus Snape: I will follow you for now. Offer a pink tulip once you have built a proper lab and library."));
return InteractionResult.SUCCESS;
}
if (!playerHomeHasLabAndLibrary(player)) {
this.setOrderedToSit(false);
setJobMode(JobMode.GUARD);
player.sendSystemMessage(Component.literal("Severus Snape: Your laboratory or library is incomplete. I shall follow you instead."));
return InteractionResult.SUCCESS;
}
boolean nowStaying = !this.isOrderedToSit();
this.setOrderedToSit(nowStaying);
if (nowStaying) {
this.homePos = findPlayerHome(player);
setJobMode(JobMode.BREW);
player.sendSystemMessage(Component.literal("Severus Snape: I will remain at your base and brew potions."));
} else {
if (this.isSleeping()) this.stopSleeping();
setJobMode(JobMode.GUARD);
player.sendSystemMessage(Component.literal("Severus Snape: Lead on. I will watch your back."));
}
return InteractionResult.SUCCESS;
}
// Work commands while staying at base
if (this.isOrderedToSit()) {
if (stack.is(Items.GLASS_BOTTLE)) {
setJobMode(JobMode.BREW);
player.sendSystemMessage(Component.literal("Severus Snape: Very well, I shall return to brewing potions."));
return InteractionResult.SUCCESS;
}
if (stack.getItem() instanceof HoeItem) {
setJobMode(JobMode.FARM);
if (!player.getAbilities().instabuild) stack.hurtAndBreak(1, player, LivingEntity.getSlotForHand(hand));
player.sendSystemMessage(Component.literal("Severus Snape: I will harvest mature crops."));
return InteractionResult.SUCCESS;
}
if (stack.getItem() instanceof AxeItem) {
setJobMode(JobMode.WOODCUT);
if (!player.getAbilities().instabuild) stack.hurtAndBreak(1, player, LivingEntity.getSlotForHand(hand));
player.sendSystemMessage(Component.literal("Severus Snape: I will gather wood."));
return InteractionResult.SUCCESS;
}
if (stack.is(Items.DANDELION) || stack.is(Items.POPPY) || stack.is(Items.AZURE_BLUET) || stack.is(Items.CORNFLOWER) || stack.is(Items.SHORT_GRASS)) {
setJobMode(JobMode.FLOWERS);
if (!player.getAbilities().instabuild) stack.shrink(1);
player.sendSystemMessage(Component.literal("Severus Snape: I will collect flowers and herbs."));
return InteractionResult.SUCCESS;
}
if (player.isShiftKeyDown() && stack.getItem() instanceof BlockItem bi && !isDisallowedStone(bi.getBlock())) {
setTargetCollectBlock(bi.getBlock());
setJobMode(JobMode.COLLECT_BLOCK);
player.sendSystemMessage(Component.literal("Severus Snape: I will gather " + bi.getBlock().getName().getString() + "."));
return InteractionResult.SUCCESS;
}
}
}
}
return super.mobInteract(player, hand);
}
private boolean isPotionIngredient(ItemStack stack) {
if (stack.isEmpty()) return false;
if (stack.is(Items.NETHER_WART) || stack.is(Items.SPIDER_EYE) || stack.is(Items.SUGAR) || stack.is(Items.REDSTONE) ||
stack.is(Items.GLOWSTONE_DUST) || stack.is(Items.GUNPOWDER) || stack.is(Items.FERMENTED_SPIDER_EYE) ||
stack.is(Items.BLAZE_POWDER) || stack.is(Items.GHAST_TEAR) || stack.is(Items.MAGMA_CREAM) || stack.is(Items.RABBIT_FOOT) ||
stack.is(Items.GLISTERING_MELON_SLICE) || stack.is(Items.PUFFERFISH)) {
return true;
}
ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
return id != null && id.getNamespace().equals("alchemia");
}
private boolean playerHomeHasLabAndLibrary(Player player) {
BlockPos home = findPlayerHome(player);
if (home == null) return false;
Level world = player.level();
int labScore = 0;
int shelves = 0;
int r = 8;
for (BlockPos pos : BlockPos.betweenClosed(home.offset(-r, -2, -r), home.offset(r, 2, r))) {
Block b = world.getBlockState(pos).getBlock();
ResourceLocation id = BuiltInRegistries.BLOCK.getKey(b);
if (b instanceof BrewingStandBlock || b == Blocks.CAULDRON || b == Blocks.WATER_CAULDRON
|| b == Blocks.CRAFTING_TABLE || (id != null && id.getNamespace().equals("alchemia"))) {
labScore++;
}
if (b == Blocks.BOOKSHELF) shelves++;
if (labScore >= 3 && shelves >= 6) return true;
}
return labScore >= 3 && shelves >= 6;
}
private BlockPos findPlayerHome(Player player) {
if (player instanceof ServerPlayer sp && sp.getRespawnPosition() != null) {
return sp.getRespawnPosition();
}
return player.blockPosition();
}
private boolean isDisallowedStone(Block b) {
return b == Blocks.STONE || b == Blocks.COBBLESTONE || b == Blocks.ANDESITE || b == Blocks.DIORITE || b == Blocks.GRANITE ||
b == Blocks.DEEPSLATE || b == Blocks.TUFF || b == Blocks.BASALT || b == Blocks.BLACKSTONE || b == Blocks.END_STONE ||
b == Blocks.NETHERRACK;
}
}
public static class SnapeSleepGoal extends Goal {
private final SnapeEntity snape;
private BlockPos bedPos;
public SnapeSleepGoal(SnapeEntity snape) {
this.snape = snape;
this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
}
@Override
public boolean canUse() {
if (!snape.isOrderedToSit()) return false;
if (snape.level().isDay()) return false;
if (snape.getTarget() != null || snape.hasNearbyHostiles(20.0)) return false;
if (snape.isPlayerWithinOneBlock()) return false;
if (snape.isSleeping()) return true;
this.bedPos = findNearestBed();
return this.bedPos != null;
}
@Override
public boolean canContinueToUse() {
if (!snape.isOrderedToSit() || snape.level().isDay()) return false;
if (snape.getTarget() != null || snape.hasNearbyHostiles(20.0)) return false;
if (snape.isPlayerWithinOneBlock()) return false;
return this.bedPos != null && snape.level().getBlockState(this.bedPos).getBlock() instanceof BedBlock;
}
@Override
public void start() {
if (this.bedPos != null && !snape.isSleeping()) {
snape.getNavigation().moveTo(this.bedPos.getX() + 0.5, this.bedPos.getY() + 0.5, this.bedPos.getZ() + 0.5, 1.0);
}
}
@Override
public void tick() {
if (this.bedPos == null) return;
if (!snape.isSleeping()) {
if (snape.distanceToSqr(Vec3.atCenterOf(this.bedPos)) <= 4.0) {
snape.getNavigation().stop();
snape.startSleeping(this.bedPos);
} else if (snape.tickCount % 20 == 0) {
snape.getNavigation().moveTo(this.bedPos.getX() + 0.5, this.bedPos.getY() + 0.5, this.bedPos.getZ() + 0.5, 1.0);
}
}
}
@Override
public void stop() {
if (snape.isSleeping()) {
snape.stopSleeping();
}
this.bedPos = null;
}
private BlockPos findNearestBed() {
Level world = snape.level();
BlockPos origin = snape.blockPosition();
BlockPos best = null;
double bestDist = Double.MAX_VALUE;
for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-16, -3, -16), origin.offset(16, 3, 16))) {
BlockState state = world.getBlockState(pos);
if (state.getBlock() instanceof BedBlock && state.getValue(BedBlock.PART) == BedPart.HEAD && !state.getValue(BedBlock.OCCUPIED)) {
double d = pos.distSqr(origin);
if (d < bestDist) {
bestDist = d;
best = pos.immutable();
}
}
}
return best;
}
}
public static class SnapeWorkGoal extends Goal {
private final SnapeEntity snape;
private BlockPos targetPos;
public SnapeWorkGoal(SnapeEntity snape) {
this.snape = snape;
this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
}
@Override
public boolean canUse() {
if (!snape.isOrderedToSit()) return false;
if (snape.isSleeping()) return false;
// Pause work if player is within a 1-block radius
if (snape.isPlayerWithinOneBlock()) return false;
SnapeEntity.JobMode mode = snape.getJobMode();
if (mode == SnapeEntity.JobMode.NONE || mode == SnapeEntity.JobMode.GUARD) return false;
if (mode == SnapeEntity.JobMode.BREW && snape.brewCooldown > 0) return false;
if (mode != SnapeEntity.JobMode.BREW && snape.workScanCooldown > 0) {
snape.workScanCooldown--;
return false;
}
this.targetPos = findWorkTarget(mode);
return this.targetPos != null;
}
@Override
public boolean canContinueToUse() {
if (!snape.isOrderedToSit() || snape.isSleeping()) return false;
if (snape.isPlayerWithinOneBlock()) {
snape.getNavigation().stop();
return false;
}
return this.targetPos != null && snape.level().isLoaded(this.targetPos)
&& snape.distanceToSqr(Vec3.atCenterOf(this.targetPos)) > 2.2;
}
@Override
public void start() {
if (this.targetPos != null) {
snape.getNavigation().moveTo(this.targetPos.getX() + 0.5, this.targetPos.getY() + 1, this.targetPos.getZ() + 0.5, 1.15);
}
}
@Override
public void tick() {
if (this.targetPos == null) return;
if (snape.isPlayerWithinOneBlock()) {
snape.getNavigation().stop();
this.targetPos = null;
return;
}
double dist = snape.distanceToSqr(Vec3.atCenterOf(this.targetPos));
if (dist <= 3.5) {
snape.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(this.targetPos));
performWorkAt(targetPos);
this.targetPos = null;
snape.workScanCooldown = 20;
} else if (snape.tickCount % 20 == 0) {
snape.getNavigation().moveTo(this.targetPos.getX() + 0.5, this.targetPos.getY() + 1, this.targetPos.getZ() + 0.5, 1.15);
}
}
@Override
public void stop() {
this.targetPos = null;
}
private BlockPos findWorkTarget(SnapeEntity.JobMode mode) {
Level world = snape.level();
BlockPos origin = snape.blockPosition();
int radius = (mode == SnapeEntity.JobMode.COLLECT_BLOCK) ? 24 : 16;
Block targetBlock = snape.getTargetCollectBlock();
BlockPos best = null;
double bestDist = Double.MAX_VALUE;
for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-radius, -2, -radius), origin.offset(radius, 4, radius))) {
BlockState state = world.getBlockState(pos);
Block b = state.getBlock();
ResourceLocation id = BuiltInRegistries.BLOCK.getKey(b);
boolean match = false;
if (mode == SnapeEntity.JobMode.BREW) {
boolean isAlchemiaStation = id != null && id.getNamespace().equals("alchemia")
&& (id.getPath().contains("cauldron") || id.getPath().contains("mortar"));
if (b instanceof BrewingStandBlock || b == Blocks.CAULDRON || b == Blocks.WATER_CAULDRON || isAlchemiaStation) {
match = true;
}
} else if (mode == SnapeEntity.JobMode.FARM && isMatureCrop(state)) {
match = true;
} else if (mode == SnapeEntity.JobMode.WOODCUT && state.is(BlockTags.LOGS) && world.getBlockState(pos.above()).isAir()) {
match = true;
} else if (mode == SnapeEntity.JobMode.FLOWERS && (state.is(BlockTags.FLOWERS) || b == Blocks.SHORT_GRASS || b == Blocks.TALL_GRASS)) {
match = true;
} else if (mode == SnapeEntity.JobMode.COLLECT_BLOCK && targetBlock != null && b == targetBlock && !snape.isDisallowedStone(targetBlock)) {
match = true;
}
if (match) {
double d = pos.distSqr(origin);
if (d < bestDist) {
bestDist = d;
best = pos.immutable();
}
}
}
return best;
}
private boolean isMatureCrop(BlockState state) {
Block b = state.getBlock();
if (b instanceof CropBlock cb) return cb.isMaxAge(state);
if (b == Blocks.NETHER_WART) return state.getValue(NetherWartBlock.AGE) >= 3;
return false;
}
private ItemStack createBrewedPotion() {
// Try picking an Alchemia potion/brew item if Alchemia is installed (50% chance)
if (snape.getRandom().nextBoolean()) {
List<Item> alchemiaPotions = new ArrayList<>();
for (Item item : BuiltInRegistries.ITEM) {
ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
if (id != null && id.getNamespace().equals("alchemia")
&& (id.getPath().contains("potion") || id.getPath().contains("elixir") || id.getPath().contains("draught") || id.getPath().contains("brew"))) {
alchemiaPotions.add(item);
}
}
if (!alchemiaPotions.isEmpty()) {
return new ItemStack(alchemiaPotions.get(snape.getRandom().nextInt(alchemiaPotions.size())));
}
}
List<Holder> potions = List.of(
Potions.HEALING,
Potions.STRONG_HEALING,
Potions.SWIFTNESS,
Potions.REGENERATION,
Potions.STRENGTH,
Potions.FIRE_RESISTANCE,
Potions.NIGHT_VISION
);
Holder chosen = potions.get(snape.getRandom().nextInt(potions.size()));
return PotionContents.createItemStack(Items.POTION, chosen);
}
private void storeOrDropPotion(Level world, BlockPos stationPos, ItemStack potion) {
// Look for an adjacent chest or Alchemia cabinet within 3 blocks
for (BlockPos p : BlockPos.betweenClosed(stationPos.offset(-3, -1, -3), stationPos.offset(3, 1, 3))) {
BlockEntity be = world.getBlockEntity(p);
if (be instanceof Container container) {
for (int slot = 0; slot < container.getContainerSize(); slot++) {
ItemStack existing = container.getItem(slot);
if (existing.isEmpty()) {
container.setItem(slot, potion);
container.setChanged();
return;
}
}
}
}
ItemEntity drop = new ItemEntity(world, snape.getX(), snape.getY() + 0.5, snape.getZ(), potion);
world.addFreshEntity(drop);
}
private void performWorkAt(BlockPos pos) {
Level world = snape.level();
BlockState state = world.getBlockState(pos);
Block b = state.getBlock();
SnapeEntity.JobMode mode = snape.getJobMode();
if (mode == SnapeEntity.JobMode.BREW) {
snape.brewCooldown = 300; // Brews every 15 seconds
ItemStack brewed = createBrewedPotion();
storeOrDropPotion(world, pos, brewed);
if (world instanceof ServerLevel sw) {
sw.sendParticles(ParticleTypes.WITCH, pos.getX() + 0.5, pos.getY() + 1.1, pos.getZ() + 0.5, 10, 0.25, 0.25, 0.25, 0.02);
sw.playSound(null, pos, SoundEvents.BREWING_STAND_BREW, SoundSource.NEUTRAL, 0.8f, 1.0f);
}
} else if (mode == SnapeEntity.JobMode.FARM && isMatureCrop(state)) {
world.destroyBlock(pos, true, snape);
if (b instanceof CropBlock || b == Blocks.NETHER_WART) {
world.setBlock(pos, b.defaultBlockState(), Block.UPDATE_ALL);
}
} else if (mode == SnapeEntity.JobMode.WOODCUT && state.is(BlockTags.LOGS)) {
BlockPos p = pos;
for (int i = 0; i < 6; i++) {
if (world.getBlockState(p).is(BlockTags.LOGS)) {
world.destroyBlock(p, true, snape);
p = p.above();
} else break;
}
} else if (mode == SnapeEntity.JobMode.FLOWERS && (state.is(BlockTags.FLOWERS) || b == Blocks.SHORT_GRASS || b == Blocks.TALL_GRASS)) {
world.destroyBlock(pos, true, snape);
} else if (mode == SnapeEntity.JobMode.COLLECT_BLOCK && b == snape.getTargetCollectBlock()) {
world.destroyBlock(pos, true, snape);
}
}
}
@EventBusSubscriber(modid = MOD_ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public static class ClientEvents {
@SubscribeEvent
public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
event.registerEntityRenderer(SNAPE_ENTITY_TYPE.get(), SnapeRenderer::new);
}
}
public static class SnapeRenderer extends MobRenderer<SnapeEntity, PlayerModel<SnapeEntity>> {

private static final ResourceLocation SNAPE_TEXTURE =
ResourceLocation.fromNamespaceAndPath(MOD_ID, "textures/entity/severus-snape.png");
public SnapeRenderer(EntityRendererProvider.Context ctx) {
super(ctx, new PlayerModel<>(ctx.bakeLayer(ModelLayers.PLAYER), false), 0.5f);
}
@Override
public ResourceLocation getTextureLocation(SnapeEntity entity) {
return SNAPE_TEXTURE;
}
}
}
