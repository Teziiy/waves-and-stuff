package dev.wavesandstuff;

import java.util.List;

/** Checks on the wave code that need no game. Run with branding/tide/build.sh, then src/offlinetest/run.sh. */
public final class SeaTest {
	private static final List<String> BEACH = beach();
	private static int failed;

	public static void main(String[] args) {
		if (args.length == 0 || args[0].equals("refresh")) {
			refresh();
		}
		if (args.length == 0 || args[0].equals("feet")) {
			feet();
		}
		if (args.length == 0 || args[0].startsWith("open")) {
			open(args.length == 0 ? "open" : args[0]);
		}
		System.out.println(failed == 0 ? "All good" : failed + " failed");
		System.exit(failed == 0 ? 0 : 1);
	}

	/** The shore is read again every second or so. The waves must not blink when the new map comes in. */
	private static void refresh() {
		ShoreMap here = Tide.coast(BEACH, 34, 0, 0);
		ShoreMap again = Tide.coast(BEACH, 34, 0, 0);
		ShoreMap moved = Tide.coast(BEACH, 34, 2, 1);
		Config config = new Config();
		for (double at : new double[] {107.3, 108.0, 110.0, 111.5}) {
			for (ShoreMap next : new ShoreMap[] {again, moved}) {
				// Drawn twice within one step of the flow, as happens at high frame rates
				Sea sea = new Sea();
				SurfMask before = null;
				for (double t = 100.0; t < at; t += 1 / 30.0) {
					before = sea.advance(here, t, 60, 55, config, Wake.NONE);
				}
				SurfMask after = sea.advance(next, sea.time() - 0.05, 60, 55, config, Wake.NONE);
				String where = "at " + at + (next == moved ? " after walking" : "");
				// Only where both maps reach: walking brings in new coast on one side and drops some on the other.
				same("foam " + where, inside(before, before.foam), inside(after, after.foam));
				same("water " + where, inside(before, before.sheet), inside(after, after.sheet));
				same("damp " + where, damp(before), damp(after));
			}
		}
	}

	private static void same(String what, int a, int b) {
		boolean ok = a > 0 && Math.abs(a - b) <= a * 0.02 + 2;
		System.out.println((ok ? "ok    " : "FAIL  ") + what + ": " + a + " -> " + b);
		failed += ok ? 0 : 1;
	}

	private static final int FROM = 20;
	private static final int TO = 100;

	private static int inside(SurfMask mask, it.unimi.dsi.fastutil.ints.IntArrayList rects) {
		int row = mask.map.n * 2;
		int sum = 0;
		for (int i = 0; i < rects.size(); i += 2) {
			int cell = rects.getInt(i);
			int r = rects.getInt(i + 1);
			double x = mask.map.originX + cell % row * 0.5;
			double z = mask.map.originZ + cell / row * 0.5;
			if (x >= FROM && x < TO && z >= FROM && z < TO) {
				sum += (SurfMask.x1(r) - SurfMask.x0(r)) * (SurfMask.z1(r) - SurfMask.z0(r));
			}
		}
		return sum;
	}

	private static int damp(SurfMask mask) {
		int row = mask.map.n * 2;
		int sum = 0;
		for (int i = 0; i < mask.damp.size(); i++) {
			int cell = mask.damp.getInt(i);
			double x = mask.map.originX + cell % row * 0.5;
			double z = mask.map.originZ + cell / row * 0.5;
			sum += x >= FROM && x < TO && z >= FROM && z < TO ? 1 : 0;
		}
		return sum;
	}

	/** Foam pixels of a square patch of the world, 16 to a block. */
	private static boolean[] foam(SurfMask mask, int x0, int z0, int size) {
		boolean[] white = new boolean[size * size * 256];
		int row = mask.map.n * 2;
		for (int i = 0; i < mask.foam.size(); i += 2) {
			int cell = mask.foam.getInt(i);
			int r = mask.foam.getInt(i + 1);
			int px = (mask.map.originX - x0) * 16 + cell % row * 8;
			int pz = (mask.map.originZ - z0) * 16 + cell / row * 8;
			for (int z = pz + SurfMask.z0(r); z < pz + SurfMask.z1(r); z++) {
				for (int x = px + SurfMask.x0(r); x < px + SurfMask.x1(r); x++) {
					if (x >= 0 && z >= 0 && x < size * 16 && z < size * 16) {
						white[z * size * 16 + x] = true;
					}
				}
			}
		}
		return white;
	}

