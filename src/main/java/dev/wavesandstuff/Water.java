package dev.wavesandstuff;

/**
 * Shallow-water flow on half-block cells: depth per cell, speed on the faces between cells.
 *
 * <p>Waves come in from open water as a prescribed swell; everything nearer the shore is free. Gravity pushes
 * water down its own slope, friction and soaking-in take it away, and closed faces (blocks that stand above the
 * shoreline) stop it dead, so it piles up, foams and runs back.
 */
final class Water {
	static final float STEP = 1.0F / 30.0F;
	private static final float CELL = 0.5F;
	private static final float GRAVITY = 3.4F;
	/** Stronger over land, so the sheet rushes up the beach. */
	private static final float RUSH = 8.0F;
	/** Swell is imposed beyond the second distance and left alone nearer than the first. */
	private static final float FREE = 5.0F;
	private static final float DRIVEN = 8.0F;
	private static final float BACKWASH = 0.04F;
	/** Depth that stays on the sand until the retreating waterline takes it. */
	private static final float CLING = 0.045F;
	private static final float MAX_SPEED = 5.0F;
	/** Thinner than this counts as dry. */
	static final float DRY = 0.004F;
	/** The lip water has to climb onto land. Lower than it looks, or only big waves would get over it. */
	private static final float LIP = 0.03F;
	/** The land tips gently seaward, so water always finds its way home: this much over the spill distance. */
	private static final float RISE = 0.13F;

	/** Just under a full block standing on the shoreline. */
	private static final float WALL_TOP = 1.0F;

	static final byte CLOSED = 0;
	static final byte SEA = 1;
	static final byte LAND = 2;

	final int row;
	final byte[] kind;
	/** Ground height relative to the resting water surface, as the flow sees it. */
	final float[] bed;
	/** Same, as it looks. */
	final float[] ground;
	/** Distance to the waterline, positive at sea. */
	private final float[] shore;
	private final float[] phase;
	final float[] variety;
	final float[] strength;
	/** See {@link ShoreMap#room}. */
	private final float[] room;
	/** Direction of incoming waves. */
	private final float[] inX;
	private final float[] inZ;
	/** Cells next to a block that stands above the shoreline. */
	private final boolean[] atWall;
	private final boolean[] openX;
	private final boolean[] openZ;
	private final int[] active;
	private float tiltedFor = -1.0F;
	/** Highest open water may stand, or waves meeting in a cove would throw up spikes. */
	private float crest;

	float[] depth;
	float[] speedX;
	float[] speedZ;
	/** White water, 0 to 1. */
	float[] foam;
	/** Seconds this cell has been under water. */
	float[] wet;
	/** Deepest water on this land during the current wave. */
	float[] peak;
	/** Keeps a wave's foam pattern fixed while it lasts. */
	int[] seed;
	/** White water thrown back off walls, on land. */
	float[] churn;
	/** How hard water is hitting a wall here. */
	float[] impact;
	/** How damp the ground is, 0 to 1. Dries over many seconds. */
	float[] damp;
	/** White water on a breaking crest. */
	private final float[] breaking;
	private final float[] fluxX;
	private final float[] fluxZ;
	private final float[] keep;
	private final float[] oldX;
	private final float[] oldZ;

