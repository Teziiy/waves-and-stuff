package dev.wavesandstuff.devtest;

import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/** The film set: a sandy cove with a pond behind it, sculpted into a generated coast. Sea to the east. */
final class Cove {
	/** Top block of the shore; the sea stands one below the top of it. */
	static final int SEA = 62;
	/** Middle of the set. */
	static final int X = -40;
	static final int Z = 70;
	private static final int REACH = 62;

	/** A nearly straight waterline, for the lettering. */
	static boolean straight;

	private Cove() {
	}

	static double coast(double z) {
		double d = z - Z;
		if (straight) {
			return X + 0.8 * Math.sin(d / 5.0);
		}
		return X + 5.0 * Math.sin(d / 14.0) + 1.6 * Math.sin(d / 5.3 + 1.0) - d * d / 420.0;
	}

	/** Ground height at a distance inland (negative at sea). */
	private static double shape(double inland, int x, int z) {
		double bumps = 0.9 * Math.sin(x / 7.0 + 1.3) * Math.cos(z / 9.0) + 0.5 * Math.sin((x + z) / 4.1);
		if (inland < 0) {
			return Math.max(46, SEA - 0.6 + inland * 0.34 + bumps * Math.min(1.0, -inland / 9.0));
		}
		double wide = 9.0 + 2.0 * Math.sin(z / 6.0);
		return inland < wide ? SEA : SEA + 0.6 + Math.min(9, Math.pow((inland - wide) / 5.2, 1.15)) + bumps * 0.5;
	}

	static void build(ServerLevel level) {
		var pos = new BlockPos.MutableBlockPos();
		Random random = new Random(7);
		for (int x = X - REACH; x <= X + REACH; x++) {
			for (int z = Z - REACH; z <= Z + REACH; z++) {
				double edge = Math.max(Math.abs(x - X), Math.abs(z - Z));
				double keep = Math.clamp((edge - REACH + 26) / 26.0, 0.0, 1.0);
				int was = level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) - 1;
				while (was > 40 && soft(level.getBlockState(pos.set(x, was, z)))) {
					was--;
				}
				double inland = coast(z) - x;
				double want = shape(inland, x, z);
				int top = (int) Math.round(want + (was - want) * keep * keep * (3 - 2 * keep));
				double off = straight ? 99 : Math.hypot((x - X + 25) / 1.25, z - Z - 6);
				boolean pond = off < 6.2 + 0.8 * Math.sin(Math.atan2(z - Z - 6, x - X + 25) * 3);
				boolean rim = off < 8;
				if (off < 20) {
					top = pond ? SEA - 3 : Math.min(top, SEA + (int) Math.round(Math.max(0, off - 8) * 0.3));
				}
				boolean cut = keep > 0 && top > SEA + 5;
				if (cut) {
					if (top >= was && keep > 0.97) {
						continue;
					}
					top += random.nextInt(2);
				}
				boolean grass = cut || inland > 17 + 2.5 * Math.sin(z / 5.0) && !pond && top > SEA || rim && !pond && inland > 20;
				for (int y = 44; y <= 104; y++) {
					BlockState state;
					if (y > top) {
						state = y <= SEA ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState();
					} else if (grass) {
						state = y == top ? Blocks.GRASS_BLOCK.defaultBlockState() : y > top - 3 ? Blocks.DIRT.defaultBlockState() : Blocks.STONE.defaultBlockState();
					} else {
						state = y > top - 3 ? Blocks.SAND.defaultBlockState() : Blocks.SANDSTONE.defaultBlockState();
					}
					if (level.getBlockState(pos.set(x, y, z)) != state) {
						level.setBlock(pos, state, 2);
					}
				}
			}
		}
		for (int i = 0; i < 260; i++) {
			int x = X - 18 - random.nextInt(34);
			int z = Z - 44 + random.nextInt(90);
			int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
			if (level.getBlockState(pos.set(x, y - 1, z)).is(Blocks.GRASS_BLOCK)) {
				level.setBlock(pos.set(x, y, z), (random.nextInt(4) == 0 ? Blocks.FERN : Blocks.SHORT_GRASS).defaultBlockState(), 2);
			}
		}
		int[][] palms = {{-17, -13, 8, 1, 0}, {-19, -9, 10, 1, -1}, {-16, 17, 9, 1, 1}, {-21, 21, 7, 0, 1}, {-20, -30, 9, 1, 0}, {-26, -22, 11, 0, -1},
				{-24, 33, 10, 1, 0}, {-40, -9, 9, 1, 0}, {-38, 22, 8, 0, 1}, {-34, -12, 10, -1, 0}, {-15, 37, 7, 1, -1}};
		for (int[] p : palms) {
			// Nothing between the lens and the lettering
			if (straight && p[1] > -28 && p[1] < 30) {
				continue;
			}
			palm(level, X + p[0], Z + p[1], p[2], p[3], p[4]);
		}
	}

	private static boolean soft(BlockState state) {
		return state.getBlock() instanceof LeavesBlock || state.is(net.minecraft.tags.BlockTags.LOGS) || state.canBeReplaced();
	}

	/** Leans towards (dx, dz). */
	static void palm(ServerLevel level, int x, int z, int height, int dx, int dz) {
		int y = level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z);
		double lean = 0;
		int px = x;
		int pz = z;
		for (int i = 0; i < height; i++) {
			lean += i < height / 2 ? 0.18 : 0.42;
			px = x + dx * (int) lean;
			pz = z + dz * (int) lean;
			put(level, px, y + i, pz, Blocks.JUNGLE_LOG);
		}
		int top = y + height;
		put(level, px, top, pz, Blocks.JUNGLE_LEAVES);
		for (int a = -1; a <= 1; a++) {
			for (int b = -1; b <= 1; b++) {
				if (a == 0 && b == 0) {
					continue;
				}
				int far = a != 0 && b != 0 ? 3 : 4;
				for (int i = 1; i <= far; i++) {
					put(level, px + a * i, top - (i == far ? 2 : i == far - 1 ? 1 : 0), pz + b * i, Blocks.JUNGLE_LEAVES);
					if (i == far - 1) {
						put(level, px + a * i, top, pz + b * i, Blocks.JUNGLE_LEAVES);
					}
				}
			}
		}
		put(level, px + 1, top - 1, pz, Blocks.JUNGLE_LEAVES);
		put(level, px, top - 1, pz + 1, Blocks.JUNGLE_LEAVES);
	}

	private static void put(ServerLevel level, int x, int y, int z, Block block) {
		BlockState state = block.defaultBlockState();
		if (state.hasProperty(LeavesBlock.PERSISTENT)) {
			state = state.setValue(LeavesBlock.PERSISTENT, true);
		}
		if (block != Blocks.JUNGLE_LEAVES || level.getBlockState(new BlockPos(x, y, z)).isAir()) {
			level.setBlock(new BlockPos(x, y, z), state, 2);
		}
	}

	/** Lettering lying on the ground, "#" for a block, first row furthest north; two blocks tall. */
	static void letters(ServerLevel level, int x, int y, int z, int tall, Block block, Direction read, String[] rows) {
		for (int r = 0; r < rows.length; r++) {
			for (int c = 0; c < rows[r].length(); c++) {
				if (rows[r].charAt(c) != '#') {
					continue;
				}
				int px = x + read.getStepX() * c + read.getClockWise().getStepX() * r;
				int pz = z + read.getStepZ() * c + read.getClockWise().getStepZ() * r;
				for (int h = 0; h < tall; h++) {
					level.setBlock(new BlockPos(px, y + h, pz), block.defaultBlockState(), 2);
				}
			}
		}
	}
}
