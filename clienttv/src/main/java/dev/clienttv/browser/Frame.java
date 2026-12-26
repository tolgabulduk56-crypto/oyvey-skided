package dev.clienttv.browser;

import java.nio.ByteBuffer;
import org.lwjgl.stb.STBImage;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

/** One decoded RGBA picture in native memory. The last holder must {@link #free()} it. */
public final class Frame {
	public final long pixels;
	public final int width;
	public final int height;

	private Frame(long pixels, int width, int height) {
		this.pixels = pixels;
		this.width = width;
		this.height = height;
	}

	static Frame decode(byte[] image) {
		ByteBuffer data = MemoryUtil.memAlloc(image.length);
		try (MemoryStack stack = MemoryStack.stackPush()) {
			data.put(image).flip();
			var width = stack.mallocInt(1);
			var height = stack.mallocInt(1);
			var channels = stack.mallocInt(1);
			ByteBuffer pixels = STBImage.stbi_load_from_memory(data, width, height, channels, 4);
			if (pixels == null) return null;
			return new Frame(MemoryUtil.memAddress(pixels), width.get(0), height.get(0));
		} finally {
			MemoryUtil.memFree(data);
		}
	}

	public void free() {
		STBImage.nstbi_image_free(pixels);
	}
}