	Water(int row, byte[] kind, float[] ground, boolean[] wall, float[] level, float[] shore, float[] phase, float[] variety, float[] strength, float[] room) {
		int size = row * row;
		this.row = row;
		this.kind = kind;
		this.ground = ground;
		this.shore = shore;
		this.phase = phase;
		this.variety = variety;
		this.strength = strength;
		this.room = room;
		bed = new float[size];
		inX = new float[size];
		inZ = new float[size];
		atWall = new boolean[size];
		openX = new boolean[size];
		openZ = new boolean[size];
		depth = new float[size];
		speedX = new float[size];
		speedZ = new float[size];
		foam = new float[size];
		wet = new float[size];
		peak = new float[size];
		seed = new int[size];
		impact = new float[size];
		churn = new float[size];
		damp = new float[size];
		breaking = new float[size];
		fluxX = new float[size];
		fluxZ = new float[size];
		keep = new float[size];
		oldX = new float[size];
		oldZ = new float[size];
		int[] list = new int[size];
		int count = 0;
		for (int z = 1; z < row - 1; z++) {
			for (int x = 1; x < row - 1; x++) {
				int i = z * row + x;
				if (kind[i] == CLOSED) {
					continue;
				}
				list[count++] = i;
				if (kind[i] == SEA) {
					bed[i] = -Math.clamp(0.5F + 0.09F * shore[i], 0.5F, 1.0F);
					depth[i] = -bed[i];
				} else {
					bed[i] = Math.min(ground[i], LIP);
				}
				atWall[i] = wall[i - 1] || wall[i + 1] || wall[i - row] || wall[i + row];
				openX[i] = x + 2 < row && kind[i + 1] != CLOSED && level[i] == level[i + 1];
				openZ[i] = z + 2 < row && kind[i + row] != CLOSED && level[i] == level[i + row];
				float gx = shore[i + 1] - shore[i - 1];
				float gz = shore[i + row] - shore[i - row];
				float length = (float) Math.sqrt(gx * gx + gz * gz);
				if (length > 0.05F) {
					inX[i] = -gx / length;
					inZ[i] = -gz / length;
				}
			}
		}
		active = java.util.Arrays.copyOf(list, count);
	}

	/** Carries the moving water over from an earlier map of the same place, shifted by whole cells. */
	void adopt(Water old, int dx, int dz) {
		for (int i : active) {
			int x = i % row + dx;
			int z = i / row + dz;
			if (x < 1 || z < 1 || x >= old.row - 1 || z >= old.row - 1) {
				continue;
			}
			int j = z * old.row + x;
			if (old.kind[j] != kind[i]) {
				continue;
			}
			depth[i] = Math.max(0.0F, kind[i] == SEA ? old.depth[j] + old.bed[j] - bed[i] : old.depth[j]);
			speedX[i] = openX[i] ? old.speedX[j] : 0.0F;
			speedZ[i] = openZ[i] ? old.speedZ[j] : 0.0F;
			foam[i] = old.foam[j];
			wet[i] = old.wet[j];
			peak[i] = old.peak[j];
			seed[i] = old.seed[j];
			impact[i] = old.impact[j];
			churn[i] = old.churn[j];
			damp[i] = old.damp[j];
		}
	}

	void step(double time, double period, float height, float spill) {
		if (spill != tiltedFor) {
			tiltedFor = spill;
			for (int i : active) {
				if (kind[i] == LAND) {
					bed[i] = spill < 0.5F ? 5.0F : Math.min(ground[i], LIP) + RISE * Math.max(0.0F, -shore[i]) / Math.max(1.0F, spill);
				}
			}
		}
		crest = height * 1.05F;
		swell(time, period, height);
		accelerate(spill);
		move();
		settle(time, period, spill);
	}

	/** Rolls the swell in from open water, and quietly swallows anything heading back out. */
	private void swell(double time, double period, float height) {
		for (int i : active) {
			float s = shore[i];
			if (kind[i] != SEA) {
				continue;
			}
			float drive = ShoreScanner.smooth(FREE, DRIVEN, s) * 0.35F;
			breaking[i] = 0.0F;
			// Sheltered water calms down by itself.
			float calm = (1.0F - strength[i]) * 0.06F;
			float rest = -bed[i];
			float up = 0.0F;
			if (strength[i] > 0.02F) {
				double cycles = time / period - phase[i];
				long newest = (long) Math.floor(cycles);
				for (long k = newest - 1; k <= newest; k++) {
					float age = (float) ((cycles - k) * period);
					float size = Surf.size(k, variety[i]) * strength[i];
					up += Surf.swell(s, age, size);
					breaking[i] = Math.max(breaking[i], Surf.breaking(s, age, size) * Math.min(1.0F, height * 2.0F) * strength[i]);
				}
				up *= height;
			}
			if (rest + up > depth[i]) {
				// Shallow flow alone would smear the wave out before it lands, so it is held up as it comes in.
				// Only ever upwards: water thrown back by a wall still runs out freely behind it.
				drive = Math.max(drive, 0.35F * ShoreScanner.smooth(0.03F, 0.2F, up));
			}
			if (drive > 0.0F) {
				depth[i] += (rest + up - depth[i]) * drive;
				float speed = Surf.SPEED * up / (rest + up);
				speedX[i] += (speed * inX[i] - speedX[i]) * drive;
				speedZ[i] += (speed * inZ[i] - speedZ[i]) * drive;
			}
			depth[i] += (rest - depth[i]) * calm;
		}
	}

