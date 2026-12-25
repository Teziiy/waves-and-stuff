package dev.wavesandstuff;

import java.util.Arrays;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Builds a {@link ShoreMap} without hitching: world reads are spread over client ticks,
 * the distance fields are computed on a worker thread.
 */
final class ShoreScanner {
	private static final int MARGIN = 12;
	private static final int UNKNOWN = Integer.MIN_VALUE;
	private static final int COLUMNS_PER_TICK = 2400;
	private static final int PROBES_PER_TICK = 900;
	/** How far offshore we need per-column detail. */
	private static final float OFFSHORE = 15.0F;
	private static final float INLAND = 11.0F;
	private static final float SURFACE = 8.0F / 9.0F;
	/** Ground this far above the water still counts as shoreline; a whole block up does not. */
	private static final float SHORELINE = 0.35F;
	/** A connected body needs this many columns of ocean biome in view to count as the sea. */
	private static final int SEA_COLUMNS = 400;
	/** Past the edge of the ocean biome, waves keep full size this far along the water, then die out. */
	private static final float SEA_FULL = 12.0F;
	private static final float SEA_END = 28.0F;
	/** Ground this far below the sea, over this many columns, is where the world falls away, not a hole in the beach. */
	private static final int DROP = 3;
	private static final int DROP_COLUMNS = 150;
	/** A rim this narrow in front of a drop holds the sea in, but is no shore. */
	private static final float BRINK = 2.5F;
	/** Waves die down over this stretch before a drop, or they would end in mid-air. */
	private static final float DROP_CALM = 2.0F;
	private static final float DROP_FULL = 11.0F;

	private enum Stage { SURFACE, RELATE, PROBE, FINISH }

	private final Executor worker;
	private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
	private Stage stage = Stage.SURFACE;
	private int cursor;
	private CompletableFuture<?> pending;
	private Scan scan;
	private volatile ShoreMap result;

	ShoreScanner(Executor worker) {
		this.worker = worker;
	}

	ShoreMap map() {
		return result;
	}

	void reset() {
		scan = null;
		pending = null;
		result = null;
		stage = Stage.SURFACE;
	}

	void tick(ClientLevel level, BlockPos center, int radius) {
		if (scan == null) {
			scan = new Scan((radius + MARGIN) * 2, center.getX() - radius - MARGIN, center.getZ() - radius - MARGIN);
			stage = Stage.SURFACE;
			cursor = 0;
		}
		Scan s = scan;
		switch (stage) {
			case SURFACE -> {
				int end = Math.min(s.n * s.n, cursor + COLUMNS_PER_TICK);
				for (; cursor < end; cursor++) {
					readSurface(level, s, cursor);
				}
				if (cursor == s.n * s.n) {
					stage = Stage.RELATE;
					pending = CompletableFuture.runAsync(s::relate, worker);
				}
			}
			case RELATE -> {
				if (finished()) {
					stage = Stage.PROBE;
					cursor = 0;
				}
			}
			case PROBE -> {
				int end = Math.min(s.probeCount, cursor + PROBES_PER_TICK);
				for (; cursor < end; cursor++) {
					probe(level, s, s.probes[cursor]);
				}
				if (cursor == s.probeCount) {
					stage = Stage.FINISH;
					pending = CompletableFuture.supplyAsync(s::finish, worker).thenAccept(map -> {
						if (scan == s) {
							result = map;
						}
					});
				}
			}
			case FINISH -> {
				if (finished()) {
					scan = null;
				}
			}
		}
	}

	private boolean finished() {
		if (!pending.isDone()) {
			return false;
		}
		if (pending.isCompletedExceptionally()) {
			pending.exceptionally(e -> {
				WavesAndStuff.LOGGER.error("Shore scan failed", e);
				return null;
			});
			scan = null;
			stage = Stage.SURFACE;
			return false;
		}
		return true;
	}

	private void readSurface(ClientLevel level, Scan s, int i) {
		int x = s.x0 + i % s.n;
		int z = s.z0 + i / s.n;
		int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
		s.level[i] = UNKNOWN;
		// Empty all the way down is a drop; not loaded yet is not.
		s.top[i] = y >= level.getMinY() || level.hasChunk(x >> 4, z >> 4) ? y : UNKNOWN;
		if (y >= level.getMinY()) {
			s.loaded[i] = true;
			if (isStillWater(level, level.getBlockState(pos.set(x, y, z)))) {
				s.level[i] = y;
				s.ocean[i] = level.getBiome(x, y, z).is(BiomeTags.IS_OCEAN);
			}
		}
	}

