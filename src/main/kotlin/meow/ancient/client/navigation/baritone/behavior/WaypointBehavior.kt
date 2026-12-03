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

package meow.ancient.client.navigation.baritone.behavior

import meow.ancient.client.navigation.baritone.Baritone
import meow.ancient.client.navigation.baritone.api.cache.IWaypoint
import meow.ancient.client.navigation.baritone.api.cache.Waypoint
import meow.ancient.client.navigation.baritone.api.command.IBaritoneChatControl.Companion.FORCE_COMMAND_PREFIX
import meow.ancient.client.navigation.baritone.api.event.events.BlockInteractEvent
import meow.ancient.client.navigation.baritone.api.utils.BetterBlockPos
import meow.ancient.client.navigation.baritone.api.utils.Helper
import meow.ancient.client.navigation.baritone.utils.BlockStateInterface
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.world.level.block.BedBlock
import net.minecraft.world.level.block.state.properties.BedPart

open class WaypointBehavior(baritone: Baritone) : Behavior(baritone) {
    override fun onBlockInteract(event: BlockInteractEvent) {
        if (!Baritone.settings().doBedWaypoints.value) {
            return
        }
        if (event.getType() == BlockInteractEvent.Type.USE) {
            var pos = BetterBlockPos.from(event.getPos())!!
            val state = BlockStateInterface.get(ctx, pos)
            if (state.getBlock() is BedBlock) {
                if (state.getValue(BedBlock.PART) == BedPart.FOOT) {
                    pos = pos.relative(state.getValue(BedBlock.FACING))
                }
                val waypoints = baritone.getWorldProvider().getCurrentWorld()!!.getWaypoints().getByTag(IWaypoint.Tag.BED)
                val exists = waypoints.stream().map(IWaypoint::getLocation).filter(pos::equals).findFirst().isPresent
                if (!exists) {
                    baritone.getWorldProvider().getCurrentWorld()!!.getWaypoints().addWaypoint(Waypoint("bed", IWaypoint.Tag.BED, pos))
                }
            }
        }
    }

    override fun onPlayerDeath() {
        if (!Baritone.settings().doDeathWaypoints.value) {
            return
        }
        val deathWaypoint = Waypoint("death", IWaypoint.Tag.DEATH, ctx.playerFeet())
        baritone.getWorldProvider().getCurrentWorld()!!.getWaypoints().addWaypoint(deathWaypoint)
        val component = Component.literal("Death position saved.")
        component.setStyle(component.getStyle()
            .withColor(ChatFormatting.WHITE)
            .withHoverEvent(HoverEvent.ShowText(Component.literal("Click to goto death")))
            .withClickEvent(ClickEvent.RunCommand(String.format(
                "%s%s goto %s @ %d",
                FORCE_COMMAND_PREFIX,
                "wp",
                deathWaypoint.getTag().getName(),
                deathWaypoint.getCreationTimestamp()
            ))))
        Helper.HELPER.logDirect(component)
    }
}
