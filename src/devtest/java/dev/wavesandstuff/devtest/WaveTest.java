package dev.wavesandstuff.devtest;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Builds a stretch of coast and photographs it through a couple of wave cycles. */
public final class WaveTest implements FabricClientGameTest {
	private static final int SEA = -50;
	private static final int SHOTS = Integer.getInteger("waves.test.shots", 20);

	@Override
	public void runTest(ClientGameTestContext context) {
		boolean shaders = Boolean.getBoolean("waves.test.shaders");
		String tag = shaders ? "iris_" : "vanilla_";
		context.runOnClient(client -> {
			client.options.renderDistance().set(8);
		});
		if (Boolean.getBoolean("waves.test.settings")) {
			SettingsTest.run(context);
			return;
		}
		String film = System.getProperty("waves.film");
		if (film != null) {
			Film.run(context, java.nio.file.Path.of(film));
			return;
		}
		if (Boolean.getBoolean("waves.test.natural")) {
			natural(context, tag);
			return;
		}
		try (var world = context.worldBuilder().create()) {
			world.getServer().runCommand("gamemode spectator @a");
			world.getServer().runCommand("time set 3500");
			world.getServer().runCommand("tp @a -9 -44 2 -75 24");
			context.waitTicks(40);
			world.getServer().runOnServer(server -> {
				var level = server.overworld();
				var pos = new BlockPos.MutableBlockPos();
				for (int x = -64; x <= 64; x++) {
					for (int z = -64; z <= 64; z++) {
						int top = height(x, z);
						boolean rim = Math.abs(x) == 64 || Math.abs(z) == 64;
						for (int y = -63; y <= Math.max(SEA, top); y++) {
							BlockState state = rim ? Blocks.STONE.defaultBlockState()
									: y > top ? Blocks.WATER.defaultBlockState()
									: top > SEA + 3 ? Blocks.STONE.defaultBlockState() : Blocks.SANDSTONE.defaultBlockState();
							if (!rim && y == top && top <= SEA + 3) {
								state = Blocks.SAND.defaultBlockState();
							}
							level.setBlock(pos.set(x, y, z), state, 2);
						}
					}
				}
			});
			// Ocean biome on the seaward side only; the lake and the river's inland end stay plains.
			world.getServer().runCommand("gamerule max_block_modifications 1000000");
			world.getServer().runCommand("fillbiome 8 -60 -64 64 -40 64 minecraft:ocean");
			context.waitTicks(160);
			if (shaders) {
				context.waitTicks(100);
			}
			context.runOnClient(client -> client.getSoundManager().addListener(
						(sound, event, range, loaded) -> System.out.println("WAVES_SOUND " + sound.getIdentifier())));
			if (Boolean.getBoolean("waves.test.look")) {
				// What a player on the beach sees.
				// Skip the dry start.
				String only = System.getProperty("waves.test.views", "");
				String[][] views = {{"sea", "-12 -49 -14 -70 18"}, {"along", "-8 -49 -23 -15 14"}, {"feet", "-12 -49 -15 -90 50"},
						{"terrace", "-17 -48 -12 -100 20"}, {"above", "2 -44 -15 100 32"}};
				for (String[] v : views) {
					if (!only.isEmpty() && !only.contains(v[0])) {
						continue;
					}
					world.getServer().runCommand("tp @a " + v[1]);
					context.waitTicks(20);
					for (int i = 0; i < 16; i++) {
						context.takeScreenshot(tag + v[0] + "_%02d".formatted(i));
						context.waitTicks(12);
					}
				}
				return;
			}
			if (Boolean.getBoolean("waves.test.fps")) {
				context.runOnClient(client -> {
					client.options.inactivityFpsLimit().set(net.minecraft.client.InactivityFpsLimit.MINIMIZED);
					client.options.framerateLimit().set(260);
					client.options.enableVsync().set(false);
				});
				world.getServer().runCommand("tp @a -12 -49 -14 -70 18");
				context.waitTicks(100);
				StringBuilder seen = new StringBuilder();
				for (int i = 0; i < 18; i++) {
					context.waitTicks(20);
					int fps = context.computeOnClient(client -> client.getFps());
					seen.append(" " + fps);
				}
				System.out.println("WAVES_FPS" + seen);
				return;
			}
			if (Boolean.getBoolean("waves.test.dive")) {
				// Below the surface looking up and out, level with it, and bobbing in the break.
				view(context, world, tag + "deep_", "8 -55.5 -14 90 -35");
				view(context, world, tag + "under_", "2 -51.2 -14 100 -8");
				view(context, world, tag + "level_", "-1 -51.55 -14 -80 0");
				view(context, world, tag + "seabed_", "14 -54 -10 -60 -50");
				view(context, world, tag + "swim_", "3 -50.55 -14 -80 0");
				view(context, world, tag + "swimin_", "3 -50.55 -14 100 5");
				return;
			}
			if (Boolean.getBoolean("waves.test.drain")) {
				if (!shaders) {
					context.runOnClient(client -> client.options.improvedTransparency().set(false));
				}
				for (String command : System.getProperty("waves.test.run", "").split(";")) {
					if (!command.isEmpty()) {
						world.getServer().runCommand(command.replace(',', ' '));
					}
				}
				world.getServer().runCommand("tp @a " + System.getProperty("waves.test.from", "4 -44 -16 100 38").replace(',', ' '));
				context.waitTicks(120);
				for (int i = 0; i < Integer.getInteger("waves.test.film", 200); i++) {
					context.takeScreenshot(tag + "film_%03d".formatted(i));
					context.waitTicks(2);
				}
				return;
			}
			for (int i = 0; i < SHOTS; i++) {
				context.takeScreenshot(tag + "a_%02d".formatted(i));
				context.waitTicks(12);
			}
			if (!shaders) {
				context.runOnClient(client -> client.options.improvedTransparency().set(true));
			}
			world.getServer().runCommand("tp @a 1 -47.4 -14 -140 22");
			context.waitTicks(40);
			for (int i = 0; i < SHOTS; i++) {
				context.takeScreenshot(tag + "b_%02d".formatted(i));
				context.waitTicks(10);
			}
			world.getServer().runCommand("tp @a -6 -48.3 8 -125 12");
			context.waitTicks(40);
			for (int i = 0; i < SHOTS; i++) {
				context.takeScreenshot(tag + "c_%02d".formatted(i));
				context.waitTicks(10);
			}
			// A wall two blocks inland, a lone post, and the beach around them.
			world.getServer().runCommand("fill -11 -49 -24 -11 -49 -14 minecraft:stone_bricks");
			world.getServer().runCommand("setblock -8 -49 -11 minecraft:gold_block");
			view(context, world, tag + "wall_", "0 -44 -15 100 32");
			// Every other tick through one whole wave, to catch flicker.
			for (int i = 0; i < SHOTS * 5; i++) {
				context.takeScreenshot(tag + "drain_%03d".formatted(i));
				context.waitTicks(2);
			}
			view(context, world, tag + "cliff_", "15 -44 17 45 25");
			view(context, world, tag + "lake_", "-38 -36 -19 180 42");
			view(context, world, tag + "river_", "-24 -34 14 -90 50");
			context.runOnClient(client -> {
				client.options.framerateLimit().set(260);
				client.options.enableVsync().set(false);
			});
			for (int i = 0; i < 8; i++) {
				context.waitTicks(40);
				context.runOnClient(client -> System.out.println("WAVES_FPS " + client.getFps()));
			}
			for (int i = 0; i < Integer.getInteger("waves.test.resizes", 0); i++) {
				boolean big = i % 2 == 0;
				context.runOnClient(client -> client.getWindow().setWindowed(big ? 1600 : 854, big ? 900 : 480));
				context.waitTicks(30);
				System.out.println("WAVES_RESIZED " + i);
			}
		}
	}

