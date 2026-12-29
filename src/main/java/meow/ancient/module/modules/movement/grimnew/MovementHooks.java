package meow.ancient.module.modules.movement.grimnew;

import java.util.function.BooleanSupplier;
import meow.ancient.mixin.LocalPlayerAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Input;

public final class MovementHooks {
    public static final FlightController FLIGHT = new FlightController();
    public static final SpeedController SPEED = new SpeedController();

    public static boolean isAnyDriverProcessing() {
        return FLIGHT.isProcessingTick() || SPEED.isProcessingTick();
    }

    public static boolean isAnyTransactionActive() {
        return FLIGHT.isTransactionActive() || SPEED.isTransactionActive();
    }

    public static MovementDriver selectedDriver() {
        MovementDriver fly = FLIGHT;
        MovementDriver speed = SPEED;
        if (fly.isTransactionActive() || fly.isProcessingTick()) {
            return fly;
        }
        return !speed.isActive() && !speed.isTransactionActive() && !speed.isProcessingTick() && fly.isActive() ? fly : speed;
    }

    public static boolean shouldForceSprint() {
        return isAnyDriverProcessing() && !MovementDriver.isSprintBlocked();
    }

    public static void resetBothDrivers() {
        SPEED.resetDriver();
        FLIGHT.resetDriver();
    }

    private static boolean attackQueued;
    private static boolean useQueued;

    private MovementHooks() {
    }

    public static boolean holdCorrection(ClientboundPlayerPositionPacket packet, Runnable vanillaHandler) {
        return selectedDriver().holdCorrection(packet.id(), packet.change().position(), vanillaHandler);
    }

    public static void afterCorrection() {
        if (!FLIGHT.replayingTransaction() && !SPEED.replayingTransaction()) {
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
        FLIGHT.detach();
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
            && (FLIGHT.freezesMovement() || SPEED.freezesMovement());
    }

    public static boolean replacePositionPacket(LocalPlayer player) {
        if (player != Minecraft.getInstance().player) {
            return false;
        }
        boolean speedRefresh = SPEED.consumePositionRefresh();
        boolean flyRefresh = FLIGHT.consumePositionRefresh();
        if (suppressMove(player)) {
            LocalPlayerAccessor tracking = (LocalPlayerAccessor) player;
            tracking.ancient$lastX(player.getX());
            tracking.ancient$lastY(player.getY());
            tracking.ancient$lastZ(player.getZ());
            tracking.ancient$positionReminder(0);
        } else if (speedRefresh || flyRefresh) {
            ((LocalPlayerAccessor) player).ancient$positionReminder(20);
        }
        if (FLIGHT.replacesPositionPacket() || SPEED.replacesPositionPacket()) {
            ((LocalPlayerAccessor) player).ancient$sendSprintState();
            MovementDriver driver = FLIGHT.replacesPositionPacket() ? FLIGHT : SPEED;
            driver.sendSyntheticPosition(player);
            return true;
        }
        return false;
    }

    public static boolean canStartSprinting(LocalPlayer player, boolean vanillaResult, BooleanSupplier vanillaCheck) {
        if (player != Minecraft.getInstance().player) {
            return vanillaResult;
        }
        if (isAnyDriverProcessing() && MovementDriver.isSprintBlocked()) {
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
