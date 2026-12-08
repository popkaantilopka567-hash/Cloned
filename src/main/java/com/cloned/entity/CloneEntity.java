package com.cloned.entity;

import com.cloned.ClonedMod;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Клон игрока. Никакой нейросети: простые цели ИИ.
 * Помогает выживать: сражается с врагами, рубит деревья, собирает добычу и приносит её хозяину.
 * Если хозяин пишет в чат рядом с клоном, клон повторяет его слова (они показываются в субтитрах).
 */
public class CloneEntity extends PathfinderMob {
	private static final EntityDataAccessor<String> OWNER =
		SynchedEntityData.defineId(CloneEntity.class, EntityDataSerializers.STRING);
	private static final EntityDataAccessor<String> SAY_TEXT =
		SynchedEntityData.defineId(CloneEntity.class, EntityDataSerializers.STRING);
	private static final EntityDataAccessor<Integer> SAY_SEQ =
		SynchedEntityData.defineId(CloneEntity.class, EntityDataSerializers.INT);

	private boolean stay;
	private String pendingSay;
	private int sayDelay;

	private final List<ItemStack> carried = new ArrayList<>();
	private int collectUntil;
	private Vec3 collectCenter;
	private LivingEntity watched;

	public CloneEntity(EntityType<? extends PathfinderMob> type, Level level) {
		super(type, level);
		this.setPersistenceRequired();
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Mob.createMobAttributes()
			.add(Attributes.MAX_HEALTH, 20.0)
			.add(Attributes.MOVEMENT_SPEED, 0.3)
			.add(Attributes.ATTACK_DAMAGE, 4.0)
			.add(Attributes.FOLLOW_RANGE, 32.0);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(OWNER, "");
		builder.define(SAY_TEXT, "");
		builder.define(SAY_SEQ, 0);
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(1, new MeleeAttackGoal(this, 1.2, true));
		this.goalSelector.addGoal(2, new DeliverGoal());
		this.goalSelector.addGoal(3, new PickupGoal());
		this.goalSelector.addGoal(4, new ChopGoal());
		this.goalSelector.addGoal(5, new FollowOwnerGoal());
		this.goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 8.0F));
		this.goalSelector.addGoal(7, new RandomLookAroundGoal(this));
	}

	// ---------- Владелец и речь ----------

	public String getOwnerString() {
		return this.entityData.get(OWNER);
	}

	public void setOwner(Player player) {
		this.entityData.set(OWNER, player.getUUID().toString());
	}

	public Player getOwner() {
		String s = this.entityData.get(OWNER);
		if (s.isEmpty()) {
			return null;
		}
		try {
			return this.level().getPlayerByUUID(UUID.fromString(s));
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	public String getSayText() {
		return this.entityData.get(SAY_TEXT);
	}

	public int getSaySeq() {
		return this.entityData.get(SAY_SEQ);
	}

	/** Клон просто повторяет слова игрока. */
	public void echo(String text) {
		this.pendingSay = text;
		this.sayDelay = 14;
	}

	public void equipStarter() {
		this.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
	}

	// ---------- Тик ----------

	@Override
	public void tick() {
		super.tick();
		if (!this.level().isClientSide()) {
			serverTick();
		}
	}

	private void serverTick() {
		if (this.pendingSay != null && --this.sayDelay <= 0) {
			this.entityData.set(SAY_TEXT, this.pendingSay);
			this.entityData.set(SAY_SEQ, this.entityData.get(SAY_SEQ) + 1);
			this.pendingSay = null;
		}

		Player owner = getOwner();

		LivingEntity target = getTarget();
		if (target != null) {
			this.watched = target;
		}
		if (this.watched != null && !this.watched.isAlive()) {
			this.collectCenter = this.watched.position();
			this.collectUntil = this.tickCount + 160;
			this.watched = null;
		}

		if (owner != null && this.tickCount % 5 == 0) {
			retarget(owner);
		}
	}

	private void retarget(Player owner) {
		LivingEntity cur = getTarget();
		if (cur != null && cur.isAlive() && this.distanceToSqr(cur) < 20.0 * 20.0) {
			return;
		}

		LivingEntity best = null;
		LivingEntity hurtBy = owner.getLastHurtByMob();
		if (hurtBy != null && hurtBy.isAlive() && !(hurtBy instanceof Player) && hurtBy != this
			&& owner.distanceToSqr(hurtBy) < 24.0 * 24.0) {
			best = hurtBy;
		}

		if (best == null) {
			double bestDist = Double.MAX_VALUE;
			AABB box = owner.getBoundingBox().inflate(14.0);
			for (Mob m : this.level().getEntitiesOfClass(Mob.class, box)) {
				if (!(m instanceof Enemy) || !m.isAlive() || m == this) {
					continue;
				}
				if (m instanceof Creeper || BuiltInRegistries.ENTITY_TYPE.getKey(m.getType()).getPath().equals("enderman")) {
					continue;
				}
				boolean neutral = m instanceof NeutralMob || m instanceof AbstractPiglin;
				if (neutral && m.getTarget() != owner && m.getTarget() != this) {
					continue;
				}
				double d = this.distanceToSqr(m);
				if (d < bestDist) {
					bestDist = d;
					best = m;
				}
			}
		}
		this.setTarget(best);
	}

	// ---------- Инвентарь клона ----------

	private int carriedCount() {
		int n = 0;
		for (ItemStack s : this.carried) {
			n += s.getCount();
		}
		return n;
	}

	private void giveCarriedTo(Player owner) {
		for (ItemStack s : this.carried) {
			owner.getInventory().add(s);
			if (!s.isEmpty()) {
				owner.level().addFreshEntity(
					new ItemEntity(owner.level(), owner.getX(), owner.getY(), owner.getZ(), s.copy()));
			}
		}
		this.carried.clear();
	}

	// ---------- Взаимодействие ----------

	@Override
	protected InteractionResult mobInteract(Player player, InteractionHand hand) {
		if (!this.level().isClientSide() && player.getUUID().toString().equals(getOwnerString())) {
			this.stay = !this.stay;
			this.getNavigation().stop();
			player.sendSystemMessage(
				Component.literal(this.stay ? "Клон ждёт на месте" : "Клон идёт за тобой"));
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public void die(DamageSource source) {
		super.die(source);
		if (!this.level().isClientSide()) {
			for (ItemStack s : this.carried) {
				this.level().addFreshEntity(new ItemEntity(this.level(), getX(), getY(), getZ(), s));
			}
			this.carried.clear();
			Player owner = getOwner();
			if (owner instanceof ServerPlayer sp) {
				sp.sendSystemMessage(Component.literal("Твой клон погиб. Он вернётся через 5 минут."));
			}
			if (!getOwnerString().isEmpty()) {
				ClonedMod.scheduleRespawn(getOwnerString(), this.level().getGameTime());
			}
		}
	}

	@Override
	public boolean removeWhenFarAway(double distanceToClosestPlayer) {
		return false;
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putString("Owner", getOwnerString());
		output.putBoolean("Stay", this.stay);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.entityData.set(OWNER, input.getStringOr("Owner", ""));
		this.stay = input.getBooleanOr("Stay", false);
	}

	/** Перенос клона к хозяину (рядом с ним). */
	public void teleportNear(Player owner) {
		for (int i = 0; i < 12; i++) {
			double x = owner.getX() + this.random.nextInt(7) - 3;
			double z = owner.getZ() + this.random.nextInt(7) - 3;
			double y = owner.getY();
			AABB moved = this.getBoundingBox().move(x - getX(), y - getY(), z - getZ());
			if (this.level().noCollision(this, moved)) {
				this.setPos(x, y, z);
				this.getNavigation().stop();
				return;
			}
		}
		this.setPos(owner.getX(), owner.getY(), owner.getZ());
		this.getNavigation().stop();
	}

	// ---------- Цели ИИ ----------

	/** Идти за хозяином. */
	private class FollowOwnerGoal extends Goal {
		private int recalc;

		FollowOwnerGoal() {
			this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			Player o = getOwner();
			return !stay && o != null && distanceToSqr(o) > 16.0;
		}

		@Override
		public boolean canContinueToUse() {
			Player o = getOwner();
			return !stay && o != null && distanceToSqr(o) > 6.25;
		}

		@Override
		public void tick() {
			Player o = getOwner();
			if (o == null) {
				return;
			}
			getLookControl().setLookAt(o, 10.0F, getMaxHeadXRot());
			if (distanceToSqr(o) > 28.0 * 28.0) {
				teleportNear(o);
			} else if (--this.recalc <= 0) {
				this.recalc = 10;
				getNavigation().moveTo(o, distanceToSqr(o) > 100.0 ? 1.3 : 1.1);
			}
		}
	}

	/** Подобрать выпавшие предметы возле места, где клон что-то срубил или убил. */
	private class PickupGoal extends Goal {
		private ItemEntity item;
		private int recalc;

		PickupGoal() {
			this.setFlags(EnumSet.of(Flag.MOVE));
		}

		@Override
		public boolean canUse() {
			if (stay || collectCenter == null || tickCount >= collectUntil || carriedCount() >= 64) {
				return false;
			}
			AABB box = new AABB(collectCenter, collectCenter).inflate(8.0);
			ItemEntity best = null;
			double bd = Double.MAX_VALUE;
			for (ItemEntity ie : level().getEntitiesOfClass(ItemEntity.class, box)) {
				if (!ie.isAlive()) {
					continue;
				}
				double d = distanceToSqr(ie);
				if (d < bd) {
					bd = d;
					best = ie;
				}
			}
			this.item = best;
			return best != null;
		}

		@Override
		public boolean canContinueToUse() {
			return !stay && this.item != null && this.item.isAlive() && carriedCount() < 64;
		}

		@Override
		public void tick() {
			if (this.item == null) {
				return;
			}
			if (distanceToSqr(this.item) < 2.5) {
				carried.add(this.item.getItem().copy());
				this.item.discard();
				this.item = null;
				return;
			}
			if (--this.recalc <= 0) {
				this.recalc = 10;
				getNavigation().moveTo(this.item, 1.1);
			}
		}

		@Override
		public void stop() {
			this.item = null;
		}
	}

	/** Принести добычу хозяину. */
	private class DeliverGoal extends Goal {
		private int recalc;

		DeliverGoal() {
			this.setFlags(EnumSet.of(Flag.MOVE));
		}

		@Override
		public boolean canUse() {
			Player o = getOwner();
			return !stay && o != null && !carried.isEmpty() && distanceToSqr(o) < 32.0 * 32.0
				&& (carriedCount() >= 16 || tickCount > collectUntil);
		}

		@Override
		public boolean canContinueToUse() {
			Player o = getOwner();
			return !stay && o != null && !carried.isEmpty();
		}

		@Override
		public void tick() {
			Player o = getOwner();
			if (o == null) {
				return;
			}
			if (distanceToSqr(o) < 9.0) {
				giveCarriedTo(o);
				return;
			}
			if (--this.recalc <= 0) {
				this.recalc = 10;
				getNavigation().moveTo(o, 1.2);
			}
		}
	}

	/** Рубить деревья рядом с хозяином (только настоящие деревья с листвой). */
	private class ChopGoal extends Goal {
		private BlockPos target;
		private int giveUp;
		private int scanCd;
		private int recalc;

		ChopGoal() {
			this.setFlags(EnumSet.of(Flag.MOVE));
		}

		@Override
		public boolean canUse() {
			if (stay || !(level() instanceof ServerLevel)) {
				return false;
			}
			Player o = getOwner();
			if (o == null || distanceToSqr(o) > 24.0 * 24.0 || carriedCount() >= 48) {
				return false;
			}
			if (--this.scanCd > 0) {
				return false;
			}
			this.scanCd = 20;
			this.target = findLog(o);
			return this.target != null;
		}

		@Override
		public boolean canContinueToUse() {
			Player o = getOwner();
			return !stay && this.target != null && this.giveUp > 0 && o != null
				&& distanceToSqr(o) < 24.0 * 24.0
				&& level().getBlockState(this.target).is(BlockTags.LOGS);
		}

		@Override
		public void start() {
			this.giveUp = 200;
			this.recalc = 0;
		}

		@Override
		public void tick() {
			if (this.target == null) {
				return;
			}
			this.giveUp--;
			Vec3 c = Vec3.atCenterOf(this.target);
			if (distanceToSqr(c) < 12.0) {
				getLookControl().setLookAt(c.x, c.y, c.z);
				level().destroyBlock(this.target, true, CloneEntity.this);
				collectCenter = c;
				collectUntil = tickCount + 160;
				this.target = null;
			} else if (--this.recalc <= 0) {
				this.recalc = 10;
				getNavigation().moveTo(c.x, c.y, c.z, 1.0);
			}
		}

		@Override
		public void stop() {
			this.target = null;
		}

		private BlockPos findLog(Player owner) {
			BlockPos origin = blockPosition();
			BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
			BlockPos best = null;
			double bd = Double.MAX_VALUE;
			for (int dx = -8; dx <= 8; dx++) {
				for (int dz = -8; dz <= 8; dz++) {
					for (int dy = -2; dy <= 6; dy++) {
						p.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
						BlockState st = level().getBlockState(p);
						if (!st.is(BlockTags.LOGS)) {
							continue;
						}
						if (owner.blockPosition().distSqr(p) > 18.0 * 18.0) {
							continue;
						}
						double d = origin.distSqr(p);
						if (d < bd && hasLeavesNear(p)) {
							bd = d;
							best = p.immutable();
						}
					}
				}
			}
			return best;
		}

		private boolean hasLeavesNear(BlockPos pos) {
			BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
			for (int dx = -2; dx <= 2; dx++) {
				for (int dz = -2; dz <= 2; dz++) {
					for (int dy = 0; dy <= 7; dy++) {
						p.set(pos.getX() + dx, pos.getY() + dy, pos.getZ() + dz);
						if (level().getBlockState(p).is(BlockTags.LEAVES)) {
							return true;
						}
					}
				}
			}
			return false;
		}
	}
}
