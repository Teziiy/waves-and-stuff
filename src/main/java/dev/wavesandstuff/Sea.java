package dev.wavesandstuff;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Owns the moving water: keeps the flow running, and hands it over when the map of the coast is refreshed. Worker thread only. */
final class Sea {
	/** How far the flow runs ahead of what is on screen, so there is always a next moment to blend towards. */
	private static final double AHEAD = 0.05;
	private static final int KEPT = 4;

	/** Heights at one moment, on half-block corners. */
	static final class Frame {
		final double time;
		/** Sea surface above rest. */
		final float[] raised;
		/** Water depth over land. */
		final float[] film;

		Frame(double time, float[] raised, float[] film) {
			this.time = time;
			this.raised = raised;
			this.film = film;
		}
	}

	ShoreMap map;
	Water water;
	private double time;
	/** Oldest first. */
	private Frame[] frames = new Frame[0];
	/** More fields on the same corners, for the newest frame only. */
	float[] foam;
	float[] wet;
	float[] peak;
	float[] churn;
	float[] damp;

	/** How strongly water streams past each player's legs, eased so it never jumps. */
	private final Map<Integer, Float> rush = new HashMap<>();
	/** Foam carried off from someone standing in a current. */
	private final List<Wake.Mark> trails = new ArrayList<>();
	/** Pixels for Water & Stuff. One set is on screen while the next is painted, and a third may still be on its way out. */
	private final ByteBuffer[] canvases = new ByteBuffer[3];
	private long painted;
	private double trailed;
	private double parted;

	SurfMask advance(ShoreMap next, double now, double camX, double camZ, Config config, Wake wake) {
		return advance(next, now, camX, camZ, config, wake, false);
	}

	/** @param paint whether Water & Stuff will draw the result, which wants pixels rather than rectangles */
	SurfMask advance(ShoreMap next, double now, double camX, double camZ, Config config, Wake wake, boolean paint) {
		if (next != map) {
			change(next);
		}
		double target = now + AHEAD;
		if (time < target - 1.0 || time > target + 1.0) {
			time = target - 2 * Water.STEP;
		}
		while (time < target) {
			time += Water.STEP;
			water.step(time, config.secondsBetweenWaves, config.waveHeight, config.spillDistance);
		}
		if (frames.length == 0 || frames[frames.length - 1].time < time) {
			Frame[] kept = new Frame[Math.min(KEPT, frames.length + 1)];
			System.arraycopy(frames, frames.length + 1 - kept.length, kept, 0, kept.length - 1);
			kept[kept.length - 1] = capture(camX, camZ, config);
			frames = kept;
		}
		SurfMask mask = SurfMask.build(this, frames, camX, camZ, config, wake, part(wake, now), List.copyOf(trails), now, paint ? canvas() : null);
		mask.stamp = painted;
		return mask;
	}

	private ByteBuffer canvas() {
		int size = map.n * 16;
		int next = (int) (++painted % canvases.length);
		if (canvases[next] == null || canvases[next].capacity() != size * size) {
			canvases[next] = ByteBuffer.allocateDirect(size * size).order(ByteOrder.nativeOrder());
		}
		return canvases[next];
	}

	/** Lets the current part around everyone standing in it. */
	private float[] part(Wake wake, double now) {
		boolean trail = now - trailed >= 0.1 || now < trailed;
		float ease = 1.0F - (float) Math.exp(-Math.clamp(now - parted, 0.0, 0.2) * 9.0);
		parted = now;
		trails.removeIf(mark -> mark.gone(now) || mark.born() > now + 1.0);
		rush.keySet().removeIf(id -> wake.bodies().stream().noneMatch(body -> body.id() == id));
		float[] around = new float[wake.bodies().size()];
		for (int k = 0; k < around.length; k++) {
			Wake.Body body = wake.bodies().get(k);
			int i = map.cellAt(body.x(), body.z());
			float streamX = 0.0F;
			float streamZ = 0.0F;
			if (i >= water.row && water.kind[i] != Water.CLOSED && water.depth[i] > Water.DRY) {
				streamX = (water.speedX[i - 1] + water.speedX[i]) * 0.5F;
				streamZ = (water.speedZ[i - water.row] + water.speedZ[i]) * 0.5F;
			}
			// Someone on the move leaves steps behind instead.
			float still = 1.0F - ShoreScanner.smooth(0.6F, 2.0F, (float) Math.hypot(body.speedX(), body.speedZ()));
			float target = still * ShoreScanner.smooth(0.12F, 0.9F, (float) Math.hypot(streamX, streamZ));
			float was = rush.getOrDefault(body.id(), 0.0F);
			around[k] = was + (target - was) * ease;
			rush.put(body.id(), around[k]);
			if (trail && around[k] > 0.12F) {
				float speed = Math.max(0.1F, (float) Math.hypot(streamX, streamZ));
				trails.add(new Wake.Mark(body.x() + streamX / speed * 0.22, body.z() + streamZ / speed * 0.22, now, 0.25F + 0.45F * around[k],
						Math.clamp(streamX, -2.0F, 2.0F), Math.clamp(streamZ, -2.0F, 2.0F)));
			}
		}
		if (trail) {
			trailed = now;
		}
		return around;
	}

