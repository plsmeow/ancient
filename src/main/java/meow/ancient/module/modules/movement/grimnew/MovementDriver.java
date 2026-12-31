package meow.ancient.module.modules.movement.grimnew;

import static meow.ancient.client.extensions.MinecraftExtensionsKt.getProtocolVersion;
import static meow.ancient.client.util.movement.MoveUtil.standingBox;

import java.util.ArrayDeque;
import java.util.List;
import meow.ancient.client.util.movement.AnchorFinder;
import meow.ancient.mixin.LocalPlayerAccessor;
import meow.ancient.module.modules.combat.HitAuraModule;
import meow.ancient.module.modules.combat.TriggerBotModule;
import meow.ancient.module.modules.movement.InventoryMoveModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public abstract class MovementDriver {
    public record OutboundPacket(Vec3 position, boolean onGround) {
    }

    public enum TickAction {
        NORMAL, WAIT, PACKET, APPLY
    }

    protected final class MotionProbe {
        private final LocalPlayer player;
        private final double offsetX;
        private final double offsetZ;
        private final boolean checkStep;

        MotionProbe(LocalPlayer player, double directionX, double directionZ, boolean checkStep) {
            this.player = player;
            this.offsetX = directionX * 0.13;
            this.offsetZ = directionZ * 0.13;
            this.checkStep = checkStep;
        }

        Vec3 directionalAnchor(int xSign, int zSign) {
            return anchors.directionalAnchor(xSign, zSign);
        }

        Vec3 groundAnchor(double verticalClearance) {
            return anchors.groundAnchor(verticalClearance);
        }

        Vec3 collide(Vec3 velocity) {
            AABB box = standingBox(player);
            Vec3 delta = velocity.add(offsetX, 0.0, offsetZ);
            Vec3 center = box.getCenter();
            if (!anchors.isTargetLoaded(center.x + delta.x, center.z + delta.z)) {
                return null;
            }
            Vec3 collided = collide(box, delta);
            boolean blockedX = Math.abs(collided.x - delta.x) > 1.0E-7;
            boolean blockedZ = Math.abs(collided.z - delta.z) > 1.0E-7;
            if (checkStep && (blockedX || blockedZ)) {
                Vec3 stepped = collide(box.move(0.0, player.maxUpStep(), 0.0), new Vec3(delta.x, 0.0, delta.z));
                if (stepped.horizontalDistanceSqr() > collided.horizontalDistanceSqr() + 1.0E-7) {
                    return null;
                }
            }
            return new Vec3(blockedX ? 0.0 : velocity.x, collided.y, blockedZ ? 0.0 : velocity.z);
        }

        private Vec3 collide(AABB box, Vec3 delta) {
            return Entity.collideBoundingBox(player, delta, box, player.level(), List.of());
        }
    }

    protected abstract static class MovementState {
        private double fastBoost;

        protected final double cappedSpeed(double requestedSpeed) {
            double speed = requestedSpeed * (1.0 + fastBoost);
            return Math.min(speed, getProtocolVersion() >= 773 ? 9.0 : 3.85);
        }

        protected static double accelerationAllowance(double velocity, double drag) {
            return Math.max(0.15, (velocity * drag - 0.03) * drag) * 0.97;
        }

        abstract OutboundPacket nextPacket();
        abstract boolean startsCycle();
        boolean jumpRequested() { return false; }
        abstract boolean sneakRequested();
        abstract boolean forceOnGround();
        boolean forceOffGround() { return false; }
        abstract boolean active();
        abstract boolean waitingForReply();
        abstract int waitTicks();
        boolean retryAfterTimeout() { return false; }
        abstract Vec3 applyVelocity(Vec3 velocity);
        abstract void finishTick(double movedY);
        double verticalCorrection() { return 0.0; }
        abstract void reset();
        abstract void hardReset();
    }

    private final MovementState state;
    protected final AnchorFinder anchors;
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

    protected MovementDriver(MovementState state, double environmentMargin) {
        this.state = state;
        this.anchors = new AnchorFinder(environmentMargin);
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
        anchors.detach();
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
                if (currentPlayer.isSprinting() && isSprintBlocked()) {
                    currentPlayer.setSprinting(false);
                }
                if (state.waitTicks() > 40) {
                    replayHeldPackets(currentPlayer);
                    state.hardReset();
                    processingTick = false;
                    action = TickAction.NORMAL;
                    if (!state.retryAfterTimeout()) {
                        enabled = false;
                    }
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
            && !player.hasEffect(MobEffects.LEVITATION)
            && !player.hasEffect(MobEffects.SLOW_FALLING);
    }

    private void replayHeldPackets(LocalPlayer player) {
        float currentYaw = player.getYRot();
        float currentPitch = player.getXRot();
        player.setYRot(((LocalPlayerAccessor) player).ancient$lastYaw());
        player.setXRot(((LocalPlayerAccessor) player).ancient$lastPitch());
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

    public final void beforeTravel(LocalPlayer player) {
        if (!processingTick) {
            return;
        }
        if (state.startsCycle()) {
            player.connection.send(new ServerboundPlayerCommandPacket(player, ServerboundPlayerCommandPacket.Action.START_FALL_FLYING));
        }
        if (action == TickAction.APPLY) {
            player.setDeltaMovement(state.applyVelocity(player.getDeltaMovement()));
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
            Vec3 position = packet.position();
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

    public final void setFastBoost(double boost) {
        state.fastBoost = boost;
    }

    public static boolean isSprintBlocked() {
        Minecraft client = Minecraft.getInstance();
        LocalPlayer player = client.player;
        return player != null && (HitAuraModule.INSTANCE.shouldPreventSprint() || TriggerBotModule.INSTANCE.shouldPreventSprint()
            || InventoryMoveModule.INSTANCE.shouldPreventSprint()
            || client.options != null && client.options.keyAttack.isDown() && !player.onGround() && player.getDeltaMovement().y < 0.12);
    }
}
