package dev.wavesandstuff;

/**
 * Immutable description of the coast around the player.
 * Block arrays are n*n; the smooth fields live on half-block corners, (2n+1)^2.
 */
final class ShoreMap {
	static final byte NONE = 0;
	static final byte WATER = 1;
	static final byte LAND = 2;
	/** Stands above the shoreline: waves break against it. */
	static final byte WALL = 3;

	final int originX;
	final int originZ;
	final int n;
	/** Corners per row of the half-block fields. */
	final int m;
	final byte[] type;
	/** Resting water surface that feeds each column. */
	final float[] base;
	/** Top of the ground, for LAND and WALL. */
	final float[] ground;
	final int[] color;
	final int[] light;
	/** Smoothed distance from the waterline: positive out to sea, negative inland. */
	final float[] shore;
	/** Wave timing offset, in cycles, so the coast never breaks all at once. */
	final float[] phase;
	final float[] variety;
	/** 0 in ponds and streams, 1 on open coast. */
	final float[] strength;
	/** Half-block cells that can ever show something. */
	final int[] cells;
	/** On land, how far from the sea the water can get by running straight on from here before a block stops it. */
	final float[] room;
	/** Corners used by those cells. */
	final int[] corners;
	private final boolean[] used;

	ShoreMap(int originX, int originZ, int n, byte[] type, float[] base, float[] ground, int[] color, int[] light,
			float[] shore, float[] phase, float[] variety, float[] strength, int[] cells, int[] corners) {
		this.originX = originX;
		this.originZ = originZ;
		this.n = n;
		this.m = n * 2 + 1;
		this.used = new boolean[m * m];
		this.type = type;
		this.base = base;
		this.ground = ground;
		this.color = color;
		this.light = light;
		this.shore = shore;
		this.phase = phase;
		this.variety = variety;
		this.strength = strength;
		this.cells = cells;
		this.corners = corners;
		for (int c : corners) {
			used[c] = true;
		}
		room = room();
	}

	/** Half-block cell at this place in the world, or -1 outside the map. */
	int cellAt(double x, double z) {
		int cx = (int) Math.floor((x - originX) * 2.0);
		int cz = (int) Math.floor((z - originZ) * 2.0);
		int row = n * 2;
		return cx < 0 || cz < 0 || cx >= row || cz >= row ? -1 : cz * row + cx;
	}

	private float[] room() {
		int row = n * 2;
		float[] inland = new float[row * row];
		float[] far = new float[row * row];
		long[] order = new long[cells.length];
		int count = 0;
		for (int cell : cells) {
			if (type[blockOfCell(cell)] == LAND) {
				inland[cell] = Math.max(0.001F, -middle(shore, corner(cell)));
				order[count++] = (long) (inland[cell] * 4096.0F) << 32 | cell;
			}
		}
		java.util.Arrays.sort(order, 0, count);
		// From the far side down to the sea, each spot asks the ones above it.
		for (int k = count - 1; k >= 0; k--) {
			int i = (int) order[k];
			int x = i % row;
			int z = i / row;
			int c = corner(i);
			float gx = shore[c] + shore[c + m] - shore[c + 1] - shore[c + m + 1];
			float gz = shore[c] + shore[c + 1] - shore[c + m] - shore[c + m + 1];
			float steep = Math.max(0.05F, (float) Math.sqrt(gx * gx + gz * gz));
			gx /= steep;
			gz /= steep;
			// The spot one step straight up lies among four; whichever of them is blocked, the water stops there.
			float sum = 0.0F;
			float weight = 0.0F;
			for (int side = 1; side < 4; side++) {
				int nx = x + ((side & 1) == 0 ? 0 : gx > 0.0F ? 1 : -1);
				int nz = z + ((side & 2) == 0 ? 0 : gz > 0.0F ? 1 : -1);
				if (nx < 0 || nz < 0 || nx >= row || nz >= row) {
					continue;
				}
				float share = ((side & 1) == 0 ? 1.0F - Math.abs(gx) : Math.abs(gx)) * ((side & 2) == 0 ? 1.0F - Math.abs(gz) : Math.abs(gz));
				int j = nz * row + nx;
				if (type[blockOfCell(j)] == WALL) {
					sum += (inland[i] + 0.25F) * share;
					weight += share;
				} else if (far[j] > 0.0F) {
					sum += far[j] * share;
					weight += share;
				}
			}
			far[i] = weight > 0.01F ? sum / weight : inland[i] + 0.25F;
		}
		float[] out = new float[m * m];
		float[] next = new float[m * m];
		for (int c : corners) {
			float sum = 0.0F;
			int seen = 0;
			for (int k = 0; k < 4; k++) {
				int x = c % m - (k & 1);
				int z = c / m - (k >> 1);
				if (x >= 0 && z >= 0 && x < row && z < row && far[z * row + x] > 0.0F) {
					sum += far[z * row + x];
					seen++;
				}
			}
			out[c] = seen > 0 ? sum / seen : 0.0F;
		}
		// Evened out along the coast, so the edge bends round the end of a wall instead of breaking there.
		for (int pass = 0; pass < 6; pass++) {
			for (int c : corners) {
				if (out[c] == 0.0F) {
					continue;
				}
				int x = c % m;
				int z = c / m;
				float sum = out[c] * 2.0F;
				float weight = 2.0F;
				for (int side = 0; side < 4; side++) {
					int nx = x + (side == 0 ? 1 : side == 1 ? -1 : 0);
					int nz = z + (side == 2 ? 1 : side == 3 ? -1 : 0);
					if (nx >= 0 && nz >= 0 && nx < m && nz < m && out[nz * m + nx] > 0.0F) {
						sum += out[nz * m + nx];
						weight++;
					}
				}
				next[c] = sum / weight;
			}
			float[] swap = out;
			out = next;
			next = swap;
		}
		return out;
	}

