package com.craftai4u.severus_snape;

import com.mojang.serialization.Codec;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.OwnerHurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.OwnerHurtTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.SmallFireball;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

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
        NeoForge.EVENT_BUS.addListener(this::onWorldLoad);
    }

    private void registerAttributes(EntityAttributeCreationEvent event) {
        event.put(SNAPE_ENTITY_TYPE.get(), SnapeEntity.createAttributes().build());
    }

    private void onWorldLoad(LevelEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel world && world.dimension() == Level.OVERWORLD) {
            SnapeWorldState state = SnapeWorldState.get(world);
            if (!state.generated) {
                generateSnapeHouseAndSpawn(world);
                state.generated = true;
                state.setDirty();
            }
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
    }

    private static BlockPos findBuildBase(ServerLevel world, BlockPos near) {
        int x = near.getX();
        int z = near.getZ();
        int y = world.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
        return new BlockPos(x, y, z);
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

        // Clear area above & build foundation/walls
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
                    if (isEdge) {
                        if (dy <= 3) {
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
        }

        // Roof
        BlockState roofSlab = Blocks.SPRUCE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP);
        for (int dx = -1; dx <= width; dx++) {
            for (int dz = -1; dz <= depth; dz++) {
                setBlock(world, base.offset(dx, height + 1, dz), roofSlab);
            }
        }

        // Front Door (Facing South at dz = 0)
        BlockPos doorBase = base.offset(width / 2, 1, 0);
        setBlock(world, doorBase, Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.SOUTH).setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        setBlock(world, doorBase.above(), Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.SOUTH).setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));

        // Interior Library & Potions Lab (Uses Alchemia stations if installed!)
        setBlock(world, base.offset(1, 1, 1), Blocks.BOOKSHELF.defaultBlockState());
        setBlock(world, base.offset(1, 2, 1), Blocks.BOOKSHELF.defaultBlockState());
        setBlock(world, base.offset(1, 1, 2), Blocks.BOOKSHELF.defaultBlockState());
        setBlock(world, base.offset(1, 2, 2), Blocks.BOOKSHELF.defaultBlockState());
        setBlock(world, base.offset(5, 1, 1), Blocks.BOOKSHELF.defaultBlockState());
        setBlock(world, base.offset(5, 2, 1), Blocks.BOOKSHELF.defaultBlockState());

        Block alchemyCauldron = getBlockOrFallback("alchemia:alchemical_cauldron", Blocks.WATER_CAULDRON);
        Block alchemyMortar = getBlockOrFallback("alchemia:mortar", Blocks.BREWING_STAND);
