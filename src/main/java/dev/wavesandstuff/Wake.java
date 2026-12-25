package dev.wavesandstuff;

import java.util.List;

/**
 * What players do to the water at one moment: the foam their steps have left, and where they stand.
 *
 * <p>Foam stays where a foot stirred it up and only opens out and thins from there. Foam that travelled along with
 * the runner would switch pixels on and off too quickly and flicker.
 */
record Wake(List<Mark> marks, List<Body> bodies) {
	static final Wake NONE = new Wake(List.of(), List.of());

	/** Someone standing or moving in the water. Speed in blocks a second. */
	record Body(int id, double x, double z, float speedX, float speedZ) {
	}

	/**
	 * A patch of stirred-up water.
	 *
	 * @param born   on the mod's clock, in seconds
	 * @param size   about 0.5 for a shuffle, 1 for a running step, more for a jump
	 * @param driftX blocks a second it is carried off at to begin with
	 */
	record Mark(double x, double z, double born, float size, float driftX, float driftZ) {
		float life() {
			return 1.1F + 0.7F * Math.min(size, 1.6F);
		}

		boolean gone(double now) {
			return now - born >= life();
		}

		/** No foam of this mark is ever further from where it started than this. */
		float extent() {
			return 0.7F + 0.55F * size + 0.5F * (float) Math.hypot(driftX, driftZ);
		}

		/** Share of the water that is white at this spot, 0 to 1. */
		float cover(double px, double pz, double now) {
			float age = (float) (now - born);
			float life = life();
			if (age <= 0.0F || age >= life) {
				return 0.0F;
			}
			float carried = (1.0F - (float) Math.exp(-2.0F * age)) * 0.5F;
			float dx = (float) (px - x) - driftX * carried;
			float dz = (float) (pz - z) - driftZ * carried;
			float d2 = dx * dx + dz * dz;
			// Out at once: a runner is a block further on after a fifth of a second.
			float radius = 0.16F + 0.52F * size * (1.0F - (float) Math.exp(-6.0F * age));
			float width = 0.13F + 0.10F * age;
			if (d2 > (radius + 2.5F * width) * (radius + 2.5F * width)) {
				return 0.0F;
			}
			float d = (float) Math.sqrt(d2);
			float q = (d - radius) / width;
			float ring = 0.95F * (float) Math.exp(-q * q) * (1.0F - ShoreScanner.smooth(0.25F * life, 0.85F * life, age));
			float within = 0.66F * (1.0F - ShoreScanner.smooth(radius - 0.12F, radius + 0.08F, d)) * (1.0F - ShoreScanner.smooth(0.08F * life, 0.9F * life, age));
			return Math.max(ring, within) * Math.min(1.0F, age / 0.05F) * Math.min(1.0F, 0.55F + 0.45F * size);
		}
	}

	/** White water where a current parts around someone's legs. {@code rush} is how strongly, 0 to 1. */
	static float collar(double dx, double dz, float rush) {
		float q = ((float) Math.sqrt(dx * dx + dz * dz) - 0.30F) / 0.13F;
		return 0.92F * rush * (float) Math.exp(-q * q);
	}
}
