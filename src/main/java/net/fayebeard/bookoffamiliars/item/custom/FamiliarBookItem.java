package net.fayebeard.bookoffamiliars.item.custom;

import net.fayebeard.bookoffamiliars.Config;
import net.fayebeard.bookoffamiliars.attachment.ModAttachments;
import net.fayebeard.bookoffamiliars.data.FamiliarBookData;
import net.fayebeard.bookoffamiliars.data.ReleasedFamiliarTracker;
import net.fayebeard.bookoffamiliars.data.StoredFamiliar;
import net.fayebeard.bookoffamiliars.data.TrackedFamiliar;
import net.fayebeard.bookoffamiliars.network.OpenFamiliarBookPacket;
import net.fayebeard.bookoffamiliars.sounds.ModSounds;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.Fox;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.SnowGolem;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.monster.Strider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public class FamiliarBookItem extends Item {
    public FamiliarBookItem(Properties properties) {
        super(properties);
    }

    @Override
    public boolean onLeftClickEntity(@NotNull ItemStack stack, Player player, @NotNull Entity entity) {
        Level level = player.level();

        if (level.isClientSide()) return true;

        String entityId = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString();
        if (Config.ENTITY_BLACKLIST.get().contains(entityId)) {
            player.displayClientMessage(Component.translatable("bookoffamiliars.not_your_familiar")
                    .withStyle(style -> style.withColor(0xFF5555)), true);
            return true;
        }

        FamiliarBookData data = player.getData(ModAttachments.FAMILIAR_DATA);
        if (data.isFull(Config.MAX_FAMILIARS.get())) {
            player.displayClientMessage(Component.translatable("bookoffamiliars.book_full", Config.MAX_FAMILIARS.get())
                    .withStyle(style -> style.withColor(0xFF5555)), true);
            return true;
        }

        MinecraftServer server = player.getServer();
        if (server != null) {
            ReleasedFamiliarTracker.get(server.overworld()).remove(entity.getUUID());
        }

        String entityType;
        String displayName;
        CompoundTag nbt = new CompoundTag();

        if (entity instanceof TamableAnimal tamableAnimal) {
            if (!tamableAnimal.isTame() || !tamableAnimal.isOwnedBy(player)) {
                player.displayClientMessage(Component.translatable("bookoffamiliars.not_your_familiar")
                        .withStyle(style -> style.withColor(0xFF5555)), true);
                return true;
            }

            tamableAnimal.stopRiding();
            tamableAnimal.save(nbt);
            entityType = tamableAnimal.getType().getDescriptionId();
            displayName = tamableAnimal.hasCustomName() && tamableAnimal.getCustomName() != null
                    ? tamableAnimal.getCustomName().getString()
                    : tamableAnimal.getType().getDescription().getString();

        } else if (entity instanceof AbstractHorse horse) {
            UUID ownerUUID = horse.getOwnerUUID();
            if (!horse.isTamed() || (ownerUUID != null && !ownerUUID.equals(player.getUUID()))) {
                player.displayClientMessage(Component.translatable("bookoffamiliars.not_your_familiar")
                        .withStyle(style -> style.withColor(0xFF5555)), true);
                return true;
            }

            horse.stopRiding();
            horse.save(nbt);
            entityType = horse.getType().getDescriptionId();
            displayName = horse.hasCustomName() && horse.getCustomName() != null
                    ? horse.getCustomName().getString()
                    : horse.getType().getDescription().getString();

        } else if (entity instanceof Allay allay) {

            Optional<UUID> likedPlayer = allay.getBrain()
                    .getMemory(MemoryModuleType.LIKED_PLAYER);
            if (likedPlayer.isEmpty() || !likedPlayer.get().equals(player.getUUID())) {
                player.displayClientMessage(Component.translatable("bookoffamiliars.not_your_familiar")
                        .withStyle(style -> style.withColor(0xFF5555)), true);
                return true;
            }

            allay.stopRiding();
            allay.save(nbt);
            entityType = allay.getType().getDescriptionId();
            displayName = allay.hasCustomName() && allay.getCustomName() != null
                    ? allay.getCustomName().getString()
                    : allay.getType().getDescription().getString();

        } else if (Config.ENTITY_WHITELIST.get().stream().anyMatch(entry -> {
                if (entry.endsWith(":*")) {
                    String modid = entry.substring(0, entry.length() - 2);
                    return entityId.startsWith(modid + ":");
                }
                return entry.equals(entityId);
            })
                    || entity instanceof SnowGolem
                    || entity instanceof IronGolem
                    || entity instanceof Strider) {
            entity.stopRiding();
            entity.save(nbt);
            entityType = entity.getType().getDescriptionId();
            displayName = entity.hasCustomName() && entity.getCustomName() != null
                    ? entity.getCustomName().getString()
                    : entity.getType().getDescription().getString();

        } else if (isPettingTamed(entity, player)) {
            entity.stopRiding();
            entity.save(nbt);
            entityType = entity.getType().getDescriptionId();
            displayName = entity.hasCustomName() && entity.getCustomName() != null
                    ? entity.getCustomName().getString()
                    : entity.getType().getDescription().getString();

        } else if (entity instanceof Fox fox) {
            fox.stopRiding();
            fox.save(nbt);
            boolean trustsPlayer = false;
            ListTag trustedList = nbt.getList("Trusted", CompoundTag.TAG_INT_ARRAY);
            for (Tag tag : trustedList) {
                UUID uuid = NbtUtils.loadUUID(tag);
                if (uuid.equals(player.getUUID())) {
                    trustsPlayer = true;
                    break;
                }
            }

            if (!trustsPlayer) {
                player.displayClientMessage(Component.translatable("bookoffamiliars.not_your_familiar")
                        .withStyle(style -> style.withColor(0xFF5555)), true);
                return true;
            }

            entityType = fox.getType().getDescriptionId();
            displayName = fox.hasCustomName() && fox.getCustomName() != null
                ? fox.getCustomName().getString()
                : fox.getType().getDescription().getString();

        } else if (entity instanceof OwnableEntity ownable && ownable.getOwner() == player) {
            entity.stopRiding();
            entity.save(nbt);
            entityType = entity.getType().getDescriptionId();
            displayName = entity.hasCustomName() && entity.getCustomName() != null
                    ? entity.getCustomName().getString()
                    : entity.getType().getDescription().getString();
        } else {
            if (!(entity instanceof Player)) {
                player.displayClientMessage(Component.translatable("bookoffamiliars.not_your_familiar")
                        .withStyle(style -> style.withColor(0xFF5555)), true);
            }
            return true;
        }

        float currentHealth = 0f;
        float maxHealth = 0f;
        float speed = 0f;
        float attackDamage = 0f;
        boolean hasAttackDamage = false;
        int itemCount = -1;

        if (entity instanceof LivingEntity livingEntity) {
            currentHealth = livingEntity.getHealth();
            maxHealth = livingEntity.getMaxHealth();
            speed = (float) livingEntity.getAttributeValue(Attributes.MOVEMENT_SPEED);
            if (nbt.contains("Items")) {
                itemCount =  nbt.getList("Items", 10).size();
            }
            if (livingEntity.getAttribute(Attributes.ATTACK_DAMAGE) != null) {
                attackDamage = (float) livingEntity.getAttributeValue(Attributes.ATTACK_DAMAGE);
                hasAttackDamage = true;
            }
        }

        StoredFamiliar familiar = new StoredFamiliar(nbt, entityType, displayName, currentHealth, maxHealth, speed, attackDamage, hasAttackDamage, itemCount, true);
        player.getData(ModAttachments.FAMILIAR_DATA).addFamiliar(familiar);
        ServerLevel serverLevel = (ServerLevel) level;
        serverLevel.sendParticles(ParticleTypes.POOF,
                entity.getX(), entity.getY() + entity.getBbHeight() / 2, entity.getZ(), 15, 0.3, 0.3, 0.3, 0.05);
        entity.discard();

        player.playNotifySound(ModSounds.FAMILIAR_STORE.get(), SoundSource.PLAYERS, 0.25f, 1.0f);

        if (player instanceof ServerPlayer serverPlayer) {
            serverPlayer.displayClientMessage(Component.translatable("bookoffamiliars.familiar_stored", displayName)
                    .withStyle(style -> style.withColor(0x55FF55)), true);
        }

        return true;
    }

    @Override
    public @NotNull InteractionResultHolder<ItemStack> use(Level level, @NotNull Player player, @NotNull InteractionHand usedHand) {
        if (!level.isClientSide()) {
            ServerPlayer serverPlayer = (ServerPlayer) player;
            FamiliarBookData data = serverPlayer.getData(ModAttachments.FAMILIAR_DATA);
            MinecraftServer server = serverPlayer.getServer();
            List<TrackedFamiliar> tracked = server != null && Config.ENABLE_TRACKING.get()
                    ? ReleasedFamiliarTracker.get(server.overworld()).getEntriesForPlayer(serverPlayer.getUUID(), server)
                    : List.of();
            long currentGameTime = serverPlayer.serverLevel().getGameTime();
            PacketDistributor.sendToPlayer(serverPlayer, new OpenFamiliarBookPacket(data.getFamiliars(), data.getRecovering(), tracked, currentGameTime));
            player.playNotifySound(ModSounds.FAMILIAR_BOOK_OPEN.get(), SoundSource.PLAYERS, 0.25f, 1.0f);
        }
        return InteractionResultHolder.success(player.getItemInHand(usedHand));
    }

    @Override
    public void appendHoverText(@NotNull ItemStack stack, @NotNull TooltipContext context, List<Component> tooltipComponents, @NotNull TooltipFlag tooltipFlag) {
        tooltipComponents.add(
                Component.translatable("bookoffamiliars.tooltip")
                        .withStyle(style -> style.withColor(0x7a6a5a))
        );

        super.appendHoverText(stack, context, tooltipComponents, tooltipFlag);
    }

    @Override
    public int getMaxStackSize(@NotNull ItemStack stack) {
        return 1;
    }

    private boolean isPettingTamed(Entity entity, Player player) {
        if (!ModList.get().isLoaded("petting")) return false;

        CompoundTag saved = new CompoundTag();
        entity.save(saved);

        return isOwnedViaAttachment(saved, player) || isOwnedViaLegacyData(saved, player);
    }

    private boolean isOwnedViaAttachment(CompoundTag saved, Player player) {
        if (!saved.contains("neoforge:attachments", Tag.TAG_COMPOUND)) return false;
        CompoundTag attachments = saved.getCompound("neoforge:attachments");
        if (!attachments.contains("petting:pet_data", Tag.TAG_COMPOUND)) return false;

        CompoundTag petData = attachments.getCompound("petting:pet_data");
        if (!petData.getBoolean("tamed")) return false;
        if (!petData.contains("owner", Tag.TAG_INT_ARRAY)) return false;

        Tag ownerTag = petData.get("owner");
        if (ownerTag == null) return false;

        try {
            return NbtUtils.loadUUID(ownerTag).equals(player.getUUID());
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private boolean isOwnedViaLegacyData(CompoundTag saved, Player player) {
        if (!saved.contains("NeoForgeData")) return false;

        CompoundTag neoForgeData = saved.getCompound("NeoForgeData");
        if (!neoForgeData.getBoolean("pettingtamed")) return false;
        if (!neoForgeData.contains("ownerUUID")) return false;

        try {
            UUID ownerUUID = UUID.fromString(neoForgeData.getString("ownerUUID"));
            return ownerUUID.equals(player.getUUID());
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
