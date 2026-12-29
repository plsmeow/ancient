package meow.ancient.module.modules.movement.grim;

import java.util.ArrayDeque;
import java.util.List;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import meow.ancient.module.modules.movement.grim.GrimFly.*;

public final class GrimSpeed {
    public static final SpeedController SPEED = new SpeedController();

    private GrimSpeed() {}

    public static final class SpeedController extends MovementDriver {
        private static final SpeedInput NO_INPUT = new SpeedInput(0.0, 0.0, 0.0, false);

        private final SpeedState state;
        public float speedBps = 15.0F;
        public boolean autoJump = true;
        private int itemUseCooldown;

        public SpeedController() {
            this(new SpeedState());
        }

        private SpeedController(SpeedState state) {
            super(state);
            this.state = state;
        }

        @Override
        public boolean canRun(LocalPlayer player, Input input) {
            itemUseCooldown = player.isUsingItem() ? 2 : Math.max(0, itemUseCooldown - 1);
            if (!MovementDriver.isEligible(player) || player.getAbilities().mayfly) {
                return false;
            }
            return itemUseCooldown == 0
                && !input.shift()
                && (player.onGround() || !MovementDriver.hasGlidingEquipment(player));
        }

        @Override
        public TickAction step(LocalPlayer player, Input input, boolean eligible, boolean replyReleased) {
            SpeedInput movementInput = eligible ? movementInput(player, input) : NO_INPUT;
            Vec3 velocity = player.getDeltaMovement();
            boolean environmentSafe = !hasPendingVelocity() && anchors.isOrdinaryEnvironment(
                GrimFly.standingBox(player).expandTowards(velocity.x, player.onGround() ? 0.0 : velocity.y, velocity.z)
            );
            SpeedFrame frame = new SpeedFrame(
                MovementDriver.motion(velocity),
                player.onGround(),
                replyReleased,
                environmentSafe
            );
            SpeedEnvironment environment = new SpeedEnvironment(
                player.getGravity(),
                0.54600006F,
                autoJump && !MovementDriver.hasGlidingEquipment(player),
                GrimFly.protocolVersion() >= 768
            );
            return state.step(frame, movementInput, environment, new CollisionProbe(player, movementInput));
        }

        @Override
        public void onUnexpectedCorrection() {
            if (state.recentBurst()) {
                anchors.blacklistLastAnchor();
            }
        }

        private SpeedInput movementInput(LocalPlayer player, Input input) {
            double forward = (input.forward() ? 1.0 : 0.0) - (input.backward() ? 1.0 : 0.0);
            double strafe = (input.left() ? 1.0 : 0.0) - (input.right() ? 1.0 : 0.0);
            float yawRadians = player.getYRot() * (float) (Math.PI / 180.0);
            double sine = Mth.sin(yawRadians);
            double cosine = Mth.cos(yawRadians);
            Vec3 direction = new Vec3(
                strafe * cosine - forward * sine,
                0.0,
                forward * cosine + strafe * sine
            ).normalize();
            return new SpeedInput(direction.x, direction.z, speedBps / 20.0F, input.jump());
        }

        private final class CollisionProbe implements MotionProbe {
            private final LocalPlayer player;
            private final SpeedInput input;

            private CollisionProbe(LocalPlayer player, SpeedInput input) {
                this.player = player;
                this.input = input;
            }

            @Override
            public Motion directionalAnchor(int xSign, int zSign) {
                return anchors.directionalAnchor(xSign, zSign);
            }

            @Override
            public Motion groundAnchor() {
                return anchors.groundAnchor();
            }