	/** Beaches as the game generates them. */
	private static void natural(ClientGameTestContext context, String tag) {
		String seed = System.getProperty("waves.test.seed", "26");
		try (var world = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(settings -> {
			settings.setSeed(seed);
			settings.setWorldType(settings.getNormalPresetList().getFirst());
		}).create()) {
			world.getServer().runCommand("gamemode spectator @a");
			world.getServer().runCommand("gamerule spawn_mobs false");
			world.getServer().runCommand("time set 3500");
			context.runOnClient(client -> client.getSoundManager().addListener(
					(sound, event, range, loaded) -> System.out.println("WAVES_SOUND " + sound.getIdentifier())));
			for (int spot = 0; spot < Integer.getInteger("waves.test.spots", 2); spot++) {
				int start = spot * 900;
				String where = world.getServer().computeOnServer(server -> beach(server.overworld(), start));
				System.out.println("WAVES_SPOT " + spot + " " + where);
				if (where == null) {
					continue;
				}
				String[] at = where.split(";");
				for (int v = 0; v < at.length; v++) {
					world.getServer().runCommand("tp @a " + at[v]);
					context.waitTicks(v == 0 ? 160 : 20);
					for (int i = 0; i < 16; i++) {
						context.takeScreenshot(tag + "nat" + spot + (v == 0 ? "eye" : "top") + "_%02d".formatted(i));
						context.waitTicks(12);
					}
				}
			}
		}
	}

