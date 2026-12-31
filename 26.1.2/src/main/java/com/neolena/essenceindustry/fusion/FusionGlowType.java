package com.neolena.essenceindustry.fusion;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.CompareOp;
import com.mojang.blaze3d.platform.DestFactor;
import com.mojang.blaze3d.platform.SourceFactor;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.HashMap;
import java.util.Map;
import java.util.function.BooleanSupplier;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;

/** Plasma emission with occlusion, without depth writes. */
public final class FusionGlowType {
    private static final RenderPipeline PIPELINE = pipeline("tokamak_glow", "minecraft:core/entity");
    private static final RenderPipeline CORONA = pipeline("fusion_corona", "essenceindustry:core/fusion_corona");
    private static RenderPipeline pipeline(String name, String fragment) {
        return RenderPipeline.builder()
            .withLocation(Identifier.parse("essenceindustry:pipeline/" + name))
            .withVertexShader("core/entity")
            .withFragmentShader(Identifier.parse(fragment))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withUniform("Fog", UniformType.UNIFORM_BUFFER)
            .withShaderDefine("EMISSIVE")
            .withShaderDefine("NO_OVERLAY")
            .withShaderDefine("NO_CARDINAL_LIGHTING")
            .withSampler("Sampler0")
            .withVertexFormat(DefaultVertexFormat.ENTITY, VertexFormat.Mode.QUADS)
            .withCull(false)
            // Alpha weights emission; transparent halo edges add no light and never darken.
            // Preserve destination alpha rather than accumulating opacity into the framebuffer.
            .withColorTargetState(new ColorTargetState(new BlendFunction(
                    SourceFactor.SRC_ALPHA, DestFactor.ONE, SourceFactor.ZERO, DestFactor.ONE)))
            .withDepthStencilState(new DepthStencilState(CompareOp.LESS_THAN_OR_EQUAL, false))
            .build();
    }
    private static final Map<Identifier, RenderType> TYPES = new HashMap<>();

    static void register(IEventBus bus) {
        bus.addListener(FusionGlowType::registerPipeline);
    }

    private static void registerPipeline(RegisterRenderPipelinesEvent event) {
        event.registerPipeline(PIPELINE);
        event.registerPipeline(CORONA);
    }

    static RenderType corona() {
        return CoronaPass.TYPE;
    }

    private static final class CoronaPass {
        static final RenderType TYPE = RenderType.create("fusion_corona", RenderSetup.builder(CORONA)
                .withTexture("Sampler0", Identifier.parse("essenceindustry:textures/block/tokamak/plasma_flow.png"))
                .createRenderSetup());
    }

    public static RenderType type(Identifier texture) {
        return TYPES.computeIfAbsent(texture, key -> RenderType.create("fusion_glow",
                RenderSetup.builder(PIPELINE).withTexture("Sampler0", key).createRenderSetup()));
    }

    public static boolean shaderPackActive() {
        return IrisShaderStatus.ACTIVE.getAsBoolean();
    }

    private static final class IrisShaderStatus {
        private static final BooleanSupplier ACTIVE = bind();

        private static BooleanSupplier bind() {
            if (!net.neoforged.fml.ModList.get().isLoaded("iris")) {
                return () -> false;
            }
            try {
                Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                Object instance = api.getMethod("getInstance").invoke(null);
                var shaderPackInUse = api.getMethod("isShaderPackInUse");
                return () -> {
                    try {
                        return (boolean) shaderPackInUse.invoke(instance);
                    } catch (ReflectiveOperationException | LinkageError ignored) {
                        return true;
                    }
                };
            } catch (ReflectiveOperationException | LinkageError ignored) {
                return () -> true;
            }
        }
    }

    private FusionGlowType() {}
}