	/** Expects {@link #pos} to point at the state. */
	private boolean isStillWater(ClientLevel level, BlockState state) {
		FluidState fluid = state.getFluidState();
		return fluid.is(FluidTags.WATER) && fluid.isSource() && state.getCollisionShape(level, pos).isEmpty();
	}

	private void probe(ClientLevel level, Scan s, int i) {
		int x = s.x0 + i % s.n;
		int z = s.z0 + i / s.n;
		int water = s.level[i];
		if (isStillWater(level, level.getBlockState(pos.set(x, water, z)))) {
			// Open above? Otherwise the water runs under something solid.
			boolean open = level.getBlockState(pos.set(x, water + 1, z)).getCollisionShape(level, pos).isEmpty()
					&& level.getFluidState(pos).isEmpty();
			s.type[i] = open ? ShoreMap.WATER : ShoreMap.WALL;
			s.ground[i] = water + 2;
		} else {
			s.type[i] = ShoreMap.NONE;
			for (int y = water + 2; y >= water - 2; y--) {
				BlockState state = level.getBlockState(pos.set(x, y, z));
				if (!state.getFluidState().isEmpty()) {
					break;
				}
				VoxelShape shape = state.getCollisionShape(level, pos);
				if (!shape.isEmpty()) {
					s.ground[i] = y + (float) shape.max(Direction.Axis.Y);
					s.type[i] = s.ground[i] > water + SURFACE + SHORELINE ? ShoreMap.WALL : ShoreMap.LAND;
					break;
				}
			}
		}
		if (s.type[i] != ShoreMap.NONE) {
			s.color[i] = 0xFF000000 | BiomeColors.getAverageWaterColor(level, pos.set(x, water, z));
			int top = s.type[i] == ShoreMap.WATER ? water + 1 : (int) Math.floor(s.ground[i] + 0.01F);
			s.light[i] = LightCoordsUtil.getLightCoords(level, pos.set(x, top, z));
		}
	}

	private static final class Scan {
		final int n;
		final int x0;
		final int z0;
		final boolean[] loaded;
		final int[] level;
		/** Highest block of the column. */
		final int[] top;
		final boolean[] ocean;
		/** 1 on the sea and its shore, 0 for ponds, lakes and anything far up a river. */
		final float[] exposure;
		final byte[] type;
		final float[] ground;
		final int[] color;
		final int[] light;
		int[] probes;
		int probeCount;
		/** Straight-line distance to water. */
		float[] toWater;
		/** Same, to where the world falls away. */
		float[] toDrop;

		Scan(int n, int x0, int z0) {
			this.n = n;
			this.x0 = x0;
			this.z0 = z0;
			int size = n * n;
			loaded = new boolean[size];
			level = new int[size];
			top = new int[size];
			ocean = new boolean[size];
			exposure = new float[size];
			type = new byte[size];
			ground = new float[size];
			color = new int[size];
			light = new int[size];
		}

		/** Gives every column near water the level of its nearest water, and lists the columns worth reading. */
		void relate() {
			float[] toLand = filled(1000.0F);
			toWater = filled(1000.0F);
			findSea();
			int[] near = new int[level.length];
			for (int i = 0; i < level.length; i++) {
				near[i] = i;
				if (level[i] != UNKNOWN) {
					toWater[i] = 0.0F;
				}
			}
			sweep(toWater, near);
			findDrops(near);
			for (int i = 0; i < level.length; i++) {
				if (level[i] == UNKNOWN && loaded[i] && toDrop[i] > BRINK) {
					toLand[i] = 0.0F;
				}
			}
			sweep(toLand, null);
			probes = new int[level.length];
			int[] water = level.clone();
			float[] sea = exposure.clone();
			for (int i = 0; i < level.length; i++) {
				level[i] = water[near[i]];
				exposure[i] = sea[near[i]];
				if (loaded[i] && level[i] != UNKNOWN && exposure[i] > 0.0F && toLand[i] < OFFSHORE && toWater[i] < INLAND) {
					probes[probeCount++] = i;
				}
			}
		}

