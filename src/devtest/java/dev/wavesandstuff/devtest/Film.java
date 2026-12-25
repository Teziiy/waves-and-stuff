package dev.wavesandstuff.devtest;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Options;

/**
 * Shoots the clips for the mod's page from a script, one command a line. Run it with {@code branding/capture/film.sh}.
 *
 * <pre>
 * world SEED|flat            new world (flat is the superflat test world)
 * cmd COMMAND                any game command, as the server
 * config {json}              the mod's settings, applied live
 * cove                       builds the set, sea to the east
 * letters X Y Z TALL BLOCK READING_DIRECTION ROW/ROW/...
 * sync TICK                  waits for a moment on the mod's clock; a wave is due every 180
 * phase 0-179                waits for the next time the waves are at this point of their round
 * wait TICKS
 * view TICKS                 render distance and time for chunks to arrive
 * third on|off               show the player
 * follow on|off              the camera rides along with the player, measured from their feet
 * clock FROM TO              the time of day runs during the next shot
 * at FRAME cmd|hold|release|look ...   something that happens during the next shot
 * track NAME TICKS           writes down where the player is every tick, cues by tick; no pictures
 * shot NAME FRAMES TICKS_PER_FRAME x,y,z,yaw,pitch,fov [x,y,z,yaw,pitch,fov ...]
 * </pre>
 */
public final class Film {
	/** x, y, z, yaw, pitch, field of view; null leaves the camera to the player. */
	public static volatile double[] camera;

	/** While a picture is being taken no time passes in the game. */
	public static volatile boolean still;

	private record Cue(int frame, String what) {
	}

	/** Time of day at the start and end of the next shot, or null to stand still. */
	private static double[] clock;

	/** The camera rides along with the player: x, y, z are measured from their feet. */
	private static boolean follow;

	private Film() {
	}