            @Override
            public Motion collide(Motion requested) {
                AABB standingBounds = GrimFly.standingBox(player);
                Vec3 requestedDelta = new Vec3(
                    requested.x() + input.directionX() * 0.13,
                    requested.y(),
                    requested.z() + input.directionZ() * 0.13
                );
                Vec3 collidedDelta = collide(standingBounds, requestedDelta);
                boolean blockedX = Math.abs(collidedDelta.x - requestedDelta.x) > 1.0E-7;
                boolean blockedZ = Math.abs(collidedDelta.z - requestedDelta.z) > 1.0E-7;
                Vec3 center = standingBounds.getCenter();
                if (!anchors.isTargetLoaded(center.x + requestedDelta.x, center.z + requestedDelta.z)) {
                    return null;
                }
                if (blockedX || blockedZ) {
                    Vec3 steppedDelta = collide(
                        standingBounds.move(0.0, player.maxUpStep(), 0.0),
                        new Vec3(requestedDelta.x, 0.0, requestedDelta.z)
                    );
                    if (steppedDelta.horizontalDistanceSqr() > collidedDelta.horizontalDistanceSqr() + 1.0E-7) {
                        return null;
                    }
                }
                return new Motion(
                    blockedX ? 0.0 : requested.x(),
                    collidedDelta.y,
                    blockedZ ? 0.0 : requested.z()
                );
            }

            private Vec3 collide(AABB bounds, Vec3 delta) {
                return Entity.collideBoundingBox(player, delta, bounds, player.level(), List.of());
            }
        }
    }

    private record SpeedInput(double directionX, double directionZ, double speedPerTick, boolean jumpRequested) {
        private boolean hasDirection() {
            return directionX != 0.0 || directionZ != 0.0;
        }
    }

    private record SpeedEnvironment(
        double gravity,
        double groundFriction,
        boolean autoJumpAllowed,
        boolean groundFrictionSupported
    ) {
    }

    private record SpeedFrame(Motion velocity, boolean onGround, boolean replyReleased, boolean environmentSafe) {
    }

    public static final class SpeedState implements MovementState {
        private static final double FOUR_TICK_DRAG = Math.pow(0.91, 4.0);
        private static final double FOUR_TICK_SUM = (1.0 - FOUR_TICK_DRAG) / 0.08999999999999997;

        private final ArrayDeque<OutboundPacket> packetQueue = new ArrayDeque<>();
        private Cycle cycle;
        private OutboundPacket currentPacket;
        private boolean initialized;
        private boolean cycleStarted;
        private boolean requestedJump;
        private boolean requestedSneak;
        private boolean skipCollisionProbe = true;
        private double targetVelocityX;
        private double targetVelocityZ;
        private int anchorXSign;
        private int anchorZSign;
        private double accelerationLimitX;
        private double accelerationLimitZ;
        private double drag = 0.91;
        private double accelerationLoss = 0.04;
        private MotionProbe collisionProbe;
        private double accumulatedDrop;
        private double pendingDrop;
        private double fallingDistance;
        private double verticalRecovery;
        private int replyWaitTicks;
        private int cycleTicks;
        private double adaptiveCycleTicks = 2.0;
        private int ticksSinceBurst = 14;

        private TickAction step(
            SpeedFrame frame,
            SpeedInput input,
            SpeedEnvironment environment,
            MotionProbe probe
        ) {
            requestedJump = false;
            cycleStarted = false;
            requestedSneak = false;
            currentPacket = null;
            TickAction action = cycle != null
                ? continueCycle(frame)
                : chooseCycle(frame, input, environment, probe);
            skipCollisionProbe = requestedJump || cycleStarted;
            return action;
        }

        private TickAction continueCycle(SpeedFrame frame) {
            cycleTicks++;
            if (!packetQueue.isEmpty()) {
                currentPacket = packetQueue.poll();
                requestedSneak = cycle == Cycle.ACCELERATE;
                return TickAction.PACKET;
            }
            if (!frame.replyReleased()) {
                requestedSneak = cycle == Cycle.ACCELERATE;
                replyWaitTicks++;
                return TickAction.WAIT;
            }
            return TickAction.APPLY;
        }

