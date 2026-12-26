package dev.wavesandstuff;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

/** Evaluates wave heights for this frame and writes the triangles. Render thread only. */
final class SurfRenderer {
	private static final Identifier WATER_SPRITE = Identifier.withDefaultNamespace("block/water_still");
	private static final Identifier FOAM_SPRITE = Identifier.fromNamespaceAndPath("waves-and-stuff", "block/foam");
	private static final Identifier DAMP_SPRITE = Identifier.fromNamespaceAndPath("waves-and-stuff", "block/damp");
	private static final BlockState WATER = Blocks.WATER.defaultBlockState();
	/** Thickness of the sheet on land, enough to clear the ground without visible floating. */
	private static final float FILM = 0.022F;
	private static final float FOAM_LIFT = 0.012F;
	private static final float DAMP_LIFT = 0.007F;
	/** Seconds the picture trails the newest moment, so it can glide between two known ones. */
	private static final double DELAY = 0.04;
	/** Swell lower than this is left to the normal water surface. */
	private static final float VISIBLE = 0.012F;

	/** Per half-block corner. */
	private float[] raised = new float[0];
	private float[] film = new float[0];
	/** Height of the water at each corner, or of dry ground; for slopes that carry on across the waterline. */
	private float[] top = new float[0];
	/** Still height of that corner, NaN where there is neither. */
	private float[] rest = new float[0];
	private boolean[] onSea = new boolean[0];
	/** Where sea meets land, how far the land stands above the still sea; 0 elsewhere. */
	private float[] bank = new float[0];
	/** How far the land at a corner stands above the still sea; 0 at sea. */
	private float[] stands = new float[0];
	private ShoreMap map;

	// Scratch for the current cell.
	private final float[] y = new float[4];
	private final float[] nx = new float[4];
	private final float[] nz = new float[4];
	private final int[] shade = new int[4];
	private final float[] fade = {1.0F, 1.0F, 1.0F, 1.0F};

	private Matrix4f pose;
	private VertexConsumer out;
	private TextureAtlasSprite sprite;
	/** Where the water goes when Water & Stuff draws it, else null. */
	private WaterCompat.Shore shore;
	private double camX;
	private double camY;
	private double camZ;
	private int light;
	private int alpha;

	/** Sea surface above rest at a corner of this cell, as last drawn. */
	float raisedAt(ShoreMap map, int cell) {
		return map == this.map ? raised[corner(cell)] : 0.0F;
	}

	void animate(SurfMask mask, double time, double camX, double camY, double camZ, Matrix4fc view) {
		lookX = -view.m02();
		lookY = -view.m12();
		lookZ = -view.m22();
		ShoreMap map = mask.map;
		if (map != this.map) {
			this.map = map;
			raised = new float[map.m * map.m];
			film = new float[map.m * map.m];
			level();
		}
		this.camX = camX;
		this.camY = camY;
		this.camZ = camZ;
		Sea.Frame[] frames = mask.frames;
		double shown = time - DELAY;
		int later = frames.length - 1;
		while (later > 0 && frames[later - 1].time >= shown) {
			later--;
		}
		Sea.Frame b = frames[later];
		Sea.Frame a = frames[Math.max(0, later - 1)];
		float blend = a == b ? 1.0F : (float) Math.clamp((shown - a.time) / (b.time - a.time), 0.0, 1.0);
		for (int c : map.corners) {
			raised[c] = a.raised[c] + (b.raised[c] - a.raised[c]) * blend;
			film[c] = a.film[c] + (b.film[c] - a.film[c]) * blend;
			// Never below the sheet it meets on the land, or the side of the sand block shows between them.
			float room = headroom(c);
			film[c] = Math.min(film[c], Math.max(0.0F, room - stands[c] - FILM));
			float held = bank[c] == 0.0F ? 0.0F : bank[c] + FILM + film[c];
			raised[c] = Math.min(raised[c], Math.max(room, held));
			top[c] = rest[c] + (onSea[c] ? raised[c] : film[c]);
		}
	}

