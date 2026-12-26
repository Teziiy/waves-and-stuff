package dev.wavesandstuff;

import dev.waterandstuff.api.WaterSurfaces;
import java.nio.ByteBuffer;
import java.util.function.Consumer;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Everything that touches Water & Stuff. While that mod draws the game's water, it draws the waves too, as part of the
 * same surface; we only tell it their shape. {@link Impl} is only loaded when it is installed.
 */
final class WaterCompat {
	/** What we hand over each frame. */
	interface Shore {
		void sea(int originX, int originZ, int corners, float[] top, float[] rest, float[] shore);

		void pixels(int blocks, ByteBuffer pixels, long stamp);

		void film(float x, float y, float z, float normalX, float normalZ, int tint, int light, boolean whole);
	}

	private static boolean present = FabricLoader.getInstance().isModLoaded("water-and-stuff");

	private static boolean tints = present;

	private WaterCompat() {
	}

	static void init(Consumer<Shore> waves) {
		if (present) {
			try {
				Impl.init(waves);
			} catch (LinkageError e) {
				present = false;
				WavesAndStuff.LOGGER.warn("This version of Water & Stuff cannot draw our waves; they will look like normal water", e);
			}
		}
	}

	/** Whether Water & Stuff draws the waves right now. It can be switched off while playing. */
	static boolean active() {
		return present && Impl.active();
	}

	/** The colour water of this biome gets. Under a shader pack we draw the waves, in the colour picked in Water & Stuff. */
	static int tint(int biome) {
		if (tints) {
			try {
				return Impl.tint(biome);
			} catch (LinkageError e) {
				tints = false; // an older Water & Stuff
			}
		}
		return biome;
	}

	/** One droplet, in blocks per second. */
	static void droplet(double x, double y, double z, double speedX, double speedY, double speedZ) {
		Impl.droplet(x, y, z, speedX, speedY, speedZ);
	}

	private static final class Impl {
		static void init(Consumer<Shore> waves) {
			WaterSurfaces.register(shore -> waves.accept(new Shore() {
				@Override
				public void sea(int originX, int originZ, int corners, float[] top, float[] rest, float[] distance) {
					shore.sea(originX, originZ, corners, top, rest, distance);
				}

				@Override
				public void pixels(int blocks, ByteBuffer pixels, long stamp) {
					shore.pixels(blocks, pixels, stamp);
				}

				@Override
				public void film(float x, float y, float z, float normalX, float normalZ, int tint, int light, boolean whole) {
					shore.film(x, y, z, normalX, normalZ, tint, light, whole);
				}
			}));
		}

		static boolean active() {
			return WaterSurfaces.active();
		}

		static int tint(int biome) {
			return WaterSurfaces.tint(biome);
		}

		static void droplet(double x, double y, double z, double speedX, double speedY, double speedZ) {
			WaterSurfaces.droplet(x, y, z, (float) speedX, (float) speedY, (float) speedZ);
		}
	}
}
