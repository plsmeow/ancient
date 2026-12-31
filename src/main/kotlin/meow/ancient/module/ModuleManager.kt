package meow.ancient.module

import meow.ancient.client.extensions.Category
import meow.ancient.client.interfaces.ILoadable
import meow.ancient.module.modules.combat.CrossbowExploitModule
import meow.ancient.module.modules.combat.BowBombModule
import meow.ancient.module.modules.combat.AntiBotModule
import meow.ancient.module.modules.combat.AutoTotemModule
import meow.ancient.module.modules.movement.SpearLungeModule
import meow.ancient.module.modules.combat.AutoMaceModule
import meow.ancient.module.modules.combat.BreachSwapModule
import meow.ancient.module.modules.combat.CriticalsModule
import meow.ancient.module.modules.combat.HitAuraModule
import meow.ancient.module.modules.combat.MaceKillModule
import meow.ancient.module.modules.combat.MaceTargetModule
import meow.ancient.module.modules.combat.TriggerBotModule
import meow.ancient.module.modules.combat.VelocityModule
import meow.ancient.module.modules.combat.FreezeModule
import meow.ancient.module.modules.combat.SpearKillModule
import meow.ancient.module.modules.combat.HitBoxesModule
import meow.ancient.module.modules.combat.CrystalAuraModule
import meow.ancient.module.modules.combat.AnchorAuraModule
import meow.ancient.module.modules.combat.SurroundModule
import meow.ancient.module.modules.combat.TpAuraModule
import meow.ancient.module.modules.combat.CrystalOptimizerModule
import meow.ancient.module.modules.combat.AimAssistModule
import meow.ancient.module.modules.movement.StepModule
import meow.ancient.module.modules.movement.ScaffoldModule
import meow.ancient.module.modules.movement.PhaseModule
import meow.ancient.module.modules.player.FastExpModule
import meow.ancient.module.modules.movement.AirStuckModule
import meow.ancient.module.modules.movement.ElytraBoosterModule
import meow.ancient.module.modules.movement.ElytraFlyModule
import meow.ancient.module.modules.movement.ElytraRecastModule
import meow.ancient.module.modules.movement.ElytraJumpModule
import meow.ancient.module.modules.movement.FlightModule
import meow.ancient.module.modules.movement.FlyTargetModule
import meow.ancient.module.modules.movement.EntityControlModule
import meow.ancient.module.modules.movement.HighJumpModule
import meow.ancient.module.modules.movement.GrimGlideModule
import meow.ancient.module.modules.movement.ElytraMotionModule
import meow.ancient.module.modules.movement.AutoSprintModule
import meow.ancient.module.modules.movement.BlinkModule
import meow.ancient.module.modules.movement.DragonFlyModule
import meow.ancient.module.modules.movement.GroundSpoofModule
import meow.ancient.module.modules.movement.InventoryMoveModule
import meow.ancient.module.modules.movement.NoSlowModule
import meow.ancient.module.modules.movement.SpeedModule
import meow.ancient.module.modules.movement.NoWebModule
import meow.ancient.module.modules.other.AntiCheatModule
import meow.ancient.module.modules.other.PathFinderModule
import meow.ancient.module.modules.other.TestModule
import meow.ancient.module.modules.other.FtHelperModule
import meow.ancient.module.modules.other.HwHelperModule
import meow.ancient.module.modules.other.HumanizedRecordModule
import meow.ancient.module.modules.other.NeuroRecordModule
import meow.ancient.module.modules.other.PingSpoofModule
import meow.ancient.module.modules.other.StrongholdFinderModule
import meow.ancient.module.modules.other.AutoReconnectModule
import meow.ancient.module.modules.other.BetterChatModule
import meow.ancient.module.modules.other.DeathPositionModule
import meow.ancient.module.modules.other.CompassFinderModule
import meow.ancient.module.modules.player.AutoFishModule
import meow.ancient.module.modules.player.ChestStealerModule
import meow.ancient.module.modules.player.FastPlaceModule
import meow.ancient.module.modules.player.AirPlaceModule
import meow.ancient.module.modules.player.ItemScrollerModule
import meow.ancient.module.modules.render.TrailsModule
import meow.ancient.module.modules.render.WaypointsModule
import meow.ancient.module.modules.player.ElytraHelperModule
import meow.ancient.module.modules.player.PacketMineModule
import meow.ancient.module.modules.player.MultiActionsModule
import meow.ancient.module.modules.player.NoJumpDelayModule
import meow.ancient.module.modules.player.AutoTpacceptModule
import meow.ancient.module.modules.player.ClickPearlModule
import meow.ancient.module.modules.player.FakePlayerModule
import meow.ancient.module.modules.player.NoPushModule
import meow.ancient.module.modules.player.TpLootModule
import meow.ancient.module.modules.player.WindPearlModule
import meow.ancient.module.modules.render.ArrowsModule
import meow.ancient.module.modules.render.BlockEspModule
import meow.ancient.module.modules.render.ChamsModule
import meow.ancient.module.modules.render.SkyShadersModule
import meow.ancient.module.modules.render.CameraTweaksModule
import meow.ancient.module.modules.render.SmoothCameraModule
import meow.ancient.module.modules.render.ClickGuiModule
import meow.ancient.module.modules.render.ClientSoundsModule
import meow.ancient.module.modules.render.CrosshairModule
import meow.ancient.module.modules.render.FreeCameraModule
import meow.ancient.module.modules.render.FreeLookModule
import meow.ancient.module.modules.render.FullBrightModule
import meow.ancient.module.modules.render.HudModule
import meow.ancient.module.modules.render.LightEspModule
import meow.ancient.module.modules.render.TagsModule
import meow.ancient.module.modules.render.NoRenderModule
import meow.ancient.module.modules.render.OreSimModule
import meow.ancient.module.modules.render.TargetEspModule
import meow.ancient.module.modules.render.ViewModelModule
import meow.ancient.module.modules.render.PredictionsModule
import meow.ancient.module.modules.render.HideModule
import meow.ancient.module.modules.render.SwingAnimationsModule