	private void level() {
		int m = map.m;
		int row = map.n * 2;
		top = new float[m * m];
		rest = new float[m * m];
		onSea = new boolean[m * m];
		bank = new float[m * m];
		stands = new float[m * m];
		java.util.Arrays.fill(top, Float.NaN);
		java.util.Arrays.fill(rest, Float.NaN);
		for (int c : map.corners) {
			int x = c % m;
			int z = c / m;
			float land = Float.NaN;
			for (int k = 0; k < 4; k++) {
				int cx = x - (k & 1);
				int cz = z - (k >> 1);
				if (cx < 0 || cz < 0 || cx >= row || cz >= row) {
					continue;
				}
				int block = map.blockOfCell(cz * row + cx);
				if (map.type[block] == ShoreMap.WATER) {
					rest[c] = map.base[block];
					onSea[c] = true;
				} else if (map.type[block] == ShoreMap.LAND) {
					land = map.ground[block];
					stands[c] = Math.max(0.0F, land - map.base[block]);
					if (!onSea[c]) {
						rest[c] = land;
					}
				}
			}
			if (onSea[c] && !Float.isNaN(land)) {
				bank[c] = Math.max(0.0F, land - rest[c]);
			}
		}
	}

	/** Rise from one corner to another; flat where the far one is a wall or out of range. */
	private float slope(int from, int to, int middle) {
		float a = Float.isNaN(top[from]) ? top[middle] : top[from];
		float b = Float.isNaN(top[to]) ? top[middle] : top[to];
		float d = b - a;
		return Float.isNaN(d) ? 0.0F : d;
	}

	/** Highest the sea may stand here without washing over the eye: a swimmer's head rides on top of the swell. */
	private float headroom(int c) {
		int x = c % map.m;
		int z = c / map.m;
		int block = Math.min(z / 2, map.n - 1) * map.n + Math.min(x / 2, map.n - 1);
		float above = (float) (camY - map.base[block]) - 0.15F;
		if (above > 1.5F) {
			return Float.MAX_VALUE;
		}
		double dx = map.originX + x * 0.5 - camX;
		double dz = map.originZ + z * 0.5 - camZ;
		return Math.max(0.0F, above) + 0.12F * Math.max(0.0F, (float) Math.sqrt(dx * dx + dz * dz) - 1.0F);
	}

	private int corner(int cell) {
		int row = map.n * 2;
		return cell / row * map.m + cell % row;
	}

	/** Surface height over a given block type at a corner. */
	private float surface(int block, int c) {
		return map.type[block] == ShoreMap.WATER ? map.base[block] + raised[c] + 0.003F : map.ground[block] + FILM + film[c];
	}

	/**
	 * Shaderpacks bob water by up to 0.075 downwards, which would sink a thin sheet into the ground in patches. They
	 * leave it alone within 0.055 above a whole block, so it stays under that or goes high enough to bob freely.
	 */
	private float clear(int block, float height) {
		if (!shaders) {
			return height;
		}
		float whole = (float) Math.floor(height + 0.005F);
		if (height - whole < 0.05F) {
			return height;
		}
		return Math.max(height, (map.type[block] == ShoreMap.WATER ? whole : map.ground[block]) + 0.09F);
	}

	private void load(int cell, boolean tinted) {
		int block = map.blockOfCell(cell);
		int m = map.m;
		int c = corner(cell);
		int rgb = WaterCompat.tint(map.color[block]);
		light = map.light[block];
		for (int i = 0; i < 4; i++) {
			int at = c + (i & 1) + (i >> 1) * m;
			y[i] = surface(block, at);
			int x = at % m;
			int z = at / m;
			float dx = slope(x > 0 ? at - 1 : at, x < m - 1 ? at + 1 : at, at);
			float dz = slope(z > 0 ? at - m : at, z < m - 1 ? at + m : at, at);
			float length = (float) Math.sqrt(dx * dx + dz * dz + 1.0F);
			nx[i] = -dx / length;
			nz[i] = -dz / length;
			if (tinted) {
				if (shaders) {
					shade[i] = rgb;
				} else {
					// Lit from one side like the rest of the world, and light shining through where the crest is thin.
					float s = Math.clamp(0.98F + 0.36F * nx[i] + 0.26F * nz[i], 0.72F, 1.2F);
					float glow = 0.42F * ShoreScanner.smooth(0.12F, 0.75F, Float.isNaN(top[at]) ? 0.0F : top[at] - map.base[block]);
					shade[i] = scale(mix(rgb, 0x8FE3E8, glow), s);
				}
			} else {
				shade[i] = 0xFFFFFF;
			}
		}
	}