	/** Runs through a wave, then stands in one: foam has to show, and no pixel may flash on and off. */
	private static void feet() {
		ShoreMap map = Tide.coast(BEACH, 34, 0, 0);
		Config config = new Config();
		int[] quiet = new int[2];
		for (int mode = 0; mode < 3; mode++) {
			String who = mode == 0 ? "nobody" : mode == 1 ? "running" : "standing";
			Sea sea = new Sea();
			var marks = new java.util.ArrayList<Wake.Mark>();
			int white = 0, flashes = 0;
			int[] around = new int[2];
			boolean[] was = null, before = null;
			for (int tick = 0; tick < 230; tick++) {
				double t = 100.0 + tick / 20.0;
				double x = mode == 1 ? 52.0 + (tick - 150) * 0.28 : 60.0;
				double z = 34 + 18.5;
				boolean in = mode > 0 && tick > 150;
				marks.removeIf(mark -> mark.gone(t));
				if (in && mode == 1 && tick % 5 == 0) {
					marks.add(new Wake.Mark(x + 0.55, z + (tick % 2 == 0 ? 0.13 : -0.13), t, 1.0F, 0.4F, 0.0F));
				}
				if (in && mode == 1) {
					marks.add(new Wake.Mark(x + 0.28, z, t + 0.05, 0.5F, 0.0F, 0.0F));
				}
				var bodies = in ? List.of(new Wake.Body(1, x, z, mode == 1 ? 5.6F : 0.0F, 0.0F)) : List.<Wake.Body>of();
				for (int part = 0; part < 3; part++) {
					SurfMask mask = sea.advance(map, t + part / 60.0, 60, 55, config, new Wake(List.copyOf(marks), bodies));
					if (tick <= 150) {
						continue;
					}
					boolean[] now = foam(mask, 50, 48, 22);
					for (int i = 0; i < now.length; i++) {
						if (now[i]) {
							white++;
							// Within a block of where the runner is now, and of where the other one stands
							double px = 50 + (i % 352 + 0.5) / 16.0;
							double pz = 48 + (i / 352 + 0.5) / 16.0;
							around[0] += Math.hypot(px - 52.0 - (tick - 150) * 0.28, pz - z) < 1.0 ? 1 : 0;
							around[1] += Math.hypot(px - 60.0, pz - z) < 1.0 ? 1 : 0;
						}
						if (before != null && now[i] == before[i] && now[i] != was[i]) {
							flashes++;
						}
					}
					before = was;
					was = now;
				}
			}
			System.out.println(who + ": white pixels " + white + ", around the feet " + around[0] / 237 + " and " + around[1] / 237 + " a frame, one-frame flashes " + flashes + " in 237 frames");
			if (mode == 0) {
				quiet = around;
			} else {
				check(who + " makes foam", around[mode - 1] > quiet[mode - 1] * 1.25);
				check(who + " does not flicker", flashes < white * 0.002);
			}
		}
	}

	/** Someone runs about, and stands, in the sea itself. Only the waves passing through may foam, never the flat water between them. */
	private static void open(String which) {
		ShoreMap map = Tide.coast(BEACH, 34, 0, 0);
		for (float height : new float[] {0.8F, 0.35F}) {
			if (!which.equals("open") && !which.equals("open" + height)) {
				continue;
			}
			Config config = new Config();
			config.waveHeight = height;
			for (double out : new double[] {1.5, 5.0, 11.0}) {
				Sea with = new Sea();
				Sea without = new Sea();
				var marks = new java.util.ArrayList<Wake.Mark>();
				long onWave = 0, onFlat = 0;
				for (int tick = 0; tick < 400; tick++) {
					double t = 100.0 + tick / 20.0;
					double x = 60.0 + 4.0 * Math.sin(tick * 0.07);
					double z = 34 + 20 + out;
					marks.removeIf(mark -> mark.gone(t));
					marks.add(new Wake.Mark(x, z, t, 0.8F, 0.0F, 0.0F));
					Wake wake = new Wake(List.copyOf(marks), List.of(new Wake.Body(1, x, z, 0.0F, 0.0F)));
					SurfMask a = with.advance(map, t, 60, 55, config, wake);
					SurfMask b = without.advance(map, t, 60, 55, config, Wake.NONE);
					if (tick < 100) {
						continue;
					}
					boolean[] own = foam(a, 50, 54, 22);
					boolean[] plain = foam(b, 50, 54, 22);
					float[] raised = a.frames[a.frames.length - 1].raised;
					for (int i = 0; i < own.length; i++) {
						if (own[i] && !plain[i]) {
							int cx = (int) ((50 - map.originX + (i % 352) / 16.0) * 2.0);
							int cz = (int) ((54 - map.originZ + (i / 352) / 16.0) * 2.0);
							int c = cz * map.m + cx;
							float up = Math.max(Math.max(raised[c], raised[c + 1]), Math.max(raised[c + map.m], raised[c + map.m + 1]));
							if (up < 0.15F * height / 0.8F) {
								onFlat++;
							} else {
								onWave++;
							}
						}
					}
				}
				String who = "waves " + height + ", " + out + " blocks out: ";
				System.out.println(who + "extra foam on waves " + onWave + ", on flat water " + onFlat);
				check(who + "flat water stays clean", onFlat == 0);
				if (out < 6.0) {
					check(who + "waves still foam", onWave > 1000);
				}
			}
		}
	}

	private static void check(String what, boolean ok) {
		System.out.println((ok ? "ok    " : "FAIL  ") + what);
		failed += ok ? 0 : 1;
	}

	private static List<String> beach() {
		var rows = new java.util.ArrayList<String>();
		for (int z = 0; z < 40; z++) {
			rows.add((z < 20 ? "." : "~").repeat(50));
		}
		return rows;
	}
}
