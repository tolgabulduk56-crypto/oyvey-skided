package dev.clienttv.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.clienttv.tv.Tv;
import dev.clienttv.tv.TvManager;
import dev.clienttv.tv.TvPlayer;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldExtractionContext;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Draws the TVs in the world. */
final class TvRenderer {
	private static final Identifier WHITE = Identifier.fromNamespaceAndPath(ClientTv.ID, "textures/white.png");
	private static final int FULL_BRIGHT = 0xF000F0;
	private static final int CASE = 0xFF1C1D21;
	private static final int GLASS = 0xFF07080A;
	private static final int STAND = 0xFF2B2D33;
	private static final int LED_ON = 0xFF3FD97A;
	private static final int LED_OFF = 0xFFD9403F;

	/** Everything needed to draw one TV, copied before drawing starts. */
	private record State(Vec3 center, float yaw, Tv.Mount mount, float width, float height, float border, float stand,
			int light, Identifier picture, boolean on, Component text) {
	}

	private final ClientTv mod;
	private List<State> states = List.of();

	private TvRenderer(ClientTv mod) {
		this.mod = mod;
	}

	static void register(ClientTv mod) {
		TvRenderer renderer = new TvRenderer(mod);
		WorldRenderEvents.END_EXTRACTION.register(renderer::extract);
		WorldRenderEvents.BEFORE_ENTITIES.register(renderer::draw);
	}

	private void extract(WorldExtractionContext context) {
		TvManager manager = mod.manager();
		Placement placement = mod.placement();
		Vec3 camera = context.camera().position();
		List<State> visible = new ArrayList<>();
		// Pictures are uploaded even for a TV behind the player: its remote may be open.
		manager.players().forEach(TvPlayer::updatePicture);
		for (Tv tv : manager.tvs()) {
			if (placement != null && placement.moved() == tv) continue;
			add(visible, context, camera, tv, tv);
		}
		if (placement != null) {
			placement.aim(Minecraft.getInstance(), context.tickCounter().getGameTimeDeltaPartialTick(true));
			add(visible, context, camera, placement.preview(), placement.moved());
		}
		states = visible;
	}

	/** @param source the TV whose picture is shown, or null */
	private void add(List<State> visible, WorldExtractionContext context, Vec3 camera, Tv tv, Tv source) {
		Vec3 center = tv.center();
		if (center.distanceTo(camera) > TvManager.VIEW_DISTANCE + tv.width) return;
		double reach = tv.width / 2 + 0.6;
		if (!context.frustum().isVisible(AABB.ofSize(center, reach * 2, tv.height() + 2, reach * 2))) return;

		TvPlayer player = source == null ? null : mod.manager().player(source);
		Component text = null;
		if (player != null && player.isStarting()) text = Component.translatable("clienttv.message.starting");
		else if (player == null && source != null) text = mod.manager().message(source);
		BlockPos front = BlockPos.containing(center.add(tv.normal().scale(0.3)));
		visible.add(new State(center, tv.yaw, tv.mount, (float) tv.width, (float) tv.height(), (float) tv.border(), (float) tv.standHeight(),
				LevelRenderer.getLightColor(context.world(), front), player == null ? null : player.picture(), player != null, text));
	}

	private void draw(WorldRenderContext context) {
		if (states.isEmpty()) return;
		Vec3 camera = context.worldState().cameraRenderState.pos;
		PoseStack poses = context.matrices();
		for (State state : states) {
			poses.pushPose();
			poses.translate(state.center.x - camera.x, state.center.y - camera.y, state.center.z - camera.z);
			// From here, +X is the right edge of the screen, +Y is up and +Z comes out of the screen.
			poses.mulPose(Axis.YP.rotationDegrees(-state.yaw));
			drawTv(state, poses, context.commandQueue());
			poses.popPose();
		}
	}

