package su.divan2000.veila.mixin.client;

import net.minecraft.util.math.ChunkSectionPos;
import net.minecraft.world.chunk.ChunkNibbleArray;
import net.minecraft.world.chunk.light.LightStorage;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import su.divan2000.veila.client.render.fog.FogLightStreamer;

@Mixin(LightStorage.class)
public class LightStorageMixin {

    // Ловим инкрементальные обновления (когда блок меняет свет)
    @Inject(
            method = "set(JI)V",
            at = @At("TAIL")
    )
    private void veila$onLightSet(long blockPos, int value, CallbackInfo ci) {
        long sectionPos = ChunkSectionPos.fromBlockPos(blockPos);
        FogLightStreamer.onSectionUpdated(sectionPos);
    }

    // Ловим загрузку секций из сохранения
    @Inject(
            method = "enqueueSectionData(JLnet/minecraft/world/chunk/ChunkNibbleArray;)V",
            at = @At("TAIL")
    )
    private void veila$onEnqueueSection(long sectionPos, @Nullable ChunkNibbleArray array, CallbackInfo ci) {
        // Если array == null - секция выгружается, не нужно загружать
        if (array != null) {
            FogLightStreamer.onSectionUpdated(sectionPos);
        }
    }
}