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

package meow.ancient.client.navigation.baritone

import meow.ancient.client.navigation.baritone.api.IBaritone
import meow.ancient.client.navigation.baritone.api.IBaritoneProvider
import meow.ancient.client.navigation.baritone.api.cache.IWorldScanner
import meow.ancient.client.navigation.baritone.api.command.ICommandSystem
import meow.ancient.client.navigation.baritone.api.schematic.ISchematicSystem
import meow.ancient.client.navigation.baritone.cache.FasterWorldScanner
import meow.ancient.client.navigation.baritone.command.CommandSystem
import meow.ancient.client.navigation.baritone.command.ExampleBaritoneControl
import meow.ancient.client.navigation.baritone.utils.schematic.SchematicSystem
import net.minecraft.client.Minecraft
import java.util.Collections
import java.util.concurrent.CopyOnWriteArrayList
import java.util.function.Function

class BaritoneProvider : IBaritoneProvider {
    private val all = CopyOnWriteArrayList<IBaritone>()
    private val allView: List<IBaritone> = Collections.unmodifiableList(all)
    init {
        val primary = createBaritone(Minecraft.getInstance()) as Baritone
        primary.registerBehavior(Function { ExampleBaritoneControl(it) })
    }
    override fun getPrimaryBaritone(): IBaritone = all[0]
    override fun getAllBaritones(): List<IBaritone> = allView
    @Synchronized override fun createBaritone(minecraft: Minecraft): IBaritone {
        var baritone = getBaritoneForMinecraft(minecraft)
        if (baritone == null) {
            baritone = Baritone(minecraft)
            all.add(baritone)
        }
        return baritone
    }
    @Synchronized override fun destroyBaritone(baritone: IBaritone): Boolean =
        baritone !== getPrimaryBaritone() && all.remove(baritone)
    override fun getWorldScanner(): IWorldScanner = FasterWorldScanner.INSTANCE
    override fun getCommandSystem(): ICommandSystem = CommandSystem.INSTANCE
    override fun getSchematicSystem(): ISchematicSystem = SchematicSystem.INSTANCE
}