object ModuleManager : ILoadable {
    val modules: MutableList<Module> = ArrayList()

    override fun load() {
        modules.clear()
        add(
            HitAuraModule,
            meow.ancient.module.modules.combat.AutoPotionModule,
            meow.ancient.module.modules.combat.AutoMineModule,
            meow.ancient.module.modules.combat.AutoWebModule,
            meow.ancient.module.modules.combat.SelfTrapModule,
            AutoTotemModule,
            AntiBotModule,
            TriggerBotModule,
            AutoMaceModule,
            MaceKillModule,
            MaceTargetModule,
            BowBombModule,
            CrossbowExploitModule,
            CriticalsModule,
            BreachSwapModule,
            VelocityModule,
            FreezeModule,
            SpearKillModule,
            HitBoxesModule,
            CrystalAuraModule,
            AnchorAuraModule,
            SurroundModule,
            TpAuraModule,
            CrystalOptimizerModule,
            AimAssistModule,
            SpearLungeModule,
            AutoSprintModule,
            BlinkModule,
            ScaffoldModule,
            GroundSpoofModule,
            AirStuckModule,
            ElytraBoosterModule,
            ElytraFlyModule,
            ElytraRecastModule,
            ElytraJumpModule,
            ElytraMotionModule,
            FlightModule,
            FlyTargetModule,
            EntityControlModule,
            GrimGlideModule,
            HighJumpModule,
            DragonFlyModule,
            InventoryMoveModule,
            NoSlowModule,
            SpeedModule,
            NoWebModule,
            StepModule,
            PhaseModule,
            AutoFishModule,
            ChestStealerModule,
            FastPlaceModule,
            AirPlaceModule,
            ItemScrollerModule,
            MultiActionsModule,
            NoJumpDelayModule,
            FastExpModule,
            ElytraHelperModule,
            PacketMineModule,
            meow.ancient.module.modules.player.ReplenishModule,
            meow.ancient.module.modules.player.AutoArmorModule,
            ClickPearlModule,
            WindPearlModule,
            AutoTpacceptModule,
            NoPushModule,
            FakePlayerModule,
            TpLootModule,
            AntiCheatModule,
            PathFinderModule,
            TestModule,
            FtHelperModule,
            HwHelperModule,
            NeuroRecordModule,
            HumanizedRecordModule,
            StrongholdFinderModule,
            AutoReconnectModule,
            BetterChatModule,
            DeathPositionModule,
            CompassFinderModule,
            PingSpoofModule,
            meow.ancient.module.modules.other.NotifierModule,
            ClickGuiModule,
            HudModule,
            CrosshairModule,
            TagsModule,
            FreeCameraModule,
            FreeLookModule,
            TargetEspModule,
            FullBrightModule,
            ArrowsModule,
            ViewModelModule,
            ClientSoundsModule,
            NoRenderModule,
            CameraTweaksModule,
            SmoothCameraModule,
            ChamsModule,
            SkyShadersModule,
            BlockEspModule,
            OreSimModule,
            meow.ancient.module.modules.render.BreakEspModule,
            LightEspModule,
            PredictionsModule,
            TrailsModule,
            WaypointsModule,
            HideModule,
            SwingAnimationsModule,
        )
    }

    private fun add(vararg module: Module) {
        modules.addAll(module)
    }

    fun getByCategory(category: Category): List<Module> =
        modules.filter { it.category == category }

    fun getByName(name: String): Module? =
        modules.firstOrNull { it.name.equals(name, ignoreCase = true) }

    inline fun <reified T : Module> get(): T? =
        modules.firstOrNull { it is T } as? T
}