	private static int mix(int a, int b, float t) {
		int r = (int) ((a >> 16 & 255) * (1.0F - t) + (b >> 16 & 255) * t);
		int g = (int) ((a >> 8 & 255) * (1.0F - t) + (b >> 8 & 255) * t);
		return r << 16 | g << 8 | (int) ((a & 255) * (1.0F - t) + (b & 255) * t);
	}

	private static int scale(int rgb, float s) {
		int r = Math.min(255, (int) ((rgb >> 16 & 255) * s));
		int g = Math.min(255, (int) ((rgb >> 8 & 255) * s));
		int b = Math.min(255, (int) ((rgb & 255) * s));
		return r << 16 | g << 8 | b;
	}

	private boolean shaders;
	private float lean = 1.0F;
	private boolean triangles;
	private float lookX;
	private float lookY;
	private float lookZ;

	/** Cheap test against a cone a little wider than any field of view the game allows. */
	private boolean hidden(int cell) {
		int row = map.n * 2;
		float dx = (float) (map.originX + (cell % row) * 0.5 + 0.25 - camX);
		float dz = (float) (map.originZ + (cell / row) * 0.5 + 0.25 - camZ);
		float dy = (float) (map.base[map.blockOfCell(cell)] - camY);
		float d2 = dx * dx + dy * dy + dz * dz;
		return d2 > 9.0F && dx * lookX + dy * lookY + dz * lookZ < 0.24F * (float) Math.sqrt(d2);
	}

	private void begin(PoseStack.Pose pose, VertexConsumer out, TextureAtlas atlas, Identifier sprite, boolean shaders) {
		this.pose = pose.pose();
		this.out = out;
		this.sprite = atlas.getSprite(sprite);
		this.shaders = shaders;
		// At a crest's silhouette the true normal leans past edge-on, which shaderpacks shade as a black
		// line. Easing the lean keeps every visible bit of water facing the viewer.
		this.lean = shaders ? 0.4F : 1.0F;
	}

	/**
	 * @param layered vanilla's improved transparency is on: the flat water below shows through instead of being
	 *                hidden, so the swell has to fade in with height or it gets a hard dark outline
	 */
	void water(PoseStack.Pose pose, VertexConsumer buffer, TextureAtlas atlas, SurfMask mask, boolean shaders, boolean layered) {
		if (mask.map != map) {
			return;
		}
		begin(pose, buffer, atlas, WATER_SPRITE, shaders);
		IrisCompat.beginBlock(buffer, WATER);
		alpha = 255;
		triangles = true;
		int m = map.m;
		for (int i = 0; i < mask.sea.size(); i++) {
			int cell = mask.sea.getInt(i);
			int c = corner(cell);
			if (Math.max(Math.max(raised[c], raised[c + 1]), Math.max(raised[c + m], raised[c + m + 1])) < VISIBLE || hidden(cell)) {
				continue;
			}
			load(cell, true);
			if (layered) {
				for (int k = 0; k < 4; k++) {
					int at = c + (k & 1) + (k >> 1) * m;
					// As solid as the sheet where the two meet, so no sand shows between them.
					fade[k] = Math.max(0.6F * ShoreScanner.smooth(0.0F, 0.45F, raised[at]), bank[at] == 0.0F ? 0.0F : 0.8F * ShoreScanner.smooth(0.3F, 0.9F, raised[at] / bank[at]));
				}
			}
			rect(cell, 0, 0, SurfMask.PIXELS, SurfMask.PIXELS, 0.0F);
			if (!shaders) {
				// One coat of the water texture lets the sky through, and a wave seen from the side looks hollow.
				// Taller water gets a second.
				float most = 0.0F;
				for (int k = 0; k < 4; k++) {
					fade[k] = ShoreScanner.smooth(0.10F, 0.45F, raised[c + (k & 1) + (k >> 1) * m]);
					most = Math.max(most, fade[k]);
				}
				if (most > 0.02F) {
					rect(cell, 0, 0, SurfMask.PIXELS, SurfMask.PIXELS, 0.0F);
				}
				java.util.Arrays.fill(fade, 1.0F);
			}
		}
		java.util.Arrays.fill(fade, 1.0F);
		// The sheet is shallower than the sea, so let more of the ground through.
		alpha = shaders ? 255 : 205;
		IntArrayList sheet = mask.sheet;
		int loaded = -1;
		int skipped = -1;
		for (int i = 0; i < sheet.size(); i += 2) {
			int cell = sheet.getInt(i);
			int r = sheet.getInt(i + 1);
			if (cell == skipped) {
				continue;
			}
			if (cell != loaded) {
				if (hidden(cell)) {
					skipped = cell;
					continue;
				}
				load(cell, true);
				loaded = cell;
			}
			rect(cell, SurfMask.x0(r), SurfMask.z0(r), SurfMask.x1(r), SurfMask.z1(r), 0.0F);
		}
		for (int i = 0; i < mask.edges.size(); i += 2) {
			if (hidden(mask.edges.getInt(i))) {
				continue;
			}
			edge(mask.edges.getInt(i), mask.edges.getInt(i + 1));
		}
		IrisCompat.endBlock(buffer);
	}