        private TickAction chooseCycle(
            SpeedFrame frame,
            SpeedInput input,
            SpeedEnvironment environment,
            MotionProbe probe
        ) {
            collisionProbe = probe;
            Motion velocity = frame.velocity();
            double forwardSpeed = velocity.x() * input.directionX() + velocity.z() * input.directionZ();
            double horizontalSpeed = Math.hypot(velocity.x(), velocity.z());
            double sidewaysSpeed = Math.abs(velocity.x() * input.directionZ() - velocity.z() * input.directionX());
            if (frame.onGround()) {
                accumulatedDrop = 0.0;
                fallingDistance = 0.0;
                boolean aligned = horizontalSpeed <= 0.36
                    || forwardSpeed > 0.0 && sidewaysSpeed <= horizontalSpeed * 0.2;
                requestedJump = input.jumpRequested()
                    || environment.autoJumpAllowed() && input.hasDirection() && aligned;
                if (requestedJump || !input.hasDirection() || !aligned) {
                    return TickAction.NORMAL;
                }
            }
            Motion safeVelocity = !skipCollisionProbe && frame.environmentSafe() ? probe.collide(velocity) : null;
            if (safeVelocity == null || !frame.onGround() && safeVelocity.y() > velocity.y()) {
                return TickAction.NORMAL;
            }
            if (!initialized) {
                return beginCycle(Cycle.INITIALIZE);
            }
            if (fallingDistance - velocity.y() > 1.9 && !frame.onGround() && hasDownwardClearance(probe)) {
                return beginFallReset(probe);
            }
            if (!frame.onGround()
                && horizontalSpeed > 0.36
                && (!input.hasDirection() || forwardSpeed < 0.0 || sidewaysSpeed > horizontalSpeed * 0.45)) {
                return beginRealignment(frame, probe);
            }
            if (GrimFly.isBurstBlocked()) {
                return TickAction.NORMAL;
            }
            return input.hasDirection()
                ? beginAcceleration(frame, input, environment, forwardSpeed, safeVelocity, probe)
                : TickAction.NORMAL;
        }

        private TickAction beginAcceleration(
            SpeedFrame frame,
            SpeedInput input,
            SpeedEnvironment environment,
            double forwardSpeed,
            Motion safeVelocity,
            MotionProbe probe
        ) {
            boolean onGround = frame.onGround();
            Motion velocity = frame.velocity();
            double requestedSpeed = input.speedPerTick()
                * (onGround ? 1.0 + adaptiveCycleTicks : (4.0 + adaptiveCycleTicks) / FOUR_TICK_SUM);
            double speedLimit = GrimFly.protocolVersion() >= 773 ? 9.0 : 3.85;
            double targetSpeed = Math.min(requestedSpeed, speedLimit);
            if (forwardSpeed > targetSpeed * (onGround ? 0.91 : FOUR_TICK_DRAG)) {
                return TickAction.NORMAL;
            }
            double loweredVelocityY = velocity.y() - 0.021;
            double nextVelocityY = (loweredVelocityY - environment.gravity()) * 0.98F;
            double precedingDrop = onGround ? 0.0 : accumulatedDrop + Math.max(0.0, -loweredVelocityY);
            double lift = Math.max(0.05, -nextVelocityY + 0.02);
            if (precedingDrop + lift > 0.54) {
                return TickAction.NORMAL;
            }
            targetVelocityX = input.directionX() * targetSpeed;
            targetVelocityZ = input.directionZ() * targetSpeed;
            Motion anchor = selectDirectionalAnchor(targetVelocityX - velocity.x(), targetVelocityZ - velocity.z(), probe);
            if (anchor == null) {
                return TickAction.NORMAL;
            }
            drag = !onGround ? 0.91 : environment.groundFrictionSupported() ? environment.groundFriction() : 0.0;
            accelerationLoss = onGround ? 0.14 : 0.04;
            accelerationLimitX = accelerationAllowance(safeVelocity.x() * anchorXSign, drag, accelerationLoss);
            accelerationLimitZ = accelerationAllowance(safeVelocity.z() * anchorZSign, drag, accelerationLoss);
            if (acceleratedVelocity(velocity) == null) {
                return TickAction.NORMAL;
            }
            packetQueue.add(new OutboundPacket(new Motion(anchor.x(), anchor.y() + lift, anchor.z()), false));
            packetQueue.add(new OutboundPacket(new Motion(
                anchor.x() - anchorXSign * 0.004,
                anchor.y() + lift,
                anchor.z() - anchorZSign * 0.004
            ), false));
            pendingDrop = precedingDrop + Math.max(0.0, -nextVelocityY);
            return beginCycle(Cycle.ACCELERATE);
        }

