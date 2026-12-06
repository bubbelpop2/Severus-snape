package com.craftai4u.severus_snape;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityTypeBuilder;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerWorldEvents;
import net.fabricmc.fabric.api.item.v1.FabricItemSettings;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

import net.minecraft.block.*;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.MobEntityRenderer;
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.entity.*;
import net.minecraft.entity.ai.goal.*;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.boss.WitherEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.passive.TameableEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.SmallFireballEntity;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.state.property.Properties;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;
import net.minecraft.world.WorldEvents;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.PersistentState;
import net.minecraft.world.PersistentStateManager;
import net.minecraft.entity.ai.RangedAttackMob;
import net.minecraft.entity.mob.EvokerFangsEntity;
import net.minecraft.block.enums.SlabType;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.ai.goal.ProjectileAttackGoal;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public class SeverusSnapeMod implements ModInitializer {
    public static final String MOD_ID = "severus_snape";
    public static final Identifier SNAPE_ID = new Identifier(MOD_ID, "severus_snape");

    public static final EntityType<SnapeEntity> SNAPE_ENTITY_TYPE = Registry.register(
            Registries.ENTITY_TYPE,
            SNAPE_ID,
            FabricEntityTypeBuilder.createMob()
                    .entityFactory(SnapeEntity::new)
                    .dimensions(EntityDimensions.fixed(0.6f, 1.95f))
                    .trackRangeChunks(8)
                    .defaultAttributes(SnapeEntity::createAttributes)
                    .build()
    );

    public static final Item SNAPE_SPAWN_EGG = Registry.register(
            Registries.ITEM,
            new Identifier(MOD_ID, "severus_snape_spawn_egg"),
            new net.minecraft.item.SpawnEggItem(SNAPE_ENTITY_TYPE, 0x1A1A1A, 0x6B6B6B, new FabricItemSettings())
    );

    @Override
    public void onInitialize() {
        if (FabricLoader.getInstance().getEnvironmentType() == EnvType.CLIENT) {
            ClientOnly.initClient();
        }

        ServerWorldEvents.LOAD.register((server, world) -> {
            if (world.getRegistryKey() == World.OVERWORLD) {
                SnapeWorldState state = SnapeWorldState.get(world);
                if (!state.generated) {
                    generateSnapeHouseAndSpawn(world);
                    state.generated = true;
                    state.markDirty();
                }
            }
        });
    }

    private static void generateSnapeHouseAndSpawn(ServerWorld world) {
        BlockPos spawn = world.getSpawnPos();
        BlockPos base = findBuildBase(world, spawn.add(128, 0, 128));
        buildHouse(world, base);
        buildGarden(world, base);
        SnapeEntity snape = SNAPE_ENTITY_TYPE.create(world);
        if (snape != null) {
            snape.refreshPositionAndAngles(base.getX() + 3.5, base.getY() + 1, base.getZ() + 3.5, 0, 0);
            snape.setCustomName(Text.literal("Severus Snape"));
            snape.setCustomNameVisible(true);
            snape.setPersistent();
            world.spawnEntity(snape);
        }
    }

    private static BlockPos findBuildBase(ServerWorld world, BlockPos near) {
        int x = near.getX();
        int z = near.getZ();
        int y = world.getTopY(Heightmap.Type.WORLD_SURFACE, x, z);
        return new BlockPos(x, y, z);
    }

    private static void setBlock(ServerWorld world, BlockPos pos, BlockState state) {
        Chunk c = world.getChunk(pos);
        world.setBlockState(pos, state, Block.NOTIFY_ALL);
    }

    private static void buildHouse(ServerWorld world, BlockPos base) {
        // Simple 7x7 cottage with lab and small library
        int width = 7;
        int depth = 7;
        int height = 4;
        Block floor = Blocks.SPRUCE_PLANKS;
        Block wall = Blocks.SPRUCE_PLANKS;
        Block corner = Blocks.STONE_BRICKS;
        Block roof = Blocks.SPRUCE_STAIRS;
        Block glass = Blocks.GLASS_PANE;

        for (int dx = 0; dx < width; dx++) {
            for (int dz = 0; dz < depth; dz++) {
                BlockPos p = base.add(dx, 0, dz);
                setBlock(world, p, floor.getDefaultState());
                for (int dy = 1; dy <= height; dy++) {
                    BlockPos w = base.add(dx, dy, dz);
                    boolean isEdge = dx == 0 || dz == 0 || dx == width - 1 || dz == depth - 1;
                    if (isEdge) {
                        if (dy == 1 || dy == 2 || dy == 3) {
                            if ((dx == width / 2 && dz == 0 && dy <= 2)) {
                                // doorway
                                setBlock(world, w, Blocks.AIR.getDefaultState());
                            } else if ((dx == 1 || dx == width - 2) && (dz == depth - 1) && dy == 2) {
                                setBlock(world, w, glass.getDefaultState());
                            } else if ((dz == 1 || dz == depth - 2) && (dx == 0 || dx == width - 1) && dy == 2) {
                                setBlock(world, w, glass.getDefaultState());
                            } else {
                                setBlock(world, w, (dx % 2 == 0 && dz % 2 == 0) ? corner.getDefaultState() : wall.getDefaultState());
                            }
                        }
                    } else {
                        setBlock(world, w, Blocks.AIR.getDefaultState());
                    }
                }
            }
        }
        // Door
        BlockPos doorBase = base.add(width / 2, 1, 0);
        setBlock(world, doorBase, Blocks.OAK_DOOR.getDefaultState().with(DoorBlock.FACING, Direction.SOUTH).with(DoorBlock.HALF, DoubleBlockHalf.LOWER).with(DoorBlock.OPEN, false));
        setBlock(world, doorBase.up(1), Blocks.OAK_DOOR.getDefaultState().with(DoorBlock.FACING, Direction.SOUTH).with(DoorBlock.HALF, DoubleBlockHalf.UPPER).with(DoorBlock.OPEN, false));

        // Roof (simple flat + rim)
        for (int dx = -1; dx <= width; dx++) {
            for (int dz = -1; dz <= depth; dz++) {
                BlockPos rp = base.add(dx, 5, dz);
                BlockState rs = Blocks.SPRUCE_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.TOP);
                setBlock(world, rp, rs);
            }
        }

        // Interior lab
        setBlock(world, base.add(1, 1, 1), Blocks.CAULDRON.getDefaultState().with(LeveledCauldronBlock.LEVEL, 3));
        setBlock(world, base.add(1, 1, 2), Blocks.BREWING_STAND.getDefaultState());
        setBlock(world, base.add(1, 1, 3), Blocks.CRAFTING_TABLE.getDefaultState());
        setBlock(world, base.add(1, 1, 4), Blocks.CHEST.getDefaultState().with(ChestBlock.FACING, Direction.EAST));

        // Small library corner
        setBlock(world, base.add(5, 1, 3), Blocks.LECTERN.getDefaultState());
        for (int y = 1; y <= 3; y++) {
            setBlock(world, base.add(5, y, 4), Blocks.BOOKSHELF.getDefaultState());
            setBlock(world, base.add(4, y, 4), Blocks.BOOKSHELF.getDefaultState());
            setBlock(world, base.add(4, y, 5), Blocks.BOOKSHELF.getDefaultState());
        }

        // Torches
        setBlock(world, base.add(3, 3, 1), Blocks.WALL_TORCH.getDefaultState().with(WallTorchBlock.FACING, Direction.SOUTH));
        setBlock(world, base.add(3, 3, 5), Blocks.WALL_TORCH.getDefaultState().with(WallTorchBlock.FACING, Direction.NORTH));
    }

    private static void buildGarden(ServerWorld world, BlockPos base) {
        // A small 5x5 garden just outside the door
        BlockPos g0 = base.add(-1, 0, -6);
        for (int dx = 0; dx < 7; dx++) {
            for (int dz = 0; dz < 7; dz++) {
                BlockPos p = g0.add(dx, 0, dz);
                setBlock(world, p, Blocks.DIRT.getDefaultState());
            }
        }
        // Farmland with water center
        for (int dx = 1; dx <= 5; dx++) {
            for (int dz = 1; dz <= 5; dz++) {
                BlockPos p = g0.add(dx, 0, dz);
                if (dx == 3 && dz == 3) {
                    setBlock(world, p, Blocks.WATER.getDefaultState());
                } else {
                    setBlock(world, p, Blocks.FARMLAND.getDefaultState().with(FarmlandBlock.MOISTURE, 7));
                }
            }
        }
        // Plant crops
        setBlock(world, g0.add(1, 1, 1), Blocks.WHEAT.getDefaultState().with(CropBlock.AGE, 7));
        setBlock(world, g0.add(2, 1, 1), Blocks.CARROTS.getDefaultState().with(CropBlock.AGE, 7));
        setBlock(world, g0.add(3, 1, 1), Blocks.POTATOES.getDefaultState().with(CropBlock.AGE, 7));
        setBlock(world, g0.add(4, 1, 1), Blocks.BEETROOTS.getDefaultState().with(BeetrootsBlock.AGE, 3));
        setBlock(world, g0.add(5, 1, 1), Blocks.WHEAT.getDefaultState().with(CropBlock.AGE, 7));
        // Sugar cane line
        BlockPos waterEdge = g0.add(3, 0, 3);
        for (Direction d : Direction.Type.HORIZONTAL) {
            BlockPos cane = waterEdge.offset(d);
            setBlock(world, cane, Blocks.SUGAR_CANE.getDefaultState());
        }
        // Nether wart patch
        BlockPos netherPatch = base.add(9, 0, 1);
        for (int dx = 0; dx < 3; dx++) {
            for (int dz = 0; dz < 3; dz++) {
                setBlock(world, netherPatch.add(dx, 0, dz), Blocks.SOUL_SAND.getDefaultState());
                setBlock(world, netherPatch.add(dx, 1, dz), Blocks.NETHER_WART.getDefaultState().with(NetherWartBlock.AGE, 3));
            }
        }
        // Flowers
        setBlock(world, base.add(-2, 1, 2), Blocks.PINK_TULIP.getDefaultState());
        setBlock(world, base.add(-2, 1, 3), Blocks.OXEYE_DAISY.getDefaultState());
    }

    public static class SnapeWorldState extends PersistentState {
        public boolean generated = false;

        public static SnapeWorldState get(ServerWorld world) {
            PersistentStateManager mgr = world.getPersistentStateManager();
            return mgr.getOrCreate(new PersistentState.Type<>(SnapeWorldState::new, SnapeWorldState::fromNbt, null), MOD_ID + "_world");

        }

        public static SnapeWorldState fromNbt(NbtCompound nbt) {
            SnapeWorldState s = new SnapeWorldState();
            s.generated = nbt.getBoolean("generated");
            return s;
        }

        @Override
        public NbtCompound writeNbt(NbtCompound nbt) {
            nbt.putBoolean("generated", generated);
            return nbt;
        }
    }

    @Environment(EnvType.CLIENT)
    public static class ClientOnly {
        public static void initClient() {
            EntityRendererRegistry.register(SNAPE_ENTITY_TYPE, SnapeRenderer::new);
        }
    }
}

