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

package meow.ancient.client.navigation.baritone.process

import meow.ancient.client.navigation.baritone.Baritone
import meow.ancient.client.navigation.baritone.api.pathing.goals.Goal
import meow.ancient.client.navigation.baritone.api.pathing.goals.GoalBlock
import meow.ancient.client.navigation.baritone.api.pathing.goals.GoalComposite
import meow.ancient.client.navigation.baritone.api.pathing.goals.GoalNear
import meow.ancient.client.navigation.baritone.api.pathing.goals.GoalXZ
import meow.ancient.client.navigation.baritone.api.process.IFollowProcess
import meow.ancient.client.navigation.baritone.api.process.PathingCommand
import meow.ancient.client.navigation.baritone.api.process.PathingCommandType
import meow.ancient.client.navigation.baritone.api.utils.BetterBlockPos
import meow.ancient.client.navigation.baritone.utils.BaritoneProcessHelper
import net.minecraft.core.BlockPos
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.item.ItemStack
import java.util.function.Predicate
import java.util.stream.Collectors

/**
 * Follow an entity
 *
 * @author leijurv
 */
class FollowProcess(baritone: Baritone) : BaritoneProcessHelper(baritone), IFollowProcess {

    private var filter: Predicate<Entity>? = null
    private var cache: List<Entity>? = null
    private var into: Boolean = false // walk straight into the target, regardless of settings

    override fun onTick(calcFailed: Boolean, isSafeToCancel: Boolean): PathingCommand {
        scanWorld()
        val goal = GoalComposite(
            cache!!.stream()
                .map(this::towards)
                .toArray { size -> arrayOfNulls<Goal>(size) as Array<Goal> }
        )
        return PathingCommand(goal, PathingCommandType.REVALIDATE_GOAL_AND_PATH)
    }

    private fun towards(following: Entity): Goal {
        val pos: BlockPos
        if (Baritone.settings().followOffsetDistance.value == 0.0 || into) {
            pos = following.blockPosition()
        } else {
            val g = GoalXZ.fromDirection(
                following.position(),
                Baritone.settings().followOffsetDirection.value,
                Baritone.settings().followOffsetDistance.value
            )
            pos = BetterBlockPos(g.getX().toDouble(), following.position().y, g.getZ().toDouble())
        }
        if (into) {
            return GoalBlock(pos)
        }
        return GoalNear(pos, Baritone.settings().followRadius.value)
    }

    private fun followable(entity: Entity?): Boolean {
        if (entity == null) {
            return false
        }
        if (!entity.isAlive) {
            return false
        }
        if (entity.equals(ctx.player())) {
            return false
        }
        val maxDist = Baritone.settings().followTargetMaxDistance.value
        if (maxDist != 0 && entity.distanceToSqr(ctx.player()) > maxDist * maxDist) {
            return false
        }
        // this used to also check that the entity is in ctx.entitiesStream(), which it is, because that's where
        // scanWorld got it from. for every entity, twice a tick. 2000 mobs in a farm = 8 million equals a tick
        return true
    }

    private fun scanWorld() {
        cache = ctx.entitiesStream()
            .filter(Predicate<Entity> { entity -> followable(entity) })
            .filter(this.filter!!)
            .distinct()
            .collect(Collectors.toList())
    }

    override fun isActive(): Boolean {
        if (filter == null) {
            return false
        }
        scanWorld()
        return !cache!!.isEmpty()
    }

    override fun onLostControl() {
        filter = null
        cache = null
    }

    override fun displayName0(): String {
        return "Following $cache"
    }

    override fun follow(filter: Predicate<Entity>) {
        this.filter = filter
        this.into = false
    }

    override fun pickup(filter: Predicate<ItemStack>) {
        this.filter = Predicate<Entity> { e ->
            e is ItemEntity && filter!!.test(e.getItem())
        }
        this.into = true
    }

    override fun following(): List<Entity>? {
        return cache
    }

    override fun currentFilter(): Predicate<Entity>? {
        return filter
    }
}