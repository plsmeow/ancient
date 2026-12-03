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

import meow.ancient.client.navigation.baritone.utils.accessor.IChunkArray;
import meow.ancient.client.navigation.baritone.utils.accessor.IClientChunkProvider;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(ClientChunkCache.class)
public abstract class MixinClientChunkCache implements IClientChunkProvider {
    @Shadow @Final private ClientLevel level;
    @Shadow private volatile ClientChunkCache.Storage storage;

    @Override
    public ClientChunkCache createThreadSafeCopy() {
        IChunkArray original = extractReferenceArray();
        ClientChunkCache result = new ClientChunkCache(level, original.viewDistance() - 3);
        ((IClientChunkProvider) result).extractReferenceArray().copyFrom(original);
        return result;
    }

    @Override
    public IChunkArray extractReferenceArray() {
        return (IChunkArray) (Object) storage;
    }
}
