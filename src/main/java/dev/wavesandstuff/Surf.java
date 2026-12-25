package dev.wavesandstuff;

/** The open-water swell that feeds the simulation, as pure functions of shore distance and time. */
final class Surf {
	static final float START = 11.0F;
	static final float TRAVEL = 6.0F;
	/** The flow can bring a wave in a little ahead of time. */
	private static final float EARLY = 1.6F;
	private static final float CLEAR = 0.6F;
	private static final float DRAIN_START = 2.5F;
	private static final float DRAIN = 4.4F;
	/** Share of its average pace at which the water sets off back to the sea; it gathers speed from there. */
	private static final float EASE = 0.6F;
	/** The ragged edge can put a spot this much further from the sea than it is. */
	private static final float RAGGED = 0.9F;
	/** How much further from the sea the most sheltered spots count as being, in blocks. */
	private static final float SHELTER = 9.0F;
	/** Somewhere the water never gets. */
	private static final float NEVER = 9.0F;
	static final float SPEED = START / TRAVEL;

	/** The crest has gone flat by this distance inland. */
	private static final float SPENT = -3.2F;

	private Surf() {
	}

	/** Size of wave {@code k} here, 0.56 to 1. Neighbouring stretches of coast get different sets. */
	static float size(long k, float variety) {
		double a = Math.sin(k * 2.399 + variety * 6.2832);
		return 0.78F + 0.22F * (float) a;
	}

	/**
	 * How much of a wave the sea is here: 0 where it lies flat between waves, out at sea or up a river, 1 where one is
	 * passing. Ripples running back off the beach stay below the lower bound.
	 */
	static float passing(float raised, float waveHeight) {
		float scale = Math.max(0.2F, waveHeight / 0.8F);
		return ShoreScanner.smooth(0.15F * scale, 0.30F * scale, raised);
	}

	/** Seconds since the current wave was due to land here: from just before it arrives until the sand is bare again. */
	static float landed(double time, double period, float phase) {
		double since = (time - phase * period - TRAVEL + EARLY) % period;
		return (float) (since < 0.0 ? since + period : since) - EARLY;
	}

	/** Which wave that is. */
	static long wave(double time, double period, float phase) {
		return (long) Math.floor((time - phase * period - TRAVEL + EARLY) / period);
	}

	/**
	 * Seconds since this spot drained; negative while still wet. The water's edge draws back from the far end to the
	 * sea. Only ever counts up during a wave, so nothing that has dried can turn wet again.
	 *
	 * @param far how far up this is, from {@link #far}
	 */
	static float drained(float far, float landed, double period) {
		// Short gaps between waves drain faster, so each one is gone before the next.
		float pace = (float) Math.min(1.0, (period - EARLY - CLEAR) / (DRAIN_START + DRAIN));
		float left = 1.0F - far;
		// It hangs for a moment at its furthest and sets off gently, or it looks snatched back.
		float gone = left < 0.0F ? left : (float) (Math.sqrt(EASE * EASE + 4.0F * (1.0F - EASE) * left) - EASE) / (2.0F * (1.0F - EASE));
		return landed - pace * (DRAIN_START + gone * DRAIN);
	}

	/**
	 * Place between the sea, 0, and the furthest the water gets, 1.
	 *
	 * @param inland distance from the sea. Shift it to make the edge ragged, but by less than the distance over which
	 *               the shift changes, or sand opens up in the middle of the water
	 * @param room   distance from the sea to whatever stops the water here
	 * @param aside  from {@link #aside}
	 * @return more than 1.3 where the wave has died out before it could get here. The flow alone would come to rest
	 *         along the rows of its grid, in a straight cut.
	 */
	static float far(float inland, float room, float aside, float reach) {
		float whole = Math.max(1.0F, reach) + RAGGED;
		float far = inland / Math.clamp(room + RAGGED, 1.0F, whole) + aside / whole;
		float open = 1.0F - aside / SHELTER;
		return far > 1.04F + 0.3F * open * open ? NEVER : Math.clamp(far, 0.0F, 1.3F);
	}

	/** How far up the beach a wave of this size gets. Small ones hardly fall short of big ones. */
	static float reach(float spill, float size) {
		return spill * (0.86F + 0.34F * size);
	}

	/**
	 * Extra distance inland that a sheltered spot counts as having. The end of a wave, where it fades out along the
	 * coast, drains first, so the water's edge curves down to the sea there instead of stopping at a straight cut.
	 */
	static float aside(float strength) {
		return SHELTER * (1.0F - Math.min(1.0F, strength));
	}

	/** How much of the sheet's thickness is left: it lies flat by the time it starts to drain. */
	static float thickness(float landed) {
		return 1.0F - ShoreScanner.smooth(1.5F, 3.1F, landed);
	}

	/** Fades the last specks before the next wave; 0 once everything about this wave can be forgotten. */
	static float memory(float landed, double period) {
		return Math.clamp((float) period - EARLY - 0.3F - landed, 0.0F, 1.0F);
	}

	/**
	 * Water raised above rest at distance s, for a wave of this age in seconds. A low, wide swell far out; it
	 * stands up and steepens as the bottom rises, then slumps as it runs onto the land.
	 */
	static float swell(float s, float age, float size) {
		float c = START - SPEED * age;
		if (age <= 0.0F || c < SPENT) {
			return 0.0F;
		}
		float height = ShoreScanner.smooth(START, 2.0F, c) * ShoreScanner.smooth(SPENT, 0.6F, c);
		float e = s - c;
		float near = ShoreScanner.smooth(7.0F, 1.0F, c);
		// Steeper towards the land, with a long back.
		float q = e / (e < 0.0F ? 1.9F - 0.8F * near : 2.7F);
		return q * q > 7.0F ? 0.0F : size * height * (float) Math.exp(-q * q);
	}

	/** White water on that wave: starts at the crest as it nears the shore, and covers its face as it tumbles over. */
	static float breaking(float s, float age, float size) {
		float c = START - SPEED * age;
		if (age <= 0.0F || c < SPENT) {
			return 0.0F;
		}
		float e = s - c;
		float over = ShoreScanner.smooth(4.6F, 1.0F, c);
		float q = (e + 0.45F * over) / (e < 0.0F ? 0.5F + 0.6F * over : 0.7F);
		return q * q > 6.0F ? 0.0F : over * (0.10F + 0.55F * size) * (float) Math.exp(-q * q);
	}
}
