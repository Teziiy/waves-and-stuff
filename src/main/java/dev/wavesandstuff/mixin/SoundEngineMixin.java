package dev.wavesandstuff.mixin;

import dev.wavesandstuff.WavesAndStuff;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SoundEngine.class)
abstract class SoundEngineMixin {
	@Inject(method = "play", at = @At("HEAD"), cancellable = true)
	private void wavesAndStuff$quietShore(SoundInstance sound, CallbackInfoReturnable<SoundEngine.PlayResult> result) {
		if (WavesAndStuff.silenced(sound)) {
			result.setReturnValue(SoundEngine.PlayResult.NOT_STARTED);
		}
	}
}