	double time() {
		return time;
	}

	private void change(ShoreMap next) {
		Water fresh = next.water();
		int dx = map == null ? 0 : (next.originX - map.originX) * 2;
		int dz = map == null ? 0 : (next.originZ - map.originZ) * 2;
		if (map != null) {
			fresh.adopt(water, dx, dz);
			for (int i = 0; i < frames.length; i++) {
				Frame f = frames[i];
				frames = frames.clone();
				frames[i] = new Frame(f.time, shift(f.raised, next, dx, dz), shift(f.film, next, dx, dz));
			}
		}
		// Often drawn again before the flow has taken its next step, so everything on screen has to come along.
		// Starting these afresh made all the waves vanish for a frame.
		foam = shift(foam, next, dx, dz);
		wet = shift(wet, next, dx, dz);
		peak = shift(peak, next, dx, dz);
		churn = shift(churn, next, dx, dz);
		damp = shift(damp, next, dx, dz);
		map = next;
		water = fresh;
	}

	private float[] shift(float[] from, ShoreMap next, int dx, int dz) {
		float[] to = new float[next.m * next.m];
		if (from == null) {
			return to;
		}
		for (int c : next.corners) {
			int x = c % next.m + dx;
			int z = c / next.m + dz;
			if (x >= 0 && z >= 0 && x < map.m && z < map.m) {
				to[c] = from[z * map.m + x];
			}
		}
		return to;
	}

	/** The sheet is drawn close to flat so it stays steady, except at the water's edge and where it piles up on a wall. */
	private float drawn(float depth, int c, double period) {
		float pile = Math.max(0.0F, depth - 0.30F);
		float flat = 1.0F - 0.98F * ShoreScanner.smooth(0.0F, 1.0F, -map.shore[c]);
		return ((depth - pile) * flat + pile) * Surf.thickness(Surf.landed(time, period, map.phase[c]));
	}

	/** The body of the wave as it tumbles over the waterline and slumps across the land. */
	private float bore(int c, float height, double period) {
		if (map.shore[c] < -6.0F || map.strength[c] < 0.02F) {
			return 0.0F;
		}
		double cycles = time / period - map.phase[c];
		long newest = (long) Math.floor(cycles);
		float up = 0.0F;
		for (long k = newest - 1; k <= newest; k++) {
			up += Surf.swell(map.shore[c], (float) ((cycles - k) * period), Surf.size(k, map.variety[c]) * map.strength[c]);
		}
		return up * height;
	}

