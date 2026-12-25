package dev.wavesandstuff;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.loader.api.FabricLoader;
import net.irisshaders.iris.api.v0.IrisApi;
import net.irisshaders.iris.api.v0.IrisProgram;
import net.irisshaders.iris.shaderpack.materialmap.WorldRenderingSettings;
import net.irisshaders.iris.vertices.BlockSensitiveBufferBuilder;
import net.minecraft.world.level.block.state.BlockState;

/** Everything that touches Iris. {@link Impl} is only loaded when Iris is installed. */
final class IrisCompat {
	private static final boolean PRESENT = FabricLoader.getInstance().isModLoaded("iris");
	private static boolean tagging = true;

	private IrisCompat() {
	}

	static void assign(RenderPipeline water, RenderPipeline foam, RenderPipeline damp) {
		if (PRESENT) {
			Impl.assign(water, foam, damp);
		}
	}

	static boolean shadersOn() {
		return PRESENT && Impl.shadersOn();
	}

	static boolean shadowPass() {
		return PRESENT && Impl.shadowPass();
	}

	/** Marks following vertices as belonging to this block, so shaderpacks treat our water as water. */
	static void beginBlock(VertexConsumer buffer, BlockState state) {
		if (PRESENT && tagging) {
			try {
				Impl.beginBlock(buffer, state);
			} catch (LinkageError e) {
				tagging = false;
				WavesAndStuff.LOGGER.warn("This Iris version changed its internals; waves will use generic translucency", e);
			}
		}
	}

	static void endBlock(VertexConsumer buffer) {
		if (PRESENT && tagging) {
			Impl.endBlock(buffer);
		}
	}

	private static final class Impl {
		static void assign(RenderPipeline water, RenderPipeline foam, RenderPipeline damp) {
			IrisApi.getInstance().assignPipeline(water, IrisProgram.TRANSLUCENT);
			IrisApi.getInstance().assignPipeline(foam, IrisProgram.TERRAIN_CUTOUT);
			IrisApi.getInstance().assignPipeline(damp, IrisProgram.TRANSLUCENT);
		}

		static boolean shadersOn() {
			return IrisApi.getInstance().isShaderPackInUse();
		}

		static boolean shadowPass() {
			return IrisApi.getInstance().isRenderingShadowPass();
		}

		static void beginBlock(VertexConsumer buffer, BlockState state) {
			var ids = WorldRenderingSettings.INSTANCE.getBlockStateIds();
			if (ids != null && buffer instanceof BlockSensitiveBufferBuilder tagged) {
				tagged.beginBlock(ids.getOrDefault(state, -1), (byte) (state.getFluidState().isEmpty() ? 0 : 1), (byte) 0, 0, 0, 0);
			}
		}

		static void endBlock(VertexConsumer buffer) {
			if (buffer instanceof BlockSensitiveBufferBuilder tagged) {
				tagged.endBlock();
			}
		}
	}
}
