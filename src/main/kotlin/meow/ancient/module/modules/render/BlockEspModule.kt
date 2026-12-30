package meow.ancient.module.modules.render

import meow.ancient.client.extensions.RENDER
import meow.ancient.client.extensions.inGame
import meow.ancient.client.extensions.mc
import meow.ancient.client.gui.material.M3Theme
import meow.ancient.module.Module
import meow.ancient.module.setting.MinecraftPickerCatalogs
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.gizmos.GizmoStyle
import net.minecraft.gizmos.Gizmos
import net.minecraft.resources.Identifier
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.EntityBlock
import net.minecraft.world.level.chunk.status.ChunkStatus
import net.minecraft.world.phys.Vec3
import net.minecraft.world.phys.shapes.CollisionContext
import net.minecraft.world.phys.shapes.VoxelShape
import kotlin.math.floor

object BlockEspModule : Module(
    name = "BlockESP",
    category = RENDER
) {
    val blocks = picker(
        name = "Blocks",
        value = setOf(
            "minecraft:chest",
            "minecraft:trapped_chest",
            "minecraft:ender_chest",
            "minecraft:barrel",
            "minecraft:spawner"
        ),
        catalog = MinecraftPickerCatalogs.blocks
    )
    val range = number("Range", 64.0, 16.0, 128.0, 1.0, 0)
    val filled = boolean("Filled", true)

    private var registered = false
    private var cachedSelection: Set<String>? = null
    private val selectedBlocks = HashSet<Block>()

    private fun updateSelection() {
        val current = blocks.value
        if (cachedSelection != current) {
            cachedSelection = current.toSet()
            selectedBlocks.clear()
            for (idStr in current) {
                val id = Identifier.tryParse(idStr) ?: continue
                BuiltInRegistries.BLOCK.getOptional(id).ifPresent(selectedBlocks::add)
            }
        }
    }

    private fun drawHitbox(shape: VoxelShape, pos: BlockPos, style: GizmoStyle) {
        if (shape.isEmpty) return

        val boxes = shape.toAabbs()
        if (boxes.size == 1) {
            Gizmos.cuboid(boxes[0].move(pos), style).setAlwaysOnTop()
            return
        }

        if (style.hasFill()) {
            val fillStyle = GizmoStyle.fill(style.fill())
            for (box in boxes) {
                Gizmos.cuboid(box.move(pos), fillStyle).setAlwaysOnTop()
            }
        }

        shape.forAllEdges { x1, y1, z1, x2, y2, z2 ->
            val start = Vec3(x1 + pos.x, y1 + pos.y, z1 + pos.z)
            val end = Vec3(x2 + pos.x, y2 + pos.y, z2 + pos.z)
            Gizmos.line(start, end, style.stroke(), style.strokeWidth()).setAlwaysOnTop()
        }
    }

    override fun onEnable() {
        if (!registered) {
            LevelRenderEvents.BEFORE_GIZMOS.register { _ ->
                if (!isEnabled() || !inGame) return@register
                val level = mc.level ?: return@register
                val player = mc.player ?: return@register

                updateSelection()
                if (selectedBlocks.isEmpty()) return@register

                val maxDist = range.value
                val maxDistSq = maxDist * maxDist
                val px = player.x
                val py = player.y
                val pz = player.z

                val minChunkX = floor((px - maxDist) / 16.0).toInt()
                val maxChunkX = floor((px + maxDist) / 16.0).toInt()
                val minChunkZ = floor((pz - maxDist) / 16.0).toInt()
                val maxChunkZ = floor((pz + maxDist) / 16.0).toInt()

                val strokeColor = M3Theme.current.primary
                val fillColor = strokeColor.alpha(60)
                val style = if (filled.value) {
                    GizmoStyle.strokeAndFill(strokeColor.argb, 2f, fillColor.argb)
                } else {
                    GizmoStyle.stroke(strokeColor.argb, 2f)
                }

                val collisionContext = CollisionContext.of(player)
                val hasNonEntityBlock = selectedBlocks.any { it !is EntityBlock }

                for (cx in minChunkX..maxChunkX) {
                    for (cz in minChunkZ..maxChunkZ) {
                        val chunk = level.getChunk(cx, cz, ChunkStatus.FULL, false) ?: continue
                        if (!hasNonEntityBlock) {
                            for (pos in chunk.blockEntitiesPos) {
                                if (pos.distToCenterSqr(px, py, pz) > maxDistSq) continue
                                val state = chunk.getBlockState(pos)
                                if (state.block in selectedBlocks) {
                                    drawHitbox(state.getShape(level, pos, collisionContext), pos, style)
                                }
                            }
                        } else {
                            chunk.findBlocks({ it.block in selectedBlocks }) { pos, state ->
                                if (pos.distToCenterSqr(px, py, pz) <= maxDistSq) {
                                    drawHitbox(state.getShape(level, pos, collisionContext), pos, style)
                                }
                            }
                        }
                    }
                }
            }
            registered = true
        }
    }
}
