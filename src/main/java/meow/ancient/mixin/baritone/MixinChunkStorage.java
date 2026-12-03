/*
 * This file is part of Baritone.
 *
 * Baritone is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Baritone is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with Baritone.  If not, see <https://www.gnu.org/licenses/>.
 */

package meow.ancient.mixin.baritone;

import java.util.concurrent.atomic.AtomicReferenceArray;
import meow.ancient.client.navigation.baritone.utils.accessor.IChunkArray;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(ClientChunkCache.Storage.class)
public abstract class MixinChunkStorage implements IChunkArray {
    @Shadow @Final private AtomicReferenceArray<LevelChunk> chunks;
    @Shadow @Final private int chunkRadius;
    @Shadow private volatile int viewCenterX;
    @Shadow private volatile int viewCenterZ;

    @Invoker("inRange")
    protected abstract boolean ancient$inRange(int x, int z);

    @Invoker("getIndex")
    protected abstract int ancient$getIndex(int x, int z);

    @Invoker("replace")
    protected abstract void ancient$replace(int index, LevelChunk chunk);

    @Override
    public int centerX() {
        return viewCenterX;
    }

    @Override
    public int centerZ() {
        return viewCenterZ;
    }

    @Override
    public int viewDistance() {
        return chunkRadius;
    }

    @Override
    public AtomicReferenceArray<LevelChunk> getChunks() {
        return chunks;
    }

    @Override
    public void copyFrom(IChunkArray other) {
        viewCenterX = other.centerX();
        viewCenterZ = other.centerZ();
        AtomicReferenceArray<LevelChunk> source = other.getChunks();
        for (int i = 0; i < source.length(); i++) {
            LevelChunk chunk = source.get(i);
            if (chunk == null) continue;
            ChunkPos pos = chunk.getPos();
            if (!ancient$inRange(pos.x(), pos.z())) continue;
            int index = ancient$getIndex(pos.x(), pos.z());
            if (chunks.get(index) != null) {
                throw new IllegalStateException("Doing this would mutate the client's REAL loaded chunks?!");
            }
            ancient$replace(index, chunk);
        }
    }
}
