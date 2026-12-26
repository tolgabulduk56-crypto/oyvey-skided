package dev.clienttv.tv;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.TextureFormat;
import dev.clienttv.browser.Frame;
import net.minecraft.client.renderer.texture.AbstractTexture;
import org.lwjgl.system.MemoryUtil;

/** The moving picture of one TV. Render thread only. */
final class ScreenTexture extends AbstractTexture {
	private NativeImage image;

	void show(Frame frame) {
		if (image == null || image.getWidth() != frame.width || image.getHeight() != frame.height) {
			close();
			image = new NativeImage(frame.width, frame.height, false);
			GpuDevice device = RenderSystem.getDevice();
			texture = device.createTexture("Client TV screen", GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING,
					TextureFormat.RGBA8, frame.width, frame.height, 1, 1);
			textureView = device.createTextureView(texture);
			sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
		}
		MemoryUtil.memCopy(frame.pixels, image.getPointer(), 4L * frame.width * frame.height);
		RenderSystem.getDevice().createCommandEncoder().writeToTexture(texture, image);
	}

	@Override
	public void close() {
		if (image != null) {
			image.close();
			image = null;
		}
		super.close();
	}
}