		/**
		 * Marks water that really belongs to an ocean. Flooding through connected water, rather than measuring
		 * distance, is what keeps a pond just behind the beach still.
		 */
		private void findSea() {
			int size = level.length;
			int[] queue = new int[size];
			boolean[] seen = new boolean[size];
			float[] along = filled(SEA_END);
			for (int start = 0; start < size; start++) {
				if (seen[start] || !ocean[start]) {
					continue;
				}
				int head = 0;
				int tail = 0;
				int columns = 0;
				queue[tail++] = start;
				seen[start] = true;
				while (head < tail) {
					int i = queue[head++];
					if (ocean[i]) {
						columns++;
					}
					int x = i % n;
					for (int side = 0; side < 4; side++) {
						int j = neighbour(i, x, side);
						if (j >= 0 && !seen[j] && level[j] == level[i]) {
							seen[j] = true;
							queue[tail++] = j;
						}
					}
				}
				if (columns >= SEA_COLUMNS) {
					for (int k = 0; k < tail; k++) {
						if (ocean[queue[k]]) {
							along[queue[k]] = 0.0F;
						}
					}
				}
			}
			int head = 0;
			int tail = 0;
			for (int i = 0; i < size; i++) {
				if (along[i] == 0.0F) {
					queue[tail++] = i;
				}
			}
			while (head < tail) {
				int i = queue[head++];
				int x = i % n;
				for (int side = 0; side < 4; side++) {
					int j = neighbour(i, x, side);
					if (j >= 0 && level[j] == level[i] && along[i] + 1.0F < along[j]) {
						along[j] = along[i] + 1.0F;
						queue[tail++] = j;
					}
				}
			}
			for (int i = 0; i < size; i++) {
				exposure[i] = 1.0F - smooth(SEA_FULL, SEA_END, along[i]);
			}
		}

		/** Finds wide stretches of ground well below the sea they border. */
		private void findDrops(int[] near) {
			int size = level.length;
			toDrop = filled(1000.0F);
			boolean[] low = new boolean[size];
			for (int i = 0; i < size; i++) {
				low[i] = level[i] == UNKNOWN && level[near[i]] != UNKNOWN && top[i] != UNKNOWN && top[i] < level[near[i]] - DROP;
			}
			int[] queue = new int[size];
			for (int start = 0; start < size; start++) {
				if (!low[start]) {
					continue;
				}
				int head = 0;
				int tail = 0;
				queue[tail++] = start;
				low[start] = false;
				while (head < tail) {
					int i = queue[head++];
					int x = i % n;
					for (int side = 0; side < 4; side++) {
						int j = neighbour(i, x, side);
						if (j >= 0 && low[j]) {
							low[j] = false;
							queue[tail++] = j;
						}
					}
				}
				if (tail >= DROP_COLUMNS) {
					for (int k = 0; k < tail; k++) {
						toDrop[queue[k]] = 0.0F;
					}
				}
			}
			sweep(toDrop, null);
		}

		private int neighbour(int i, int x, int side) {
			return switch (side) {
				case 0 -> x > 0 ? i - 1 : -1;
				case 1 -> x < n - 1 ? i + 1 : -1;
				case 2 -> i >= n ? i - n : -1;
				default -> i < n * (n - 1) ? i + n : -1;
			};
		}

