package dev.wavesandstuff;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * Which 1/16-block pixels are wet or foamy at one instant. Built on a worker thread, drawn until the next
 * one is ready; heights are evaluated per frame so motion stays smooth.
 *
 * <p>Rectangles are stored as (cell, packed) pairs. Each half-block cell is 8 by 8 pixels.
 */
final class SurfMask {
	static final int PIXELS = 8;
	final ShoreMap map;
	/** Water cells, nearest first. */
	final IntArrayList sea = new IntArrayList();
	/** Wet land, nearest first. */
	final IntArrayList sheet = new IntArrayList();
	final IntArrayList foam = new IntArrayList();
	/** Damp land. */
	final IntArrayList damp = new IntArrayList();
	/** How damp, per half-block corner. */
	final float[] dampness;
	/** (cell, side) pairs on block borders that may need a vertical face. */
	final IntArrayList edges = new IntArrayList();

	/** Cells where water is slamming into a wall. */
	final IntArrayList hits = new IntArrayList();
	/** Recent heights, oldest first. */
	final Sea.Frame[] frames;
	/**
	 * For Water & Stuff instead of the rectangles: every pixel of the map, 0 dry, 128 water, up to 255 for thick foam.
	 * Null when that mod is not drawing the waves.
	 */
	ByteBuffer pixels;
	/** Different for every set of pixels. */
	long stamp;
	/** Half-block cells mostly under water. */
	final boolean[] wet;

	private SurfMask(ShoreMap map, Sea.Frame[] frames, float[] dampness, boolean[] wet) {
		this.wet = wet;
		this.dampness = dampness;
		this.map = map;
		this.frames = frames;
	}

	static int x0(int rect) {
		return rect & 15;
	}

	static int z0(int rect) {
		return rect >> 4 & 15;
	}

	static int x1(int rect) {
		return rect >> 8 & 15;
	}

	static int z1(int rect) {
		return rect >> 12 & 15;
	}

	/** 1 to 4. */
	static int opacity(int rect) {
		return rect >> 16 & 7;
	}

