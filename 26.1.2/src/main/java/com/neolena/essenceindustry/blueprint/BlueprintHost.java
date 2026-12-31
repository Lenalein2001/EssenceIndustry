package com.neolena.essenceindustry.blueprint;
import net.minecraft.core.Direction;
/** A controller using the shared persistent construction, material and ME-supply workflow. */
public interface BlueprintHost {
 BlueprintSettings blueprintSettings();
 Direction blueprintFacing();
 /** Construction is allowed only while the host is idle and safe to modify. */
 boolean blueprintIdle();
 void blueprintChanged();
}
