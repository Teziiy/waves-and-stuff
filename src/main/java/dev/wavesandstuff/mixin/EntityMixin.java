package dev.wavesandstuff.mixin;

import dev.wavesandstuff.WavesAndStuff;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Running through a wave throws up water, not dry sand. */
@Mixin(Entity.class)
abstract class EntityMixin {
	@Inject(method = "canSpawnSprintParticle", at = @At("HEAD"), cancellable = true)
	private void wavesAndStuff$noDust(CallbackInfoReturnable<Boolean> result) {
		if ((Object) this instanceof Player player && WavesAndStuff.inWave(player)) {
			result.setReturnValue(false);
		}
	}
}