	/**
	 * @param rush how strongly the current parts around each of the wake's bodies
	 * @param trails foam drifting away from them
	 * @param canvas where to paint every pixel for Water & Stuff, or null to make rectangles
	 */
	static SurfMask build(Sea sea, Sea.Frame[] frames, double camX, double camZ, Config config, Wake wake, float[] rush, List<Wake.Mark> trails, double now, ByteBuffer canvas) {
		ShoreMap map = sea.map;
		Water water = sea.water;
		int row = map.n * 2;
		boolean[] wetCell = new boolean[row * row];
		SurfMask out = new SurfMask(map, frames, sea.damp.clone(), wetCell);
		List<Wake.Mark> marks = new ArrayList<>(wake.marks());
		marks.addAll(trails);
		List<Wake.Mark> near = new ArrayList<>();
		float[] raised = frames[frames.length - 1].raised;
		int m = map.m;
		int[] order = nearestFirst(map, camX, camZ, config.radius);
		byte[] wetPixels = new byte[PIXELS * PIXELS];
		byte[] foamPixels = new byte[PIXELS * PIXELS];
		byte[] softPixels = new byte[PIXELS * PIXELS];
		int across = row * PIXELS;
		if (canvas != null) {
			out.pixels = canvas;
			for (int i = 0; i < canvas.capacity(); i += 8) {
				canvas.putLong(i, 0L);
			}
		}

		for (int cell : order) {
			int cx = cell % row;
			int cz = cell / row;
			boolean land = map.type[map.blockOfCell(cell)] == ShoreMap.LAND;
			int c = cz * m + cx;
			if (water.impact[cell] > 0.35F) {
				out.hits.add(cell);
			}
			if (!land) {
				out.sea.add(cell);
				wetCell[cell] = true;
			}
			// One tile per block, listed under its first cell.
			if (land && (cx & 1) == 0 && (cz & 1) == 0
					&& Math.max(Math.max(sea.damp[c], sea.damp[c + 2]), Math.max(sea.damp[c + 2 * m], sea.damp[c + 2 * m + 2])) > 0.03F) {
				out.damp.add(cell);
			}
			float f00 = sea.foam[c], f10 = sea.foam[c + 1], f01 = sea.foam[c + m], f11 = sea.foam[c + m + 1];
			boolean foamy = Math.max(Math.max(f00, f10), Math.max(f01, f11)) * config.foam > 0.03F;
			double midX = map.originX + cx * 0.5 + 0.25;
			double midZ = map.originZ + cz * 0.5 + 0.25;
			near.clear();
			for (Wake.Mark mark : marks) {
				double reach = mark.extent() + 0.36;
				if (Math.abs(mark.x() - midX) < reach && Math.abs(mark.z() - midZ) < reach) {
					near.add(mark);
				}
			}
			Wake.Body body = null;
			float parting = 0.0F;
			for (int k = 0; k < rush.length; k++) {
				Wake.Body b = wake.bodies().get(k);
				if (rush[k] > parting && Math.abs(b.x() - midX) < 0.9 && Math.abs(b.z() - midZ) < 0.9) {
					body = b;
					parting = rush[k];
				}
			}
			boolean stirred = body != null || !near.isEmpty();
			float h00 = 0.0F, h10 = 0.0F, h01 = 0.0F, h11 = 0.0F;
			if (stirred && !land) {
				// Feet only whiten the waves, not the sea they roll through.
				h00 = raised[c];
				h10 = raised[c + 1];
				h01 = raised[c + m];
				h11 = raised[c + m + 1];
				stirred = Surf.passing(Math.max(Math.max(h00, h10), Math.max(h01, h11)), config.waveHeight) > 0.0F;
			}
			if (canvas != null && !land) {
				for (int pz = 0; pz < PIXELS; pz++) {
					canvas.putLong((cz * PIXELS + pz) * across + cx * PIXELS, 0x8080808080808080L);
				}
			}
			if (!land && !foamy && !stirred) {
				continue;
			}
			float c00 = sea.churn[c], c10 = sea.churn[c + 1], c01 = sea.churn[c + m], c11 = sea.churn[c + m + 1];
			float p00 = sea.peak[c], p10 = sea.peak[c + 1], p01 = sea.peak[c + m], p11 = sea.peak[c + m + 1];
			if (land && p00 + p10 + p01 + p11 < 0.004F) {
				continue;
			}
			float w00 = sea.wet[c], w10 = sea.wet[c + 1], w01 = sea.wet[c + m], w11 = sea.wet[c + m + 1];
			int seed = water.seed[cell];
			float s00 = map.shore[c], s10 = map.shore[c + 1], s01 = map.shore[c + m], s11 = map.shore[c + m + 1];
			float r00 = map.room[c], r10 = map.room[c + 1], r01 = map.room[c + m], r11 = map.room[c + m + 1];
			float a00 = 0.0F, a10 = 0.0F, a01 = 0.0F, a11 = 0.0F;
			float l00 = 0.0F, l10 = 0.0F, l01 = 0.0F, l11 = 0.0F;
			float spill = config.spillDistance;
			double period = config.secondsBetweenWaves;
			float ran = 1.0F;
			int wave = 0;
			if (land) {
				long k = Surf.wave(sea.time(), period, map.phase[c]);
				wave = (int) (k * 7 + 31);
				ran = Surf.reach(spill, Surf.size(k, map.variety[c]));
				a00 = Surf.aside(map.strength[c]);
				a10 = Surf.aside(map.strength[c + 1]);
				a01 = Surf.aside(map.strength[c + m]);
				a11 = Surf.aside(map.strength[c + m + 1]);
				// All four from one wave, even where a neighbour's clock has just rolled over.
				l00 = Surf.landed(sea.time(), period, map.phase[c]);
				l10 = l00 - (float) ((map.phase[c + 1] - map.phase[c]) * period);
				l01 = l00 - (float) ((map.phase[c + m] - map.phase[c]) * period);
				l11 = l00 - (float) ((map.phase[c + m + 1] - map.phase[c]) * period);
			}
			int wet = 0;
			int white = 0;
			java.util.Arrays.fill(wetPixels, (byte) 0);
			java.util.Arrays.fill(foamPixels, (byte) 0);
			for (int pz = 0; pz < PIXELS; pz++) {
				float fz = (pz + 0.5F) / PIXELS;
				for (int px = 0; px < PIXELS; px++) {
					float fx = (px + 0.5F) / PIXELS;
					int wx = map.originX * 16 + cx * PIXELS + px;
					int wz = map.originZ * 16 + cz * PIXELS + pz;
					int i = pz * PIXELS + px;
					int foam = 0;
					float cover = foamy ? bilinear(f00, f10, f01, f11, fx, fz) * config.foam : 0.0F;
					boolean soaked = true;
					float bubbles = 0.0F;
					if (land) {
						float age = bilinear(w00, w10, w01, w11, fx, fz);
						float inland = -bilinear(s00, s10, s01, s11, fx, fz);
						float landed = bilinear(l00, l10, l01, l11, fx, fz);
						double tx = 0.80 * wx - 0.60 * wz;
						double tz = 0.80 * wz + 0.60 * wx;
						// Bends the retreating edge without ever cutting a piece off, in blocks.
						float ragged = Noise.value(tx / 28.0, tz / 28.0, wave + 1) * 0.75F + Noise.value(tz / 7.0, tx / 7.0, wave + 2) * 0.16F;
						// The flow says how far the wave got; from there it drains to a fixed, steady pattern.
						float edge = 0.005F + 0.008F * ragged;
						float deepest = bilinear(p00, p10, p01, p11, fx, fz);
						boolean reached = deepest > edge;
						float dry = Surf.drained(Surf.far(inland + ragged, bilinear(r00, r10, r01, r11, fx, fz), bilinear(a00, a10, a01, a11, fx, fz), ran), landed, period);
						soaked = reached && dry < 0.0F;
						if (soaked) {
							wetPixels[i] = 1;
							wet++;
							// The bubbles burst before the water turns back.
							float still = Surf.thickness(landed - 0.1F);
							// It opens up into a net soon after the front has gone by, rather than lying there as a slab.
							cover = Math.min(cover, 0.66F) * (1.0F - 0.62F * ShoreScanner.smooth(0.2F, 1.7F, age));
							cover = Math.max(cover * still, 0.75F * bilinear(c00, c10, c01, c11, fx, fz) * config.foam * Surf.thickness(landed - 1.6F));
							// Froth trails off behind the advancing front. Age only grows, so nothing blinks.
							cover = Math.max(cover, 0.42F * config.foam * (1.0F - ShoreScanner.smooth(0.05F, 0.65F, age)) * still);
							// The very front is a thin white line, here thicker, there broken. Judged by the deepest
							// water so far, which never falls.
							float lip = 0.001F + 0.011F * Noise.value(wx / 7.0, wz / 7.0, wave + 4);
							if (config.foam > 0.0F && deepest < edge + lip) {
								cover = Math.max(cover, 1.02F - 0.75F * ShoreScanner.smooth(1.4F, 3.2F, landed));
							}
						} else if (reached) {
							// Bubbles stranded on the ground in clusters, winking out.
							float cluster = Noise.value(wx / 6.0, wz / 6.0, wave + 5);
							float left = 0.26F * cluster * cluster * config.foam * (float) Math.exp(-dry * 0.6F) * Surf.memory(landed, period);
							float h = Noise.hash(wx, wz, wave + 3);
							if (h < left) {
								foam = Math.clamp((int) Math.ceil((left - h) / left * 2.5F + 2.6F - dry), 1, 4);
							}
						}
					}
					if (soaked && stirred) {
						double atX = (wx + 0.5) / 16.0;
						double atZ = (wz + 0.5) / 16.0;
						float feet = body == null ? 0.0F : Wake.collar(atX - body.x(), atZ - body.z(), parting);
						for (int k = 0; k < near.size(); k++) {
							feet = Math.max(feet, near.get(k).cover(atX, atZ, now));
						}
						if (!land) {
							feet *= Surf.passing(bilinear(h00, h10, h01, h11, fx, fz), config.waveHeight);
						}
						cover = Math.max(cover, feet * Math.min(1.0F, config.foam));
					}
					if (soaked && cover > 0.03F) {
						float thick = cover - froth(wx, wz, land ? wave : seed);
						// Water & Stuff rounds the pixels off, so it wants to know how thick, not just whether.
						bubbles = Math.clamp((thick + 0.08F) * 3.2F, 0.0F, 1.0F);
						if (thick > 0.0F) {
							// Thin at the edges of a patch, solid within.
							foam = thick > 0.06F ? 4 : 2;
						}
					}
					if (canvas != null) {
						softPixels[i] = (byte) (soaked ? 128 + (int) (127.0F * bubbles) : 0);
					}
					if (foam > 0) {
						foamPixels[i] = (byte) foam;
						white++;
					}
				}
			}
			if (canvas != null) {
				for (int pz = 0; pz < PIXELS; pz++) {
					canvas.put((cz * PIXELS + pz) * across + cx * PIXELS, softPixels, pz * PIXELS, PIXELS);
				}
				if (wet > 0) {
					// The whole cell; the pixels cut it out.
					out.sheet.add(cell);
					out.sheet.add(PIXELS << 8 | PIXELS << 12);
				}
				wetCell[cell] |= wet > PIXELS * PIXELS / 2;
				continue;
			}
			if (wet > 0) {
				rects(out.sheet, cell, wetPixels, wet);
				wetCell[cell] = wet > PIXELS * PIXELS / 2;
			}
			if (white > 0) {
				rects(out.foam, cell, foamPixels, white);
			}
		}

		for (int cell : order) {
			int cx = cell % row;
			int cz = cell / row;
			// Only +x and +z, and only where two blocks meet.
			if ((cx & 1) == 1 && cx + 1 < row) {
				edge(out, map, wetCell, cell, cell + 1, 0);
			}
			if ((cz & 1) == 1 && cz + 1 < row) {
				edge(out, map, wetCell, cell, cell + row, 1);
			}
		}
		return out;
	}