	/** Hands this frame's waves to Water & Stuff, which draws them as part of the sea. */
	void describe(WaterCompat.Shore shore, SurfMask mask) {
		if (mask.map != map || mask.pixels == null) {
			return;
		}
		shore.sea(map.originX, map.originZ, map.m, top, still(), map.shore);
		shore.pixels(map.n, mask.pixels, mask.stamp);
		this.shore = shore;
		shaders = false;
		lean = 1.0F;
		alpha = 0;
		triangles = true;
		for (int i = 0; i < mask.sheet.size(); i += 2) {
			int cell = mask.sheet.getInt(i);
			if (!hidden(cell)) {
				load(cell, false);
				java.util.Arrays.fill(shade, WaterCompat.tint(map.color[map.blockOfCell(cell)]));
				rect(cell, 0, 0, SurfMask.PIXELS, SurfMask.PIXELS, 0.0F);
			}
		}
		alpha = 255;
		for (int i = 0; i < mask.edges.size(); i += 2) {
			if (!hidden(mask.edges.getInt(i))) {
				lip(mask.edges.getInt(i), mask.edges.getInt(i + 1));
			}
		}
		this.shore = null;
	}

	/**
	 * Closes the step between water on a block and the water below it. The sea is drawn by Water & Stuff on a grid of its
	 * own, so its height at the edge never matches ours exactly: reach well below it, where the sea hides the rest.
	 */
	private void lip(int cell, int flags) {
		int row = map.n * 2;
		boolean alongZ = (flags & 1) == 0;
		boolean fromA = (flags & 2) != 0;
		int next = alongZ ? cell + 1 : cell + row;
		int high = map.blockOfCell(fromA ? cell : next);
		int low = map.blockOfCell(fromA ? next : cell);
		int c0 = corner(cell) + (alongZ ? 1 : map.m);
		int c1 = c0 + (alongZ ? map.m : 1);
		float t0 = (flags >> 4 & 15) / (float) SurfMask.PIXELS;
		float t1 = (flags >> 8 & 15) / (float) SurfMask.PIXELS;
		float high0 = surface(high, c0) + (surface(high, c1) - surface(high, c0)) * t0;
		float high1 = surface(high, c0) + (surface(high, c1) - surface(high, c0)) * t1;
		boolean sea = map.type[low] == ShoreMap.WATER;
		float below = sea ? Math.min(map.base[low], Math.min(surface(low, c0), surface(low, c1))) - 0.12F : Math.min(high0, high1);
		if (!sea) {
			below = Math.min(below, Math.min(surface(low, c0), surface(low, c1)));
		}
		light = map.light[high];
		int color = WaterCompat.tint(map.color[high]);
		double out = fromA ? 0.004 : -0.004;
		// Back over the top of the block as well, or the very edge shows from close up.
		double in = fromA ? -0.012 : 0.012;
		double edge = alongZ ? map.originX + (cell % row + 1) * 0.5 : map.originZ + (cell / row + 1) * 0.5;
		double along = alongZ ? map.originZ + cell / row * 0.5 : map.originX + cell % row * 0.5;
		strip(alongZ, edge + in, along + t0 * 0.5, along + t1 * 0.5, high0, high1, edge + out, high0, high1, color, 0.0F);
		strip(alongZ, edge + out, along + t0 * 0.5, along + t1 * 0.5, high0, high1, edge + out, below, below, color, fromA ? 0.12F : -0.12F);
	}

