package dev.wavesandstuff.devtest.mixin;

import dev.wavesandstuff.devtest.Film;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Puts the camera on a crane: where the film script says, whatever the player is doing. */
@Mixin(Camera.class)
abstract class CameraMixin {
	@Shadow
	protected abstract void setPosition(double x, double y, double z);

	@Shadow
	protected abstract void setRotation(float yaw, float pitch);

	@Inject(method = "alignWithEntity", at = @At("TAIL"))
	private void film$place(float partial, CallbackInfo info) {
		double[] at = Film.camera;
		if (at != null) {
			setRotation((float) at[3], (float) at[4]);
			setPosition(at[0], at[1], at[2]);
		}
	}

	@Inject(method = "calculateFov", at = @At("RETURN"), cancellable = true)
	private void film$lens(float partial, CallbackInfoReturnable<Float> info) {
		double[] at = Film.camera;
		if (at != null) {
			info.setReturnValue((float) at[5]);
		}
	}
}
