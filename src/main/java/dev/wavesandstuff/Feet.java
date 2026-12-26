package dev.wavesandstuff;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** Watches players walk through the waves: where each foot comes down, how hard, and what flies up. Client thread. */
final class Feet {
	/** One leg swings from front to back over this much of the walking animation. */
	private static final float STRIDE = (float) Math.PI / 0.6662F;

	private static final class Track {
		int step;
		boolean airborne;
		double highest;
		long seen;
	}

	private final Int2ObjectOpenHashMap<Track> tracks = new Int2ObjectOpenHashMap<>();
	private final List<Wake.Mark> marks = new ArrayList<>();

	void tick(ClientLevel level, long ticks, SurfMask mask, SurfRenderer drawn, Config config, RandomSource random) {
		// Movement during this tick is on screen during the next.
		double now = (ticks + 1) / 20.0;
		marks.removeIf(mark -> mark.gone(now));
		tracks.values().removeIf(track -> track.seen < ticks - 40);
		if (mask == null || !config.footsteps) {
			return;
		}
		for (AbstractClientPlayer player : level.players()) {
			Track track = tracks.computeIfAbsent(player.getId(), id -> new Track());
			boolean fresh = track.seen < ticks - 1;
			track.seen = ticks;
			int step = (int) Math.floor(player.walkAnimation.position() / STRIDE);
			boolean stepped = step != track.step && !fresh;
			track.step = step;
			double fell = 0.0;
			if (!player.onGround()) {
				track.highest = track.airborne ? Math.max(track.highest, player.getY()) : player.getY();
				track.airborne = true;
			} else if (track.airborne) {
				track.airborne = false;
				fell = track.highest - player.getY();
			}
			byte in = under(player, mask, drawn);
			if (in == ShoreMap.NONE) {
				continue;
			}
			double x = player.getX();
			double z = player.getZ();
			double moveX = x - player.xo;
			double moveZ = z - player.zo;
			double speed = Math.hypot(moveX, moveZ);
			if (speed > 2.0) {
				continue;
			}
			if (fell > 0.4 || in == ShoreMap.WATER && player.getDeltaMovement().y < -0.3 && ticks % 4 == 0) {
				float hard = (float) Math.min(1.0, Math.max(fell, 1.0) / 3.0);
				marks.add(new Wake.Mark(x, z, now, 1.2F + 0.4F * hard, 0.0F, 0.0F));
				spray(level, config, random, x, z, player, mask, 8 + (int) (8 * hard), 0.0, 0.0, 0.16);
				continue;
			}
			if (speed < 0.02) {
				continue;
			}
			double toX = moveX / speed;
			double toZ = moveZ / speed;
			float size = Math.clamp((float) (0.30 + speed * 2.5), 0.35F, 1.0F);
			if (stepped && (player.onGround() || in == ShoreMap.WATER)) {
				// On even counts the left leg is in front, on odd ones the right.
				double side = (step & 1) == 0 ? -0.13 : 0.13;
				double ahead = 0.55 * Math.min(1.0F, player.walkAnimation.speed());
				double footX = x + toX * ahead - toZ * side;
				double footZ = z + toZ * ahead + toX * side;
				marks.add(new Wake.Mark(footX, footZ, now - 0.05, size, (float) toX * 0.4F, (float) toZ * 0.4F));
				spray(level, config, random, footX, footZ, player, mask, 3 + (int) (speed * 32.0), toX * speed * 0.7, toZ * speed * 0.7, 0.06 + speed * 0.25);
			}
			// The legs plough through the water between steps, too.
			marks.add(new Wake.Mark(x + moveX, z + moveZ, now, size * 0.5F, 0.0F, 0.0F));
		}
	}

	/** Everything as it stands on this frame, for the worker to draw from. */
	Wake now(ClientLevel level, float partial, SurfMask mask, SurfRenderer drawn, Config config) {
		if (mask == null || !config.footsteps) {
			return Wake.NONE;
		}
		List<Wake.Body> bodies = new ArrayList<>();
		for (AbstractClientPlayer player : level.players()) {
			if (under(player, mask, drawn) != ShoreMap.NONE) {
				Vec3 at = player.getPosition(partial);
				bodies.add(new Wake.Body(player.getId(), at.x, at.z, (float) (player.getX() - player.xo) * 20.0F, (float) (player.getZ() - player.zo) * 20.0F));
			}
		}
		return marks.isEmpty() && bodies.isEmpty() ? Wake.NONE : new Wake(List.copyOf(marks), List.copyOf(bodies));
	}

	/** What kind of wave water this player's legs are in: over LAND, WATER, or NONE. */
	static byte under(Player player, SurfMask mask, SurfRenderer drawn) {
		if (player.isSpectator() || player.isPassenger()) {
			return ShoreMap.NONE;
		}
		ShoreMap map = mask.map;
		int cell = map.cellAt(player.getX(), player.getZ());
		if (cell < 0 || !mask.wet[cell]) {
			return ShoreMap.NONE;
		}
		int block = map.blockOfCell(cell);
		byte type = map.type[block];
		double feet = player.getY();
		if (type == ShoreMap.LAND) {
			return Math.abs(feet - map.ground[block]) < 0.35 ? type : ShoreMap.NONE;
		}
		float raised = drawn.raisedAt(map, cell);
		double surface = map.base[block] + raised;
		// Between waves this is just the sea, or a river.
		return Surf.passing(raised, Config.get().waveHeight) > 0.0F && feet < surface && feet + player.getBbHeight() > surface ? type : ShoreMap.NONE;
	}

	private static void spray(ClientLevel level, Config config, RandomSource random, double x, double z, Player player, SurfMask mask, int drops,
			double toX, double toZ, double spread) {
		int cell = mask.map.cellAt(x, z);
		if (!config.splashes || cell < 0) {
			return;
		}
		int block = mask.map.blockOfCell(cell);
		double y = (mask.map.type[block] == ShoreMap.WATER ? Math.max(player.getY(), mask.map.base[block]) : player.getY()) + 0.08;
		for (int i = 0; i < drops; i++) {
			double angle = random.nextDouble() * Math.PI * 2.0;
			double out = spread * (0.4 + 0.6 * random.nextDouble());
			// The game throws this droplet out low when it is given a direction, and high up when it is not. Some of each.
			boolean low = i % 2 == 0;
			if (WaterCompat.active()) {
				WaterCompat.droplet(x + Math.cos(angle) * 0.16, y, z + Math.sin(angle) * 0.16, (toX + Math.cos(angle) * out) * (low ? 20.0 : 6.0),
						low ? 1.6 + random.nextDouble() : 2.0 + random.nextDouble() * 2.4, (toZ + Math.sin(angle) * out) * (low ? 20.0 : 6.0));
				continue;
			}
			level.addParticle(ParticleTypes.SPLASH, x + Math.cos(angle) * 0.16, y, z + Math.sin(angle) * 0.16,
					low ? toX + Math.cos(angle) * out : 0.0, low ? 0.0 : 0.1, low ? toZ + Math.sin(angle) * out : 0.0);
		}
	}
}
