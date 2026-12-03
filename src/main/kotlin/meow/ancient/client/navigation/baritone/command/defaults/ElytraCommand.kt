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
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with Baritone. If not, see <https://www.gnu.org/licenses/>.
 */

package meow.ancient.client.navigation.baritone.command.defaults

import meow.ancient.client.navigation.baritone.api.IBaritone
import meow.ancient.client.navigation.baritone.api.command.Command
import meow.ancient.client.navigation.baritone.api.command.argument.IArgConsumer
import meow.ancient.client.navigation.baritone.api.command.exception.CommandException
import meow.ancient.client.navigation.baritone.api.command.exception.CommandErrorMessageException
import meow.ancient.client.navigation.baritone.api.command.helpers.TabCompleteHelper
import meow.ancient.client.navigation.baritone.api.command.datatypes.IDatatypeFor
import meow.ancient.client.navigation.baritone.api.command.datatypes.EntityClassById
import meow.ancient.client.navigation.baritone.api.command.datatypes.NearbyPlayer
import meow.ancient.client.navigation.baritone.api.command.exception.CommandInvalidStateException
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.player.Player
import java.util.Locale
import java.util.function.Predicate
import java.util.stream.Stream

open class ElytraCommand(baritone: IBaritone) : Command(baritone, "elytra") {
    @Throws(CommandException::class)
    override fun execute(label: String, args: IArgConsumer) {
        val custom = baritone.getCustomGoalProcess(); val elytra = baritone.getElytraProcess()
        if (args.hasExactlyOne() && args.peekString() == "supported") { logDirect(if (elytra.isLoaded()) "yes" else unsupportedSystemMessage()); return }
        if (!elytra.isLoaded()) throw CommandInvalidStateException(unsupportedSystemMessage())
        if (!args.hasAny()) {
            if (meow.ancient.client.navigation.baritone.Baritone.settings().elytraTermsAccepted.value) { if (detectOn2b2t()) warn2b2t() } else gatekeep()
            val goal = custom.mostRecentGoal() ?: throw CommandInvalidStateException("No goal has been set")
            try { elytra.pathTo(goal) } catch (ex: IllegalArgumentException) { throw CommandInvalidStateException(ex.message) }
            return
        }
        when (val action = args.getString()) {
            "reset" -> { try { elytra.resetState() } catch (ex: IllegalArgumentException) { throw CommandInvalidStateException(ex.message) }; logDirect("Reset state but still flying to same goal") }
            "repack" -> { elytra.repackChunks(); logDirect("Queued all loaded chunks for repacking") }
            else -> throw CommandInvalidStateException("Invalid action")
        }
    }
    private fun detectOn2b2t() = ctx.minecraft().currentServer?.ip?.lowercase()?.contains("2b2t.org") == true
    private fun warn2b2t() {
        if (ctx.world().dimension() !== net.minecraft.world.level.Level.NETHER) return
        val settings = meow.ancient.client.navigation.baritone.Baritone.settings()
        if (settings.elytraPredictTerrain.value && settings.elytraNetherSeed.value != NEW_SEED && settings.elytraNetherSeed.value != OLD_SEED) {
            logDirect(net.minecraft.network.chat.Component.literal("It looks like you're on 2b2t, but elytraNetherSeed is incorrect.")); logDirect(suggest2b2tSeeds())
        }
    }
    private fun suggest2b2tSeeds(): net.minecraft.network.chat.Component {
        val settings = meow.ancient.client.navigation.baritone.Baritone.settings()
        val result = net.minecraft.network.chat.Component.literal("")
        result.append("Within a few hundred blocks of spawn/axis/highways/etc, the terrain is too fragmented to be predictable. Ancient Elytra will still work, just with backtracking. ")
        result.append("However, once you get more than a few thousand blocks out, you should try ")
        fun seedLink(text: String, seed: Long) = net.minecraft.network.chat.Component.literal(text).also { it.style = it.style.withUnderlined(true).withBold(true).withHoverEvent(net.minecraft.network.chat.HoverEvent.ShowText(net.minecraft.network.chat.Component.literal(settings.prefix.value + "set elytraNetherSeed " + seed))).withClickEvent(net.minecraft.network.chat.ClickEvent.RunCommand(meow.ancient.client.navigation.baritone.api.command.IBaritoneChatControl.FORCE_COMMAND_PREFIX + "set elytraNetherSeed " + seed)) }
        result.append(seedLink("the older seed (click here)", OLD_SEED)); result.append(". Once you're further out into newer terrain generation (this includes everything up through 1.12), you should try "); result.append(seedLink("the newer seed (click here)", NEW_SEED)); result.append(". Once you get into 1.19 terrain, the terrain becomes unpredictable again, due to custom non-vanilla generation, and you should set " + settings.prefix.value + "elytraPredictTerrain to false. ")
        return result
    }
    private fun gatekeep() {
        val s = meow.ancient.client.navigation.baritone.Baritone.settings(); val result = net.minecraft.network.chat.Component.literal("")
        result.append("To disable this message, enable the setting elytraTermsAccepted\n")
        result.append("Ancient Elytra is an experimental feature. It uses loaded chunks and the current dimension cache in any dimension; terrain prediction is available only in the Nether. Ancient ElytraFly and ElytraBooster are integrated into flight control and collision prediction. Other movement modifications are not modeled. ")
        val jump = net.minecraft.network.chat.Component.literal("If you want Ancient to attempt to take off from the ground for you, you can enable the elytraAutoJump setting (not advisable on laggy servers!). "); jump.style = jump.style.withHoverEvent(net.minecraft.network.chat.HoverEvent.ShowText(net.minecraft.network.chat.Component.literal(s.prefix.value + "set elytraAutoJump true"))); result.append(jump)
        val slow = net.minecraft.network.chat.Component.literal("If you want Ancient to go slower, enable the elytraConserveFireworks setting and/or decrease the elytraFireworkSpeed setting. "); slow.style = slow.style.withHoverEvent(net.minecraft.network.chat.HoverEvent.ShowText(net.minecraft.network.chat.Component.literal(s.prefix.value + "set elytraConserveFireworks true\n" + s.prefix.value + "set elytraFireworkSpeed 0.6\n(the 0.6 number is just an example, tweak to your liking)"))); result.append(slow)
        if (ctx.world().dimension() !== net.minecraft.world.level.Level.NETHER) {
            logDirect(result)
            return
        }
        result.append(net.minecraft.network.chat.Component.literal("Ancient Elytra for use in the ").append(net.minecraft.network.chat.Component.literal("Nether").withStyle(net.minecraft.ChatFormatting.RED, net.minecraft.ChatFormatting.UNDERLINE, net.minecraft.ChatFormatting.BOLD)).append(", ").append(net.minecraft.network.chat.Component.literal("wants to know the seed").withStyle(net.minecraft.ChatFormatting.RED, net.minecraft.ChatFormatting.UNDERLINE, net.minecraft.ChatFormatting.BOLD)).append(" of the world you are in. If it doesn't have the correct seed, it will frequently backtrack. It uses the seed to generate terrain far beyond what you can see, since terrain obstacles in the Nether can be much larger than your render distance. \n"))
        if (detectOn2b2t()) {
            val msg = net.minecraft.network.chat.Component.literal("It looks like you're on 2b2t. Terrain prediction can be used but new nether terrain can not be predicted on 2b2t. ").append(suggest2b2tSeeds())
            if (!s.elytraPredictTerrain.value) msg.append(s.prefix.value + "elytraPredictTerrain is currently disabled. ") else if (s.elytraNetherSeed.value == NEW_SEED) msg.append("You are using the newer seed. ") else if (s.elytraNetherSeed.value == OLD_SEED) msg.append("You are using the older seed. ") else { msg.append("Defaulting to the newer seed. "); s.elytraNetherSeed.value = NEW_SEED }
            result.append(msg)
        } else if (s.elytraNetherSeed.value == NEW_SEED) {
            result.append(net.minecraft.network.chat.Component.literal("Ancient doesn't know the seed of your world. Set it with: " + s.prefix.value + "set elytraNetherSeed seedgoeshere\nFor the time being, elytraPredictTerrain is defaulting to false since the seed is unknown.")); s.elytraPredictTerrain.value = false
        } else if (s.elytraPredictTerrain.value) result.append("Ancient Elytra is predicting terrain assuming that " + s.elytraNetherSeed.value + " is the correct seed. Change that with " + s.prefix.value + "set elytraNetherSeed seedgoeshere, or disable it with " + s.prefix.value + "set elytraPredictTerrain false")
        else result.append("Ancient Elytra is not predicting terrain. If you don't know the seed, this is the correct thing to do. If you do know the seed, input it with " + s.prefix.value + "set elytraNetherSeed seedgoeshere, and then enable it with " + s.prefix.value + "set elytraPredictTerrain true")
        logDirect(result)
    }
    @Throws(CommandException::class)
    override fun tabComplete(label: String, args: IArgConsumer): Stream<String> { val helper = TabCompleteHelper(); if (args.hasExactlyOne()) helper.append("reset", "repack", "supported"); return helper.filterPrefix(args.getString()).stream() }
    override fun getShortDesc() = "elytra time"
    override fun getLongDesc(): List<String> = listOf("The elytra command tells Baritone to fly to the current goal using loaded chunks and the current dimension cache.", "", "Usage:", "> elytra - fly to the current goal", "> elytra reset - Resets the state of the process, but will try to keep flying to the same goal.", "> elytra repack - Queues loaded chunks for repacking.", "> elytra supported - Reports whether the Elytra pathfinder is available.")
    companion object { private const val OLD_SEED = -4100785268875389365L; private const val NEW_SEED = 146008555100680L; private fun unsupportedSystemMessage() = "The Elytra pathfinder is unavailable." }
}