class SnapeEntity extends TameableEntity implements RangedAttackMob {
        @Override
    public net.minecraft.entity.passive.PassiveEntity createChild(net.minecraft.server.world.ServerWorld world, net.minecraft.entity.passive.PassiveEntity entity) {
        return null;
    }
    @Override
    public net.minecraft.world.EntityView method_48926() {
        return this.getWorld();
    }

    private static final TrackedData<Boolean> ROMANCED = DataTracker.registerData(SnapeEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    private static final TrackedData<Byte> MODE = DataTracker.registerData(SnapeEntity.class, TrackedDataHandlerRegistry.BYTE);
    private static final TrackedData<String> TARGET_BLOCK_ID = DataTracker.registerData(SnapeEntity.class, TrackedDataHandlerRegistry.STRING);

    private BlockPos homePos = null;
     int workScanCooldown = 0;
    private int kissCooldown = 0;
    private int crouchSyncTicks = 0;

    public enum JobMode {
        NONE,
        GUARD,
        FARM,
        WOODCUT,
        FLOWERS,
        COLLECT_BLOCK
    }

    protected SnapeEntity(EntityType<? extends TameableEntity> entityType, World world) {
        super(entityType, world);
        this.setCanPickUpLoot(true);
        this.experiencePoints = 5;
    }

    public static DefaultAttributeContainer.Builder createAttributes() {
        return MobEntity.createMobAttributes()
                .add(EntityAttributes.GENERIC_MAX_HEALTH, 40.0)
                .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.35)
                .add(EntityAttributes.GENERIC_ATTACK_DAMAGE, 6.0)
                .add(EntityAttributes.GENERIC_FOLLOW_RANGE, 28.0)
                .add(EntityAttributes.GENERIC_ARMOR, 4.0);
    }