	private Frame capture(double camX, double camZ, Config config) {
		float radius = config.radius;
		double period = config.secondsBetweenWaves;
		int m = map.m;
		int row = water.row;
		float[] raised = new float[m * m];
		float[] film = new float[m * m];
		float[] ground = new float[m * m];
		boolean[] joint = new boolean[m * m];
		float[] lift = new float[m * m];
		for (int c : map.corners) {
			int x = c % m;
			int z = c / m;
			float rim = SurfMask.rim(map, x, z, camX, camZ, radius);
			float up = 0.0F;
			float deep = 0.0F;
			float white = 0.0F;
			float age = 0.0F;
			float most = 0.0F;
			float rough = 0.0F;
			float moist = 0.0F;
			float top = 0.0F;
			int sea = 0;
			int land = 0;
			for (int k = 0; k < 4; k++) {
				int cx = x - (k & 1);
				int cz = z - (k >> 1);
				if (cx < 0 || cz < 0 || cx >= row || cz >= row) {
					continue;
				}
				int i = cz * row + cx;
				if (water.kind[i] == Water.SEA) {
					sea++;
					up += water.depth[i] + water.bed[i];
					white += water.foam[i];
				} else if (water.kind[i] == Water.LAND) {
					land++;
					deep += water.depth[i];
					top += water.ground[i];
					white += water.foam[i];
					age += water.wet[i];
					most += water.peak[i];
					rough += water.churn[i];
					moist += water.damp[i];
				}
			}
			if (sea > 0) {
				up /= sea;
				// Leave the last faint ripples to the normal water, or they show as flickering patches.
				up *= ShoreScanner.smooth(0.02F, 0.10F, up);
			}
			float sheeted = 0.0F;
			if (land > 0) {
				// Only as far as the water has really got, so walls keep what is behind them dry.
				float wetted = ShoreScanner.smooth(0.006F, 0.10F, deep / land);
				sheeted = Math.max(drawn(deep / land, c, period), (bore(c, config.waveHeight, period) - top / land - 0.022F) * wetted);
				if (sea > 0) {
					// One height where sea and land meet, so the wave rolls over the step in one piece.
					sheeted = Math.max(0.0F, up - top / land - 0.022F) * wetted;
				}
			}
			if (sea > 0) {
				if (land > 0) {
					// Lift the sea's edge to meet the sheet, or the side of the sand block shows through the step. For
					// as long as the sheet is seen here, which is longer than the flow itself lasts.
					float left = -Surf.drained(Surf.far(0.4F - map.shore[c], map.room[c], Surf.aside(map.strength[c]), Surf.reach(config.spillDistance, 1.0F)),
							Surf.landed(time, period, map.phase[c]), period);
					lift[c] = ShoreScanner.smooth(0.004F, 0.03F, most / land) * ShoreScanner.smooth(0.0F, 0.5F, left) * rim;
					up = Math.max(up, (top / land + sheeted + 0.022F) * lift[c]);
				}
				raised[c] = up * rim;
			}
			if (land > 0) {
				film[c] = sheeted * rim;
				damp[c] = moist / land * rim;
				wet[c] = age / land;
				peak[c] = most / land * rim;
				churn[c] = rough / land * rim;
			}
			joint[c] = sea > 0 && land > 0;
			ground[c] = sea + land == 0 || sea == 0 && deep / land < 0.004F ? Float.NaN : land > 0 ? Math.max(0.001F, top / land) : 0.0F;
			foam[c] = sea + land > 0 ? white / (sea + land) * rim : 0.0F;
		}
		even(raised, film, ground, joint, lift);
		return new Frame(time, raised, film);
	}

	/**
	 * Rounds off the surface. Shore distance follows square blocks, and the wave inherits their corners.
	 *
	 * @param ground land height above the still sea, NaN where there is no water to even out
	 * @param lift how firmly the sea's edge is held up to the sheet on the land, 0 to 1
	 */
	private void even(float[] raised, float[] film, float[] ground, boolean[] joint, float[] lift) {
		int m = map.m;
		float[] from = new float[m * m];
		float[] to = new float[m * m];
		for (int c : map.corners) {
			from[c] = Float.isNaN(ground[c]) ? Float.NaN : ground[c] > 0.0F && !joint[c] ? ground[c] + 0.022F + film[c] : raised[c];
		}
		for (int pass = 0; pass < 3; pass++) {
			for (int c : map.corners) {
				if (Float.isNaN(from[c])) {
					to[c] = Float.NaN;
					continue;
				}
				int x = c % m;
				int z = c / m;
				float sum = from[c] * 2.0F;
				float weight = 2.0F;
				for (int k = 0; k < 4; k++) {
					int nx = x + (k == 0 ? 1 : k == 1 ? -1 : 0);
					int nz = z + (k == 2 ? 1 : k == 3 ? -1 : 0);
					if (nx < 0 || nz < 0 || nx >= m || nz >= m) {
						continue;
					}
					float near = from[nz * m + nx];
					// A step in the ground is not a bump in the water.
					if (map.isCorner(nz * m + nx) && !Float.isNaN(near) && Math.abs(near - from[c]) < 0.5F) {
						sum += near;
						weight++;
					}
				}
				to[c] = sum / weight;
			}
			float[] swap = from;
			from = to;
			to = swap;
		}
		for (int c : map.corners) {
			if (Float.isNaN(ground[c])) {
				continue;
			}
			if (ground[c] == 0.0F || joint[c]) {
				raised[c] = Math.max(0.0F, from[c]);
			}
			if (ground[c] > 0.0F) {
				// Water that is lying still stays exactly as flat as it was.
				film[c] = Math.max(film[c] * 0.5F, from[c] - ground[c] - 0.022F);
			}
			if (joint[c]) {
				raised[c] = Math.max(raised[c], (ground[c] + film[c] + 0.022F) * lift[c]);
			}
		}
	}
}
