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

import meow.ancient.client.config.ClientStorage
import meow.ancient.client.navigation.baritone.api.BaritoneAPI
import meow.ancient.client.navigation.baritone.api.IBaritone
import meow.ancient.client.navigation.baritone.api.Settings
import meow.ancient.client.navigation.baritone.api.behavior.IBehavior
import meow.ancient.client.navigation.baritone.api.event.listener.IEventBus
import meow.ancient.client.navigation.baritone.api.process.IBaritoneProcess
import meow.ancient.client.navigation.baritone.api.process.IElytraProcess
import meow.ancient.client.navigation.baritone.api.utils.IPlayerContext
import meow.ancient.client.navigation.baritone.behavior.*
import meow.ancient.client.navigation.baritone.cache.WorldProvider
import meow.ancient.client.navigation.baritone.command.manager.CommandManager
import meow.ancient.client.navigation.baritone.event.GameEventHandler
import meow.ancient.client.navigation.baritone.process.*
import meow.ancient.client.navigation.baritone.selection.SelectionManager
import meow.ancient.client.navigation.baritone.utils.BlockStateInterface
import meow.ancient.client.navigation.baritone.utils.GuiClick
import meow.ancient.client.navigation.baritone.utils.InputOverrideHandler
import meow.ancient.client.navigation.baritone.utils.PathingControlManager
import meow.ancient.client.navigation.baritone.utils.player.BaritonePlayerContext
import net.minecraft.client.Minecraft
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.Executor
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.function.Function

open class Baritone internal constructor(private val mc: Minecraft) : IBaritone {
    private val gameEventHandler = GameEventHandler(this)
    private val directory: Path = File(ClientStorage.root, "baritone").toPath()
    private val playerContext: IPlayerContext
    private val lookBehavior: LookBehavior
    private val pathingBehavior: PathingBehavior
    private val inventoryBehavior: InventoryBehavior
    private val inputOverrideHandler: InputOverrideHandler
    private val pathingControlManager: PathingControlManager
    private val followProcess: FollowProcess
    private val mineProcess: MineProcess
    private val getToBlockProcess: GetToBlockProcess
    private val customGoalProcess: CustomGoalProcess
    private val builderProcess: BuilderProcess
    private val exploreProcess: ExploreProcess
    private val farmProcess: FarmProcess
    private val inventoryPauserProcess: InventoryPauserProcess
    private val elytraProcess: IElytraProcess
    private val flyProcess: FlyProcess
    private val worldProvider: WorldProvider
    private val selectionManager: SelectionManager
    private val commandManager: CommandManager
    @JvmField var bsi: BlockStateInterface? = null

    init {
        if (!Files.exists(directory)) {
            try {
                Files.createDirectories(directory)
            } catch (ignored: IOException) {
            }
        }
        playerContext = BaritonePlayerContext(this, mc)
        lookBehavior = registerBehavior(Function { LookBehavior(it) })
        pathingBehavior = registerBehavior(Function { PathingBehavior(it) })
        inventoryBehavior = registerBehavior(Function { InventoryBehavior(it) })
        inputOverrideHandler = registerBehavior(Function { InputOverrideHandler(it) })
        registerBehavior(Function { WaypointBehavior(it) })
        pathingControlManager = PathingControlManager(this)
        followProcess = registerProcess(Function { FollowProcess(it) })
        mineProcess = registerProcess(Function { MineProcess(it) })
        customGoalProcess = registerProcess(Function { CustomGoalProcess(it) })
        getToBlockProcess = registerProcess(Function { GetToBlockProcess(it) })
        builderProcess = registerProcess(Function { BuilderProcess(it) })
        exploreProcess = registerProcess(Function { ExploreProcess(it) })
        farmProcess = registerProcess(Function { FarmProcess(it) })
        inventoryPauserProcess = registerProcess(Function { InventoryPauserProcess(it) })
        elytraProcess = registerProcess(Function { ElytraProcess.create(it) })
        registerProcess(Function { BackfillProcess(it) })
        flyProcess = registerProcess(Function { FlyProcess(it) })
        worldProvider = WorldProvider(this)
        selectionManager = SelectionManager(this)
        commandManager = CommandManager(this)
    }

    open fun registerBehavior(behavior: IBehavior) {
        gameEventHandler.registerEventListener(behavior)
    }
    open fun <T : IBehavior> registerBehavior(constructor: Function<Baritone, T>): T {
        val behavior = constructor.apply(this)
        registerBehavior(behavior)
        return behavior
    }
    open fun <T : IBaritoneProcess> registerProcess(constructor: Function<Baritone, T>): T {
        val behavior = constructor.apply(this)
        pathingControlManager.registerProcess(behavior)
        return behavior
    }
    override fun getPathingControlManager(): PathingControlManager = pathingControlManager
    override fun getInputOverrideHandler(): InputOverrideHandler = inputOverrideHandler
    override fun getCustomGoalProcess(): CustomGoalProcess = customGoalProcess
    override fun getGetToBlockProcess(): GetToBlockProcess = getToBlockProcess
    override fun getPlayerContext(): IPlayerContext = playerContext
    override fun getFollowProcess(): FollowProcess = followProcess
    override fun getBuilderProcess(): BuilderProcess = builderProcess
    open fun getInventoryBehavior(): InventoryBehavior = inventoryBehavior
    override fun getLookBehavior(): LookBehavior = lookBehavior
    override fun getExploreProcess(): ExploreProcess = exploreProcess
    override fun getMineProcess(): MineProcess = mineProcess
    override fun getFarmProcess(): FarmProcess = farmProcess
    open fun getInventoryPauserProcess(): InventoryPauserProcess = inventoryPauserProcess
    override fun getPathingBehavior(): PathingBehavior = pathingBehavior
    override fun getSelectionManager(): SelectionManager = selectionManager
    override fun getWorldProvider(): WorldProvider = worldProvider
    override fun getGameEventHandler(): IEventBus = gameEventHandler
    override fun getCommandManager(): CommandManager = commandManager
    override fun getElytraProcess(): IElytraProcess = elytraProcess
    internal fun getFlyProcess(): FlyProcess = flyProcess
    internal fun resetSession() {
        pathingBehavior.forceCancel()
        pathingBehavior.secretInternalSetGoal(null)
        pathingControlManager.cancelEverything()
        pathingControlManager.integrationPaused = false
        inputOverrideHandler.resetSession()
        lookBehavior.resetSession()
        bsi = null
    }
    override fun openClick() {
        Thread {
            try {
                Thread.sleep(100)
                mc.execute { mc.gui.setScreen(GuiClick()) }
            } catch (ignored: Exception) {
            }
        }.start()
    }
    open fun getDirectory(): Path = directory

    companion object {
        private val threadPool = ThreadPoolExecutor(4, Int.MAX_VALUE, 60L, TimeUnit.SECONDS,
            SynchronousQueue(), object : ThreadFactory {
                private val counter = AtomicInteger()
                override fun newThread(runnable: Runnable): Thread =
                    Thread(runnable, "Baritone-" + counter.incrementAndGet()).apply { isDaemon = true }
            })
        @JvmStatic fun settings(): Settings = BaritoneAPI.getSettings()
        @JvmStatic fun getExecutor(): Executor = threadPool
        internal fun shutdownExecutor() {
            threadPool.shutdownNow()
            try {
                threadPool.awaitTermination(5, TimeUnit.SECONDS)
            } catch (exception: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }
    }
}
