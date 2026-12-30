package meow.ancient.module.modules.movement.grimnew;

import java.util.Arrays;
import java.util.function.Predicate;
import meow.ancient.module.modules.movement.grimnew.MovementDriver.Motion;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap.Types;
import net.minecraft.world.phys.AABB;

final class AnchorFinder {
    private LocalPlayer player;
    private final BlockPos[] directionalAnchors = new BlockPos[9];
    private final int[] directionalSearchTicks = new int[9];
    private BlockPos lastDirectionalAnchor;
    private final BlockPos[] blacklistedAnchors = new BlockPos[8];
    private final int[] blacklistExpiryTicks = new int[8];
    private int nextBlacklistSlot;
    private BlockPos cachedGroundAnchor;
    private int groundSearchTick;

    void detach() {
        player = null;
    }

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

    public Motion groundAnchor(double verticalClearance) {
        if ((cachedGroundAnchor == null || !isWithinAnchorRange(cachedGroundAnchor)
                || !isGroundAnchor(cachedGroundAnchor, verticalClearance)) && player.tickCount - groundSearchTick >= 20) {
            cachedGroundAnchor = findNearbyAnchor(block -> isGroundAnchor(block, verticalClearance));
            groundSearchTick = player.tickCount;
        }
        return cachedGroundAnchor != null && isWithinAnchorRange(cachedGroundAnchor)
                && isGroundAnchor(cachedGroundAnchor, verticalClearance) ? centerAbove(cachedGroundAnchor) : null;
    }

    private boolean isGroundAnchor(BlockPos block, double verticalClearance) {
        AABB box = boxAt(centerAbove(block));
        if (verticalClearance > 0.0) {
            box = box.expandTowards(0.0, verticalClearance, 0.0);
        }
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
        BlockPos center = player.blockPosition();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int radius = 0; radius <= 40; radius++) {
            int count = Math.max(1, radius * 8);
            for (int i = 0; i < count; i++) {
                setRingPosition(cursor, center, radius, i);
                LevelChunk chunk = loadedChunk(cursor.getX(), cursor.getZ());
                if (chunk == null) continue;
                cursor.setY(chunk.getHeight(Types.MOTION_BLOCKING, cursor.getX(), cursor.getZ()));
                if (predicate.test(cursor)) return cursor.immutable();
            }
        }
        for (int radius = 0; radius <= 10; radius++) {
            int count = Math.max(1, radius * 8);
            for (int i = 0; i < count; i++) {
                setRingPosition(cursor, center, radius, i);
                for (int dy = 5; dy >= -10; dy--) {
                    cursor.setY(center.getY() + dy);
                    if (predicate.test(cursor)) return cursor.immutable();
                }
            }
        }
        return null;
    }

    private static void setRingPosition(BlockPos.MutableBlockPos cursor, BlockPos center, int radius, int index) {
        int offset = index / 4 - radius;
        switch (index % 4) {
            case 0 -> cursor.setWithOffset(center, offset, 0, -radius);
            case 1 -> cursor.setWithOffset(center, radius, 0, offset);
            case 2 -> cursor.setWithOffset(center, -offset, 0, radius);
            case 3 -> cursor.setWithOffset(center, -radius, 0, -offset);
        }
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
