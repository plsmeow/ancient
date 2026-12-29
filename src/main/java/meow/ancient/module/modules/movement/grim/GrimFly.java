package meow.ancient.module.modules.movement.grim;

import static meow.ancient.module.modules.movement.grim.GrimSpeed.SPEED;

import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import meow.ancient.mixin.GrimPlayerAccess;
import meow.ancient.module.modules.combat.HitAuraModule;
import meow.ancient.module.modules.combat.TriggerBotModule;
import meow.ancient.module.modules.movement.InventoryMoveModule;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap.Types;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class GrimFly {
    public static final FlyController FLY = new FlyController();

    private GrimFly() {}

    public record Motion(double x, double y, double z) {
    }

    public record OutboundPacket(Motion position, boolean onGround) {
    }

    public enum TickAction {
        NORMAL, WAIT, PACKET, APPLY
    }

    public interface MotionProbe {
        Motion directionalAnchor(int xSign, int zSign);
        Motion groundAnchor();
        Motion collide(Motion velocity);
    }

    public interface MovementState {
        OutboundPacket nextPacket();
        boolean startsCycle();
        default boolean jumpRequested() { return false; }
        default boolean forceGroundForJump() { return false; }
        boolean sneakRequested();
        boolean forceOnGround();
        default boolean forceOffGround() { return false; }
        boolean active();
        boolean waitingForReply();
        int waitTicks();
        Motion applyVelocity(Motion velocity);
        void finishTick(double movedY);
        default double verticalCorrection() { return 0.0; }
        void reset();
        void hardReset();
    }

    public static final class FlyController extends MovementDriver {
        private final FlyState state;
        public float speedBps = 12.0F;
        public boolean ascendOnJump = true;
        private int itemUseCooldown;

        public FlyController() {
            this(new FlyState());
        }

        private FlyController(FlyState state) {
            super(state);
            this.state = state;
        }

        @Override
        public boolean canRun(LocalPlayer player, Input input) {
            itemUseCooldown = player.isUsingItem() ? 2 : Math.max(0, itemUseCooldown - 1);
            return isEligible(player) && !player.getAbilities().mayfly && itemUseCooldown == 0 && !hasGlidingEquipment(player);
        }

        @Override
        public TickAction step(LocalPlayer player, Input input, boolean eligible, boolean replyReleased) {
            double forward = (input.forward() ? 1.0 : 0.0) - (input.backward() ? 1.0 : 0.0);
            double strafe = (input.left() ? 1.0 : 0.0) - (input.right() ? 1.0 : 0.0);
            double sine = Mth.sin(player.getYRot() * (float) (Math.PI / 180.0));
            double cosine = Mth.cos(player.getYRot() * (float) (Math.PI / 180.0));
            Vec3 direction = eligible ? new Vec3(strafe * cosine - forward * sine, 0.0, forward * cosine + strafe * sine).normalize() : Vec3.ZERO;
            Vec3 velocity = player.getDeltaMovement();
            boolean ordinaryEnvironment = !hasPendingVelocity() && anchors.isOrdinaryEnvironment(
                standingBox(player).expandTowards(velocity.x, player.onGround() ? 0.0 : velocity.y, velocity.z));
            return state.step(motion(velocity), player.onGround(), replyReleased, ordinaryEnvironment,
                direction.x, direction.z, eligible ? speedBps / 20.0F : 0.0,
                eligible && input.jump(), eligible && input.shift(), player.getGravity(), ascendOnJump,
                new MotionProbe() {
                    @Override
                    public Motion directionalAnchor(int xSign, int zSign) {
                        return anchors.directionalAnchor(xSign, zSign);
                    }

                    @Override
                    public Motion groundAnchor() {
                        return anchors.groundAnchor();
                    }

                    @Override
                    public Motion collide(Motion candidate) {
                        AABB box = standingBox(player);
                        Vec3 requested = new Vec3(candidate.x() + direction.x * 0.13, candidate.y(), candidate.z() + direction.z * 0.13);
                        Vec3 collided = Entity.collideBoundingBox(player, requested, box, player.level(), List.of());
                        if (!anchors.isTargetLoaded(box.getCenter().x + requested.x, box.getCenter().z + requested.z)) {
                            return null;
                        }
                        boolean blockedX = Math.abs(collided.x - requested.x) > 1.0E-7;
                        boolean blockedZ = Math.abs(collided.z - requested.z) > 1.0E-7;
                        return new Motion(blockedX ? 0.0 : candidate.x(), collided.y, blockedZ ? 0.0 : candidate.z());
                    }
                });
        }

        @Override
        public void onUnexpectedCorrection() {
            if (state.recentBurst()) {
                anchors.blacklistLastAnchor();
            }
        }
    }

    public abstract static class MovementDriver {
        private final MovementState state;
        public final AnchorFinder anchors = new AnchorFinder();
        private final ArrayDeque<Runnable> heldPackets = new ArrayDeque<>();
        private boolean correctionReceived;
        private boolean velocityAfterCorrection;
        private int pongCount;
        private boolean replayingPackets;
        private boolean replyReleased;
        private int correctionWaitTicks;
        private boolean refreshAfterReplay;
        private boolean pendingVelocity;
        private LocalPlayer player;
        private TickAction action = TickAction.NORMAL;
        private boolean enabled;
        private boolean processingTick;
        private Vec3 savedVelocity = Vec3.ZERO;
        private double startY;

        protected MovementDriver(MovementState state) {
            this.state = state;
        }

        public final boolean isActive() {
            return enabled;
        }

        public final void setActive(boolean enabled) {
            this.enabled = enabled;
            if (!enabled) {
                resetDriver();
                detach();
            }
        }

        public final void detach() {
            clearHeldPackets();
            processingTick = false;
            replyReleased = false;
            correctionWaitTicks = 0;
            pendingVelocity = false;
            refreshAfterReplay = false;
            player = null;
            anchors.player = null;
            state.hardReset();
        }

        public abstract boolean canRun(LocalPlayer player, Input input);
        public abstract TickAction step(LocalPlayer player, Input input, boolean eligible, boolean replyReleased);
        public abstract void onUnexpectedCorrection();

        public final void onClientTick(Minecraft client) {
            if (canHoldPackets(client)) {
                if (correctionWaitTicks > 0) {
                    if (hasEnoughReplies() || --correctionWaitTicks == 0) {
                        correctionWaitTicks = 0;
                        replayHeldPackets(player);
                        refreshAfterReplay = true;
                    }
                } else if (hasEnoughReplies() && state.waitingForReply()) {
                    replayHeldPackets(player);
                    replyReleased = true;
                }
            }
        }

        public final void onLevelStart(Minecraft client) {
            LocalPlayer currentPlayer = client.player;
            if (currentPlayer == null) {
                return;
            }
            Input input = readInput(client.options);
            if (currentPlayer != player) {
                player = currentPlayer;
                clearHeldPackets();
                replyReleased = false;
                correctionWaitTicks = 0;
                state.hardReset();
                anchors.reset(currentPlayer);
            }
            action = TickAction.NORMAL;
            processingTick = false;
            if (correctionWaitTicks > 0) {
                savedVelocity = currentPlayer.getDeltaMovement();
                action = TickAction.WAIT;
                processingTick = true;
            } else {
                boolean eligible = enabled && canRun(currentPlayer, input);
                if (!eligible && !state.active()) {
                    state.reset();
                    pendingVelocity = false;
                } else {
                    savedVelocity = currentPlayer.getDeltaMovement();
                    startY = currentPlayer.getY();
                    boolean released = replyReleased;
                    replyReleased = false;
                    action = step(currentPlayer, input, eligible, released);
                    processingTick = true;
                    if (state.waitTicks() > 40) {
                        replayHeldPackets(currentPlayer);
                        state.hardReset();
                        processingTick = false;
                        action = TickAction.NORMAL;
                        enabled = false;
                    }
                }
            }
        }

        private static Input readInput(Options options) {
            return new Input(options.keyUp.isDown(), options.keyDown.isDown(), options.keyLeft.isDown(),
                options.keyRight.isDown(), options.keyJump.isDown(), options.keyShift.isDown(), options.keySprint.isDown());
        }

        public final boolean hasPendingVelocity() {
            return pendingVelocity;
        }

        public static boolean isEligible(LocalPlayer player) {
            return player.isAlive() && player.connection.hasClientLoaded() && !player.isPassenger()
                && !player.isSleeping() && !player.isSpectator() && !player.getAbilities().flying
                && !player.isFallFlying() && !player.isInWater() && !player.isInLava()
                && !player.onClimbable() && !player.hasEffect(MobEffects.LEVITATION)
                && !player.hasEffect(MobEffects.SLOW_FALLING);
        }

        public static boolean hasGlidingEquipment(LocalPlayer player) {
            return EquipmentSlot.VALUES.stream().anyMatch(slot -> LivingEntity.canGlideUsing(player.getItemBySlot(slot), slot));
        }

        private void replayHeldPackets(LocalPlayer player) {
            float currentYaw = player.getYRot();
            float currentPitch = player.getXRot();
            player.setYRot(((GrimPlayerAccess) player).ancient$lastYaw());
            player.setXRot(((GrimPlayerAccess) player).ancient$lastPitch());
            replayingPackets = true;
            try {
                while (!heldPackets.isEmpty()) {
                    heldPackets.poll().run();
                }
            } finally {
                replayingPackets = false;
                clearHeldPackets();
                player.setYRot(currentYaw);
                player.setXRot(currentPitch);
            }
        }

        private void clearHeldPackets() {
            heldPackets.clear();
            correctionReceived = false;
            velocityAfterCorrection = false;
            pongCount = 0;
        }

        private boolean hasEnoughReplies() {
            return correctionReceived && pongCount >= (velocityAfterCorrection ? 1 : 3);
        }

        public final Input transformInput(Input input) {
            if (!processingTick) {
                return input;
            }
            boolean jump = state.jumpRequested() || state.startsCycle();
            return new Input(input.forward(), input.backward(), input.left(), input.right(), jump,
                state.sneakRequested(), input.sprint() && !isSprintBlocked());
        }

        public final boolean forceGroundForJump() {
            return processingTick && action == TickAction.APPLY && state.forceGroundForJump();
        }

        public final void beforeTravel(LocalPlayer player) {
            if (!processingTick) {
                return;
            }
            if (state.startsCycle()) {
                player.connection.send(new ServerboundPlayerCommandPacket(player, ServerboundPlayerCommandPacket.Action.START_FALL_FLYING));
            }
            if (action == TickAction.APPLY) {
                Motion velocity = state.applyVelocity(motion(player.getDeltaMovement()));
                player.setDeltaMovement(velocity.x(), velocity.y(), velocity.z());
                if (state.forceOnGround()) {
                    player.setOnGround(true);
                } else if (state.forceOffGround()) {
                    player.setOnGround(false);
                }
            }
        }

        public final boolean replacesPositionPacket() {
            return freezesMovement() && isTransactionActive();
        }

        public final void sendSyntheticPosition(LocalPlayer player) {
            OutboundPacket packet = state.nextPacket();
            if (packet != null) {
                Motion position = packet.position();
                player.connection.send(position != null
                    ? new ServerboundMovePlayerPacket.Pos(position.x(), position.y(), position.z(), packet.onGround(), false)
                    : new ServerboundMovePlayerPacket.StatusOnly(packet.onGround(), false));
            }
        }

        public final boolean consumePositionRefresh() {
            boolean refresh = refreshAfterReplay || processingTick && action == TickAction.APPLY;
            refreshAfterReplay = false;
            return refresh;
        }

        public final void onLevelEnd(Minecraft client) {
            LocalPlayer currentPlayer = client.player;
            if (currentPlayer != null) {
                if (freezesMovement()) {
                    currentPlayer.setDeltaMovement(savedVelocity);
                } else if (processingTick) {
                    state.finishTick(currentPlayer.getY() - startY);
                    pendingVelocity = false;
                    currentPlayer.setDeltaMovement(currentPlayer.getDeltaMovement().subtract(0.0, state.verticalCorrection(), 0.0));
                }
            }
        }

        public final boolean holdCorrection(int teleportId, Vec3 position, Runnable handler) {
            if (replayingPackets || player != Minecraft.getInstance().player || !(processingTick || isTransactionActive())) {
                return false;
            }
            if (teleportId >= 0) {
                resetDriver();
                return false;
            }
            if (correctionWaitTicks == 0 && (!state.active() || position.distanceToSqr(player.position()) > 1.0E-8)) {
                onUnexpectedCorrection();
                resetDriver();
                correctionWaitTicks = 5;
            }
            correctionReceived = true;
            pongCount = 0;
            return heldPackets.add(handler);
        }

        public final boolean holdVelocity(Runnable handler) {
            if (!canHoldPackets(Minecraft.getInstance())) {
                pendingVelocity = true;
                return false;
            }
            velocityAfterCorrection = correctionReceived;
            pongCount = 0;
            return heldPackets.add(handler);
        }

        public final boolean holdPong(Runnable handler) {
            if (!canHoldPackets(Minecraft.getInstance())) {
                return false;
            }
            pongCount++;
            return heldPackets.add(handler);
        }

        private boolean canHoldPackets(Minecraft client) {
            return (state.active() || correctionWaitTicks > 0) && !replayingPackets && player == client.player;
        }

        public final void resetDriver() {
            if (canHoldPackets(Minecraft.getInstance())) {
                replayHeldPackets(player);
            }
            replyReleased = false;
            correctionWaitTicks = 0;
            processingTick = false;
            state.reset();
        }

        public final boolean replayingTransaction() {
            return replayingPackets && state.active();
        }

        public final boolean freezesMovement() {
            return processingTick && (action == TickAction.WAIT || action == TickAction.PACKET);
        }

        public final boolean isTransactionActive() {
            return state.active() || correctionWaitTicks > 0;
        }

        public final boolean isProcessingTick() {
            return processingTick;
        }

        public static Motion motion(Vec3 velocity) {
            return new Motion(velocity.x, velocity.y, velocity.z);
        }
    }

    public static AABB standingBox(LocalPlayer player) {
        return player.getDimensions(Pose.STANDING).makeBoundingBox(player.position());
    }

    public static int protocolVersion() {
        return ProtocolVersion.current();
    }

    private static boolean combatBlocked() {
        return HitAuraModule.INSTANCE.shouldPreventSprint() || TriggerBotModule.INSTANCE.shouldPreventSprint();
    }

    public static boolean isSprintBlocked() {
        Minecraft client = Minecraft.getInstance();
        LocalPlayer player = client.player;
        return player != null && (combatBlocked() || InventoryMoveModule.INSTANCE.shouldPreventSprint()
            || client.options != null && client.options.keyAttack.isDown() && !player.onGround() && player.getDeltaMovement().y < 0.12);
    }

    public static boolean isBurstBlocked() {
        Minecraft client = Minecraft.getInstance();
        LocalPlayer player = client.player;
        return player != null && !player.onGround() && (combatBlocked()
            || client.options != null && client.options.keyAttack.isDown() && player.getDeltaMovement().y < 0.12
                && player.getAttackStrengthScale(0.5F) >= 0.85F);
    }

    public static boolean isAnyDriverProcessing() {
        return FLY.isProcessingTick() || SPEED.isProcessingTick();
    }

    public static boolean isAnyTransactionActive() {
        return FLY.isTransactionActive() || SPEED.isTransactionActive();
    }

    public static MovementDriver selectedDriver() {
        MovementDriver fly = FLY;
        MovementDriver speed = SPEED;
        if (fly.isTransactionActive() || fly.isProcessingTick()) {
            return fly;
        }
        return !speed.isActive() && !speed.isTransactionActive() && !speed.isProcessingTick() && fly.isActive() ? fly : speed;
    }

    public static boolean shouldForceSprint() {
        return isAnyDriverProcessing() && !isSprintBlocked();
    }

    public static void resetBothDrivers() {
        SPEED.resetDriver();
        FLY.resetDriver();
    }

    private static final class FlyState implements MovementState {
        private static final double BURST_DRAG = Math.pow(0.91, 4.0);
        private static final double BURST_DISTANCE_FACTOR = (1.0 - BURST_DRAG) / 0.08999999999999997;

        private final java.util.ArrayDeque<OutboundPacket> pendingPackets = new java.util.ArrayDeque<>();
        private Cycle cycle;
        private OutboundPacket outboundPacket;
        private boolean initialized;
        private boolean cycleStarted;
        private boolean requestJump;
        private boolean requestSneak;
        private boolean suppressAnchor = true;
        private double targetVelocityX;
        private double targetVelocityZ;
        private int anchorDirectionX;
        private int anchorDirectionZ;
        private double maximumBoostX;
        private double maximumBoostZ;
        private MotionProbe motionProbe;
        private double accumulatedDrop;
        private double pendingDrop;
        private double accumulatedFall;
        private double verticalCorrection;
        private int replyWaitTicks;
        private int cycleTicks;
        private double adaptiveBurstTicks = 2.0;
        private int ticksSinceBurst = 14;

        public TickAction step(Motion velocity, boolean onGround, boolean replyReleased, boolean safeEnvironment,
                               double directionX, double directionZ, double speedPerTick, boolean jump, boolean sneak,
                               double gravity, boolean ascendOnJump, MotionProbe probe) {
            cycleStarted = false;
            requestJump = false;
            requestSneak = false;
            outboundPacket = null;
            TickAction action = cycle != null
                    ? advanceCycle(replyReleased)
                    : selectCycle(velocity, onGround, safeEnvironment, directionX, directionZ, speedPerTick,
                            jump, sneak, gravity, ascendOnJump, probe);
            suppressAnchor = requestJump || cycleStarted;
            return action;
        }

        private TickAction advanceCycle(boolean replyReleased) {
            cycleTicks++;
            if (!pendingPackets.isEmpty()) {
                outboundPacket = pendingPackets.poll();
                requestSneak = cycle == Cycle.HORIZONTAL_BURST;
                return TickAction.PACKET;
            }
            if (!replyReleased) {
                requestSneak = cycle == Cycle.HORIZONTAL_BURST;
                replyWaitTicks++;
                return TickAction.WAIT;
            }
            if (cycle == Cycle.ASCENT) {
                requestJump = true;
            }
            return TickAction.APPLY;
        }

        private TickAction selectCycle(Motion velocity, boolean onGround, boolean safeEnvironment,
                                       double directionX, double directionZ, double speedPerTick,
                                       boolean jump, boolean sneak, double gravity, boolean ascendOnJump,
                                       MotionProbe probe) {
            motionProbe = probe;
            if (onGround) {
                accumulatedDrop = 0.0;
                accumulatedFall = 0.0;
                if (jump && ascendOnJump) {
                    requestJump = true;
                    return TickAction.NORMAL;
                }
            }
            Motion collisionAnchor = !suppressAnchor && safeEnvironment ? probe.collide(velocity) : null;
            if (collisionAnchor == null) {
                return TickAction.NORMAL;
            }
            if (!initialized) {
                return startCycle(Cycle.INITIAL_SYNC);
            }
            if (sneak && !jump) {
                return !onGround && accumulatedFall - velocity.y() > 1.85
                        ? startVerticalReset(probe) : TickAction.NORMAL;
            }
            boolean moving = directionX != 0.0 || directionZ != 0.0;
            if (jump && ascendOnJump && !onGround) {
                if (velocity.y() <= 0.1) {
                    TickAction ascent = startAscent(velocity, probe);
                    if (ascent != TickAction.NORMAL) {
                        return ascent;
                    }
                }
                return moving
                        ? startHorizontalBurst(velocity, onGround, directionX, directionZ, speedPerTick,
                                gravity, collisionAnchor, probe)
                        : TickAction.NORMAL;
            }
            double forwardVelocity = velocity.x() * directionX + velocity.z() * directionZ;
            double horizontalSpeed = Math.hypot(velocity.x(), velocity.z());
            double sidewaysSpeed = Math.abs(velocity.x() * directionZ - velocity.z() * directionX);
            double fallBudget = moving ? 0.5 : 0.28;
            double minimumVerticalSpeed = moving ? -0.24 : -0.14;
            if (!onGround && (accumulatedFall - velocity.y() > fallBudget || velocity.y() < minimumVerticalSpeed)) {
                TickAction reset = startVerticalReset(probe);
                if (reset != TickAction.NORMAL) {
                    return reset;
                }
            }
            if (!onGround && horizontalSpeed > 0.28
                    && (!moving || forwardVelocity < 0.0 || sidewaysSpeed > horizontalSpeed * 0.42)) {
                TickAction brake = startBrake(velocity, probe);
                if (brake != TickAction.NORMAL) {
                    return brake;
                }
            }
            if (moving) {
                return startHorizontalBurst(velocity, onGround, directionX, directionZ, speedPerTick,
                        gravity, collisionAnchor, probe);
            }
            return !onGround && velocity.y() < -0.02 ? startVerticalReset(probe) : TickAction.NORMAL;
        }

        private TickAction startVerticalReset(MotionProbe probe) {
            Motion anchor = probe.groundAnchor();
            if (anchor == null) {
                return TickAction.NORMAL;
            }
            anchorDirectionX = 0;
            anchorDirectionZ = 0;
            pendingPackets.add(new OutboundPacket(anchor, true));
            pendingPackets.add(new OutboundPacket(new Motion(anchor.x() + 0.004, anchor.y(), anchor.z()), true));
            pendingPackets.add(new OutboundPacket(null, false));
            pendingDrop = 0.0;
            return startCycle(Cycle.VERTICAL_RESET);
        }

        private TickAction startAscent(Motion velocity, MotionProbe probe) {
            Motion anchor = velocity.y() < 0.14 ? probe.groundAnchor() : null;
            if (anchor == null) {
                return TickAction.NORMAL;
            }
            anchorDirectionX = 0;
            anchorDirectionZ = 0;
            pendingPackets.add(new OutboundPacket(anchor, false));
            pendingPackets.add(new OutboundPacket(null, true));
            pendingDrop = 0.0;
            return startCycle(Cycle.ASCENT);
        }

        private TickAction startBrake(Motion velocity, MotionProbe probe) {
            Motion anchor = velocity.y() < 0.14 ? probe.groundAnchor() : null;
            if (anchor == null) {
                return TickAction.NORMAL;
            }
            anchorDirectionX = 0;
            anchorDirectionZ = 0;
            pendingPackets.add(new OutboundPacket(anchor, false));
            pendingPackets.add(new OutboundPacket(null, true));
            pendingDrop = accumulatedDrop + Math.max(0.0, 0.021 - velocity.y());
            return startCycle(Cycle.BRAKE);
        }

        private TickAction startHorizontalBurst(Motion velocity, boolean onGround, double directionX, double directionZ,
                                                double speedPerTick, double gravity, Motion collisionAnchor,
                                                MotionProbe probe) {
            double forwardVelocity = velocity.x() * directionX + velocity.z() * directionZ;
            double burstExtension = adaptiveBurstTicks * 2.0;
            double requestedSpeed = speedPerTick * ((4.0 + burstExtension) / BURST_DISTANCE_FACTOR);
            double maximumSpeed = GrimFly.protocolVersion() >= 773 ? 9.0 : 3.85;
            double burstSpeed = Math.min(requestedSpeed, maximumSpeed);
            if (forwardVelocity > burstSpeed * BURST_DRAG) {
                return TickAction.NORMAL;
            }
            double loweredVelocity = velocity.y() - 0.021;
            double nextVerticalVelocity = (loweredVelocity - gravity) * 0.98F;
            double currentDrop = onGround ? 0.0 : accumulatedDrop + Math.max(0.0, -loweredVelocity);
            double packetLift = Math.max(0.05, -nextVerticalVelocity + 0.02);
            if (currentDrop + packetLift > 0.46) {
                return startVerticalReset(probe);
            }
            targetVelocityX = directionX * burstSpeed;
            targetVelocityZ = directionZ * burstSpeed;
            Motion anchor = findDirectionalAnchor(targetVelocityX - velocity.x(), targetVelocityZ - velocity.z(), probe);
            if (anchor == null) {
                return TickAction.NORMAL;
            }
            maximumBoostX = boostLimit(collisionAnchor.x() * anchorDirectionX, 0.91);
            maximumBoostZ = boostLimit(collisionAnchor.z() * anchorDirectionZ, 0.91);
            if (burstVelocity(velocity) == null) {
                return TickAction.NORMAL;
            }
            pendingPackets.add(new OutboundPacket(new Motion(anchor.x(), anchor.y() + packetLift, anchor.z()), false));
            pendingPackets.add(new OutboundPacket(new Motion(anchor.x() - anchorDirectionX * 0.004,
                    anchor.y() + packetLift, anchor.z() - anchorDirectionZ * 0.004), false));
            pendingDrop = currentDrop + Math.max(0.0, -nextVerticalVelocity);
            return startCycle(Cycle.HORIZONTAL_BURST);
        }

        private Motion findDirectionalAnchor(double velocityChangeX, double velocityChangeZ, MotionProbe probe) {
            int directionX = Math.abs(velocityChangeX) < Math.abs(velocityChangeZ) * 0.2
                    ? 0 : (int) Math.signum(velocityChangeX);
            int directionZ = Math.abs(velocityChangeZ) < Math.abs(velocityChangeX) * 0.2
                    ? 0 : (int) Math.signum(velocityChangeZ);
            Motion anchor = probe.directionalAnchor(directionX, directionZ);
            if (anchor == null && directionX != 0 && directionZ != 0) {
                boolean useXAxis = Math.abs(velocityChangeX) > Math.abs(velocityChangeZ);
                anchor = probe.directionalAnchor(useXAxis ? directionX : 0, useXAxis ? 0 : directionZ);
                if (anchor == null) {
                    useXAxis = !useXAxis;
                    anchor = probe.directionalAnchor(useXAxis ? directionX : 0, useXAxis ? 0 : directionZ);
                }
                directionX = useXAxis ? directionX : 0;
                directionZ = useXAxis ? 0 : directionZ;
            }
            anchorDirectionX = directionX;
            anchorDirectionZ = directionZ;
            return anchor;
        }

        private static double boostLimit(double speed, double drag) {
            return Math.max(0.15, (speed * drag - 0.04) * drag) * 0.93;
        }

        private TickAction startCycle(Cycle nextCycle) {
            cycle = nextCycle;
            cycleStarted = true;
            replyWaitTicks = 0;
            cycleTicks = 1;
            outboundPacket = pendingPackets.poll();
            return outboundPacket != null ? TickAction.PACKET : TickAction.WAIT;
        }

        @Override
        public Motion applyVelocity(Motion velocity) {
            if (cycle == Cycle.VERTICAL_RESET) {
                double verticalSpeed = Math.hypot(velocity.x(), velocity.z()) > 0.001 ? 9.0E-6 : 6.0E-4;
                return new Motion(velocity.x(), verticalSpeed, velocity.z());
            }
            if (cycle == Cycle.ASCENT) {
                return velocity;
            }
            Motion boostedVelocity = cycle == Cycle.HORIZONTAL_BURST ? burstVelocity(velocity) : null;
            return boostedVelocity != null ? boostedVelocity : velocity;
        }

        private Motion burstVelocity(Motion velocity) {
            double boostLimitX = Math.min(maximumBoostX, boostLimit(velocity.x() * anchorDirectionX, 0.91));
            double boostLimitZ = Math.min(maximumBoostZ, boostLimit(velocity.z() * anchorDirectionZ, 0.91));
            double boostX = directedBoost(targetVelocityX - velocity.x(), anchorDirectionX, boostLimitX);
            double boostZ = directedBoost(targetVelocityZ - velocity.z(), anchorDirectionZ, boostLimitZ);
            if (boostX == 0.0 && boostZ == 0.0) {
                return null;
            }
            for (double scale = 1.0; scale > 0.1; scale -= 0.25) {
                Motion candidate = new Motion(velocity.x() + boostX * scale, velocity.y(), velocity.z() + boostZ * scale);
                Motion collided = motionProbe.collide(candidate);
                if (collided != null && preservesBoost(boostX, collided.x(), candidate.x())
                        && preservesBoost(boostZ, collided.z(), candidate.z())) {
                    return candidate;
                }
            }
            return null;
        }

        private static boolean preservesBoost(double boost, double collidedSpeed, double requestedSpeed) {
            return boost == 0.0 || Math.abs(collidedSpeed - requestedSpeed) < 1.0E-7;
        }

        private static double directedBoost(double velocityChange, int direction, double limit) {
            return direction * Math.clamp(velocityChange * direction, 0.0, limit);
        }

        @Override
        public void finishTick(double verticalDisplacement) {
            ticksSinceBurst = cycle == Cycle.HORIZONTAL_BURST ? 0 : ticksSinceBurst + 1;
            verticalCorrection = cycle == Cycle.VERTICAL_RESET ? verticalDisplacement * 0.98F : 0.0;
            if (cycle != null) {
                initialized = true;
                if (cycle == Cycle.ASCENT) {
                    accumulatedDrop = 0.0;
                    accumulatedFall = 0.0;
                } else if (cycle != Cycle.INITIAL_SYNC) {
                    accumulatedDrop = pendingDrop;
                }
                adaptiveBurstTicks += (Math.clamp(cycleTicks - 1, 2, 14) - adaptiveBurstTicks) * 0.3;
                cycle = null;
            }
            accumulatedDrop += Math.max(0.0, -verticalDisplacement);
            accumulatedFall = verticalDisplacement > 0.0 ? 0.0 : accumulatedFall - verticalDisplacement;
        }

        public boolean recentBurst() {
            return ticksSinceBurst < 8;
        }

        @Override
        public OutboundPacket nextPacket() {
            return outboundPacket;
        }

        @Override
        public boolean startsCycle() {
            return cycleStarted;
        }

        @Override
        public boolean jumpRequested() {
            return requestJump;
        }

        @Override
        public boolean forceGroundForJump() {
            return cycle == Cycle.ASCENT;
        }

        @Override
        public boolean sneakRequested() {
            return requestSneak;
        }

        @Override
        public boolean forceOnGround() {
            return cycle == Cycle.BRAKE;
        }

        @Override
        public boolean forceOffGround() {
            return cycle == Cycle.HORIZONTAL_BURST;
        }

        @Override
        public boolean active() {
            return cycle != null;
        }

        @Override
        public boolean waitingForReply() {
            return cycle != null && pendingPackets.isEmpty();
        }

        @Override
        public int waitTicks() {
            return replyWaitTicks;
        }

        @Override
        public double verticalCorrection() {
            return verticalCorrection;
        }

        @Override
        public void reset() {
            cycle = null;
            replyWaitTicks = 0;
            pendingPackets.clear();
            outboundPacket = null;
            cycleStarted = false;
            requestJump = false;
            requestSneak = false;
            motionProbe = null;
            suppressAnchor = true;
            accumulatedDrop = 0.54;
            accumulatedFall = 1.85;
        }

        @Override
        public void hardReset() {
            reset();
            initialized = false;
            adaptiveBurstTicks = 2.0;
        }

        private enum Cycle {
            INITIAL_SYNC,
            VERTICAL_RESET,
            ASCENT,
            HORIZONTAL_BURST,
            BRAKE
        }
    }

    public static final class AnchorFinder {
        private LocalPlayer player;
        private final BlockPos[] directionalAnchors = new BlockPos[9];
        private final int[] directionalSearchTicks = new int[9];
        private BlockPos lastDirectionalAnchor;
        private final BlockPos[] blacklistedAnchors = new BlockPos[8];
        private final int[] blacklistExpiryTicks = new int[8];
        private int nextBlacklistSlot;
        private BlockPos cachedGroundAnchor;
        private int groundSearchTick;

        public void reset(LocalPlayer player) {
            this.player = player;
            groundSearchTick = player.tickCount - 20;
            Arrays.fill(directionalSearchTicks, player.tickCount - 5);
            cachedGroundAnchor = null;
            Arrays.fill(directionalAnchors, null);
            lastDirectionalAnchor = null;
            Arrays.fill(blacklistedAnchors, null);
            Arrays.fill(blacklistExpiryTicks, 0);
            nextBlacklistSlot = 0;
        }

        public Motion groundAnchor() {
            if ((cachedGroundAnchor == null || !isWithinAnchorRange(cachedGroundAnchor)
                    || !isGroundAnchor(cachedGroundAnchor)) && player.tickCount - groundSearchTick >= 20) {
                cachedGroundAnchor = findNearbyAnchor(this::isGroundAnchor);
                groundSearchTick = player.tickCount;
            }
            return cachedGroundAnchor != null && isWithinAnchorRange(cachedGroundAnchor)
                    && isGroundAnchor(cachedGroundAnchor) ? centerAbove(cachedGroundAnchor) : null;
        }

        private boolean isGroundAnchor(BlockPos block) {
            AABB box = boxAt(centerAbove(block));
            return isSupportBlock(block) && noCollision(box) && isOrdinaryEnvironment(box);
        }

        private static Motion centerAbove(BlockPos block) {
            return new Motion(block.getX() + 0.5, block.getY() + 1.0, block.getZ() + 0.5);
        }

        public Motion directionalAnchor(int xSign, int zSign) {
            int directionIndex = (xSign + 1) * 3 + zSign + 1;
            BlockPos anchor = directionalAnchors[directionIndex];
            if (anchor == null || !isWithinAnchorRange(anchor) || !isDirectionalAnchor(anchor, xSign, zSign)) {
                if (player.tickCount - directionalSearchTicks[directionIndex] < 5) {
                    return null;
                }
                directionalSearchTicks[directionIndex] = player.tickCount;
                BlockPos nearbyAnchor = findNearbyAnchor(block -> isDirectionalAnchor(block, xSign, zSign));
                anchor = nearbyAnchor != null ? nearbyAnchor : findLoadedBoundaryAnchor(xSign, zSign);
                directionalAnchors[directionIndex] = anchor;
            }
            lastDirectionalAnchor = anchor;
            return anchor != null ? directionalPosition(anchor, xSign, zSign) : null;
        }

        public void blacklistLastAnchor() {
            if (lastDirectionalAnchor != null) {
                blacklistedAnchors[nextBlacklistSlot] = lastDirectionalAnchor;
                blacklistExpiryTicks[nextBlacklistSlot] = player.tickCount + 200;
                nextBlacklistSlot = (nextBlacklistSlot + 1) % 8;
            }
        }

        private boolean isBlacklisted(BlockPos block) {
            for (int slot = 0; slot < 8; slot++) {
                if (block.equals(blacklistedAnchors[slot]) && player.tickCount < blacklistExpiryTicks[slot]) {
                    return true;
                }
            }
            return false;
        }

        private boolean isWithinAnchorRange(BlockPos block) {
            double xDistance = block.getX() + 0.5 - player.getX();
            double zDistance = block.getZ() + 0.5 - player.getZ();
            return Math.abs(xDistance) <= 48.0 && Math.abs(zDistance) <= 48.0;
        }

        private static Motion directionalPosition(BlockPos block, int xSign, int zSign) {
            return new Motion(block.getX() + 0.5 + xSign * 0.78, block.getY() + 1.0,
                    block.getZ() + 0.5 + zSign * 0.78);
        }

        private boolean isDirectionalAnchor(BlockPos block, int xSign, int zSign) {
            if (isSupportBlock(block) && !isBlacklisted(block)
                    && (xSign == 0 || isOpenEdge(block.offset(xSign, 0, 0)))
                    && (zSign == 0 || isOpenEdge(block.offset(0, 0, zSign)))) {
                Motion position = directionalPosition(block, xSign, zSign);
                AABB box = boxAt(position).expandTowards(0.0, 0.54, 0.0);
                return noCollision(box) && isOrdinaryEnvironment(box)
                        && (xSign == 0 || hasDirectionalClearance(box, xSign, 0,
                                (position.x() - player.getX()) * xSign))
                        && (zSign == 0 || hasDirectionalClearance(box, 0, zSign,
                                (position.z() - player.getZ()) * zSign));
            }
            return false;
        }

        private boolean hasDirectionalClearance(AABB box, int xSign, int zSign, double distance) {
            double clearanceDistance = 0.05 + Math.clamp(distance, 0.0, 16.0);
            AABB loweredBox = box.move(0.0, -player.maxUpStep(), 0.0);
            return noCollision(loweredBox.move(xSign * 0.05, 0.0, zSign * 0.05))
                    && noCollision(loweredBox.move(xSign * clearanceDistance, 0.0, zSign * clearanceDistance))
                    && (clearanceDistance <= 1.0 || noCollision(loweredBox.move(xSign * 1.0, 0.0, zSign * 1.0)));
        }

        private BlockPos findLoadedBoundaryAnchor(int xSign, int zSign) {
            ChunkPos playerChunk = player.chunkPosition();
            int chunkSearchLimit = Math.min(Minecraft.getInstance().options.getEffectiveRenderDistance(), 5);
            if (xSign != 0 && zSign != 0) {
                for (int chunkX = playerChunk.x(); isChunkLoaded(chunkX, playerChunk.z())
                        && Math.abs(chunkX - playerChunk.x()) <= chunkSearchLimit; chunkX += xSign) {
                    int chunkZ = playerChunk.z();
                    while (isChunkLoaded(chunkX, chunkZ + zSign)) {
                        chunkZ += zSign;
                    }
                    BlockPos anchor = surfaceBlock(chunkEdgeCoordinate(chunkX, xSign), chunkEdgeCoordinate(chunkZ, zSign));
                    if (Math.abs(chunkZ - playerChunk.z()) <= chunkSearchLimit && isDirectionalAnchor(anchor, xSign, zSign)) {
                        return anchor;
                    }
                }
                return null;
            }
            for (int scanIndex = 0; scanIndex <= 8; scanIndex++) {
                int perpendicularOffset = (scanIndex + 1) / 2 * (scanIndex % 2 == 0 ? 1 : -1);
                int chunkX = playerChunk.x() + (xSign == 0 ? perpendicularOffset : 0);
                int chunkZ = playerChunk.z() + (zSign == 0 ? perpendicularOffset : 0);
                if (isChunkLoaded(chunkX, chunkZ)) {
                    while (isChunkLoaded(chunkX + xSign, chunkZ + zSign)) {
                        chunkX += xSign;
                        chunkZ += zSign;
                    }
                    if (Math.abs(chunkX - playerChunk.x()) <= chunkSearchLimit
                            && Math.abs(chunkZ - playerChunk.z()) <= chunkSearchLimit) {
                        for (int blockOffset = 0; blockOffset < 16; blockOffset++) {
                            BlockPos anchor = surfaceBlock(
                                    xSign != 0 ? chunkEdgeCoordinate(chunkX, xSign)
                                            : SectionPos.sectionToBlockCoord(chunkX, blockOffset),
                                    zSign != 0 ? chunkEdgeCoordinate(chunkZ, zSign)
                                            : SectionPos.sectionToBlockCoord(chunkZ, blockOffset));
                            if (isDirectionalAnchor(anchor, xSign, zSign)) {
                                return anchor;
                            }
                        }
                    }
                }
            }
            return null;
        }

        private static int chunkEdgeCoordinate(int chunkCoordinate, int directionSign) {
            return SectionPos.sectionToBlockCoord(chunkCoordinate, directionSign > 0 ? 15 : 0);
        }

        private boolean isChunkLoaded(int chunkX, int chunkZ) {
            return level().getChunkSource().getChunkNow(chunkX, chunkZ) != null;
        }

        public boolean isTargetLoaded(double x, double z) {
            return loadedChunk((int) Math.floor(x), (int) Math.floor(z)) != null;
        }

        private BlockPos surfaceBlock(int blockX, int blockZ) {
            return new BlockPos(blockX, loadedChunk(blockX, blockZ).getHeight(Types.MOTION_BLOCKING, blockX, blockZ), blockZ);
        }

        public boolean isOrdinaryEnvironment(AABB box) {
            return level().getBlockStates(box.inflate(1.0)).allMatch(state -> state.isAir() || isOrdinaryBlock(state));
        }

        private static boolean isOrdinaryBlock(BlockState state) {
            Block block = state.getBlock();
            var fluid = state.getFluidState();
            return (fluid.isEmpty() || fluid.is(FluidTags.WATER)) && !state.is(BlockTags.CLIMBABLE)
                    && !(block instanceof BedBlock) && block.getFriction() == 0.6F && block.getSpeedFactor() == 1.0F
                    && block != Blocks.COBWEB && block != Blocks.SWEET_BERRY_BUSH && block != Blocks.POWDER_SNOW;
        }

        private boolean isSupportBlock(BlockPos block) {
            LevelChunk chunk = loadedChunk(block.getX(), block.getZ());
            if (chunk == null) {
                return false;
            }
            BlockState state = chunk.getBlockState(block);
            Block blockType = state.getBlock();
            return state.isCollisionShapeFullBlock(level(), block) && blockType.getFriction() == 0.6F
                    && blockType.getSpeedFactor() == 1.0F && chunk.getBlockState(block.above()).isAir();
        }

        private boolean isOpenEdge(BlockPos block) {
            LevelChunk chunk = loadedChunk(block.getX(), block.getZ());
            if (chunk == null) return true;
            BlockState state = chunk.getBlockState(block);
            return state.isAir() || state.is(Blocks.WATER);
        }

        private LevelChunk loadedChunk(int blockX, int blockZ) {
            return level().getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(blockX), SectionPos.blockToSectionCoord(blockZ));
        }

        private BlockPos findNearbyAnchor(Predicate<BlockPos> predicate) {
            BlockPos playerBlock = player.blockPosition();
            for (int radius = 0; radius <= 40; radius++) {
                for (BlockPos ringBlock : ringPositions(playerBlock, radius)) {
                    LevelChunk chunk = loadedChunk(ringBlock.getX(), ringBlock.getZ());
                    if (chunk != null) {
                        BlockPos surface = ringBlock.atY(chunk.getHeight(Types.MOTION_BLOCKING, ringBlock.getX(), ringBlock.getZ()));
                        if (predicate.test(surface)) {
                            return surface;
                        }
                    }
                }
            }
            for (int radius = 0; radius <= 10; radius++) {
                for (BlockPos ringBlock : ringPositions(playerBlock, radius)) {
                    for (int verticalOffset = 5; verticalOffset >= -10; verticalOffset--) {
                        BlockPos candidate = ringBlock.above(verticalOffset);
                        if (predicate.test(candidate)) {
                            return candidate;
                        }
                    }
                }
            }
            return null;
        }

        private static List<BlockPos> ringPositions(BlockPos center, int radius) {
            if (radius == 0) {
                return List.of(center);
            }
            List<BlockPos> positions = new ArrayList<>(radius * 8);
            for (int offset = -radius; offset < radius; offset++) {
                positions.add(center.offset(offset, 0, -radius));
                positions.add(center.offset(radius, 0, offset));
                positions.add(center.offset(-offset, 0, radius));
                positions.add(center.offset(-radius, 0, -offset));
            }
            return positions;
        }

        private boolean noCollision(AABB box) {
            return level().noCollision(player, box);
        }

        private static AABB boxAt(Motion position) {
            return new AABB(position.x() - 0.3, position.y(), position.z() - 0.3,
                    position.x() + 0.3, position.y() + 1.8, position.z() + 0.3);
        }

        private Level level() {
            return player.level();
        }
    }

    public static final class Hooks {
        private static boolean attackQueued;
        private static boolean useQueued;

        private Hooks() {
        }

        public static boolean holdCorrection(ClientboundPlayerPositionPacket packet, Runnable vanillaHandler) {
            return selectedDriver().holdCorrection(packet.id(), packet.change().position(), vanillaHandler);
        }

        public static void afterCorrection() {
            if (!FLY.replayingTransaction() && !SPEED.replayingTransaction()) {
                resetBothDrivers();
            }
        }

        public static boolean holdVelocity(int entityId, Runnable vanillaHandler) {
            LocalPlayer player = Minecraft.getInstance().player;
            return player != null && entityId == player.getId() && selectedDriver().holdVelocity(vanillaHandler);
        }

        public static boolean holdPong(Runnable vanillaSend) {
            return selectedDriver().holdPong(vanillaSend);
        }

        public static void beforeRespawn() {
            attackQueued = false;
            useQueued = false;
            FLY.detach();
            SPEED.detach();
        }

        public static boolean suppressPush(Entity entity) {
            return entity instanceof LocalPlayer && isAnyDriverProcessing();
        }

        public static Input transformInput(LocalPlayer player, Input input) {
            return player == Minecraft.getInstance().player ? selectedDriver().transformInput(input) : input;
        }

        public static void beforeAiStep(LocalPlayer player) {
            if (player == Minecraft.getInstance().player && selectedDriver().forceGroundForJump()) {
                player.setOnGround(true);
                player.noJumpDelay = 0;
            }
        }

        public static void beforeTravel(LocalPlayer player) {
            if (player == Minecraft.getInstance().player) {
                selectedDriver().beforeTravel(player);
            }
        }

        public static boolean suppressMove(LocalPlayer player) {
            return player == Minecraft.getInstance().player
                && (FLY.freezesMovement() || SPEED.freezesMovement());
        }

        public static boolean replacePositionPacket(LocalPlayer player) {
            if (player != Minecraft.getInstance().player) {
                return false;
            }
            boolean speedRefresh = SPEED.consumePositionRefresh();
            boolean flyRefresh = FLY.consumePositionRefresh();
            if (suppressMove(player)) {
                GrimPlayerAccess tracking = (GrimPlayerAccess) player;
                tracking.ancient$lastX(player.getX());
                tracking.ancient$lastY(player.getY());
                tracking.ancient$lastZ(player.getZ());
                tracking.ancient$positionReminder(0);
            } else if (speedRefresh || flyRefresh) {
                ((GrimPlayerAccess) player).ancient$positionReminder(20);
            }
            if (FLY.replacesPositionPacket() || SPEED.replacesPositionPacket()) {
                ((GrimPlayerAccess) player).ancient$sendSprintState();
                MovementDriver driver = FLY.replacesPositionPacket() ? FLY : SPEED;
                driver.sendSyntheticPosition(player);
                return true;
            }
            return false;
        }

        public static boolean canStartSprinting(LocalPlayer player, boolean vanillaResult, BooleanSupplier vanillaCheck) {
            if (player != Minecraft.getInstance().player) {
                return vanillaResult;
            }
            if (isAnyDriverProcessing() && isSprintBlocked()) {
                if (player.isSprinting()) {
                    player.setSprinting(false);
                }
                return false;
            }
            if (!vanillaResult && shouldForceSprint() && !player.isUsingItem() && vanillaCheck.getAsBoolean()) {
                player.setSprinting(true);
            }
            return vanillaResult;
        }

        public static boolean sprintInput(LocalPlayer player, boolean vanillaResult) {
            return vanillaResult || player == Minecraft.getInstance().player && shouldForceSprint() && !player.isUsingItem();
        }

        public static void beforeKeybinds(LocalPlayer player, Runnable attack, Runnable useItem) {
            if (!isAnyTransactionActive()) {
                boolean pendingAttack = attackQueued;
                boolean pendingUse = useQueued;
                attackQueued = false;
                useQueued = false;
                if (player != null) {
                    if (pendingAttack) {
                        attack.run();
                    }
                    if (pendingUse && !player.isUsingItem()) {
                        useItem.run();
                    }
                }
            }
        }

        public static boolean holdAttack() {
            if (isAnyTransactionActive()) {
                attackQueued = true;
                return true;
            }
            return false;
        }

        public static boolean holdUse() {
            if (isAnyTransactionActive()) {
                useQueued = true;
                return true;
            }
            return false;
        }

        public static boolean suppressContinueAttack() {
            return isAnyTransactionActive();
        }
    }

    private static final class ProtocolVersion {
        private static final VersionAccess versionAccess = VersionAccess.find();

        private ProtocolVersion() {
        }

        static int current() {
            int nativeVersion = SharedConstants.getCurrentVersion().protocolVersion();
            return versionAccess != null ? versionAccess.currentOr(nativeVersion) : nativeVersion;
        }

        private record VersionAccess(Method apiMethod, Method targetVersionMethod, Method versionMethod) {
            private static VersionAccess find() {
                try {
                    Method apiMethod = Class.forName("com.viaversion.viafabricplus.ViaFabricPlus").getMethod("api");
                    Method targetVersionMethod = apiMethod.getReturnType().getMethod("targetVersion");
                    Method versionMethod = targetVersionMethod.getReturnType().getMethod("getVersion");
                    return new VersionAccess(apiMethod, targetVersionMethod, versionMethod);
                } catch (ReflectiveOperationException exception) {
                    return null;
                }
            }

            private int currentOr(int fallbackVersion) {
                try {
                    return (Integer) versionMethod.invoke(targetVersionMethod.invoke(apiMethod.invoke(null)));
                } catch (ReflectiveOperationException exception) {
                    return fallbackVersion;
                }
            }
        }
    }

}