	/** Somewhere to stand on a beach, facing the sea, and a spot above it looking down. */
	static String beach(net.minecraft.server.level.ServerLevel level, int start) {
		var found = level.findClosestBiome3d(b -> b.is(net.minecraft.world.level.biome.Biomes.BEACH), new BlockPos(start, 63, start), 3200, 32, 64);
		if (found == null) {
			return null;
		}
		BlockPos near = found.getFirst();
		var type = net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES;
		int best = 0;
		String where = null;
		for (int x = near.getX() - 40; x <= near.getX() + 40; x += 2) {
			for (int z = near.getZ() - 40; z <= near.getZ() + 40; z += 2) {
				level.getChunk(x >> 4, z >> 4);
				if (level.getHeight(type, x, z) != 63 || !level.getFluidState(new BlockPos(x, 62, z)).isEmpty()) {
					continue;
				}
				double sx = 0;
				double sz = 0;
				int sea = 0;
				int land = 0;
				for (int dx = -14; dx <= 14; dx += 2) {
					for (int dz = -14; dz <= 14; dz += 2) {
						level.getChunk(x + dx >> 4, z + dz >> 4);
						boolean water = !level.getFluidState(new BlockPos(x + dx, 62, z + dz)).isEmpty();
						if (water) {
							sea++;
							sx += dx;
							sz += dz;
						} else if (level.getHeight(type, x + dx, z + dz) == 63) {
							land++;
						}
					}
				}
				int score = Math.min(sea, 120) + Math.min(land, 70);
				if (score > best && sea > 60 && land > 12) {
					best = score;
					double yaw = Math.toDegrees(Math.atan2(-sx, sz));
					double l = Math.hypot(sx, sz);
					where = "%d.5 63 %d.5 %.0f 16;%.1f 71 %.1f %.0f 40".formatted(x, z, yaw + 35, x + sx / l * 7, z + sz / l * 7, yaw + 180);
				}
			}
		}
		return where;
	}

	private static void view(ClientGameTestContext context, net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext world,
			String name, String where) {
		world.getServer().runCommand("tp @a " + where);
		context.waitTicks(60);
		for (int i = 0; i < SHOTS; i++) {
			context.takeScreenshot(name + "%02d".formatted(i));
			context.waitTicks(10);
		}
	}

	/** Land to the west, sea to the east: a beach with a cove, a low terrace, a cliff and an inland pond. */
	private static int height(int x, int z) {
		double coast = 6 * Math.sin(z / 11.0) + 3 * Math.sin(z / 5.0 + 1);
		double d = x - coast;
		// Big enough that the first version put surf on it.
		if (Math.hypot(x + 38, z + 36) < 15) {
			return SEA - 3;
		}
		if (z > 8 && z < 20 && x < 20) {
			return SEA - 3;
		}
		if (z > 22) {
			return d < 0 ? SEA + 7 : SEA - 6;
		}
		if (d < 0) {
			return d > -7 ? SEA : d > -14 ? SEA + 1 : d > -20 ? SEA + 2 : SEA + 3;
		}
		return Math.max(-62, (int) (SEA - 1 - d * 0.45));
	}
}
