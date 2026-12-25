package dev.wavesandstuff.devtest.mixin;

import dev.wavesandstuff.devtest.Film;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The test framework ticks the game until a picture has come back from the graphics card. Time stands still for that. */
@Mixin(Minecraft.class)
abstract class StillMixin {
	@Inject(method = "tick", at = @At("HEAD"), cancellable = true)
	private void waves$still(CallbackInfo info) {
		if (Film.still) {
			info.cancel();
		}
	}
}
