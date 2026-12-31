package meow.ancient.client.util.movement;

import static meow.ancient.client.util.movement.AnchorFinder.boxAt;
import static meow.ancient.client.util.movement.MoveUtil.standingBox;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class AscentAnchors {
    private static final List<ChunkPos> SEARCH_ORDER = searchOrder();
    private static final Predicate<BlockState> BED = state -> state.getBlock() instanceof BedBlock;
    private static final Predicate<BlockState> CLIMBABLE = state -> state.is(BlockTags.CLIMBABLE) && !state.is(Blocks.SCAFFOLDING);
    private static final Predicate<BlockState> NONE = state -> false;
    private BlockPos bed;
    private BlockPos climbable;
    private BlockPos nextBed;
    private BlockPos nextClimbable;
    private int cursor;
    private int nextSearch;

    private static List<ChunkPos> searchOrder() {
        List<ChunkPos> offsets = new ArrayList<>();
        for (int x = -8; x <= 8; x++) {
            for (int z = -8; z <= 8; z++) offsets.add(new ChunkPos(x, z));
        }
        offsets.sort(Comparator.comparingInt(pos -> pos.x() * pos.x() + pos.z() * pos.z()));
        return offsets;
    }

    public void reset() {
        bed = climbable = nextBed = nextClimbable = null;
        cursor = nextSearch = 0;
    }

    public void scan(LocalPlayer player) {
        if (player.tickCount < nextSearch) return;
        ChunkPos origin = player.chunkPosition();
        for (int i = 0; i < 6 && cursor < SEARCH_ORDER.size(); i++) {
            ChunkPos offset = SEARCH_ORDER.get(cursor++);
            LevelChunk chunk = player.level().getChunkSource().getChunkNow(origin.x() + offset.x(), origin.z() + offset.z());
            if (chunk == null) continue;
            if (nextBed == null) nextBed = nearest(player, chunk, BED, 0.5625);
            if (nextClimbable == null) nextClimbable = nearest(player, chunk, CLIMBABLE, 0.0);
        }
        if (bed == null) bed = nextBed;
        if (climbable == null) climbable = nextClimbable;
        if (cursor == SEARCH_ORDER.size() || nextBed != null && nextClimbable != null) {
            bed = nextBed;
            climbable = nextClimbable;
            nextBed = nextClimbable = null;
            cursor = 0;
            nextSearch = player.tickCount + 20;
        }
    }

    private static BlockPos nearest(LocalPlayer player, LevelChunk chunk, Predicate<BlockState> matches, double height) {
        BlockPos nearest = null;
        double best = Double.POSITIVE_INFINITY;
        var sections = chunk.getSections();
        for (int i = 0; i < sections.length; i++) {
            var section = sections[i];
            if (section.hasOnlyAir() || !section.maybeHas(matches)) continue;
            int baseY = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(i));
            for (int index = 0; index < 4096; index++) {
                int x = index & 15;
                int y = index >> 8;
                int z = index >> 4 & 15;
                if (!matches.test(section.getBlockState(x, y, z))) continue;
                BlockPos pos = new BlockPos(chunk.getPos().getMinBlockX() + x, baseY + y, chunk.getPos().getMinBlockZ() + z);
                double distance = pos.distToCenterSqr(player.position());
                if (distance >= best) continue;
                AABB box = boxAt(Vec3.atBottomCenterOf(pos).add(0.0, height, 0.0));
                if (player.level().noBlockCollision(null, box) && clear(player.level(), box, matches)) {
                    best = distance;
                    nearest = pos;
                }
            }
        }
        return nearest;
    }

    private static boolean clear(Level level, AABB box, Predicate<BlockState> allowed) {
        return level.getBlockStates(box.inflate(1.0)).allMatch(state -> state.isAir()
            || state.getFluidState().isEmpty() && AnchorFinder.isOrdinaryBlock(state) || allowed.test(state));
    }

    public boolean canAscend(LocalPlayer player, Vec3 velocity) {
        AABB path = standingBox(player).expandTowards(velocity.x, 0.0, velocity.z).inflate(0.05, player.maxUpStep(), 0.05);
        return player.level().noBlockCollision(null, path) && clear(player.level(), path, NONE);
    }

    public Vec3 bounceOrigin(LocalPlayer player) {
        Level level = player.level();
        Vec3 feet = player.position();
        AABB below = boxAt(feet).expandTowards(0.0, -1.5, 0.0);
        if (level.noBlockCollision(null, below) && clear(level, below, NONE)) return feet;
        int surface = Integer.MIN_VALUE;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                int x = player.getBlockX() + dx;
                int z = player.getBlockZ() + dz;
                LevelChunk chunk = level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(x), SectionPos.blockToSectionCoord(z));
                if (chunk == null) return null;
                surface = Math.max(surface, chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z));
            }
        }
        return new Vec3(feet.x, Math.max(feet.y, surface + 1.0) + 2.5, feet.z);
    }

    public Vec3 bed(Level level, Vec3 velocity, int ticks) {
        if (bed == null || !BED.test(level.getBlockState(bed))) return null;
        Vec3 center = Vec3.atBottomCenterOf(bed).add(0.0, 0.5625, 0.0);
        if (!clear(level, boxAt(center), BED)) return null;
        double drag = Math.pow(0.91, ticks + 1);
        double dx = velocity.x * drag;
        double dz = velocity.z * drag;
        if (level.noBlockCollision(null, boxAt(center).expandTowards(dx, 0.0, dz))) return center;
        Vec3 edge = center.add(-Math.signum(dx) * 0.6, 0.0, -Math.signum(dz) * 0.6);
        return level.noBlockCollision(null, boxAt(edge).expandTowards(dx, 0.0, dz)) ? edge : null;
    }

    public boolean hasSupport() {
        return bed != null || climbable != null;
    }

    public Vec3 climbable(Level level) {
        return climbable != null && CLIMBABLE.test(level.getBlockState(climbable)) ? Vec3.atBottomCenterOf(climbable) : null;
    }
}