	/** For Water & Stuff: which stretch of a block's edge has water on it, on the land side, down to the pixel. */
	private static void lip(SurfMask out, ShoreMap map, int a, int b, int side) {
		int ba = map.blockOfCell(a);
		int bb = map.blockOfCell(b);
		boolean landA = map.type[ba] == ShoreMap.LAND;
		boolean landB = map.type[bb] == ShoreMap.LAND;
		if (!landA && !landB || !ok(map.type[ba]) || !ok(map.type[bb]) || landA && landB && Math.abs(map.ground[ba] - map.ground[bb]) < 0.01F) {
			return;
		}
		// Water hangs over the edge from the higher side.
		boolean fromA = landA && (!landB || map.ground[ba] > map.ground[bb]);
		int cell = fromA ? a : b;
		int row = map.n * 2;
		int across = row * PIXELS;
		int near = fromA ? PIXELS - 1 : 0;
		int first = PIXELS;
		int last = -1;
		for (int p = 0; p < PIXELS; p++) {
			int px = cell % row * PIXELS + (side == 0 ? near : p);
			int pz = cell / row * PIXELS + (side == 0 ? p : near);
			if (out.pixels.get(pz * across + px) != 0) {
				first = Math.min(first, p);
				last = p;
			}
		}
		if (last >= 0) {
			out.edges.add(a);
			out.edges.add(side | (fromA ? 2 : 4) | first << 4 | (last + 1) << 8);
		}
	}