	private void accelerate(float spill) {
		System.arraycopy(speedX, 0, oldX, 0, speedX.length);
		System.arraycopy(speedZ, 0, oldZ, 0, speedZ.length);
		for (int i : active) {
			speedX[i] = openX[i] ? face(i, i + 1, 1, row, oldX, oldZ, spill) : 0.0F;
			speedZ[i] = openZ[i] ? face(i, i + row, row, 1, oldZ, oldX, spill) : 0.0F;
		}
	}

	/** New speed through the face between a and b; "along" steps across the face, "side" runs along it. */
	private float face(int a, int b, int along, int side, float[] v, float[] cross, float spill) {
		float ha = depth[a];
		float hb = depth[b];
		float ea = ha + bed[a];
		float eb = hb + bed[b];
		// Dry ground higher than the water beside it is a bank, not a slope.
		if (ha < DRY && (hb < DRY || eb <= bed[a]) || hb < DRY && ea <= bed[b]) {
			return 0.0F;
		}
		float u = v[a];
		float t = STEP / CELL;
		float across = (cross[a] + cross[b] + cross[a - side] + cross[b - side]) * 0.25F;
		float carried = u > 0.0F ? u * (u - v[a - along]) : u * (v[b] - u);
		carried += across > 0.0F ? across * (u - v[a - side]) : across * (v[a + side] - u);
		boolean land = kind[a] == LAND || kind[b] == LAND;
		u += t * ((land ? RUSH : GRAVITY) * (ea - eb) - carried);
		float h = Math.max((ha + hb) * 0.5F, 0.02F);
		// Shallow water drags on the ground, far more so past the distance the player allows.
		float over = Math.max(0.0F, -Math.min(shore[a], shore[b]) - spill * 0.75F);
		float drag = land ? 0.0025F / h + over * 1.5F : 0.05F;
		// The backwash is slow.
		if (land && u * (shore[b] - shore[a]) > 0.0F) {
			drag += BACKWASH / (h * h);
		}
		u /= 1.0F + STEP * drag * (Math.abs(u) + 0.35F);
		return Math.clamp(u, -MAX_SPEED, MAX_SPEED);
	}

	private void move() {
		float t = STEP / CELL;
		for (int i : active) {
			fluxX[i] = openX[i] ? flux(i, i + 1, speedX[i]) : 0.0F;
			fluxZ[i] = openZ[i] ? flux(i, i + row, speedZ[i]) : 0.0F;
		}
		// Nobody gives away more than they have.
		for (int i : active) {
			float out = Math.max(0.0F, fluxX[i]) + Math.max(0.0F, fluxZ[i]) + Math.max(0.0F, -fluxX[i - 1]) + Math.max(0.0F, -fluxZ[i - row]);
			keep[i] = out * t > depth[i] ? depth[i] / (out * t) : 1.0F;
		}
		for (int i : active) {
			fluxX[i] *= fluxX[i] > 0.0F ? keep[i] : keep[i + 1];
			fluxZ[i] *= fluxZ[i] > 0.0F ? keep[i] : keep[i + row];
		}
	}

