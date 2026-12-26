package dev.phonemod.client.mixin;

import dev.phonemod.client.PhoneState;
import dev.phonemod.client.config.PhoneConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HumanoidModel.class)
public abstract class HumanoidModelMixin {
    @Shadow @Final public ModelPart rightArm;
    @Shadow @Final public ModelPart leftArm;

    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V", at = @At("TAIL"))
    private void phonemod$holdPhone(HumanoidRenderState state, CallbackInfo ci) {
        float p = PhoneState.progress();
        Minecraft mc = Minecraft.getInstance();
        if (p <= 0 || mc.player == null) return;
        if (!(state instanceof AvatarRenderState avatar) || avatar.id != mc.player.getId()) return;
        boolean left = PhoneConfig.get().leftHand;
        ModelPart arm = left ? leftArm : rightArm;
        arm.xRot = Mth.lerp(p, arm.xRot, -1.0f);
        arm.yRot = Mth.lerp(p, arm.yRot, left ? 0.3f : -0.3f);
        arm.zRot = Mth.lerp(p, arm.zRot, 0f);
    }
}
