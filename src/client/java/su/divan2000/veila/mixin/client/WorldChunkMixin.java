package su.divan2000.veila.mixin.client;

import net.minecraft.block.BlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.chunk.WorldChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import su.divan2000.veila.client.render.fog.FogChunkStreamer;

@Mixin(WorldChunk.class)
public class WorldChunkMixin {
    @Inject(
            method = "setBlockState",
            at = @At("RETURN")
    )
    private void veila$onBlockChanged(
            BlockPos pos,
            BlockState state,
            boolean moved,
            CallbackInfoReturnable<BlockState> cir
    ) {
        // Только если блок реально изменился
        if (cir.getReturnValue() != null) {
            WorldChunk self = (WorldChunk) (Object) this;
            int chunkX = self.getPos().x;
            int chunkZ = self.getPos().z;

            // Уведомляем стример об изменении
            FogChunkStreamer.onBlockChanged(
                    chunkX,
                    chunkZ,
                    pos.getX(),
                    pos.getY(),
                    pos.getZ(),
                    state
            );
        }
    }
}