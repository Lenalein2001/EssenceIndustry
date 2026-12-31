package com.neolena.essenceindustry.mixin;

import com.blakebr0.mysticalagriculture.api.crop.Crop;
import com.blakebr0.mysticalagriculture.registry.CropRegistry;
import com.neolena.essenceindustry.EssenceIndustry;
import com.neolena.essenceindustry.migration.LegacyCompatibility;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** MA owns these maps outside NeoForge's registries, so registry aliases cannot cover them. */
@Mixin(CropRegistry.class)
public abstract class LegacyCropIdsMixin {
    @ModifyVariable(method = {"getCropById", "getTierById", "getTypeById"}, at = @At("HEAD"), argsOnly = true)
    private Identifier essenceindustry$legacyCropId(Identifier id) {
        return id != null && id.getNamespace().equals(LegacyCompatibility.OLD_NAMESPACE)
                ? EssenceIndustry.id(id.getPath()) : id;
    }

    @Inject(method = "getCropById", at = @At("RETURN"), cancellable = true)
    private void essenceindustry$replacedMetalCrop(Identifier id, CallbackInfoReturnable<Crop> result) {
        if (result.getReturnValue() != null || id == null
                || (!id.getNamespace().equals(EssenceIndustry.MOD_ID)
                && !id.getNamespace().equals(LegacyCompatibility.OLD_NAMESPACE))) {
            return;
        }

        switch (id.getPath()) {
            case "allthemodium", "vibranium", "unobtainium" -> {
                // MA uses stable item and block IDs for both providers. Preserve
                // saved or configured crop-object lookups when ATM supplies them.
                Crop nativeCrop = ((CropRegistry) (Object) this)
                        .getCropById(Identifier.fromNamespaceAndPath("allthemodium", id.getPath()));
                if (nativeCrop != null) {
                    result.setReturnValue(nativeCrop);
                }
            }
            default -> { }
        }
    }
}