        private static boolean hasDownwardClearance(MotionProbe probe) {
            Motion movement = probe.collide(new Motion(0.0, -0.9, 0.0));
            return movement != null && movement.y() <= -0.9;
        }

        private TickAction beginFallReset(MotionProbe probe) {
            Motion anchor = probe.groundAnchor();
            if (anchor == null) {
                return TickAction.NORMAL;
            }
            packetQueue.add(new OutboundPacket(anchor, true));
            packetQueue.add(new OutboundPacket(new Motion(anchor.x() + 0.004, anchor.y(), anchor.z()), true));
            packetQueue.add(new OutboundPacket(null, false));
            pendingDrop = 0.0;
            return beginCycle(Cycle.RESET_FALL);
        }

        private TickAction beginRealignment(SpeedFrame frame, MotionProbe probe) {
            Motion anchor = frame.velocity().y() < 0.12 ? probe.groundAnchor() : null;
            if (anchor == null) {
                return TickAction.NORMAL;
            }
            packetQueue.add(new OutboundPacket(anchor, false));
            packetQueue.add(new OutboundPacket(null, true));
            pendingDrop = accumulatedDrop + Math.max(0.0, 0.021 - frame.velocity().y());
            return beginCycle(Cycle.REALIGN);
        }

        private Motion selectDirectionalAnchor(double differenceX, double differenceZ, MotionProbe probe) {
            int xSign = Math.abs(differenceX) < Math.abs(differenceZ) * 0.2 ? 0 : (int) Math.signum(differenceX);
            int zSign = Math.abs(differenceZ) < Math.abs(differenceX) * 0.2 ? 0 : (int) Math.signum(differenceZ);
            Motion anchor = probe.directionalAnchor(xSign, zSign);
            if (anchor == null && xSign != 0 && zSign != 0) {
                boolean useXAxis = Math.abs(differenceX) > Math.abs(differenceZ);
                anchor = probe.directionalAnchor(useXAxis ? xSign : 0, useXAxis ? 0 : zSign);
                if (anchor == null) {
                    useXAxis = !useXAxis;
                    anchor = probe.directionalAnchor(useXAxis ? xSign : 0, useXAxis ? 0 : zSign);
                }
                xSign = useXAxis ? xSign : 0;
                zSign = useXAxis ? 0 : zSign;
            }
            anchorXSign = xSign;
            anchorZSign = zSign;
            return anchor;
        }

        private static double accelerationAllowance(double velocity, double drag, double loss) {
            return Math.max(0.15, (velocity * drag - loss) * drag) * 0.93;
        }

        private TickAction beginCycle(Cycle nextCycle) {
            cycle = nextCycle;
            cycleStarted = true;
            replyWaitTicks = 0;
            cycleTicks = 1;
            currentPacket = packetQueue.poll();
            return currentPacket != null ? TickAction.PACKET : TickAction.WAIT;
        }

        @Override
        public Motion applyVelocity(Motion velocity) {
            if (cycle == Cycle.RESET_FALL) {
                return new Motion(
                    velocity.x(),
                    Math.hypot(velocity.x(), velocity.z()) > 0.001 ? 9.0E-6 : 6.0E-4,
                    velocity.z()
                );
            }
            Motion accelerated = cycle == Cycle.ACCELERATE ? acceleratedVelocity(velocity) : null;
            return accelerated != null ? accelerated : velocity;
        }