	private int corner(int cell) {
		int row = n * 2;
		return cell / row * m + cell % row;
	}

	/** Whether waves roll in within this many blocks. */
	boolean wavesNear(double x, double z, int reach) {
		int cx = (int) Math.round((x - originX) * 2.0);
		int cz = (int) Math.round((z - originZ) * 2.0);
		for (int dz = -reach * 2; dz <= reach * 2; dz += 4) {
			for (int dx = -reach * 2; dx <= reach * 2; dx += 4) {
				int px = cx + dx;
				int pz = cz + dz;
				if (px >= 0 && pz >= 0 && px < m && pz < m && used[pz * m + px] && strength[pz * m + px] > 0.2F) {
					return true;
				}
			}
		}
		return false;
	}

	boolean isCorner(int c) {
		return used[c];
	}

	/** Still water shaped to this coast. */
	Water water() {
		int row = n * 2;
		int size = row * row;
		byte[] kind = new byte[size];
		boolean[] wall = new boolean[size];
		float[] height = new float[size];
		float[] level = new float[size];
		float[] s = new float[size];
		float[] p = new float[size];
		float[] v = new float[size];
		float[] q = new float[size];
		float[] r = new float[size];
		for (int i = 0; i < size; i++) {
			int block = blockOfCell(i);
			int c = i / row * m + i % row;
			wall[i] = type[block] == WALL;
			kind[i] = type[block] == WATER ? Water.SEA : type[block] == LAND ? Water.LAND : Water.CLOSED;
			height[i] = ground[block] - base[block];
			level[i] = base[block];
			s[i] = middle(shore, c);
			p[i] = middle(phase, c);
			v[i] = middle(variety, c);
			q[i] = middle(strength, c);
			r[i] = middle(room, c);
			// Corners next to the waterline can round to the wrong side.
			s[i] = kind[i] == Water.SEA ? Math.max(0.1F, s[i]) : Math.min(0.0F, s[i]);
		}
		return new Water(row, kind, height, wall, level, s, p, v, q, r);
	}

	private float middle(float[] corners, int c) {
		return (corners[c] + corners[c + 1] + corners[c + m] + corners[c + m + 1]) * 0.25F;
	}

	/** Block index of a half-block cell, where cell = cz * 2n + cx. */
	int blockOfCell(int cell) {
		int row = n * 2;
		return (cell / row >> 1) * n + (cell % row >> 1);
	}
}