    @Override
    protected void initGoals() {
        this.goalSelector.add(1, new SitGoal(this));
                this.goalSelector.add(2, new ProjectileAttackGoal(this, 1.1, 40, 12.0f));
        this.goalSelector.add(3, new MeleeAttackGoal(this, 1.2, true));
        this.goalSelector.add(4, new FollowOwnerGoal(this, 1.1, 4.0f, 2.0f, false));
        this.goalSelector.add(5, new SnapeWorkGoal(this));
        this.goalSelector.add(6, new WanderAroundFarGoal(this, 1.0));
        this.goalSelector.add(7, new LookAtEntityGoal(this, PlayerEntity.class, 8.0f));
        this.goalSelector.add(8, new LookAroundGoal(this));

        this.targetSelector.add(1, new TrackOwnerAttackerGoal(this));
        this.targetSelector.add(2, new AttackWithOwnerGoal(this));
        this.targetSelector.add(3, new ActiveTargetGoal<>(this, HostileEntity.class, true));
    }

    @Override
    protected void initDataTracker() {
        super.initDataTracker();
        this.dataTracker.startTracking(ROMANCED, false);
        this.dataTracker.startTracking(MODE, (byte) JobMode.GUARD.ordinal());
        this.dataTracker.startTracking(TARGET_BLOCK_ID, "");
    }

