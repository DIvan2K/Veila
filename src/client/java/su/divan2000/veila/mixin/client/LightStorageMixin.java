package su.divan2000.veila.mixin.client;

import net.minecraft.util.math.ChunkSectionPos;
import net.minecraft.world.LightType;
import net.minecraft.world.chunk.ChunkNibbleArray;
import net.minecraft.world.chunk.light.ChunkLightProvider;
import net.minecraft.world.chunk.light.LightStorage;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import su.divan2000.veila.client.render.fog.FogLightStreamer;

@Mixin(LightStorage.class)
public class LightStorageMixin {

    @Shadow
    private LightType lightType;

    @Inject(method = "set(JI)V", at = @At("TAIL"))
    private void veila$onLightSet(long blockPos, int value, CallbackInfo ci) {
        long sectionPos = ChunkSectionPos.fromBlockPos(blockPos);
        if (this.lightType == LightType.BLOCK) {
            FogLightStreamer.onBlockLightUpdated(sectionPos);
        } else {
            FogLightStreamer.onSkyLightUpdated(sectionPos);
        }
    }

    @Inject(method = "enqueueSectionData(JLnet/minecraft/world/chunk/ChunkNibbleArray;)V", at = @At("TAIL"))
    private void veila$onEnqueueSection(long sectionPos, @Nullable ChunkNibbleArray array, CallbackInfo ci) {
        if (array != null) {
            if (this.lightType == LightType.BLOCK) {
                FogLightStreamer.onBlockLightUpdated(sectionPos);
            } else {
                FogLightStreamer.onSkyLightUpdated(sectionPos);
            }
        }
    }

    @Inject(method = "setSectionStatus(JZ)V", at = @At("TAIL"))
    private void veila$onSetSectionStatus(long sectionPos, boolean notReady, CallbackInfo ci) {
        if (!notReady) {
            if (this.lightType == LightType.BLOCK) {
                FogLightStreamer.onBlockLightUpdated(sectionPos);
            } else {
                FogLightStreamer.onSkyLightUpdated(sectionPos);
            }
        }
    }
}