	private static void drawTv(State tv, PoseStack poses, SubmitNodeCollector queue) {
		float right = tv.width / 2;
		float top = tv.height / 2;
		float outerRight = right + tv.border;
		float outerTop = top + tv.border;
		float back = (float) -Tv.DEPTH;

		queue.submitCustomGeometry(poses, RenderTypes.entitySolid(WHITE), (pose, vertices) -> {
			Boxes boxes = new Boxes(pose, vertices, tv.light);
			// The case is a frame around the screen, so nothing lies behind the picture to flicker with it.
			boxes.box(-outerRight, top, back, outerRight, outerTop, 0, CASE);
			boxes.box(-outerRight, -outerTop, back, outerRight, -top, 0, CASE);
			boxes.box(-outerRight, -top, back, -right, top, 0, CASE);
			boxes.box(right, -top, back, outerRight, top, 0, CASE);
			boxes.box(-right, -top, back, right, top, back * 0.6F, CASE);
			if (tv.picture == null) boxes.front(-right, -top, right, top, back * 0.1F, GLASS);

			if (tv.mount == Tv.Mount.FLOOR) {
				float floor = -top - tv.stand;
				float leg = Math.max(0.03F, tv.width * 0.012F);
				float foot = Math.max(0.12F, tv.width * 0.07F);
				for (int side = -1; side <= 1; side += 2) {
					float x = side * right * 0.7F;
					boxes.box(x - leg, floor + leg, back * 0.75F, x + leg, -outerTop, back * 0.25F, STAND);
					boxes.box(x - leg, floor, back / 2 - foot, x + leg, floor + leg, back / 2 + foot, STAND);
				}
			}
			boxes.light = FULL_BRIGHT;
			float led = tv.border * 0.14F;
			float ledY = -top - tv.border / 2;
			boxes.box(right - led * 6, ledY - led, 0, right - led * 2, ledY + led, 0.004F, tv.on ? LED_ON : LED_OFF);
		});

		if (tv.picture != null) {
			float z = back * 0.1F;
			queue.submitCustomGeometry(poses, RenderTypes.text(tv.picture), (pose, vertices) -> {
				vertices.addVertex(pose, -right, top, z).setColor(-1).setUv(0, 0).setLight(FULL_BRIGHT);
				vertices.addVertex(pose, -right, -top, z).setColor(-1).setUv(0, 1).setLight(FULL_BRIGHT);
				vertices.addVertex(pose, right, -top, z).setColor(-1).setUv(1, 1).setLight(FULL_BRIGHT);
				vertices.addVertex(pose, right, top, z).setColor(-1).setUv(1, 0).setLight(FULL_BRIGHT);
			});
		} else if (tv.text != null) {
			Font font = Minecraft.getInstance().font;
			float scale = Math.min(tv.width * 0.9F / Math.max(1, font.width(tv.text)), tv.height / 90);
			poses.pushPose();
			poses.translate(0, 0, back * 0.1F + 0.005F);
			poses.scale(scale, -scale, scale);
			queue.submitText(poses, -font.width(tv.text) / 2F, -font.lineHeight / 2F, tv.text.getVisualOrderText(), false,
					Font.DisplayMode.POLYGON_OFFSET, FULL_BRIGHT, 0xFFD8DAE0, 0, 0);
			poses.popPose();
		}
	}

	private static final class Boxes {
		private final PoseStack.Pose pose;
		private final VertexConsumer vertices;
		private int light;

		private Boxes(PoseStack.Pose pose, VertexConsumer vertices, int light) {
			this.pose = pose;
			this.vertices = vertices;
			this.light = light;
		}

		private void box(float x0, float y0, float z0, float x1, float y1, float z1, int color) {
			quad(color, 0, 0, 1, x0, y1, z1, x0, y0, z1, x1, y0, z1, x1, y1, z1);
			quad(color, 0, 0, -1, x1, y1, z0, x1, y0, z0, x0, y0, z0, x0, y1, z0);
			quad(color, 1, 0, 0, x1, y1, z1, x1, y0, z1, x1, y0, z0, x1, y1, z0);
			quad(color, -1, 0, 0, x0, y1, z0, x0, y0, z0, x0, y0, z1, x0, y1, z1);
			quad(color, 0, 1, 0, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0);
			quad(color, 0, -1, 0, x0, y0, z1, x0, y0, z0, x1, y0, z0, x1, y0, z1);
		}

		private void front(float x0, float y0, float x1, float y1, float z, int color) {
			quad(color, 0, 0, 1, x0, y1, z, x0, y0, z, x1, y0, z, x1, y1, z);
		}

		private void quad(int color, float nx, float ny, float nz, float... corners) {
			for (int i = 0; i < 12; i += 3) {
				vertices.addVertex(pose, corners[i], corners[i + 1], corners[i + 2])
						.setColor(color)
						.setUv(i < 6 ? 0 : 1, i == 0 || i == 9 ? 0 : 1)
						.setOverlay(OverlayTexture.NO_OVERLAY)
						.setLight(light)
						.setNormal(pose, nx, ny, nz);
			}
		}
	}
}
