package dev.wavesandstuff;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

/** Plain JSON settings. The file is re-read whenever it is saved, so it can be tuned with the game open. */
public final class Config {
	public boolean enabled = true;
	/** Height of the biggest swell, in blocks. */
	public float waveHeight = 0.8F;
	/** Seconds between waves. */
	public float secondsBetweenWaves = 9.0F;
	/** How far water can slide over land, in blocks. */
	public float spillDistance = 6.0F;
	/** Amount of white water, 0 to 2. */
	public float foam = 1.0F;
	/** Radius around the player that gets waves, in blocks. */
	public int radius = 44;
	/** Droplets where waves hit walls and feet. */
	public boolean splashes = true;
	/** Foam around players' feet as they go through the waves. */
	public boolean footsteps = true;
	/** Silences the ground and water ambience Minecraft itself plays along the coast, which sounds like surf. */
	public boolean quietShore = true;

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("waves-and-stuff.json");
	/** Settings from when the mod was called Shorebreak. */
	private static final Path OLD_FILE = FILE.resolveSibling("shorebreak.json");
	private static volatile Config current = new Config();
	private static long lastModified;

	public static Config get() {
		return current;
	}

	public static void reloadIfChanged() {
		try {
			if (!Files.exists(FILE) && Files.exists(OLD_FILE)) {
				Files.copy(OLD_FILE, FILE);
			}
			if (!Files.exists(FILE)) {
				Files.writeString(FILE, GSON.toJson(current));
			}
			long modified = Files.getLastModifiedTime(FILE).toMillis();
			if (modified == lastModified) {
				return;
			}
			lastModified = modified;
			Config read = GSON.fromJson(Files.readString(FILE), Config.class);
			if (read != null) {
				read.clamp();
				current = read;
			}
		} catch (IOException | RuntimeException e) {
			WavesAndStuff.LOGGER.warn("Could not read {}; keeping the previous settings", FILE, e);
		}
	}

	/** Puts changed settings to use straight away. The waves are worked out on another thread, so they get their own copy. */
	static void use(Config changed) {
		current = changed.copy();
	}

	static void save() {
		try {
			Files.writeString(FILE, GSON.toJson(current));
			lastModified = Files.getLastModifiedTime(FILE).toMillis();
		} catch (IOException e) {
			WavesAndStuff.LOGGER.warn("Could not save {}", FILE, e);
		}
	}

	Config copy() {
		Config copy = new Config();
		copy.set(this);
		return copy;
	}

	void set(Config from) {
		enabled = from.enabled;
		waveHeight = from.waveHeight;
		secondsBetweenWaves = from.secondsBetweenWaves;
		spillDistance = from.spillDistance;
		foam = from.foam;
		radius = from.radius;
		splashes = from.splashes;
		footsteps = from.footsteps;
		quietShore = from.quietShore;
	}

	boolean same(Config other) {
		return GSON.toJson(this).equals(GSON.toJson(other));
	}

	static float round(float value) {
		return Math.round(value * 100.0F) / 100.0F;
	}

	/** 6 rather than 6.0. */
	static String plain(float value) {
		float rounded = round(value);
		return rounded == (int) rounded ? Integer.toString((int) rounded) : Float.toString(rounded);
	}

	private void clamp() {
		waveHeight = Math.clamp(waveHeight, 0.0F, 2.0F);
		secondsBetweenWaves = Math.clamp(secondsBetweenWaves, 7.0F, 60.0F);
		spillDistance = Math.clamp(spillDistance, 0.0F, 9.0F);
		foam = Math.clamp(foam, 0.0F, 2.0F);
		radius = Math.clamp(radius, 16, 80);
	}
}