	private static void edge(SurfMask out, ShoreMap map, boolean[] wet, int a, int b, int side) {
		if (out.pixels != null) {
			lip(out, map, a, b, side);
			return;
		}
		if (!wet[a] && !wet[b]) {
			return;
		}
		byte ta = map.type[map.blockOfCell(a)];
		byte tb = map.type[map.blockOfCell(b)];
		if ((ta == ShoreMap.LAND || tb == ShoreMap.LAND) && ok(ta) && ok(tb)) {
			out.edges.add(a);
			out.edges.add(side | (wet[a] ? 2 : 0) | (wet[b] ? 4 : 0));
		}
	}

	private static boolean ok(byte type) {
		return type == ShoreMap.LAND || type == ShoreMap.WATER;
	}

	/**
	 * How much foam it takes to whiten this pixel, spread evenly over 0..1 so that share of the water turns white.
	 * Thick foam is solid; as it thins, holes open up until only a net of strands is left.
	 */
	private static float froth(int wx, int wz, int seed) {
		int i = (int) (rawFroth(wx, wz, seed) * RANK.length);
		return RANK[Math.clamp(i, 0, RANK.length - 1)];
	}

	private static float rawFroth(int wx, int wz, int seed) {
		// Turned and bent, each layer its own way, or the strands line up with the blocks.
		double x = 0.80 * wx + 0.60 * wz;
		double z = 0.80 * wz - 0.60 * wx;
		double bendX = 9.0 * Noise.value(x / 12.0, z / 12.0, seed + 8);
		double bendZ = 9.0 * Noise.value(x / 12.0, z / 12.0, seed + 9);
		float strands = Math.abs(2.0F * Noise.value((x + bendX) / 8.0, (z + bendZ) / 8.0, seed + 5) - 1.0F);
		float fine = Math.abs(2.0F * Noise.value((0.35 * wx - 0.94 * wz + bendZ) / 4.6, (0.35 * wz + 0.94 * wx + bendX) / 4.6, seed + 6) - 1.0F);
		float patches = 1.0F - Noise.value(x / 26.0, z / 26.0, seed + 7);
		return strands * 0.47F + fine * 0.26F + patches * 0.27F;
	}