	private void strip(boolean alongZ, double acrossA, double from, double to, float a0, float a1, double acrossB, float b0, float b1, int color, float tilt) {
		float nx = alongZ ? tilt : 0.0F;
		float nz = alongZ ? 0.0F : tilt;
		for (int i = 0; i < 6; i++) {
			boolean b = i == 1 || i == 2 || i == 4;
			boolean end = i == 2 || i == 4 || i == 5;
			double across = b ? acrossB : acrossA;
			double along = end ? to : from;
			vertex(alongZ ? across : along, b ? end ? b1 : b0 : end ? a1 : a0, alongZ ? along : across, 0.0F, 0.0F, color, nx, nz, 1.0F);
		}
	}

	/** Height of the still sea at each corner, over land too where it reaches that far, NaN beyond. */
	private float[] still() {
		if (stillMap != map) {
			stillMap = map;
			still = new float[map.m * map.m];
			java.util.Arrays.fill(still, Float.NaN);
			for (int c : map.corners) {
				int x = Math.min(c % map.m / 2, map.n - 1);
				int z = Math.min(c / map.m / 2, map.n - 1);
				still[c] = onSea[c] ? rest[c] : map.base[z * map.n + x];
			}
		}
		return still;
	}

	private ShoreMap stillMap;
	private float[] still;

	/** Ground darkened by water that has been over it. */
	void damp(PoseStack.Pose pose, VertexConsumer buffer, TextureAtlas atlas, SurfMask mask, boolean shaders, boolean flat) {
		if (mask.map != map) {
			return;
		}
		begin(pose, buffer, atlas, DAMP_SPRITE, shaders);
		alpha = 255;
		int row = map.n * 2;
		int m = map.m;
		for (int i = 0; i < mask.damp.size(); i++) {
			int cell = mask.damp.getInt(i);
			if (hidden(cell)) {
				continue;
			}
			int block = map.blockOfCell(cell);
			int c = corner(cell);
			int x = cell % row;
			int z = cell / row;
			light = map.light[block];
			float height = map.ground[block] + (flat ? 0.0F : DAMP_LIFT);
			dampPoint(mask.dampness[c], x, z, height);
			dampPoint(mask.dampness[c + 2 * m], x, z + 2, height);
			dampPoint(mask.dampness[c + 2 * m + 2], x + 2, z + 2, height);
			dampPoint(mask.dampness[c + 2], x + 2, z, height);
		}
	}

	private void dampPoint(float wet, int x, int z, float height) {
		// Darker towards the right of the texture. Shaderpacks ignore vertex transparency, but not the texture's.
		float u = (0.5F + 15.0F * ShoreScanner.smooth(0.0F, 0.9F, wet)) / 16.0F;
		vertex(map.originX + x * 0.5, height, map.originZ + z * 0.5, u, 0.5F, 0xFFFFFF, 0.0F, 0.0F, 1.0F);
	}