    public boolean isRomanced() {
        return this.dataTracker.get(ROMANCED);
    }

    public void setRomanced(boolean r) {
        this.dataTracker.set(ROMANCED, r);
    }

    public JobMode getJobMode() {
        int idx = this.dataTracker.get(MODE);
        if (idx < 0 || idx >= JobMode.values().length) return JobMode.NONE;
        return JobMode.values()[idx];
    }

    public void setJobMode(JobMode mode) {
        this.dataTracker.set(MODE, (byte) mode.ordinal());
    }

    public void setTargetCollectBlock(Block block) {
        Identifier id = Registries.BLOCK.getId(block);
        this.dataTracker.set(TARGET_BLOCK_ID, id == null ? "" : id.toString());
    }

    public Block getTargetCollectBlock() {
        String s = this.dataTracker.get(TARGET_BLOCK_ID);
        if (s == null || s.isEmpty()) return null;
        return Registries.BLOCK.get(new Identifier(s));
    }

    @Override
    public void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        nbt.putBoolean("Romanced", isRomanced());
        nbt.putByte("JobMode", (byte) getJobMode().ordinal());
        nbt.putString("TargetBlock", this.dataTracker.get(TARGET_BLOCK_ID));
        if (homePos != null) {
            nbt.putInt("HomeX", homePos.getX());
            nbt.putInt("HomeY", homePos.getY());
            nbt.putInt("HomeZ", homePos.getZ());
        }
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        setRomanced(nbt.getBoolean("Romanced"));
        byte m = nbt.getByte("JobMode");
        if (m >= 0 && m < JobMode.values().length) setJobMode(JobMode.values()[m]);
        this.dataTracker.set(TARGET_BLOCK_ID, nbt.getString("TargetBlock"));
        if (nbt.contains("HomeX")) {
            homePos = new BlockPos(nbt.getInt("HomeX"), nbt.getInt("HomeY"), nbt.getInt("HomeZ"));
        }
    }

    @Override
    public boolean damage(DamageSource source, float amount) {
        boolean res = super.damage(source, amount);
        if (res && this.isAlive()) {
            this.setSitting(false);
        }
        return res;
    }

    @Override
    public void tick() {
        super.tick();
        if (!this.getWorld().isClient) {
            if (kissCooldown > 0) kissCooldown--;
            if (crouchSyncTicks > 0) {
                crouchSyncTicks--;
                if (crouchSyncTicks == 0) this.setSneaking(false);
            }
            if (this.getOwner() instanceof PlayerEntity owner) {
                // Kiss behavior when romanced and sneaking close
                if (isRomanced() && owner.isSneaking() && this.distanceTo(owner) < 0.8 && kissCooldown == 0) {
                    this.setSneaking(true);
                    crouchSyncTicks = 20;
                    kissCooldown = 100;
                    if (this.getWorld() instanceof ServerWorld sw) {
                        sw.spawnParticles(ParticleTypes.HEART, (this.getX() + owner.getX()) / 2.0, (this.getEyeY() + owner.getEyeY()) / 2.0, (this.getZ() + owner.getZ()) / 2.0, 6, 0.2, 0.2, 0.2, 0.01);
                        sw.playSound(null, this.getBlockPos(), SoundEvents.ENTITY_VILLAGER_YES, SoundCategory.NEUTRAL, 0.8f, 1.2f);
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
                    Object arg = (p == String.class) ? spellId : new Identifier(spellId);
                    spellObj = m.invoke(null, arg);
                    if (spellObj != null) break;
                }
            }
            if (spellObj == null) return false;

            // Try MobSpells.cast(...) first, then Casting.cast(...)
            String[] helperClasses = {
                "net.tonicarter.tonimagic.api.MobSpells",
                "net.tonicarter.tonimagic.cast.Casting"
            };
            for (String clsName : helperClasses) {
                Class<?> helper = Class.forName(clsName);
                for (var m : helper.getMethods()) {
                    if (!m.getName().toLowerCase().contains("cast")) continue;
                    Class<?>[] params = m.getParameterTypes();
                    if (params.length == 3 && params[0].isInstance(this.getWorld()) && params[1].isInstance(this) && params[2].isInstance(spellObj)) {
                        m.invoke(null, this.getWorld(), this, spellObj);
                        return true;
                    }
                    if (params.length == 4 && params[0].isInstance(this.getWorld()) && params[1].isInstance(this) && params[2].isInstance(target) && params[3].isInstance(spellObj)) {
                        m.invoke(null, this.getWorld(), this, target, spellObj);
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
    public void shootAt(LivingEntity target, float pullProgress) {
        if (target == null || !this.canSee(target)) return;
        World world = this.getWorld();
        if (!world.isClient) {
            this.lookAt(net.minecraft.command.argument.EntityAnchorArgumentType.EntityAnchor.EYES, target.getEyePos());

            String spellId = (this.getHealth() < this.getMaxHealth() * 0.7f && this.random.nextFloat() < 0.25f)
                ? TONI_SUPPORT_SPELLS[this.random.nextInt(TONI_SUPPORT_SPELLS.length)]
                : TONI_ATTACK_SPELLS[this.random.nextInt(TONI_ATTACK_SPELLS.length)];

            // Cast via TONI's Magic Lib API if installed, otherwise fall back to vanilla fireball
            if (!castToniSpell(spellId, target)) {
                Vec3d from = this.getEyePos();
                Vec3d to = target.getEyePos();
                Vec3d dir = to.subtract(from).normalize();
                SmallFireballEntity fireball = new SmallFireballEntity(world, this, dir.x, dir.y, dir.z);
                fireball.setPosition(from.x, from.y, from.z);
                world.spawnEntity(fireball);
            }
        }
    }


    @Override
    public ActionResult interactMob(PlayerEntity player, Hand hand) {
        ItemStack stack = player.getStackInHand(hand);
        if (!this.getWorld().isClient) {
            if (!this.isTamed()) {
                if (isPotionIngredient(stack)) {
                    this.setOwner(player);
                    this.navigation.stop();
                    this.setTarget(null);
                    this.setSitting(false);
                    this.getWorld().sendEntityStatus(this, EntityStatuses.ADD_VILLAGER_HEART_PARTICLES);
                    if (!player.isCreative()) stack.decrement(1);
                    player.sendMessage(Text.literal("Severus Snape: Very well. I will accompany you."), false);
                    setJobMode(JobMode.GUARD);
                    return ActionResult.SUCCESS;
                }
            } else if (Objects.equals(this.getOwnerUuid(), player.getUuid())) {
                if (stack.isOf(Items.PINK_TULIP) && !isRomanced()) {
                    if (playerHomeHasLabAndLibrary(player)) {
                        setRomanced(true);
                        if (!player.isCreative()) stack.decrement(1);
                        this.getWorld().sendEntityStatus(this, EntityStatuses.ADD_VILLAGER_HEART_PARTICLES);
                        if (player.getBlockPos() != null) this.homePos = findPlayerHome(player);
                        player.sendMessage(Text.literal("Severus Snape: Hmph... I suppose I have grown fond of you."), false);
                        return ActionResult.SUCCESS;
                    } else {
                        player.sendMessage(Text.literal("Severus Snape: Your home lacks proper facilities. A laboratory and a library are required."), false);
                        return ActionResult.CONSUME;
                    }
                }
                if (stack.isEmpty() && player.isSneaking() && isRomanced()) {
                    this.setSitting(!this.isSitting());
                    player.sendMessage(Text.literal(this.isSitting() ? "Severus Snape will stay here." : "Severus Snape will follow you."), false);
                    return ActionResult.SUCCESS;
                }
                if (stack.getItem() instanceof BlockItem bi) {
                    Block b = bi.getBlock();
                    if (isDisallowedStone(b)) {
                        player.sendMessage(Text.literal("Severus Snape: I do not mine stone."), false);
                        return ActionResult.CONSUME;
                    }
                    setJobMode(JobMode.COLLECT_BLOCK);
                    setTargetCollectBlock(b);
                    if (!player.isCreative()) stack.decrement(1);
                    player.sendMessage(Text.literal("Severus Snape: I will collect some of that for you."), false);
                    return ActionResult.SUCCESS;
                }
                if (stack.isOf(Items.WHEAT_SEEDS)) {
                    setJobMode(JobMode.FARM);
                    if (!player.isCreative()) stack.decrement(1);
                    player.sendMessage(Text.literal("Severus Snape: I will tend to the crops."), false);
                    return ActionResult.SUCCESS;
                }
                if (stack.isOf(Items.IRON_AXE) || stack.isOf(Items.STONE_AXE) || stack.isOf(Items.DIAMOND_AXE) || stack.isOf(Items.NETHERITE_AXE) || stack.isOf(Items.WOODEN_AXE) || stack.isOf(Items.GOLDEN_AXE)) {
                    setJobMode(JobMode.WOODCUT);
                    if (!player.isCreative()) stack.damage(1, player, p -> {});
                    player.sendMessage(Text.literal("Severus Snape: I will gather wood."), false);
                    return ActionResult.SUCCESS;
                }
                if (stack.isOf(Items.DANDELION) || stack.isOf(Items.POPPY) || stack.isOf(Items.AZURE_BLUET) || stack.isOf(Items.CORNFLOWER) || stack.isOf(Items.PINK_TULIP)) {
                    setJobMode(JobMode.FLOWERS);
                    if (!player.isCreative()) stack.decrement(1);
                    player.sendMessage(Text.literal("Severus Snape: I will collect some flowers."), false);
                    return ActionResult.SUCCESS;
                }
            }
        }
        return super.interactMob(player, hand);
    }

    private boolean isPotionIngredient(ItemStack stack) {
        if (stack.isEmpty()) return false;
        Item i = stack.getItem();
        // Accept vanilla brewing ingredients
        if (stack.isOf(Items.NETHER_WART) || stack.isOf(Items.SPIDER_EYE) || stack.isOf(Items.SUGAR) || stack.isOf(Items.REDSTONE) ||
                stack.isOf(Items.GLOWSTONE_DUST) || stack.isOf(Items.GUNPOWDER) || stack.isOf(Items.FERMENTED_SPIDER_EYE) ||
                stack.isOf(Items.BLAZE_POWDER) || stack.isOf(Items.GHAST_TEAR) || stack.isOf(Items.MAGMA_CREAM) || stack.isOf(Items.RABBIT_FOOT) ||
                stack.isOf(Items.GLISTERING_MELON_SLICE) || stack.isOf(Items.PUFFERFISH)) {
            return true;
        }
        // Accept any item from Alchemia if present
        Identifier id = Registries.ITEM.getId(i);
        return id != null && id.getNamespace().equals("alchemia");
    }

    private boolean playerHomeHasLabAndLibrary(PlayerEntity player) {
        BlockPos home = findPlayerHome(player);
        if (home == null) return false;
        World world = player.getWorld();
        int labScore = 0;
        int shelves = 0;
        int r = 8;
        for (BlockPos pos : BlockPos.iterate(home.add(-r, -2, -r), home.add(r, 2, r))) {
            Block b = world.getBlockState(pos).getBlock();
            if (b instanceof BrewingStandBlock || b == Blocks.BREWING_STAND) labScore++;
            if (b == Blocks.CAULDRON || b == Blocks.WATER_CAULDRON) labScore++;
            if (b == Blocks.CRAFTING_TABLE) labScore++;
            if (b == Blocks.CHEST) labScore++;
            if (b == Blocks.BOOKSHELF) shelves++;
            if (labScore >= 3 && shelves >= 6) return true;
        }
        return labScore >= 3 && shelves >= 6;
    }

    private BlockPos findPlayerHome(PlayerEntity player) {
    BlockPos bed = (player instanceof net.minecraft.server.network.ServerPlayerEntity sp) ? sp.getSpawnPointPosition() : null;
        if (bed != null) return bed;
        return player.getBlockPos();
    }

    private boolean isDisallowedStone(Block b) {
        return b == Blocks.STONE || b == Blocks.COBBLESTONE || b == Blocks.ANDESITE || b == Blocks.DIORITE || b == Blocks.GRANITE ||
                b == Blocks.DEEPSLATE || b == Blocks.TUFF || b == Blocks.BASALT || b == Blocks.BLACKSTONE || b == Blocks.END_STONE ||
                b == Blocks.NETHERRACK;
    }

    @Override
    protected void dropEquipment(DamageSource source, int lootingMultiplier, boolean allowDrops) {
        super.dropEquipment(source, lootingMultiplier, allowDrops);
    }
}

class SnapeWorkGoal extends Goal {
    private final SnapeEntity snape;
    private BlockPos targetPos;

    public SnapeWorkGoal(SnapeEntity snape) {
        this.snape = snape;
        this.setControls(EnumSet.of(Control.MOVE, Control.LOOK));
    }

    @Override
    public boolean canStart() {
        if (snape.isSitting()) return false;
        SnapeEntity.JobMode mode = snape.getJobMode();
        if (mode == SnapeEntity.JobMode.NONE) return false;
        if (mode == SnapeEntity.JobMode.GUARD) return false; // guarding via combat goals
        if (snape.workScanCooldown > 0) {
            snape.workScanCooldown--;
            return false;
        }
        this.targetPos = findWorkTarget(mode);
        return this.targetPos != null;
    }

    @Override
    public boolean shouldContinue() {
        return this.targetPos != null && snape.getWorld().isChunkLoaded(this.targetPos) && snape.squaredDistanceTo(Vec3d.ofCenter(this.targetPos)) > 2.0 && !snape.isSitting();
    }

    @Override
    public void start() {
        if (this.targetPos != null) {
            snape.getNavigation().startMovingTo(this.targetPos.getX() + 0.5, this.targetPos.getY() + 1, this.targetPos.getZ() + 0.5, 1.2);
        }
    }

    @Override
    public void tick() {
        if (this.targetPos == null) return;
        double dist = snape.squaredDistanceTo(Vec3d.ofCenter(this.targetPos));
        if (dist <= 3.0) {
            performWorkAt(targetPos);
            this.targetPos = null;
            snape.workScanCooldown = 20; // short pause
        } else {
            if (snape.age % 20 == 0) {
                snape.getNavigation().startMovingTo(this.targetPos.getX() + 0.5, this.targetPos.getY() + 1, this.targetPos.getZ() + 0.5, 1.2);
            }
        }
    }

    @Override
    public void stop() {
        this.targetPos = null;
    }

    private BlockPos findWorkTarget(SnapeEntity.JobMode mode) {
        World world = snape.getWorld();
        BlockPos origin = snape.getBlockPos();
        int radius = 16;
        if (mode == SnapeEntity.JobMode.COLLECT_BLOCK) radius = 32;
        Block targetBlock = snape.getTargetCollectBlock();
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;

        BlockPos.Mutable m = new BlockPos.Mutable();
        for (int dy = -2; dy <= 4; dy++) {
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    m.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
                    BlockState state = world.getBlockState(m);
                    Block b = state.getBlock();
                    if (mode == SnapeEntity.JobMode.FARM) {
                        if (isMatureCrop(state)) {
                            double d = m.getSquaredDistance(origin);
                            if (d < bestDist) {
                                bestDist = d;
                                best = m.toImmutable();
                            }
                        }
                    } else if (mode == SnapeEntity.JobMode.WOODCUT) {
                        if (b instanceof PillarBlock && TagKeyHelper.isLog(b) && world.getBlockState(m.up()).isAir()) {
                            double d = m.getSquaredDistance(origin);
                            if (d < bestDist) {
                                bestDist = d;
                                best = m.toImmutable();
                            }
                        }
                    } else if (mode == SnapeEntity.JobMode.FLOWERS) {
                        if (b instanceof FlowerBlock || b == Blocks.SUNFLOWER || b == Blocks.LILAC || b == Blocks.ROSE_BUSH || b == Blocks.PEONY || b == Blocks.SHORT_GRASS || b == Blocks.TALL_GRASS) {
                            double d = m.getSquaredDistance(origin);
                            if (d < bestDist) {
                                bestDist = d;
                                best = m.toImmutable();
                            }
                        }
                    } else if (mode == SnapeEntity.JobMode.COLLECT_BLOCK) {
                        if (targetBlock != null && b == targetBlock && !isDisallowedStone(targetBlock)) {
                            double d = m.getSquaredDistance(origin);
                            if (d < bestDist) {
                                bestDist = d;
                                best = m.toImmutable();
                            }
                        }
                    }
                }
            }
        }
        return best;
    }

    private boolean isMatureCrop(BlockState state) {
        Block b = state.getBlock();
        if (b instanceof CropBlock cb) {
            return state.get(CropBlock.AGE) >= cb.getMaxAge();
        }
        if (b == Blocks.NETHER_WART) {
            return state.get(NetherWartBlock.AGE) >= 3;
        }
        return false;
    }

    private boolean isDisallowedStone(Block b) {
        return b == Blocks.STONE || b == Blocks.COBBLESTONE || b == Blocks.ANDESITE || b == Blocks.DIORITE || b == Blocks.GRANITE ||
                b == Blocks.DEEPSLATE || b == Blocks.TUFF || b == Blocks.BASALT || b == Blocks.BLACKSTONE || b == Blocks.END_STONE ||
                b == Blocks.NETHERRACK;
    }

    private void performWorkAt(BlockPos pos) {
        World world = snape.getWorld();
        BlockState state = world.getBlockState(pos);
        Block b = state.getBlock();
        if (snape.getJobMode() == SnapeEntity.JobMode.FARM) {
            if (isMatureCrop(state)) {
                world.syncWorldEvent(WorldEvents.BLOCK_BROKEN, pos, Block.getRawIdFromState(state));
                world.breakBlock(pos, true, snape);
                if (b instanceof CropBlock) {
                    world.setBlockState(pos, b.getDefaultState());
                } else if (b == Blocks.NETHER_WART) {
                    world.setBlockState(pos, b.getDefaultState());
                }
            }
        } else if (snape.getJobMode() == SnapeEntity.JobMode.WOODCUT) {
            if (b instanceof PillarBlock && TagKeyHelper.isLog(b)) {
                // Break a small column
                BlockPos p = pos;
                for (int i = 0; i < 6; i++) {
                    BlockState s = world.getBlockState(p);
                    if (s.getBlock() instanceof PillarBlock && TagKeyHelper.isLog(s.getBlock())) {
                        world.syncWorldEvent(WorldEvents.BLOCK_BROKEN, p, Block.getRawIdFromState(s));
                        world.breakBlock(p, true, snape);
                        p = p.up();
                    } else break;
                }
            }
        } else if (snape.getJobMode() == SnapeEntity.JobMode.FLOWERS) {
            if (b instanceof FlowerBlock || b == Blocks.SUNFLOWER || b == Blocks.LILAC || b == Blocks.ROSE_BUSH || b == Blocks.PEONY || b == Blocks.SHORT_GRASS || b == Blocks.TALL_GRASS) {
                world.syncWorldEvent(WorldEvents.BLOCK_BROKEN, pos, Block.getRawIdFromState(state));
                world.breakBlock(pos, true, snape);
            }
        } else if (snape.getJobMode() == SnapeEntity.JobMode.COLLECT_BLOCK) {
            Block target = snape.getTargetCollectBlock();
            if (target != null && b == target && !isDisallowedStone(b)) {
                world.syncWorldEvent(WorldEvents.BLOCK_BROKEN, pos, Block.getRawIdFromState(state));
                world.breakBlock(pos, true, snape);
            }
        }
    }
}

class TagKeyHelper {
    // Lightweight block classification without tags to avoid external JSON
    public static boolean isLog(Block b) {
        return b == Blocks.OAK_LOG || b == Blocks.SPRUCE_LOG || b == Blocks.BIRCH_LOG || b == Blocks.JUNGLE_LOG || b == Blocks.ACACIA_LOG || b == Blocks.DARK_OAK_LOG ||
                b == Blocks.MANGROVE_LOG || b == Blocks.CHERRY_LOG || b == Blocks.CRIMSON_STEM || b == Blocks.WARPED_STEM || b == Blocks.STRIPPED_OAK_LOG ||
                b == Blocks.STRIPPED_SPRUCE_LOG || b == Blocks.STRIPPED_BIRCH_LOG || b == Blocks.STRIPPED_JUNGLE_LOG || b == Blocks.STRIPPED_ACACIA_LOG ||
                b == Blocks.STRIPPED_DARK_OAK_LOG || b == Blocks.STRIPPED_MANGROVE_LOG || b == Blocks.STRIPPED_CHERRY_LOG || b == Blocks.STRIPPED_CRIMSON_STEM ||
                b == Blocks.STRIPPED_WARPED_STEM;
    }
}

@Environment(EnvType.CLIENT)
class SnapeRenderer extends MobEntityRenderer<SnapeEntity, PlayerEntityModel<SnapeEntity>> {
    private static final Identifier STEVE_TEXTURE = new Identifier("minecraft", "textures/entity/player/wide/steve.png");

    public SnapeRenderer(EntityRendererFactory.Context ctx) {
        super(ctx, new PlayerEntityModel<>(ctx.getPart(EntityModelLayers.PLAYER), false), 0.5f);
    }

    @Override
    public Identifier getTexture(SnapeEntity entity) {
        // Uses the default player-wide texture; users can replace via resource pack if desired
        return STEVE_TEXTURE;
    }
}
