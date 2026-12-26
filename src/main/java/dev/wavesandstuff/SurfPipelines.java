package dev.wavesandstuff;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.oit.OitStage;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.Identifier;

/**
 * Own pipelines rather than vanilla's, so Iris can be told exactly which shaderpack program each one wants.
 * Water is triangles because Iris flattens quad normals, which would make the swell look faceted.
 * Foam does not care, and quads are cheaper.
 */
final class SurfPipelines {
	private static final RenderPipeline WATER_PIPELINE = blended("water", PrimitiveTopology.TRIANGLES, null);
	private static final RenderPipeline DAMP_PIPELINE = blended("damp", PrimitiveTopology.QUADS, null);
	/**
	 * Lies exactly on the ground. Lifted, it would leave a bright dry line along block edges, which Water & Stuff's clear
	 * water does not hide. The bias keeps it in front of the block it lies on.
	 */
	private static final RenderPipeline FLAT_DAMP_PIPELINE = base("flat_damp", PrimitiveTopology.QUADS)
			.withBindGroupLayout(BindGroupLayouts.SAMPLER2)
			.withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
			.withDepthStencilState(new DepthStencilState(DepthStencilState.DEFAULT.depthTest(), false, 1.0F, 10.0F))
			.build();
	private static final RenderPipeline FOAM_PIPELINE = blended("foam", PrimitiveTopology.QUADS, null);
	private static final RenderPipeline SOLID_FOAM_PIPELINE = base("solid_foam", PrimitiveTopology.QUADS)
			.withBindGroupLayout(BindGroupLayouts.SAMPLER2)
			.withShaderDefine("ALPHA_CUTOUT", 0.5F)
			.withColorTargetState(ColorTargetState.DEFAULT)
			.withDepthStencilState(DepthStencilState.DEFAULT)
			.build();

	static final RenderType DAMP = RenderType.create("waves_and_stuff_damp", textured(RenderSetup.builder(staged("damp", DAMP_PIPELINE))));
	/** For Water & Stuff: always drawn before the water, so the wet ground is seen through it. */
	static final RenderType FLAT_DAMP = RenderType.create("waves_and_stuff_flat_damp", textured(RenderSetup.nonOitBuilder(FLAT_DAMP_PIPELINE)));
	static final RenderType WATER = RenderType.create("waves_and_stuff_water", textured(RenderSetup.builder(staged("water", WATER_PIPELINE))));
	static final RenderType FOAM = RenderType.create("waves_and_stuff_foam", textured(RenderSetup.builder(staged("foam", FOAM_PIPELINE))));
	/** With shaderpacks foam is opaque terrain: every pack lights that properly, and none mistakes it for water. */
	static final RenderType SOLID_FOAM = RenderType.create("waves_and_stuff_solid_foam", textured(RenderSetup.nonOitBuilder(SOLID_FOAM_PIPELINE)));

	private SurfPipelines() {
	}

	static void init() {
		IrisCompat.assign(WATER_PIPELINE, SOLID_FOAM_PIPELINE, DAMP_PIPELINE);
	}

	private static RenderPipeline.Builder base(String name, PrimitiveTopology topology) {
		return RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
				.withLocation(Identifier.fromNamespaceAndPath("waves-and-stuff", "pipeline/" + name))
				.withBindGroupLayout(BindGroupLayouts.PROJECTION)
				.withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
				.withBindGroupLayout(BindGroupLayouts.FOG)
				.withBindGroupLayout(BindGroupLayouts.SAMPLER0)
				.withVertexBinding(0, DefaultVertexFormat.BLOCK)
				.withPrimitiveTopology(topology)
				.withVertexShader("core/block")
				.withFragmentShader("core/block")
				.withCull(false);
	}

	private static RenderPipeline blended(String name, PrimitiveTopology topology, OitStage stage) {
		RenderPipeline.Builder builder = base(stage == null ? name : name + "_" + stage.name().toLowerCase(java.util.Locale.ROOT), topology);
		if (stage == null) {
			builder.withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT)).withDepthStencilState(name.equals("damp")
					? new DepthStencilState(DepthStencilState.DEFAULT.depthTest(), false) : DepthStencilState.DEFAULT);
		} else {
			builder.withSnippet(switch (stage) {
				case DEPTH_BOUNDS -> RenderPipelines.OIT_DEPTH_BOUNDS_SNIPPET;
				case TRANSMITTANCE -> RenderPipelines.OIT_TRANSMITTANCE_SNIPPET;
				case ACCUMULATE -> RenderPipelines.OIT_ACCUMULATE_SNIPPET;
			});
		}
		if (stage == null || stage == OitStage.ACCUMULATE) {
			builder.withBindGroupLayout(BindGroupLayouts.SAMPLER2);
		}
		return builder.build();
	}

	/** One pipeline per stage of vanilla's "improved transparency". */
	private static java.util.function.Function<OitStage, RenderPipeline> staged(String name, RenderPipeline plain) {
		RenderPipeline[] stages = new RenderPipeline[OitStage.values().length];
		for (OitStage stage : OitStage.values()) {
			stages[stage.ordinal()] = blended(name, plain.getPrimitiveTopology(), stage);
		}
		return stage -> stage == null ? plain : stages[stage.ordinal()];
	}

	private static RenderSetup textured(RenderSetup.RenderSetupBuilder builder) {
		return builder.useLightmap()
				.withTexture("Sampler0", TextureAtlas.LOCATION_BLOCKS, () -> RenderSystem.getSamplerCache()
						.getSampler(AddressMode.CLAMP_TO_EDGE, AddressMode.CLAMP_TO_EDGE, FilterMode.LINEAR, FilterMode.NEAREST, true))
				.createRenderSetup();
	}
}
