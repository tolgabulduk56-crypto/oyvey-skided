package dev.clienttv.tv;

import java.util.UUID;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * A television that exists only in this client. The server is never told about it.
 * The fields are what gets saved, playback lives in {@link TvPlayer}.
 */
public final class Tv {
	public static final double MIN_WIDTH = 1;
	public static final double MAX_WIDTH = 16;
	public static final double SIZE_STEP = 0.5;
	public static final double DEPTH = 0.1;

	public String id = UUID.randomUUID().toString();
	/** Center of the screen. */
	public double x;
	public double y;
	public double z;
	/** Minecraft yaw of the direction the screen faces. */
	public float yaw;
	public Mount mount = Mount.FLOOR;
	public double width = 3;
	public String url = "";
	public double time;
	public float volume = 0.6F;
	/** Stretch the main video over the whole screen instead of showing the page around it. */
	public boolean fill = true;

	public enum Mount { FLOOR, WALL, FLOATING }

	/** Where a line of sight meets the screen, from 0 to 1 starting at the top left corner. */
	public record Hit(Tv tv, double distance, double u, double v) {
	}

	public double height() {
		return width * 9 / 16;
	}

	public double border() {
		return Mth.clamp(width * 0.02, 0.03, 0.12);
	}

	/** Space between the floor and the bottom of the screen. */
	public double standHeight() {
		return border() + Mth.clamp(width * 0.05, 0.1, 0.35);
	}

	public Vec3 center() {
		return new Vec3(x, y, z);
	}

	public Vec3 normal() {
		double radians = Math.toRadians(yaw);
		return new Vec3(-Math.sin(radians), 0, Math.cos(radians));
	}

	/** Towards the right edge of the screen, for someone watching it. */
	public Vec3 right() {
		double radians = Math.toRadians(yaw);
		return new Vec3(Math.cos(radians), 0, Math.sin(radians));
	}

	public void moveTo(Vec3 center) {
		x = center.x;
		y = center.y;
		z = center.z;
	}

	public void copyPlacement(Tv other) {
		x = other.x;
		y = other.y;
		z = other.z;
		yaw = other.yaw;
		mount = other.mount;
		width = other.width;
	}

	/** Changes the size while keeping a standing TV on the floor. */
	public void resize(double newWidth) {
		double floor = y - height() / 2 - standHeight();
		width = Mth.clamp(newWidth, MIN_WIDTH, MAX_WIDTH);
		if (mount == Mount.FLOOR) y = floor + standHeight() + height() / 2;
	}

	/** Null when the screen is missed or seen from behind. */
	public Hit raycast(Vec3 eye, Vec3 direction) {
		Vec3 normal = normal();
		double approach = direction.dot(normal);
		if (approach > -1.0E-4) return null;
		double distance = center().subtract(eye).dot(normal) / approach;
		if (distance < 0) return null;
		Vec3 offset = eye.add(direction.scale(distance)).subtract(center());
		double u = 0.5 + offset.dot(right()) / width;
		double v = 0.5 - offset.y / height();
		double marginU = border() / width;
		double marginV = border() / height();
		if (u < -marginU || u > 1 + marginU || v < -marginV || v > 1 + marginV) return null;
		return new Hit(this, distance, u, v);
	}

	/** Rejects damaged entries of a hand-edited file. */
	boolean isValid() {
		if (id == null || mount == null) return false;
		if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z) || !Float.isFinite(yaw)) return false;
		if (!Double.isFinite(width) || !Double.isFinite(time) || !Float.isFinite(volume)) return false;
		width = Mth.clamp(width, MIN_WIDTH, MAX_WIDTH);
		volume = Mth.clamp(volume, 0, 1);
		if (url == null) url = "";
		return true;
	}
}
