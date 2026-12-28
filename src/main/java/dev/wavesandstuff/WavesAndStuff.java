package dev.wavesandstuff;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollection;
import net.minecraft.client.renderer.feature.CustomFeatureRenderer;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class WavesAndStuff implements ClientModInitializer {
	public static final Logger LOGGER = LoggerFactory.getLogger("waves-and-stuff");
	private static final Set<Identifier> SHORE_SOUNDS = Set.of(
			Identifier.withDefaultNamespace("block.sand.idle"), Identifier.withDefaultNamespace("block.water.ambient"));
	/** Pixels only move about this often; heights still move every frame. */
	private static final long MASK_INTERVAL_NS = 33_000_000L;

	private static WavesAndStuff instance;

	private final KeyMapping settingsKey = new KeyMapping("key.waves-and-stuff.settings", InputConstants.KEY_H,
			KeyMapping.Category.register(Identifier.fromNamespaceAndPath("waves-and-stuff", "keys")));

	private final ExecutorService worker = Executors.newSingleThreadExecutor(task -> {
		Thread thread = new Thread(task, "Waves & Stuff worker");
		thread.setDaemon(true);
		thread.setPriority(Thread.NORM_PRIORITY - 1);
		return thread;
	});
	private final ShoreScanner scanner = new ShoreScanner(worker);
	private final SurfRenderer renderer = new SurfRenderer();
	private final RandomSource random = RandomSource.create();
	private Feet feet = new Feet();
	private Sea sea = new Sea();
	private ClientLevel level;
	private long ticks;
	private CompletableFuture<SurfMask> building;
	private SurfMask mask;
	/** The waves Water & Stuff will draw this frame. */
	private SurfMask shown;
	private long lastBuild;

	@Override
	public void onInitializeClient() {
		instance = this;
		Config.reloadIfChanged();
		SurfPipelines.init();
		WaterCompat.init(this::describe);
		KeyMappingHelper.registerKeyMapping(settingsKey);
		ClientTickEvents.END_CLIENT_TICK.register(this::tick);
		LevelRenderEvents.COLLECT_SUBMITS.register(this::submit);
	}

	/** Sounds the game would play by itself right where the waves are, which come across as noise from the waves. */
	public static boolean silenced(SoundInstance sound) {
		Config config = Config.get();
		if (instance == null || !config.enabled || !config.quietShore || !SHORE_SOUNDS.contains(sound.getIdentifier())) {
			return false;
		}
		ShoreMap map = instance.scanner.map();
		return map != null && map.wavesNear(sound.getX(), sound.getZ(), 16);
	}

	/** Whether this player, on our own screen, is standing in a wave. Also asked by the server's thread, for its players. */
	public static boolean inWave(Player player) {
		WavesAndStuff mod = instance;
		if (mod == null || mod.level == null || player.level() != mod.level || !Config.get().enabled || !Config.get().footsteps) {
			return false;
		}
		SurfMask current = mod.mask;
		return current != null && Feet.under(player, current, mod.renderer) != ShoreMap.NONE;
	}

	private void tick(Minecraft client) {
		while (settingsKey.consumeClick()) {
			if (client.gui.screen() == null) {
				client.gui.setScreen(new SettingsScreen(null));
			}
		}
		if (client.level != level) {
			level = client.level;
			scanner.reset();
			sea = new Sea();
			feet = new Feet();
			building = null;
			mask = null;
		}
		if (level == null || client.player == null || client.isPaused()) {
			return;
		}
		ticks++;
		if (ticks % 40 == 0) {
			Config.reloadIfChanged();
		}
		Config config = Config.get();
		if (!config.enabled) {
			return;
		}
		scanner.tick(level, client.player.blockPosition(), config.radius);
		if (config.splashes) {
			splash();
		}
		feet.tick(level, ticks, mask, renderer, config, random);
	}

	private void submit(LevelSubmitContext context) {
		Config config = Config.get();
		ShoreMap map = scanner.map();
		if (!config.enabled || map == null || level == null || IrisCompat.shadowPass()) {
			return;
		}
		Minecraft client = Minecraft.getInstance();
		double time = (ticks + (client.isPaused() ? 0.0F : client.getDeltaTracker().getGameTimeDeltaPartialTick(false))) / 20.0;
		Vec3 camera = context.levelState().cameraRenderState.pos;

		if (building != null && building.isDone()) {
			if (building.isCompletedExceptionally()) {
				building.exceptionally(e -> {
					LOGGER.error("Could not build waves", e);
					return null;
				});
			} else {
				mask = building.join();
			}
			building = null;
		}
		long now = System.nanoTime();
		if (building == null && now - lastBuild > MASK_INTERVAL_NS) {
			lastBuild = now;
			Sea running = sea;
			float partial = client.isPaused() ? 1.0F : client.getDeltaTracker().getGameTimeDeltaPartialTick(false);
			Wake wake = feet.now(level, partial, mask, renderer, config);
			boolean paint = WaterCompat.active();
			building = CompletableFuture.supplyAsync(() -> running.advance(map, time, camera.x, camera.z, config, wake, paint), worker);
		}
		SurfMask current = mask;
		shown = null;
		boolean merged = current != null && current.pixels != null;
		// From below, the game's own surface lies in front of the swell and the two show through each other in
		// hard-edged patches, with foam as dark blotches. Underwater only the normal surface is shown.
		if (current == null || !merged && context.levelState().cameraRenderState.fogType == FogType.WATER) {
			return;
		}

		renderer.animate(current, time, camera.x, camera.y, camera.z, context.levelState().cameraRenderState.viewRotationMatrix);
		boolean shaders = IrisCompat.shadersOn();
		boolean layered = !shaders && client.gameRenderer.useImprovedTransparency();
		TextureAtlas atlas = client.getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS);
		var collector = context.submitNodeCollector();
		if (!current.damp.isEmpty()) {
			if (merged && !shaders && collector.order(0) instanceof SubmitNodeCollection nodes) {
				// Among the solid things, though it blends: Water & Stuff looks through its water at what is there by then.
				nodes.solid.submit(new CustomFeatureRenderer.Submit(context.poseStack().last().copy(), SurfPipelines.FLAT_DAMP,
						(pose, buffer) -> renderer.damp(pose, buffer, atlas, current, false, true)));
			} else {
				collector.submitCustomGeometry(context.poseStack(), SurfPipelines.DAMP,
						(pose, buffer) -> renderer.damp(pose, buffer, atlas, current, shaders, false));
			}
		}
		if (merged) {
			shown = current;
			return;
		}
		collector.submitCustomGeometry(context.poseStack(), SurfPipelines.WATER,
				(pose, buffer) -> renderer.water(pose, buffer, atlas, current, shaders, layered));
		if (!current.foam.isEmpty()) {
			collector.submitCustomGeometry(context.poseStack(), shaders ? SurfPipelines.SOLID_FOAM : SurfPipelines.FOAM,
					(pose, buffer) -> renderer.foam(pose, buffer, atlas, current, shaders));
		}
	}

	/** Water & Stuff is about to draw the sea and asks for the waves in it. */
	private void describe(WaterCompat.Shore shore) {
		if (shown != null) {
			renderer.describe(shore, shown);
			shown = null;
		}
	}

	/** Droplets thrown up where water slams into a wall. */
	private void splash() {
		SurfMask current = mask;
		if (current == null || current.hits.isEmpty()) {
			return;
		}
		ShoreMap map = current.map;
		int row = map.n * 2;
		for (int i = Math.min(14, 1 + current.hits.size() / 5); i > 0; i--) {
			int cell = current.hits.getInt(random.nextInt(current.hits.size()));
			int block = map.blockOfCell(cell);
			float up = map.type[block] == ShoreMap.WATER ? map.base[block] + renderer.raisedAt(map, cell) : map.ground[block];
			if (WaterCompat.active()) {
				WaterCompat.droplet(map.originX + (cell % row + random.nextDouble()) * 0.5, up + 0.1, map.originZ + (cell / row + random.nextDouble()) * 0.5,
						random.nextDouble() - 0.5, 1.8 + random.nextDouble() * 2.6, random.nextDouble() - 0.5);
				continue;
			}
			level.addParticle(ParticleTypes.SPLASH, map.originX + (cell % row + random.nextDouble()) * 0.5, up + 0.1,
					map.originZ + (cell / row + random.nextDouble()) * 0.5, 0.0, 0.12 + random.nextDouble() * 0.1, 0.0);
		}
	}
}
