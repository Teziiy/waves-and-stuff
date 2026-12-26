package dev.waterandstuff.api;

import java.nio.ByteBuffer;

/**
 * The part of Water & Stuff that {@code WaterCompat} talks to, only here so this project compiles without it.
 * Never shipped: in the game the real class from Water & Stuff is used.
 */
public final class WaterSurfaces {
	@FunctionalInterface
	public interface Guest {
		void describe(Shore shore);
	}

	public interface Shore {
		void sea(int originX, int originZ, int corners, float[] top, float[] rest, float[] shore);

		void pixels(int blocks, ByteBuffer pixels, long stamp);

		void film(float x, float y, float z, float normalX, float normalZ, int tint, int light, boolean whole);
	}

	private WaterSurfaces() {
	}

	public static native boolean active();

	public static native int tint(int biome);

	public static native void register(Guest guest);

	public static native void droplet(double x, double y, double z, float speedX, float speedY, float speedZ);
}
