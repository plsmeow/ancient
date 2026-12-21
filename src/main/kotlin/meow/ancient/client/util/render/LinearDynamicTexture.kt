package meow.ancient.client.util.render

import com.mojang.blaze3d.platform.NativeImage
import net.minecraft.client.renderer.texture.MipmapStrategy
import net.minecraft.client.renderer.texture.TextureContents
import net.minecraft.client.renderer.texture.TextureProvider2d
import net.minecraft.client.resources.metadata.texture.TextureMetadataSection
import net.minecraft.resources.Identifier
import net.minecraft.server.packs.resources.ResourceManager

class LinearDynamicTexture(private val loadImage: () -> NativeImage) : TextureProvider2d() {
    override fun prepareState(manager: ResourceManager, id: Identifier): TextureContents =
        TextureContents(loadImage(), METADATA)

    private companion object {
        val METADATA = TextureMetadataSection(true, true, MipmapStrategy.AUTO, TextureMetadataSection.DEFAULT_ALPHA_CUTOFF_BIAS)
    }
}
