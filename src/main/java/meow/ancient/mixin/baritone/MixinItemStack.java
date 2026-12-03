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

import meow.ancient.client.navigation.baritone.api.utils.accessor.IItemStack;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemStack.class)
public abstract class MixinItemStack implements IItemStack {
    @Unique
    private int baritone$hash;

    @Shadow public abstract int getDamageValue();
    @Shadow public abstract Item getItem();

    @Unique
    private void baritone$recalculateHash() {
        Item item = getItem();
        baritone$hash = item == null ? -1 : item.hashCode() + getDamageValue();
    }

    @Inject(method = "setDamageValue", at = @At("TAIL"))
    private void baritone$onDamageSet(CallbackInfo ci) {
        baritone$recalculateHash();
    }

    @Override
    public int getBaritoneHash() {
        if (baritone$hash == 0) baritone$recalculateHash();
        return baritone$hash;
    }
}
