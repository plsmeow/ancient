package meow.ancient.module.modules.render

import meow.ancient.client.util.anticheat.AnticheatManager
import meow.ancient.client.util.friend.FriendRepository
import meow.ancient.client.util.target.TargetRepository
import meow.ancient.client.extensions.RENDER
import meow.ancient.client.extensions.mc
import meow.ancient.client.gui.hud.HudTag
import meow.ancient.client.util.combat.PlayerCombatTracker
import meow.ancient.client.gui.material.M3Theme
import meow.ancient.client.util.other.color.Color4b
import meow.ancient.client.util.render.ProjectionUtil
import meow.ancient.client.util.render.RenderUtils
import meow.ancient.event.events.OverlayRenderEvent
import meow.ancient.module.Module
import meow.ancient.module.setting.MinecraftPickerCatalogs
import net.minecraft.util.Mth
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityAttachment
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import org.joml.Vector3f
import sweetie.evaware.flora.api.Commando
import kotlin.math.ceil

object TagsModule : Module(
    name = "Tags",
    category = RENDER
) {
    val size by number(
        name = "Size",
        value = 1.0,
        min = 0.5,
        max = 2.5,
        step = 0.05,
        precision = 2
    )

    val self by boolean(
        name = "Self",
        value = true
    )

    val items by boolean(
        name = "Items",
        value = true
    )

    val itemSize by number(
        name = "Item Size",
        value = 1.0,
        min = 0.5,
        max = 2.5,
        step = 0.05,
        precision = 2,
        isVisible = { items }
    )

    val entityTypes by picker("Entity Types", setOf("minecraft:player"), MinecraftPickerCatalogs.entities)
    private val totemPops by boolean("Totem Pops", true)
    private var cachedSelection: Set<String>? = null
    private val selectedTypes = HashSet<EntityType<*>>()

    private fun isTarget(entity: Entity): Boolean {
        if (cachedSelection !== entityTypes) {
            cachedSelection = entityTypes
            selectedTypes.clear()
            for (id in entityTypes) {
                MinecraftPickerCatalogs.entities.find(id)?.value?.let(selectedTypes::add)
            }
        }
        if (entity.type !in selectedTypes || !entity.isAlive || entity.isRemoved) return false
        return entity !== mc.player || (self && !mc.options.cameraType.isFirstPerson)
    }

    private fun projectTag(target: Entity, partialTicks: Float): Vector3f? {
        val interpX = Mth.lerp(partialTicks.toDouble(), target.xo, target.x)
        val interpY = Mth.lerp(partialTicks.toDouble(), target.yo, target.y)
        val interpZ = Mth.lerp(partialTicks.toDouble(), target.zo, target.z)
        val attachmentY = target.attachments
            .getNullable(EntityAttachment.NAME_TAG, 0, target.getYRot(partialTicks))
            ?.y ?: (target.bbHeight.toDouble() + 0.25)
        val projected = ProjectionUtil.worldToScreen(interpX, interpY + attachmentY + 0.2, interpZ) ?: return null
        if (projected.x < 0f || projected.x > mc.window.guiScaledWidth || projected.y < 0f || projected.y > mc.window.guiScaledHeight) return null
        return projected
    }

    private val card = HudTag()
    private val friendColor = Color4b(85, 239, 196, 255)
    private val targetColor = Color4b(255, 100, 100, 255)
    private val absorptionColor = Color4b(255, 215, 64, 255)

    private class ProjectedTag {
        var target: Entity? = null
        var screenX: Float = 0f
        var screenY: Float = 0f
        var depth: Float = 0f

        fun set(target: Entity, screenX: Float, screenY: Float, depth: Float) {
            this.target = target
            this.screenX = screenX
            this.screenY = screenY
            this.depth = depth
        }
    }

    private val DEPTH_COMPARATOR = Comparator<ProjectedTag> { a, b -> b.depth.compareTo(a.depth) }
    private val tagPool = ArrayList<ProjectedTag>()
    private val activeTags = ArrayList<ProjectedTag>()

    private fun obtainTag(): ProjectedTag {
        return if (tagPool.isNotEmpty()) tagPool.removeAt(tagPool.lastIndex) else ProjectedTag()
    }

    private val equipmentCache = ArrayList<ItemStack>(6)
    private val itemTagPool = ArrayList<ProjectedTag>()
    private val activeItemTags = ArrayList<ProjectedTag>()

    private fun obtainItemTag(): ProjectedTag {
        return if (itemTagPool.isNotEmpty()) itemTagPool.removeAt(itemTagPool.lastIndex) else ProjectedTag()
    }

    fun renderItems(graphics: GuiGraphicsExtractor, partialTicks: Float) {
        if (!isEnabled() || !items) return
        safeRun {
            itemTagPool.addAll(activeItemTags)
            activeItemTags.clear()

            for (target in level.entitiesForRendering()) {
                val player = target as? Player ?: continue
                if (!isTarget(player)) continue
                val projected = projectTag(player, partialTicks) ?: continue
                val tag = obtainItemTag()
                tag.set(player, projected.x, projected.y, projected.z)
                activeItemTags.add(tag)
            }

            if (activeItemTags.isEmpty()) return@safeRun

            activeItemTags.sortWith(DEPTH_COMPARATOR)

            val tagScale = size.toFloat()
            val itemScale = itemSize.toFloat() * tagScale
            val rectH = HudTag.HEIGHT * tagScale
            val step = 14.0f * itemScale
            val renderedItemSize = 16.0f * itemScale

            val pose = graphics.pose()

            for (tag in activeItemTags) {
                val player = tag.target as? Player ?: continue

                equipmentCache.clear()
                equipmentCache.add(player.getItemBySlot(EquipmentSlot.HEAD))
                equipmentCache.add(player.getItemBySlot(EquipmentSlot.CHEST))
                equipmentCache.add(player.getItemBySlot(EquipmentSlot.LEGS))
                equipmentCache.add(player.getItemBySlot(EquipmentSlot.FEET))
                equipmentCache.add(player.getItemBySlot(EquipmentSlot.MAINHAND))
                equipmentCache.add(player.getItemBySlot(EquipmentSlot.OFFHAND))
                equipmentCache.removeIf { it.isEmpty }

                if (equipmentCache.isEmpty()) continue

                val count = equipmentCache.size
                val totalW = (count - 1) * step + renderedItemSize
                val startX = tag.screenX - totalW * 0.5f
                val rectY = tag.screenY - rectH
                val itemY = rectY - renderedItemSize - 1.5f * tagScale

                for (i in 0 until count) {
                    val stack = equipmentCache[i]
                    val itemX = startX + i * step

                    pose.pushMatrix()
                    try {
                        pose.translate(itemX, itemY)
                        pose.scale(itemScale, itemScale)
                        graphics.fakeItem(stack, 0, 0)
                        graphics.itemDecorations(mc.font, stack, 0, 0)
                    } finally {
                        pose.popMatrix()
                    }
                }
            }
        }
    }

    @Commando
    fun onOverlayRender(event: OverlayRenderEvent) {
        val graphics = RenderUtils.currentGraphics ?: return
        safeRun {
            val partialTicks = event.partialTicks

            tagPool.addAll(activeTags)
            activeTags.clear()

            for (target in level.entitiesForRendering()) {
                if (!isTarget(target)) continue
                val projected = projectTag(target, partialTicks) ?: continue
                val tag = obtainTag()
                tag.set(target, projected.x, projected.y, projected.z)
                activeTags.add(tag)
            }

            if (activeTags.isEmpty()) return@safeRun

            activeTags.sortWith(DEPTH_COMPARATOR)

            val palette = M3Theme.current
            val scale = size.toFloat()

            for (tag in activeTags) {
                val target = tag.target ?: continue
                val name = if (target is ItemEntity) target.item.hoverName.string else target.name.string
                val nameColor = when {
                    target is Player && FriendRepository.isFriend(target) -> friendColor
                    target is Player && TargetRepository.isTarget(target) -> targetColor
                    else -> palette.onSurface
                }
                val pops = if (totemPops && target is Player) PlayerCombatTracker.count(target) else 0
                val popText = if (pops > 0) "-$pops" else null
                val health = if (target is LivingEntity) AnticheatManager.getHealth(target).coerceAtLeast(0f) else 0f
                val value = when (target) {
                    is LivingEntity -> ceil(health).toInt().toString()
                    is ItemEntity -> target.item.count.toString()
                    else -> null
                }
                val valueColor = when {
                    target !is LivingEntity -> palette.primary
                    target.absorptionAmount > 0f && !AnticheatManager.isScoreboardHealth -> absorptionColor
                    health <= target.maxHealth * 0.3f -> palette.error
                    else -> palette.primary
                }
                card.layout(scale, name, popText, value)
                card.draw(graphics, tag.screenX - card.width * 0.5f, tag.screenY - card.height, nameColor, valueColor)
            }
        }
    }

    fun shouldHideVanillaTag(entity: Entity): Boolean {
        if (!isEnabled() || mc.level == null || !isTarget(entity)) return false
        val partialTicks = mc.deltaTracker.getGameTimeDeltaPartialTick(false)
        return projectTag(entity, partialTicks) != null
    }
}