	void foam(PoseStack.Pose pose, VertexConsumer buffer, TextureAtlas atlas, SurfMask mask, boolean shaders) {
		if (mask.map != map) {
			return;
		}
		begin(pose, buffer, atlas, FOAM_SPRITE, shaders);
		IntArrayList foam = mask.foam;
		triangles = false;
		int loaded = -1;
		int skipped = -1;
		for (int i = 0; i < foam.size(); i += 2) {
			int cell = foam.getInt(i);
			int r = foam.getInt(i + 1);
			int opacity = SurfMask.opacity(r);
			if (cell == skipped || shaders && opacity == 1) {
				continue;
			}
			if (cell != loaded) {
				if (hidden(cell)) {
					skipped = cell;
					continue;
				}
				load(cell, false);
				loaded = cell;
			}
			alpha = shaders ? 255 : 50 + 47 * opacity;
			// Shaderpacks get solid foam, so there thin foam is tinted instead.
			java.util.Arrays.fill(shade, opacity == 4 ? 0xFFFFFF : opacity == 3 ? shaders ? 0xE4EEF0 : 0xF6FBFF : shaders ? 0xC6D8DC : 0xEAF4FC);
			rect(cell, SurfMask.x0(r), SurfMask.z0(r), SurfMask.x1(r), SurfMask.z1(r), FOAM_LIFT);
		}
	}

	/** Part of the loaded cell, in pixels, following its curved surface. */
	private void rect(int cell, int px0, int pz0, int px1, int pz1, float lift) {
		int a = px0 | pz0 << 4;
		int b = px0 | pz1 << 4;
		int c = px1 | pz1 << 4;
		int d = px1 | pz0 << 4;
		point(cell, a, lift);
		point(cell, b, lift);
		point(cell, c, lift);
		if (triangles) {
			point(cell, a, lift);
			point(cell, c, lift);
		}
		point(cell, d, lift);
	}

	private void point(int cell, int packed, float lift) {
		int row = map.n * 2;
		int cx = cell % row;
		int cz = cell / row;
		float fx = (packed & 15) / (float) SurfMask.PIXELS;
		float fz = (packed >> 4) / (float) SurfMask.PIXELS;
		float w0 = (1.0F - fx) * (1.0F - fz);
		float w1 = fx * (1.0F - fz);
		float w2 = (1.0F - fx) * fz;
		float w3 = fx * fz;
		float height = clear(map.blockOfCell(cell), y[0] * w0 + y[1] * w1 + y[2] * w2 + y[3] * w3);
		float normalX = (nx[0] * w0 + nx[1] * w1 + nx[2] * w2 + nx[3] * w3) * lean;
		float normalZ = (nz[0] * w0 + nz[1] * w1 + nz[2] * w2 + nz[3] * w3) * lean;
		int color = w1 > 0.5F ? shade[1] : w2 > 0.5F ? shade[2] : w3 > 0.5F ? shade[3] : shade[0];
		int opaque = alpha;
		alpha = (int) (opaque * (fade[0] * w0 + fade[1] * w1 + fade[2] * w2 + fade[3] * w3));
		vertex(map.originX + (cx + fx) * 0.5, height + lift, map.originZ + (cz + fz) * 0.5,
				((cx & 1) + fx) * 0.5F, ((cz & 1) + fz) * 0.5F, color, normalX, normalZ,
				(float) Math.sqrt(Math.max(0.0F, 1.0F - normalX * normalX - normalZ * normalZ)));
		alpha = opaque;
	}

	private void vertex(double x, double height, double z, float u, float v, int color, float normalX, float normalZ, float normalY) {
		if (shore != null) {
			shore.film((float) (x - camX), (float) (height - camY), (float) (z - camZ), normalX, normalZ, color, light, alpha == 255);
			return;
		}
		out.addVertex(pose, (float) (x - camX), (float) (height - camY), (float) (z - camZ))
				.setColor(alpha << 24 | color)
				.setUv(sprite.getU(u), sprite.getV(v))
				.setLight(light)
				.setNormal(normalX, normalY, normalZ);
	}