		ShoreMap finish() {
			int size = n * n;
			float[] sea = filled(OFFSHORE);
			float[] run = filled(INLAND);
			for (int i = 0; i < probeCount; i++) {
				int p = probes[i];
				if (type[p] == ShoreMap.WATER) {
					run[p] = 0.0F;
				} else if (toDrop[p] > BRINK) {
					sea[p] = 0.0F;
				}
			}
			boolean[] known = new boolean[size];
			for (int i = 0; i < probeCount; i++) {
				known[probes[i]] = true;
			}
			sweep(sea, null);
			spread(run, known);

			float[] signed = new float[size];
			for (int i = 0; i < size; i++) {
				if (known[i] ? type[i] == ShoreMap.WATER : toWater[i] == 0.0F) {
					signed[i] = sea[i] - 0.5F;
				} else {
					// Cliffs are unreachable, but must not drag the field down for the water at their foot.
					signed[i] = 0.5F - Math.min(INLAND, run[i] < INLAND ? run[i] : toWater[i]);
				}
			}
			for (int i = 0; i < 2; i++) {
				blur(signed, n);
			}

			// Openness: how far offshore you can get nearby. Streams and ponds never reach far.
			float[] open = new float[size];
			for (int i = 0; i < size; i++) {
				open[i] = Math.max(0.0F, sea[i]);
			}
			boxMax(open, 11);
			for (int i = 0; i < size; i++) {
				open[i] = smooth(3.5F, 9.0F, open[i]) * exposure[i];
			}
			for (int i = 0; i < 3; i++) {
				blur(open, n);
			}
			for (int i = 0; i < size; i++) {
				open[i] *= smooth(DROP_CALM, DROP_FULL, toDrop[i]);
			}

			int m = n * 2 + 1;
			float[] shore = upsample(signed, m);
			float[] strength = upsample(open, m);
			blur(shore, m);
			float[] phase = new float[m * m];
			float[] variety = new float[m * m];
			for (int z = 0; z < m; z++) {
				for (int x = 0; x < m; x++) {
					double wx = x0 + x * 0.5;
					double wz = z0 + z * 0.5;
					phase[z * m + x] = 0.42F * Noise.value(wx / 31.0, wz / 31.0, 11) + 0.10F * Noise.value(wx / 9.0, wz / 9.0, 12);
					variety[z * m + x] = Noise.value(wx / 17.0, wz / 17.0, 13);
				}
			}

			float[] base = new float[size];
			for (int i = 0; i < size; i++) {
				base[i] = level[i] + SURFACE;
			}

			int row = n * 2;
			int[] cells = new int[row * row];
			int cellCount = 0;
			boolean[] used = new boolean[m * m];
			for (int z = 0; z < row; z++) {
				for (int x = 0; x < row; x++) {
					int block = (z >> 1) * n + (x >> 1);
					if (type[block] != ShoreMap.WATER && type[block] != ShoreMap.LAND) {
						continue;
					}
					int corner = z * m + x;
					if (strength[corner] < 0.03F || shore[corner] < 1.0F - INLAND || shore[corner] > OFFSHORE - 1.5F) {
						continue;
					}
					if (type[block] == ShoreMap.LAND && run[block] >= INLAND - 0.5F) {
						continue;
					}
					cells[cellCount++] = z * row + x;
					used[corner] = used[corner + 1] = used[corner + m] = used[corner + m + 1] = true;
				}
			}
			int[] corners = new int[m * m];
			int cornerCount = 0;
			for (int i = 0; i < used.length; i++) {
				if (used[i]) {
					corners[cornerCount++] = i;
				}
			}
			return new ShoreMap(x0, z0, n, type, base, ground, color, light, shore, phase, variety, strength,
					Arrays.copyOf(cells, cellCount), Arrays.copyOf(corners, cornerCount));
		}

		private float[] filled(float value) {
			float[] a = new float[n * n];
			Arrays.fill(a, value);
			return a;
		}

		/** Two-pass chamfer distance; optionally carries the source's value along. */
		private void sweep(float[] d, int[] carry) {
			for (int z = 0; z < n; z++) {
				for (int x = 0; x < n; x++) {
					int i = z * n + x;
					if (x > 0) relax(d, carry, i, i - 1, 1.0F);
					if (z > 0) {
						relax(d, carry, i, i - n, 1.0F);
						if (x > 0) relax(d, carry, i, i - n - 1, 1.4142F);
						if (x < n - 1) relax(d, carry, i, i - n + 1, 1.4142F);
					}
				}
			}
			for (int z = n - 1; z >= 0; z--) {
				for (int x = n - 1; x >= 0; x--) {
					int i = z * n + x;
					if (x < n - 1) relax(d, carry, i, i + 1, 1.0F);
					if (z < n - 1) {
						relax(d, carry, i, i + n, 1.0F);
						if (x < n - 1) relax(d, carry, i, i + n + 1, 1.4142F);
						if (x > 0) relax(d, carry, i, i + n - 1, 1.4142F);
					}
				}
			}
		}

