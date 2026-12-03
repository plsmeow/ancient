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

package meow.ancient.client.navigation.baritone.api

import meow.ancient.client.navigation.baritone.api.cache.IWorldScanner
import meow.ancient.client.navigation.baritone.api.command.ICommandSystem
import meow.ancient.client.navigation.baritone.api.schematic.ISchematicSystem
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientPacketListener
import net.minecraft.client.player.LocalPlayer
import java.util.Objects

interface IBaritoneProvider {
    fun getPrimaryBaritone(): IBaritone
    fun getAllBaritones(): List<IBaritone>
    fun getBaritoneForPlayer(player: LocalPlayer?): IBaritone? {
        for (baritone in getAllBaritones()) {
            if (Objects.equals(player, baritone.getPlayerContext().player())) return baritone
        }
        return null
    }
    fun getBaritoneForMinecraft(minecraft: Minecraft?): IBaritone? {
        for (baritone in getAllBaritones()) {
            if (Objects.equals(minecraft, baritone.getPlayerContext().minecraft())) return baritone
        }
        return null
    }
    fun getBaritoneForConnection(connection: ClientPacketListener?): IBaritone? {
        for (baritone in getAllBaritones()) {
            val player = baritone.getPlayerContext().player()
            if (player != null && player.connection === connection) return baritone
        }
        return null
    }
    fun createBaritone(minecraft: Minecraft): IBaritone
    fun destroyBaritone(baritone: IBaritone): Boolean
    fun getWorldScanner(): IWorldScanner
    fun getCommandSystem(): ICommandSystem
    fun getSchematicSystem(): ISchematicSystem
}