	/** Water spilling down the side of a block wherever the surface steps. */
	private void edge(int cell, int flags) {
		int row = map.n * 2;
		boolean alongZ = (flags & 1) == 0;
		int other = alongZ ? cell + 1 : cell + row;
		boolean wetA = (flags & 2) != 0;
		boolean wetB = (flags & 4) != 0;
		int c0 = corner(cell) + (alongZ ? 1 : map.m);
		int c1 = c0 + (alongZ ? map.m : 1);
		int blockA = map.blockOfCell(cell);
		int blockB = map.blockOfCell(other);
		if (map.type[blockA] == ShoreMap.LAND && map.type[blockB] == ShoreMap.LAND && Math.abs(map.ground[blockA] - map.ground[blockB]) < 0.01F) {
			return;
		}
		float a0 = wetA ? clear(blockA, surface(blockA, c0)) : map.ground[blockA];
		float a1 = wetA ? clear(blockA, surface(blockA, c1)) : map.ground[blockA];
		float b0 = wetB ? clear(blockB, surface(blockB, c0)) : map.ground[blockB];
		float b1 = wetB ? clear(blockB, surface(blockB, c1)) : map.ground[blockB];
		boolean aHigher = a0 + a1 > b0 + b1;
		if (Math.abs(a0 + a1 - b0 - b1) < 0.006F || !(aHigher ? wetA : wetB)) {
			return;
		}
		float high0 = aHigher ? a0 : b0;
		float high1 = aHigher ? a1 : b1;
		float low0 = Math.min(aHigher ? b0 : a0, high0);
		float low1 = Math.min(aHigher ? b1 : a1, high1);
		int block = aHigher ? blockA : blockB;
		light = map.light[block];
		int color = scale(WaterCompat.tint(map.color[block]), shaders ? 1.0F : 0.85F);
		// Just clear of the block face, on the lower side.
		double off = aHigher ? 0.008 : -0.008;
		int cx = cell % row;
		int cz = cell / row;
		double x0 = map.originX + (alongZ ? (cx + 1) * 0.5 + off : cx * 0.5);
		double z0 = map.originZ + (alongZ ? cz * 0.5 : (cz + 1) * 0.5 + off);
		double x1 = alongZ ? x0 : x0 + 0.5;
		double z1 = alongZ ? z0 + 0.5 : z0;
		float u0 = ((alongZ ? cz : cx) & 1) * 0.5F;
		float u1 = u0 + 0.5F;
		float v0 = Math.min(1.0F, high0 - low0);
		float v1 = Math.min(1.0F, high1 - low1);
		// Lit as a steep lip of the surface rather than as a vertical wall.
		float normalX = alongZ ? (aHigher ? 0.5F : -0.5F) : 0.0F;
		float normalZ = alongZ ? 0.0F : (aHigher ? 0.5F : -0.5F);
		// Reach back to the edge of the surface above, or a hairline of bare ground shows from close up.
		double inX = alongZ ? off : 0.0;
		double inZ = alongZ ? 0.0 : off;
		vertex(x0 - inX, high0, z0 - inZ, u0, 0.0F, color, normalX, normalZ, 0.866F);
		vertex(x0, high0, z0, u0, 0.0F, color, normalX, normalZ, 0.866F);
		vertex(x1, high1, z1, u1, 0.0F, color, normalX, normalZ, 0.866F);
		vertex(x0 - inX, high0, z0 - inZ, u0, 0.0F, color, normalX, normalZ, 0.866F);
		vertex(x1, high1, z1, u1, 0.0F, color, normalX, normalZ, 0.866F);
		vertex(x1 - inX, high1, z1 - inZ, u1, 0.0F, color, normalX, normalZ, 0.866F);
		vertex(x0, high0, z0, u0, 0.0F, color, normalX, normalZ, 0.866F);
		vertex(x0, low0, z0, u0, v0, color, normalX, normalZ, 0.866F);
		vertex(x1, low1, z1, u1, v1, color, normalX, normalZ, 0.866F);
		vertex(x0, high0, z0, u0, 0.0F, color, normalX, normalZ, 0.866F);
		vertex(x1, low1, z1, u1, v1, color, normalX, normalZ, 0.866F);
		vertex(x1, high1, z1, u1, 0.0F, color, normalX, normalZ, 0.866F);
	}
}