	/** Share of pixels below each raw value. */
	private static final float[] RANK = new float[256];

	static {
		int samples = 40_000;
		int[] seen = new int[RANK.length];
		for (int i = 0; i < samples; i++) {
			seen[Math.clamp((int) (rawFroth(i * 13 % 4001, i * 29 % 3989, 31 + i / 4000) * RANK.length), 0, RANK.length - 1)]++;
		}
		int below = 0;
		for (int i = 0; i < RANK.length; i++) {
			RANK[i] = (below + seen[i] * 0.5F) / samples;
			below += seen[i];
		}
	}

	private static float bilinear(float a, float b, float c, float d, float fx, float fz) {
		float near = a + (b - a) * fx;
		return near + (c + (d - c) * fx - near) * fz;
	}

	/** Fades everything out towards the edge of the covered area. */
	static float rim(ShoreMap map, int cornerX, int cornerZ, double camX, double camZ, float radius) {
		float dx = (float) (map.originX + cornerX * 0.5 - camX);
		float dz = (float) (map.originZ + cornerZ * 0.5 - camZ);
		float d2 = dx * dx + dz * dz;
		float inner = radius - 10.0F;
		if (d2 <= inner * inner) {
			return 1.0F;
		}
		return 1.0F - ShoreScanner.smooth(inner, radius, (float) Math.sqrt(d2));
	}

	private static int[] nearestFirst(ShoreMap map, double camX, double camZ, float radius) {
		int row = map.n * 2;
		long[] keyed = new long[map.cells.length];
		int count = 0;
		for (int cell : map.cells) {
			float dx = (float) (map.originX + (cell % row) * 0.5 + 0.25 - camX);
			float dz = (float) (map.originZ + (cell / row) * 0.5 + 0.25 - camZ);
			float d2 = dx * dx + dz * dz;
			if (d2 < radius * radius) {
				keyed[count++] = (long) (d2 * 16.0F) << 32 | cell;
			}
		}
		java.util.Arrays.sort(keyed, 0, count);
		int[] order = new int[count];
		for (int i = 0; i < count; i++) {
			order[i] = (int) keyed[i];
		}
		return order;
	}

	/** Greedy rectangles of equal value; clears the pixels as it goes. */
	private static void rects(IntArrayList out, int cell, byte[] px, int left) {
		for (int z = 0; z < PIXELS && left > 0; z++) {
			for (int x = 0; x < PIXELS; x++) {
				byte v = px[z * PIXELS + x];
				if (v == 0) {
					continue;
				}
				int x1 = x + 1;
				while (x1 < PIXELS && px[z * PIXELS + x1] == v) {
					x1++;
				}
				int z1 = z + 1;
				grow:
				while (z1 < PIXELS) {
					for (int i = x; i < x1; i++) {
						if (px[z1 * PIXELS + i] != v) {
							break grow;
						}
					}
					z1++;
				}
				for (int zz = z; zz < z1; zz++) {
					for (int i = x; i < x1; i++) {
						px[zz * PIXELS + i] = 0;
					}
				}
				left -= (x1 - x) * (z1 - z);
				out.add(cell);
				out.add(x | z << 4 | x1 << 8 | z1 << 12 | v << 16);
			}
		}
	}
}
