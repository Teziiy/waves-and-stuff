package dev.wavesandstuff;

import java.io.*;
import java.nio.file.*;
import java.util.*;

/**
 * Runs the mod's real wave code over a little beach with letters standing on it, and writes what is wet, foamy and
 * damp for paint.py to colour in. Tide FILE.map OUT frames step from [setting=value ...]
 * Map: "~" sea, "." sand, "#" (or any capital) a block standing up; one character a block, sea at the bottom.
 */
public final class Tide {
	public static void main(String[] a) throws Exception {
		List<String> rows = Files.readAllLines(Path.of(a[0]));
		int w = rows.stream().mapToInt(String::length).max().orElse(0), h = rows.size();
		int frames = Integer.parseInt(a[2]);
		double step = Double.parseDouble(a[3]), from = Double.parseDouble(a[4]);
		Config config = new Config();
		int lead = 34;
		for (int i = 5; i < a.length; i++) {
			String[] kv = a[i].split("=");
			var f = Config.class.getField(kv[0]);
			if (f.getType() == int.class) f.setInt(config, Integer.parseInt(kv[1])); else f.setFloat(config, Float.parseFloat(kv[1]));
		}
		ShoreMap map = coast(rows, lead, 0, 0);
		int n = map.n;
		config.radius = n;
		Sea sea = new Sea();
		int row = map.n * 2, m = map.m;
		double t0 = 100, start = t0 + 9 + from;
		try (var out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(Path.of(a[1])), 1 << 20))) {
			out.writeInt(w * 16); out.writeInt(h * 16); out.writeInt(frames);
			byte[] px = new byte[w * 16 * h * 16];
			int f = 0;
			for (double t = t0; f < frames; t += 1 / 30.0) {
				SurfMask mask = sea.advance(map, t, n / 2.0, n / 2.0, config, Wake.NONE);
				if (t < start + f * step) continue;
				f++;
				// low nibble: 1 sheet, 2-5 foam opacity 1-4; high nibble: damp 0-15
				for (int z = 0; z < h * 16; z++) for (int x = 0; x < w * 16; x++) {
					int gx = x + lead * 16, gz = z + lead * 16, cx = gx / 8, cz = gz / 8, c = cz * m + cx;
					float fx = (gx % 8 + 0.5F) / 8, fz = (gz % 8 + 0.5F) / 8;
					float d = lerp(lerp(mask.dampness[c], mask.dampness[c + 1], fx), lerp(mask.dampness[c + m], mask.dampness[c + m + 1], fx), fz);
					px[z * w * 16 + x] = (byte) (Math.clamp((int) (d * 15.99F), 0, 15) << 4);
				}
				for (int pass = 0; pass < 2; pass++) {
					var list = pass == 0 ? mask.sheet : mask.foam;
					for (int k = 0; k < list.size(); k += 2) {
						int q = list.getInt(k), r = list.getInt(k + 1);
						for (int z = SurfMask.z0(r); z < SurfMask.z1(r); z++) for (int x = SurfMask.x0(r); x < SurfMask.x1(r); x++) {
							int gx = q % row * 8 + x - lead * 16, gz = q / row * 8 + z - lead * 16;
							if (gx < 0 || gz < 0 || gx >= w * 16 || gz >= h * 16) continue;
							int p = gz * w * 16 + gx;
							px[p] = (byte) (px[p] & 0xF0 | (pass == 0 ? 1 : 1 + SurfMask.opacity(r)));
						}
					}
				}
				out.write(px);
				// How high the swell stands, per half block
				Sea.Frame now = mask.frames[mask.frames.length - 1];
				for (int cz = 0; cz < h * 2; cz++) for (int cx = 0; cx < w * 2; cx++) out.writeByte(Math.clamp((int) (now.raised[(cz + lead * 2) * m + cx + lead * 2] * 200), 0, 255));
			}
		}
	}

	/** The shore those rows draw, scanned by the mod's own code. The map's corner can be moved, as when the player walks. */
	static ShoreMap coast(List<String> rows, int lead, int x0, int z0) {
		int w = rows.stream().mapToInt(String::length).max().orElse(0), h = rows.size();
		int n = Math.max(w, h) + 2 * lead;
		// The middle of the picture, so nothing fades at the rim
		var s = new ShoreScanner.Scan(n, x0, z0);
		char[] at = new char[n * n];
		for (int z = 0; z < n; z++) for (int x = 0; x < n; x++) {
			int mx = x + x0 - lead, mz = z + z0 - lead;
			char c = mz < 0 ? '.' : mz >= h ? '~' : mx < 0 || mx >= Math.max(w, 1) ? edge(rows, mz, mx < 0) : mx < rows.get(mz).length() ? rows.get(mz).charAt(mx) : '.';
			int i = z * n + x;
			at[i] = c;
			boolean sea = c == '~';
			s.loaded[i] = true;
			s.top[i] = 62;
			s.level[i] = sea ? 62 : Integer.MIN_VALUE;
			s.ocean[i] = sea;
		}
		s.relate();
		for (int k = 0; k < s.probeCount; k++) {
			int i = s.probes[k];
			s.type[i] = at[i] == '~' ? ShoreMap.WATER : at[i] == '.' ? ShoreMap.LAND : ShoreMap.WALL;
			s.ground[i] = at[i] == '~' || at[i] == '.' ? 63 : 64;
		}
		return s.finish();
	}

	private static char edge(List<String> rows, int z, boolean left) {
		String r = rows.get(z);
		char c = left ? r.charAt(0) : r.charAt(r.length() - 1);
		return c == '~' ? '~' : '.';
	}

	private static float lerp(float a, float b, float f) { return a + (b - a) * f; }
}