        private Motion acceleratedVelocity(Motion velocity) {
            double maximumX = Math.min(
                accelerationLimitX,
                accelerationAllowance(velocity.x() * anchorXSign, drag, accelerationLoss)
            );
            double maximumZ = Math.min(
                accelerationLimitZ,
                accelerationAllowance(velocity.z() * anchorZSign, drag, accelerationLoss)
            );
            double accelerationX = signedAcceleration(targetVelocityX - velocity.x(), anchorXSign, maximumX);
            double accelerationZ = signedAcceleration(targetVelocityZ - velocity.z(), anchorZSign, maximumZ);
            if (accelerationX == 0.0 && accelerationZ == 0.0) {
                return null;
            }
            for (double scale = 1.0; scale > 0.1; scale -= 0.25) {
                Motion candidate = new Motion(
                    velocity.x() + accelerationX * scale,
                    velocity.y(),
                    velocity.z() + accelerationZ * scale
                );
                Motion collided = collisionProbe.collide(candidate);
                if (collided != null
                    && preservesAxis(accelerationX, collided.x(), candidate.x())
                    && preservesAxis(accelerationZ, collided.z(), candidate.z())) {
                    return candidate;
                }
            }
            return null;
        }

        private static boolean preservesAxis(double acceleration, double collided, double requested) {
            return acceleration == 0.0 || Math.abs(collided - requested) < 1.0E-7;
        }

        private static double signedAcceleration(double difference, int sign, double maximum) {
            return sign * Math.clamp(difference * sign, 0.0, maximum);
        }

        @Override
        public void finishTick(double movedY) {
            ticksSinceBurst = cycle == Cycle.ACCELERATE ? 0 : ticksSinceBurst + 1;
            verticalRecovery = cycle == Cycle.RESET_FALL ? movedY * 0.98F : 0.0;
            if (cycle != null) {
                initialized = true;
                if (cycle != Cycle.INITIALIZE) {
                    accumulatedDrop = pendingDrop;
                }
                adaptiveCycleTicks += (Math.clamp(cycleTicks - 1, 2, 14) - adaptiveCycleTicks) * 0.3;
                cycle = null;
            }
            accumulatedDrop += Math.max(0.0, -movedY);
            fallingDistance = movedY > 0.0 ? 0.0 : fallingDistance - movedY;
        }

        public boolean recentBurst() {
            return ticksSinceBurst < 8;
        }

        @Override
        public void reset() {
            cycle = null;
            replyWaitTicks = 0;
            packetQueue.clear();
            currentPacket = null;
            cycleStarted = false;
            requestedJump = false;
            requestedSneak = false;
            skipCollisionProbe = true;
            accumulatedDrop = 0.54;
            fallingDistance = 1.9;
        }

        @Override
        public void hardReset() {
            reset();
            collisionProbe = null;
            initialized = false;
            adaptiveCycleTicks = 2.0;
        }

        @Override
        public OutboundPacket nextPacket() {
            return currentPacket;
        }

        @Override
        public boolean startsCycle() {
            return cycleStarted;
        }

        @Override
        public boolean jumpRequested() {
            return requestedJump;
        }

        @Override
        public boolean sneakRequested() {
            return requestedSneak;
        }

        @Override
        public double verticalCorrection() {
            return verticalRecovery;
        }

        @Override
        public boolean forceOnGround() {
            return cycle == Cycle.REALIGN;
        }

        @Override
        public boolean forceOffGround() {
            return cycle == Cycle.ACCELERATE;
        }

        @Override
        public boolean active() {
            return cycle != null;
        }

        @Override
        public boolean waitingForReply() {
            return cycle != null && packetQueue.isEmpty();
        }

        @Override
        public int waitTicks() {
            return replyWaitTicks;
        }

        private enum Cycle {
            INITIALIZE,
            ACCELERATE,
            REALIGN,
            RESET_FALL
        }
    }
}
