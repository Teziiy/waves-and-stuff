package dev.wavesandstuff;

/** Small deterministic value noise; everything is a pure function of world position. */
final class Noise {
	private Noise() {
	}

	static float hash(int x, int z, int seed) {
		int h = x * 0x27D4EB2D ^ z * 0x165667B1 ^ seed * 0x9E3779B1;
		h = (h ^ h >>> 15) * 0x85EBCA6B;
		h = (h ^ h >>> 13) * 0xC2B2AE35;
		return ((h ^ h >>> 16) >>> 8) * (1.0F / 16777216.0F);
	}

	static float value(double x, double z, int seed) {
		int xi = (int) Math.floor(x);
		int zi = (int) Math.floor(z);
		float fx = (float) (x - xi);
		float fz = (float) (z - zi);
		fx = fx * fx * (3.0F - 2.0F * fx);
		fz = fz * fz * (3.0F - 2.0F * fz);
		float a = hash(xi, zi, seed);
		float b = hash(xi + 1, zi, seed);
		float c = hash(xi, zi + 1, seed);
		float d = hash(xi + 1, zi + 1, seed);
		return a + (b - a) * fx + (c - a + (a - b - c + d) * fx) * fz;
	}
}
