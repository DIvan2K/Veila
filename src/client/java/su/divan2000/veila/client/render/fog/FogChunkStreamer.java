package su.divan2000.veila.client.render.fog;

import java.nio.FloatBuffer;

import static su.divan2000.veila.client.render.fog.FogWorldVolume.CHUNK_SIZE;
import static su.divan2000.veila.client.render.fog.FogWorldVolume.SIZE_Y;

public final class FogChunkStreamer {

    private FogChunkStreamer() {
    }

    public static void update(
            int oldOriginChunkX,
            int oldOriginChunkZ,
            int newOriginChunkX,
            int newOriginChunkZ
    ) {

        int dx = newOriginChunkX - oldOriginChunkX;
        int dz = newOriginChunkZ - oldOriginChunkZ;

        /*
         * Телепорт.
         */

        if (Math.abs(dx) >= FogWorldVolume.CHUNKS_X ||
                Math.abs(dz) >= FogWorldVolume.CHUNKS_Z) {

            refillAll(
                    newOriginChunkX,
                    newOriginChunkZ
            );

            return;
        }

        /*
         * Новые колонки.
         */

        if (dx > 0) {

            for (int i = 0; i < dx; i++) {

                uploadColumn(
                        newOriginChunkX +
                                FogWorldVolume.CHUNKS_X - dx + i,
                        newOriginChunkZ
                );
            }
        }

        if (dx < 0) {

            for (int i = 0; i < -dx; i++) {

                uploadColumn(
                        newOriginChunkX + i,
                        newOriginChunkZ
                );
            }
        }

        /*
         * Новые строки.
         */

        if (dz > 0) {

            for (int i = 0; i < dz; i++) {

                uploadRow(
                        newOriginChunkX,
                        newOriginChunkZ +
                                FogWorldVolume.CHUNKS_Z - dz + i
                );
            }
        }

        if (dz < 0) {

            for (int i = 0; i < -dz; i++) {

                uploadRow(
                        newOriginChunkX,
                        newOriginChunkZ + i
                );
            }
        }
    }

    private static void refillAll(
            int originChunkX,
            int originChunkZ
    ) {

        for (int z = 0; z < FogWorldVolume.CHUNKS_Z; z++) {

            for (int x = 0; x < FogWorldVolume.CHUNKS_X; x++) {

                uploadChunk(
                        originChunkX + x,
                        originChunkZ + z
                );
            }
        }
    }

    private static void uploadColumn(
            int worldChunkX,
            int originChunkZ
    ) {

        for (int z = 0; z < FogWorldVolume.CHUNKS_Z; z++) {

            uploadChunk(
                    worldChunkX,
                    originChunkZ + z
            );
        }
    }

    private static void uploadRow(
            int originChunkX,
            int worldChunkZ
    ) {

        for (int x = 0; x < FogWorldVolume.CHUNKS_X; x++) {

            uploadChunk(
                    originChunkX + x,
                    worldChunkZ
            );
        }
    }

    private static void uploadChunk(
            int worldChunkX,
            int worldChunkZ
    ) {

        FloatBuffer buffer =
                FogWorldVolume.chunkBuffer();

        FogChunkProvider.fillChunk(
                worldChunkX,
                worldChunkZ,
                buffer
        );

        buffer.flip();

        int physicalChunkX =
                Math.floorMod(
                        worldChunkX,
                        FogWorldVolume.CHUNKS_X
                );

        int physicalChunkZ =
                Math.floorMod(
                        worldChunkZ,
                        FogWorldVolume.CHUNKS_Z
                );


        System.out.println(
                worldChunkX + " " +
                        worldChunkZ + " -> " +
                        physicalChunkX + " " +
                        physicalChunkZ
        );


        FogWorldVolume.uploadChunk(
                physicalChunkX,
                physicalChunkZ,
                buffer
        );
    }

}