	private float flux(int a, int b, float u) {
		int from = u > 0.0F ? a : b;
		float available = depth[from] + bed[from] - Math.max(bed[a], bed[b]);
		int to = from == a ? b : a;
		if (kind[from] == LAND && shore[to] > shore[from]) {
			available = Math.min(available, depth[from] - CLING);
		}
		return u * Math.clamp(available, 0.0F, depth[from]);
	}

	private void settle(double time, double period, float spill) {
		float t = STEP / CELL;
		for (int i : active) {
			float gain = fluxX[i - 1] - fluxX[i] + fluxZ[i - row] - fluxZ[i];
			float h = Math.max(0.0F, depth[i] + t * gain);
			boolean land = kind[i] == LAND;
			if (land) {
				float over = Math.max(0.0F, -shore[i] - spill);
				float loss = 0.002F + 0.05F * over;
				float landed = Surf.landed(time, period, phase[i]);
				// What has drained from sight goes for good.
				if (Surf.drained(Surf.far(-shore[i], room[i], Surf.aside(strength[i]), Surf.reach(spill, 1.0F)), landed, period) > 0.0F) {
					loss += 0.35F;
				}
				h = Math.max(0.0F, h - STEP * loss);
				// How deep this wave got here, held until it is over: the picture must not waver with the flow.
				peak[i] = Surf.memory(landed, period) > 0.0F ? Math.max(peak[i], h) : h;
			}
			// Never over the top of a wall: whatever would go higher is lost as spray.
			h = Math.min(h, (atWall[i] ? WALL_TOP : land ? 1.0F : crest) - bed[i]);
			depth[i] = h;

			// Water squeezed together turns white: at breaking crests, at the sheet's front, hardest at a wall.
			float squeeze = speedX[i - 1] - speedX[i] + speedZ[i - row] - speedZ[i];
			float up = land ? h : h + bed[i];
			float white = ShoreScanner.smooth(0.30F, 0.85F, squeeze) * ShoreScanner.smooth(0.03F, 0.16F, up);
			if (!land && shore[i] < 2.0F) {
				// Backwash meeting the sea would leave a white line along the shore for good.
				white = 0.0F;
			}
			if (land && wet[i] > 0.3F) {
				// On the sand only the front lays foam; ripples behind it would keep re-lighting it.
				white = 0.0F;
			}
			float hit = 0.0F;
			if (atWall[i]) {
				hit = land ? ShoreScanner.smooth(0.02F, 0.26F, gain) * ShoreScanner.smooth(0.01F, 0.07F, up)
						: ShoreScanner.smooth(0.12F, 0.7F, gain) * ShoreScanner.smooth(0.05F, 0.2F, up);
				white = Math.max(white, hit);
			}
			white = Math.max(white, breaking[i]);
			impact[i] = hit;
			if (land) {
				// Churned water spreads a block or two from where it struck, then settles.
				float near = Math.max(Math.max(churn[i - 1], churn[i + 1]), Math.max(churn[i - row], churn[i + row])) * 0.84F;
				float calmer = Math.max(churn[i] * (1.0F - STEP / 2.0F), h > 0.03F ? near : 0.0F);
				churn[i] = hit > calmer ? calmer + (hit - calmer) * 0.3F : calmer;
			}
			// A new pattern for each wave, changed over while the water is clear. Matches the one used on land.
			seed[i] = (int) (long) Math.floor((time - 2.5) / period - phase[i]) * 7 + 31;
			float fade = foam[i] > 0.4F ? 0.7F : 1.7F;
			float faded = foam[i] * (1.0F - STEP / fade);
			// Builds over a few steps; instant jumps would sparkle.
			foam[i] = white > faded ? faded + (white - faded) * 0.3F : faded;

			damp[i] = h > 0.012F && land ? damp[i] + (1.0F - damp[i]) * 6.0F * STEP : damp[i] * (1.0F - STEP / 7.0F);
			if (h > DRY) {
				wet[i] += STEP;
			} else {
				wet[i] = 0.0F;
			}
		}
	}
}