	static void run(ClientGameTestContext context, Path script) {
		List<String> lines;
		try {
			lines = Files.readAllLines(script);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		TestSingleplayerContext world = null;
		List<Cue> cues = new ArrayList<>();
		context.runOnClient(client -> {
			client.options.renderDistance().set(Integer.getInteger("waves.film.view", 12));
			client.options.improvedTransparency().set(false);
			client.options.bobView().set(false);
			if (!client.gui.hud.isHidden()) {
				client.gui.hud.toggle();
			}
		});
		try {
			for (String line : lines) {
				line = line.strip();
				if (line.isEmpty() || line.startsWith("#")) {
					continue;
				}
				String[] word = line.split(" ", 2);
				String rest = word.length > 1 ? word[1].strip() : "";
				switch (word[0]) {
					case "world" -> {
						if (world != null) {
							world.close();
						}
						var builder = context.worldBuilder();
						if (!rest.equals("flat")) {
							builder = builder.setUseConsistentSettings(false).adjustSettings(settings -> {
								settings.setSeed(rest);
								settings.setWorldType(settings.getNormalPresetList().getFirst());
							});
						}
						world = builder.create();
						for (String rule : new String[] {"spawn_mobs false", "advance_time false", "advance_weather false", "send_command_feedback false",
								"max_block_modifications 2000000"}) {
							world.getServer().runCommand("gamerule " + rule);
						}
						world.getServer().runCommand("gamemode spectator @a");
					}
					case "cove" -> {
						Cove.straight = rest.equals("straight");
						world.getServer().runCommand("tp @a %d 90 %d".formatted(Cove.X, Cove.Z));
						context.waitTicks(160);
						world.getServer().runOnServer(server -> Cove.build(server.overworld()));
						for (int x = Cove.X - 90; x < Cove.X + 110; x += 32) {
							for (int z = Cove.Z - 90; z < Cove.Z + 110; z += 32) {
								world.getServer().runCommand("fillbiome %d 40 %d %d 100 %d minecraft:%s".formatted(x, z, x + 31, z + 31, "warm_ocean"));
							}
						}
						// Still water inland and green grass, but the sea stays sea
						world.getServer().runCommand("fillbiome %d 40 %d %d 100 %d minecraft:sparse_jungle".formatted(Cove.X - 62, Cove.Z - 62, Cove.X - 17, Cove.Z - 20));
						world.getServer().runCommand("fillbiome %d 40 %d %d 100 %d minecraft:sparse_jungle".formatted(Cove.X - 62, Cove.Z - 19, Cove.X - 17, Cove.Z + 20));
						world.getServer().runCommand("fillbiome %d 40 %d %d 100 %d minecraft:sparse_jungle".formatted(Cove.X - 62, Cove.Z + 21, Cove.X - 17, Cove.Z + 62));
						context.waitTicks(200);
					}
					case "letters" -> {
						// letters X Y Z TALL BLOCK north|south|east|west ROW/ROW/...
						String[] v = rest.split(" +", 7);
						world.getServer().runOnServer(server -> Cove.letters(server.overworld(), Integer.parseInt(v[0]), Integer.parseInt(v[1]), Integer.parseInt(v[2]),
								Integer.parseInt(v[3]), net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(net.minecraft.resources.Identifier.withDefaultNamespace(v[4])),
								net.minecraft.core.Direction.valueOf(v[5].toUpperCase(java.util.Locale.ROOT)), v[6].split("/")));
						context.waitTicks(20);
					}
					// The next time the waves are this far into their 180-tick round
					case "phase" -> context.waitTicks(Math.floorMod(Integer.parseInt(rest) - clock(context), 180));
					case "sync" -> sync(context, Integer.parseInt(rest));
					case "scout" -> scout(context, world, Integer.parseInt(rest));
					case "cmd" -> world.getServer().runCommand(rest);
					case "config" -> {
						try {
							Files.writeString(FabricLoader.getInstance().getConfigDir().resolve("waves-and-stuff.json"), rest);
						} catch (IOException e) {
							throw new UncheckedIOException(e);
						}
						context.waitTicks(45);
					}
					case "wait" -> context.waitTicks(Integer.parseInt(rest));
					case "third" -> context.runOnClient(client -> client.options.setCameraType(rest.equals("on") ? CameraType.THIRD_PERSON_BACK : CameraType.FIRST_PERSON));
					case "at" -> {
						String[] cue = rest.split(" ", 2);
						cues.add(new Cue(Integer.parseInt(cue[0]), cue[1]));
					}
					case "follow" -> follow = rest.equals("on");
					case "clock" -> clock = java.util.Arrays.stream(rest.split(" +")).mapToDouble(Double::parseDouble).toArray();
					case "free" -> camera = null;
					case "track" -> {
						String[] v = rest.split(" +");
						track(context, world, v[0], Integer.parseInt(v[1]), cues);
						cues.clear();
					}
					case "shot" -> {
						shoot(context, world, rest.split(" +"), cues);
						cues.clear();
					}
					default -> throw new IllegalArgumentException("Unknown line: " + line);
				}
			}
		} finally {
			camera = null;
			if (world != null) {
				world.close();
			}
		}
	}

	private static void shoot(ClientGameTestContext context, TestSingleplayerContext world, String[] arg, List<Cue> cues) {
		String name = arg[0];
		int frames = Integer.parseInt(arg[1]);
		double step = Double.parseDouble(arg[2]);
		double[][] keys = new double[arg.length - 3][];
		for (int i = 0; i < keys.length; i++) {
			String[] v = arg[i + 3].split(",");
			keys[i] = new double[6];
			for (int k = 0; k < 6; k++) {
				keys[i][k] = Double.parseDouble(v[k]);
			}
		}
		Path folder = FabricLoader.getInstance().getGameDir().resolve("film").resolve(name);
		try {
			Files.createDirectories(folder);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		camera = keys[0];
		context.waitTicks(2);
		int done = 0;
		int began = clock(context);
		for (int i = 0; i < frames; i++) {
			double t = i * step;
			while (done < (int) t) {
				context.waitTick();
				done++;
			}
			if (clock != null) {
				world.getServer().runCommand("time set " + (int) (clock[0] + (clock[1] - clock[0]) * i / frames));
			}
			for (Cue cue : cues) {
				if (cue.frame == i) {
					act(context, world, cue.what);
				}
			}
			camera = between(keys, frames < 2 ? 0 : i / (double) (frames - 1));
			if (follow) {
				float part = (float) (t - done);
				double[] at = camera.clone();
				context.runOnClient(client -> {
					var feet = client.player.getPosition(part);
					at[0] += feet.x;
					at[1] += feet.y;
					at[2] += feet.z;
				});
				camera = at;
			}
			settle(context);
			still = true;
			context.takeScreenshot(TestScreenshotOptions.of("%04d".formatted(i)).disableCounterPrefix().withDeltaTicks((float) (t - done)).withDestinationDir(folder));
			still = false;
		}
		System.out.println("FILM_TICKS " + name + ": " + frames + " frames, meant " + (int) ((frames - 1) * step) + ", took " + (clock(context) - began));
		clock = null;
	}

	/** Position to the last bit, speed, and whether the legs are in a wave. Also runs without the mod, to compare. */
	private static void track(ClientGameTestContext context, TestSingleplayerContext world, String name, int ticks, List<Cue> cues) {
		List<String> out = new ArrayList<>();
		int[] waves = new int[1];
		for (int i = 0; i < ticks; i++) {
			for (Cue cue : cues) {
				if (cue.frame == i) {
					act(context, world, cue.what);
				}
			}
			context.waitTick();
			context.runOnClient(client -> {
				var at = client.player.position();
				var speed = client.player.getDeltaMovement();
				boolean in = false;
				try {
					in = (Boolean) Class.forName("dev.wavesandstuff.WavesAndStuff").getMethod("inWave", net.minecraft.world.entity.player.Player.class).invoke(null, client.player);
				} catch (ReflectiveOperationException e) {
					// Switched off for this run
				}
				waves[0] += in ? 1 : 0;
				out.add(at.x + " " + at.y + " " + at.z + " " + speed.x + " " + speed.y + " " + speed.z);
			});
		}
		try {
			Files.write(FabricLoader.getInstance().getGameDir().resolve("track_" + name + ".txt"), out);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		System.out.println("FILM_TRACK " + name + " " + ticks + " ticks, in a wave for " + waves[0] + ", ended at " + out.getLast());
	}

	/**
	 * The waves are worked out beside the game, a frame ahead. Waits for that, or now and then a picture would show the
	 * same water as the one before it, and the next would jump.
	 */
	private static void settle(ClientGameTestContext context) {
		context.runOnClient(client -> {
			try {
				Class<?> mod = Class.forName("dev.wavesandstuff.WavesAndStuff");
				var instance = mod.getDeclaredField("instance");
				var building = mod.getDeclaredField("building");
				var last = mod.getDeclaredField("lastBuild");
				instance.setAccessible(true);
				building.setAccessible(true);
				last.setAccessible(true);
				Object it = instance.get(null);
				if (building.get(it) instanceof java.util.concurrent.CompletableFuture<?> job) {
					job.join();
				}
				last.set(it, 0L);
			} catch (ReflectiveOperationException e) {
				throw new IllegalStateException(e);
			}
		});
	}

	/** Waits for this moment on the mod's own clock, so two runs show the very same waves. */
	private static void sync(ClientGameTestContext context, int until) {
		int now = clock(context);
		if (now > until) {
			throw new IllegalStateException("Already at " + now + ", past " + until);
		}
		System.out.println("FILM_SYNC from " + now + " to " + until);
		context.waitTicks(until - now);
	}

	private static int clock(ClientGameTestContext context) {
		return context.computeOnClient(client -> {
			try {
				Class<?> mod = Class.forName("dev.wavesandstuff.WavesAndStuff");
				var instance = mod.getDeclaredField("instance");
				var ticks = mod.getDeclaredField("ticks");
				instance.setAccessible(true);
				ticks.setAccessible(true);
				return ((Number) ticks.get(instance.get(null))).intValue();
			} catch (ReflectiveOperationException e) {
				throw new IllegalStateException(e);
			}
		});
	}

	private static void act(ClientGameTestContext context, TestSingleplayerContext world, String what) {
		String[] word = what.split(" ", 2);
		switch (word[0]) {
			case "cmd" -> world.getServer().runCommand(word[1]);
			case "hold" -> context.getInput().holdKey(key(word[1]));
			case "release" -> context.getInput().releaseKey(key(word[1]));
			case "press" -> context.getInput().pressKey(key(word[1]));
			case "look" -> {
				String[] v = word[1].split(",");
				context.getInput().lookAt(Float.parseFloat(v[0]), Float.parseFloat(v[1]));
			}
			default -> throw new IllegalArgumentException("Unknown cue: " + what);
		}
	}

	private static Function<Options, KeyMapping> key(String name) {
		return switch (name) {
			case "forward" -> o -> o.keyUp;
			case "back" -> o -> o.keyDown;
			case "left" -> o -> o.keyLeft;
			case "right" -> o -> o.keyRight;
			case "jump" -> o -> o.keyJump;
			case "sprint" -> o -> o.keySprint;
			case "sneak" -> o -> o.keyShift;
			case "use" -> o -> o.keyUse;
			case "attack" -> o -> o.keyAttack;
			default -> throw new IllegalArgumentException("Unknown key: " + name);
		};
	}

	/** A smooth path through the marks, easing in and out at the ends. */
	private static double[] between(double[][] keys, double t) {
		if (keys.length == 1) {
			return keys[0];
		}
		t = t * t * (3 - 2 * t) * 0.6 + t * 0.4;
		double at = Math.min(t * (keys.length - 1), keys.length - 1 - 1e-9);
		int i = (int) at;
		double f = at - i;
		double[] out = new double[6];
		for (int k = 0; k < 6; k++) {
			double a = keys[Math.max(0, i - 1)][k];
			double b = keys[i][k];
			double c = keys[i + 1][k];
			double d = keys[Math.min(keys.length - 1, i + 2)][k];
			out[k] = b + 0.5 * f * (c - a + f * (2 * a - 5 * b + 4 * c - d + f * (3 * (b - c) + d - a)));
		}
		return out;
	}

	/** Photographs a few generated beaches from above, to choose where to film. */
	private static void scout(ClientGameTestContext context, TestSingleplayerContext world, int spots) {
		for (int spot = 0; spot < spots; spot++) {
			int start = spot * 1100;
			String where = world.getServer().computeOnServer(server -> WaveTest.beach(server.overworld(), start));
			System.out.println("FILM_SPOT " + spot + " " + where);
			if (where == null) {
				continue;
			}
			String[] p = where.split(";")[0].split(" ");
			double x = Double.parseDouble(p[0]);
			double z = Double.parseDouble(p[2]);
			double yaw = Double.parseDouble(p[3]) - 35;
			world.getServer().runCommand("tp @a %.1f 80 %.1f".formatted(x, z));
			context.waitTicks(200);
			String seed = System.getProperty("waves.film.tag", "");
			double r = Math.toRadians(yaw);
			String[][] views = {{"high", "%.1f,96,%.1f,%.1f,55,70".formatted(x + Math.sin(r) * 22, z - Math.cos(r) * 22, yaw)},
					{"eye", "%.1f,66,%.1f,%.1f,10,70".formatted(x + Math.sin(r + 1) * 9, z - Math.cos(r + 1) * 9, yaw + 50)}};
			for (String[] v : views) {
				shoot(context, world, ("scout/" + seed + "_" + spot + v[0] + " 1 1 " + v[1]).split(" "), List.of());
			}
		}
	}
}
