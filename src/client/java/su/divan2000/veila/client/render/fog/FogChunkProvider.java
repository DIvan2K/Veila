package su.divan2000.veila.client.render.fog;

import java.nio.FloatBuffer;

public final class FogChunkProvider {
    static void fillChunk(
            int chunkX,
            int chunkZ,
            FloatBuffer buffer
    ) {

        float density =
                hash(chunkX, chunkZ);

        for (int z = 0;
             z < FogWorldVolume.CHUNK_SIZE;
             z++) {

            for (int y = 0;
                 y < FogWorldVolume.SIZE_Y;
                 y++) {

                int worldY =
                        FogWorldVolume.MIN_Y + y;

                float value =
                        worldY < 70
                                ? density
                                : 0.0f;

                for (int x = 0;
                     x < FogWorldVolume.CHUNK_SIZE;
                     x++) {

                    buffer.put(value);
                }
            }
        }
    }

    private static float hash(
            int x,
            int z
    ) {

        int h = x * 73428767;

        h ^= z * 912931;

        h ^= h >> 13;

        h *= 1274126177;

        return ((h >>> 24) & 255)
                / 255.0f
                * 0.08f;
    }
}
