package meow.ancient.module.modules.movement.grimnew;

import java.util.ArrayDeque;
import java.util.List;
import meow.ancient.mixin.LivingEntityAccessor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class FlightController extends MovementDriver {
    private final FlyState state;
    public float speedBps = 12.0F;
    public boolean ascendOnJump = true;
    private int itemUseCooldown;

    FlightController() {
        this(new FlyState());
    }

    private FlightController(FlyState state) {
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
            eligible && input.jump(), eligible && input.shift(), player.getGravity(),
            ((LivingEntityAccessor) player).ancient$getJumpPower(), ascendOnJump,
            new MotionProbe() {
                @Override
                public Motion directionalAnchor(int xSign, int zSign) {
                    return anchors.directionalAnchor(xSign, zSign);
                }

                @Override
                public Motion groundAnchor(double verticalClearance) {
                    return anchors.groundAnchor(verticalClearance);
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

    private static final class FlyState extends MovementState {
        private static final double BURST_DRAG = Math.pow(0.91, 4.0);
        private static final double BURST_DISTANCE_FACTOR = (1.0 - BURST_DRAG) / 0.08999999999999997;

        private final ArrayDeque<OutboundPacket> pendingPackets = new ArrayDeque<>();
        private Cycle cycle;
        private OutboundPacket outboundPacket;
        private boolean initialized;
        private boolean cycleStarted;
        private boolean requestJump;
        private boolean requestAscent;
        private boolean requestSneak;
        private double ascentSpeed;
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
                               double gravity, double jumpSpeed, boolean ascendOnJump, MotionProbe probe) {
            cycleStarted = false;
            requestJump = false;
            requestAscent = false;
            requestSneak = false;
            outboundPacket = null;
            if (cycle == null || cycle == Cycle.ASCENT) {
                motionProbe = probe;
            }
            TickAction action = cycle != null
                    ? advanceCycle(replyReleased, jump && ascendOnJump && !sneak && safeEnvironment, jumpSpeed)
                    : selectCycle(velocity, onGround, safeEnvironment, directionX, directionZ, speedPerTick,
                            jump, sneak, gravity, jumpSpeed, ascendOnJump, probe);
            suppressAnchor = jumpRequested() || cycleStarted;
            return action;
        }

        private TickAction advanceCycle(boolean replyReleased, boolean ascending, double jumpSpeed) {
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
                ascentSpeed = Math.min(ascentSpeed, jumpSpeed);
                requestAscent = ascending && ascentSpeed > 1.0E-5;
            }
            return TickAction.APPLY;
        }

        private TickAction selectCycle(Motion velocity, boolean onGround, boolean safeEnvironment,
                                       double directionX, double directionZ, double speedPerTick,
                                       boolean jump, boolean sneak, double gravity, double jumpSpeed, boolean ascendOnJump,
                                       MotionProbe probe) {
            if (onGround) {
                accumulatedDrop = 0.0;
                accumulatedFall = 0.0;
                if (jump && ascendOnJump && !sneak) {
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
            if (jump && ascendOnJump && !sneak && !onGround) {
                return velocity.y() <= 0.1 ? startAscent(velocity, jumpSpeed, probe) : TickAction.NORMAL;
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
            Motion anchor = probe.groundAnchor(0.0);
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

        private TickAction startAscent(Motion velocity, double jumpSpeed, MotionProbe probe) {
            if (jumpSpeed <= 1.0E-5) {
                return TickAction.NORMAL;
            }
            Motion clearance = probe.collide(new Motion(velocity.x(), jumpSpeed, velocity.z()));
            if (clearance == null || Math.abs(clearance.y() - jumpSpeed) > 1.0E-7) {
                return TickAction.NORMAL;
            }
            Motion anchor = probe.groundAnchor(jumpSpeed);
            if (anchor == null) {
                return TickAction.NORMAL;
            }
            anchorDirectionX = 0;
            anchorDirectionZ = 0;
            ascentSpeed = jumpSpeed;
            pendingPackets.add(new OutboundPacket(anchor, true));
            pendingPackets.add(new OutboundPacket(new Motion(anchor.x() + 0.004, anchor.y(), anchor.z()), true));
            pendingDrop = accumulatedDrop;
            return startCycle(Cycle.ASCENT);
        }

        private TickAction startBrake(Motion velocity, MotionProbe probe) {
            Motion anchor = velocity.y() < 0.14 ? probe.groundAnchor(0.0) : null;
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
            if (cycle == Cycle.ASCENT && requestAscent && velocity.y() < ascentSpeed) {
                Motion candidate = new Motion(velocity.x(), ascentSpeed, velocity.z());
                Motion collided = motionProbe.collide(candidate);
                if (collided != null && preservesBoost(ascentSpeed - velocity.y(), collided.y(), candidate.y())) {
                    return candidate;
                }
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
                if (cycle == Cycle.ASCENT && verticalDisplacement > 0.0) {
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
            return requestJump || requestAscent;
        }

        @Override
        public boolean suppressesSprint() {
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
            requestAscent = false;
            requestSneak = false;
            ascentSpeed = 0.0;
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
}