		private static void relax(float[] d, int[] carry, int to, int from, float cost) {
			if (d[from] + cost < d[to]) {
				d[to] = d[from] + cost;
				if (carry != null) {
					carry[to] = carry[from];
				}
			}
		}

		/** Distance water has to travel over land: around walls, and reluctantly up steps. */
		private void spread(float[] d, boolean[] known) {
			boolean changed = true;
			for (int pass = 0; pass < 14 && changed; pass++) {
				changed = false;
				for (int k = 0; k < probeCount; k++) {
					int i = probes[(pass & 1) == 0 ? k : probeCount - 1 - k];
					if (type[i] != ShoreMap.LAND) {
						continue;
					}
					int x = i % n;
					int z = i / n;
					float best = d[i];
					for (int dz = -1; dz <= 1; dz++) {
						for (int dx = -1; dx <= 1; dx++) {
							int nx = x + dx;
							int nz = z + dz;
							if (dx == 0 && dz == 0 || nx < 0 || nz < 0 || nx >= n || nz >= n) {
								continue;
							}
							int j = nz * n + nx;
							if (!known[j] || type[j] != ShoreMap.WATER && type[j] != ShoreMap.LAND) {
								continue;
							}
							// No slipping diagonally between two walls.
							if (dx != 0 && dz != 0 && type[z * n + nx] == ShoreMap.WALL && type[nz * n + x] == ShoreMap.WALL) {
								continue;
							}
							float from = type[j] == ShoreMap.WATER ? level[j] + SURFACE : ground[j];
							float climb = Math.max(0.0F, ground[i] - from - 0.2F);
							float cost = dx != 0 && dz != 0 ? 1.4142F : 1.0F;
							best = Math.min(best, d[j] + cost + climb * 2.5F);
						}
					}
					if (best < d[i] - 0.001F) {
						d[i] = best;
						changed = true;
					}
				}
			}
		}

		private static void blur(float[] a, int n) {
			float[] t = new float[a.length];
			for (int z = 0; z < n; z++) {
				for (int x = 0; x < n; x++) {
					int i = z * n + x;
					t[i] = (a[x > 0 ? i - 1 : i] + 2.0F * a[i] + a[x < n - 1 ? i + 1 : i]) * 0.25F;
				}
			}
			for (int z = 0; z < n; z++) {
				for (int x = 0; x < n; x++) {
					int i = z * n + x;
					a[i] = (t[z > 0 ? i - n : i] + 2.0F * t[i] + t[z < n - 1 ? i + n : i]) * 0.25F;
				}
			}
		}

		private void boxMax(float[] a, int r) {
			float[] t = new float[a.length];
			for (int z = 0; z < n; z++) {
				for (int x = 0; x < n; x++) {
					float best = 0.0F;
					for (int k = Math.max(0, x - r); k <= Math.min(n - 1, x + r); k++) {
						best = Math.max(best, a[z * n + k]);
					}
					t[z * n + x] = best;
				}
			}
			for (int z = 0; z < n; z++) {
				for (int x = 0; x < n; x++) {
					float best = 0.0F;
					for (int k = Math.max(0, z - r); k <= Math.min(n - 1, z + r); k++) {
						best = Math.max(best, t[k * n + x]);
					}
					a[z * n + x] = best;
				}
			}
		}

		/** Block centres to half-block corners. */
		private float[] upsample(float[] a, int m) {
			float[] out = new float[m * m];
			for (int z = 0; z < m; z++) {
				float bz = Math.clamp(z * 0.5F - 0.5F, 0.0F, n - 1.001F);
				int iz = (int) bz;
				float fz = bz - iz;
				for (int x = 0; x < m; x++) {
					float bx = Math.clamp(x * 0.5F - 0.5F, 0.0F, n - 1.001F);
					int ix = (int) bx;
					float fx = bx - ix;
					int i = iz * n + ix;
					float near = a[i] + (a[i + 1] - a[i]) * fx;
					float far = a[i + n] + (a[i + n + 1] - a[i + n]) * fx;
					out[z * m + x] = near + (far - near) * fz;
				}
			}
			return out;
		}
	}

	static float smooth(float from, float to, float x) {
		float t = Math.clamp((x - from) / (to - from), 0.0F, 1.0F);
		return t * t * (3.0F - 2.0F * t);
	}
}
