package meow.ancient.module.modules.movement.grimnew;

import static meow.ancient.client.extensions.MinecraftExtensionsKt.getProtocolVersion;
import static meow.ancient.client.i18n.LanguageKt.localized;
import static meow.ancient.client.util.movement.MoveUtil.hasGlidingEquipment;

import java.util.ArrayDeque;
import meow.ancient.client.util.movement.AscentAnchors;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class FlightController extends MovementDriver {
    private final FlyState state;
    public float speedBps = 12.0F;
    public boolean ascendOnJump = true;
    public int climbHeight = 10;

    FlightController() {
        this(new FlyState());
    }

    private FlightController(FlyState state) {
        super(state, 0.0);
        this.state = state;
    }

    @Override
    public boolean canRun(LocalPlayer player, Input input) {
        return isEligible(player) && !player.getAbilities().mayfly && !hasGlidingEquipment(player) && !player.onClimbable();
    }

    @Override
    public TickAction step(LocalPlayer player, Input input, boolean eligible, boolean replyReleased) {
        state.beginTick();
        if (eligible && ascendOnJump) state.ascent.scan(player);
        if (state.active()) return state.advanceCycle(replyReleased);
        if (state.afterClimb) return TickAction.APPLY;
        double forward = (input.forward() ? 1.0 : 0.0) - (input.backward() ? 1.0 : 0.0);
        double strafe = (input.left() ? 1.0 : 0.0) - (input.right() ? 1.0 : 0.0);
        double sine = Mth.sin(player.getYRot() * (float) (Math.PI / 180.0));
        double cosine = Mth.cos(player.getYRot() * (float) (Math.PI / 180.0));
        Vec3 direction = eligible ? new Vec3(strafe * cosine - forward * sine, 0.0, forward * cosine + strafe * sine).normalize() : Vec3.ZERO;
        Vec3 velocity = player.getDeltaMovement();
        MotionProbe probe = new MotionProbe(player, direction.x, direction.z, false);
        if (ascendOnJump && input.jump() && !input.shift()) {
            return state.ascend(player, velocity, direction, speedBps, climbHeight, probe);
        }
        return state.step(velocity, player.onGround(), !hasPendingVelocity(), direction.x, direction.z,
            speedBps / 20.0F, input.jump(), input.shift(), player.getGravity(), probe);
    }

    @Override
    public void onUnexpectedCorrection() {
        if (state.recentBurst()) {
            anchors.blacklistLastAnchor();
        }
    }

    private static final class FlyState extends MovementState {
        private static final double BURST_DRAG = Math.pow(0.91, 4.0);
        private static final double BURST_DISTANCE_FACTOR = (1.0 - BURST_DRAG) / 0.08999999999999997;

        private final ArrayDeque<OutboundPacket> pendingPackets = new ArrayDeque<>();
        private Cycle cycle;
        private OutboundPacket outboundPacket;
        private boolean initialized;
        private boolean cycleStarted;
        private boolean requestJump;
        private boolean requestSneak;
        private final AscentAnchors ascent = new AscentAnchors();
        private boolean afterClimb;
        private double ascentVelocity;
        private int nextSupportHint;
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

        private void beginTick() {
            cycleStarted = false;
            requestJump = false;
            requestSneak = false;
            outboundPacket = null;
        }

        private TickAction step(Vec3 velocity, boolean onGround, boolean safeEnvironment,
                                double directionX, double directionZ, double speedPerTick, boolean jump, boolean sneak,
                                double gravity, MotionProbe probe) {
            motionProbe = probe;
            TickAction action = selectCycle(velocity, onGround, safeEnvironment, directionX, directionZ, speedPerTick,
                    jump, sneak, gravity, probe);
            suppressAnchor = jumpRequested() || cycleStarted;
            return action;
        }

        private TickAction ascend(LocalPlayer player, Vec3 velocity, Vec3 direction, float speed, int height, MotionProbe probe) {
            AABB box = player.getBoundingBox();
            AABB support = new AABB(box.minX + 1.0E-4, box.minY - 0.001, box.minZ + 1.0E-4,
                box.maxX - 1.0E-4, box.minY, box.maxZ - 1.0E-4);
            if (player.onGround() || player.level().getBlockCollisions(player, support).iterator().hasNext()) {
                requestJump = true;
                suppressAnchor = true;
                return TickAction.NORMAL;
            }
            if (!initialized) return velocity.y > 0.0 ? TickAction.NORMAL : startCycle(Cycle.INITIAL_SYNC);
            if (velocity.y > 0.05) return TickAction.NORMAL;
            if (ascent.canAscend(player, velocity)) {
                Vec3 origin = ascent.bounceOrigin(player);
                int ticks = origin == null ? 0 : height;
                Vec3 bed = ascent.bed(player.level(), velocity, ticks);
                if (bed != null) {
                    for (int i = 0; i < ticks; i++) {
                        pendingPackets.add(new OutboundPacket(origin.add(0.0, (i + 1) % 2 * 0.004, 0.0), false));
                    }
                    pendingPackets.add(new OutboundPacket(bed, false));
                    pendingPackets.add(new OutboundPacket(bed.add(0.004, 0.0, 0.0), false));
                    if (getProtocolVersion() < 768) pendingPackets.add(new OutboundPacket(null, true));
                    double gravity = player.getGravity();
                    double falling = velocity.y;
                    for (int i = 0; i <= ticks; i++) falling = (falling - gravity) * 0.98F;
                    ascentVelocity = Math.abs(falling) - 0.005;
                    return startCycle(Cycle.BOUNCE);
                }
                Vec3 ladder = ascent.climbable(player.level());
                if (ladder != null) {
                    pendingPackets.add(new OutboundPacket(ladder, false));
                    ascentVelocity = (0.2 - player.getGravity()) * 0.98F;
                    return startCycle(Cycle.CLIMB);
                }
            }
            if (velocity.y < 0.0 && !ascent.hasSupport() && player.tickCount >= nextSupportHint) {
                player.sendOverlayMessage(Component.literal(localized("A nearby bed or ladder is needed to ascend",
                    "Для подъёма нужна кровать или лестница рядом")));
                nextSupportHint = player.tickCount + 200;
            }
            return holdLevel(direction, speed, probe);
        }

        private TickAction holdLevel(Vec3 direction, float speed, MotionProbe probe) {
            double target = Math.clamp(speed, 1.0, 30.0) * 4.0 / 20.0;
            targetVelocityX = direction.x * target;
            targetVelocityZ = direction.z * target;
            Vec3 anchor = direction.horizontalDistanceSqr() == 0.0 ? null : findDirectionalAnchor(targetVelocityX, targetVelocityZ, probe);
            if (anchor == null) {
                anchor = probe.groundAnchor(0.0);
                if (anchor == null) return TickAction.NORMAL;
                anchorDirectionX = anchorDirectionZ = 0;
            }
            boolean directional = anchorDirectionX != 0 || anchorDirectionZ != 0;
            requestSneak = directional;
            pendingPackets.add(new OutboundPacket(anchor, true));
            pendingPackets.add(new OutboundPacket(anchor.add(directional ? -anchorDirectionX * 0.004 : 0.004,
                0.0, -anchorDirectionZ * 0.004), true));
            pendingPackets.add(new OutboundPacket(null, false));
            return startCycle(Cycle.LEVEL);
        }

        private boolean sneakDuringCycle() {
            return cycle == Cycle.HORIZONTAL_BURST || cycle == Cycle.LEVEL && (anchorDirectionX != 0 || anchorDirectionZ != 0);
        }

        private TickAction advanceCycle(boolean replyReleased) {
            suppressAnchor = false;
            cycleTicks++;
            if (!pendingPackets.isEmpty()) {
                outboundPacket = pendingPackets.poll();
                requestSneak = sneakDuringCycle();
                return TickAction.PACKET;
            }
            if (!replyReleased) {
                requestSneak = sneakDuringCycle();
                replyWaitTicks++;
                return TickAction.WAIT;
            }
            return TickAction.APPLY;
        }

        private TickAction selectCycle(Vec3 velocity, boolean onGround, boolean safeEnvironment,
                                       double directionX, double directionZ, double speedPerTick,
                                       boolean jump, boolean sneak, double gravity, MotionProbe probe) {
            if (onGround) {
                accumulatedDrop = 0.0;
                accumulatedFall = 0.0;
            }
            Vec3 collisionAnchor = !suppressAnchor && safeEnvironment ? probe.collide(velocity) : null;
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
            Vec3 anchor = probe.groundAnchor(0.0);
            if (anchor == null) {
                return TickAction.NORMAL;
            }
            anchorDirectionX = 0;
            anchorDirectionZ = 0;
            pendingPackets.add(new OutboundPacket(anchor, true));
            pendingPackets.add(new OutboundPacket(new Vec3(anchor.x() + 0.004, anchor.y(), anchor.z()), true));
            pendingPackets.add(new OutboundPacket(null, false));
            pendingDrop = 0.0;
            return startCycle(Cycle.VERTICAL_RESET);
        }

        private TickAction startBrake(Vec3 velocity, MotionProbe probe) {
            Vec3 anchor = velocity.y() < 0.14 ? probe.groundAnchor(0.0) : null;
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

        private TickAction startHorizontalBurst(Vec3 velocity, boolean onGround, double directionX, double directionZ,
                                                double speedPerTick, double gravity, Vec3 collisionAnchor,
                                                MotionProbe probe) {
            double forwardVelocity = velocity.x() * directionX + velocity.z() * directionZ;
            double burstExtension = adaptiveBurstTicks * 2.0;
            double requestedSpeed = speedPerTick * ((4.0 + burstExtension) / BURST_DISTANCE_FACTOR);
            double burstSpeed = cappedSpeed(requestedSpeed);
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
            Vec3 anchor = findDirectionalAnchor(targetVelocityX - velocity.x(), targetVelocityZ - velocity.z(), probe);
            if (anchor == null) {
                return TickAction.NORMAL;
            }
            maximumBoostX = boostLimit(collisionAnchor.x() * anchorDirectionX, 0.91);
            maximumBoostZ = boostLimit(collisionAnchor.z() * anchorDirectionZ, 0.91);
            if (burstVelocity(velocity) == null) {
                return TickAction.NORMAL;
            }
            pendingPackets.add(new OutboundPacket(new Vec3(anchor.x(), anchor.y() + packetLift, anchor.z()), false));
            pendingPackets.add(new OutboundPacket(new Vec3(anchor.x() - anchorDirectionX * 0.004,
                    anchor.y() + packetLift, anchor.z() - anchorDirectionZ * 0.004), false));
            pendingDrop = currentDrop + Math.max(0.0, -nextVerticalVelocity);
            return startCycle(Cycle.HORIZONTAL_BURST);
        }

        private Vec3 findDirectionalAnchor(double velocityChangeX, double velocityChangeZ, MotionProbe probe) {
            int directionX = Math.abs(velocityChangeX) < Math.abs(velocityChangeZ) * 0.2
                    ? 0 : (int) Math.signum(velocityChangeX);
            int directionZ = Math.abs(velocityChangeZ) < Math.abs(velocityChangeX) * 0.2
                    ? 0 : (int) Math.signum(velocityChangeZ);
            Vec3 anchor = probe.directionalAnchor(directionX, directionZ);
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
        public Vec3 applyVelocity(Vec3 velocity) {
            if (afterClimb || cycle == Cycle.BOUNCE) return new Vec3(velocity.x, ascentVelocity, velocity.z);
            if (cycle == Cycle.LEVEL) {
                return new Vec3(levelVelocity(velocity.x, targetVelocityX, anchorDirectionX), 9.0E-6,
                    levelVelocity(velocity.z, targetVelocityZ, anchorDirectionZ));
            }
            if (cycle == Cycle.VERTICAL_RESET) {
                double verticalSpeed = Math.hypot(velocity.x(), velocity.z()) > 0.001 ? 9.0E-6 : 6.0E-4;
                return new Vec3(velocity.x(), verticalSpeed, velocity.z());
            }
            Vec3 boostedVelocity = cycle == Cycle.HORIZONTAL_BURST ? burstVelocity(velocity) : null;
            return boostedVelocity != null ? boostedVelocity : velocity;
        }

        private static double levelVelocity(double current, double target, int direction) {
            double limit = accelerationAllowance(current * direction, 0.91);
            return current + directedBoost(target - current, direction, limit);
        }

        private Vec3 burstVelocity(Vec3 velocity) {
            double boostLimitX = Math.min(maximumBoostX, boostLimit(velocity.x() * anchorDirectionX, 0.91));
            double boostLimitZ = Math.min(maximumBoostZ, boostLimit(velocity.z() * anchorDirectionZ, 0.91));
            double boostX = directedBoost(targetVelocityX - velocity.x(), anchorDirectionX, boostLimitX);
            double boostZ = directedBoost(targetVelocityZ - velocity.z(), anchorDirectionZ, boostLimitZ);
            if (boostX == 0.0 && boostZ == 0.0) {
                return null;
            }
            for (double scale = 1.0; scale > 0.1; scale -= 0.25) {
                Vec3 candidate = new Vec3(velocity.x() + boostX * scale, velocity.y(), velocity.z() + boostZ * scale);
                Vec3 collided = motionProbe.collide(candidate);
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
            verticalCorrection = cycle == Cycle.VERTICAL_RESET || cycle == Cycle.LEVEL ? verticalDisplacement * 0.98F : 0.0;
            afterClimb = cycle == Cycle.CLIMB;
            if (cycle != null) {
                initialized = true;
                if (cycle == Cycle.BOUNCE || cycle == Cycle.CLIMB || cycle == Cycle.LEVEL) {
                    accumulatedDrop = accumulatedFall = 0.0;
                } else {
                    if (cycle != Cycle.INITIAL_SYNC) accumulatedDrop = pendingDrop;
                    adaptiveBurstTicks += (Math.clamp(cycleTicks - 1, 2, 14) - adaptiveBurstTicks) * 0.3;
                }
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
        public boolean sneakRequested() {
            return requestSneak;
        }

        @Override
        public boolean forceOnGround() {
            return cycle == Cycle.BRAKE || cycle == Cycle.BOUNCE;
        }

        @Override
        public boolean forceOffGround() {
            return cycle == Cycle.HORIZONTAL_BURST || cycle == Cycle.LEVEL;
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
        boolean retryAfterTimeout() {
            return true;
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
            afterClimb = false;
            motionProbe = null;
            suppressAnchor = true;
            accumulatedDrop = 0.54;
            accumulatedFall = 1.85;
        }

        @Override
        public void hardReset() {
            reset();
            initialized = false;
            ascent.reset();
            nextSupportHint = 0;
            adaptiveBurstTicks = 2.0;
        }

        private enum Cycle {
            INITIAL_SYNC,
            BOUNCE,
            CLIMB,
            LEVEL,
            VERTICAL_RESET,
            HORIZONTAL_BURST,
            BRAKE
        }
    }
}
