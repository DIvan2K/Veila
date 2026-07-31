package su.divan2000.veila.client.render.fog;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL30;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;

public final class FogWorldVolume {

    /*
     * Размер всего объёма
     */

    public static final int SIZE_X = 256;
    public static final int SIZE_Z = 256;

    public static final int MIN_Y = -64;
    public static final int MAX_Y = 320;
    public static final int SIZE_Y = MAX_Y - MIN_Y;

    /*
     * Размер одного чанка
     */

    public static final int CHUNK_SIZE = 16;

    public static final int CHUNKS_X = SIZE_X / CHUNK_SIZE;
    public static final int CHUNKS_Z = SIZE_Z / CHUNK_SIZE;

    /*
     * OpenGL
     */

    private static int texture = -1;

    /*
     * Буфер для одного чанка
     *
     * 16 × 384 × 16
     */

    private static final float[] ZEROS_ARRAY = new float[CHUNK_SIZE * SIZE_Y * CHUNK_SIZE];
    static {
        java.util.Arrays.fill(ZEROS_ARRAY, 0.0f);
    }

    private static final FloatBuffer CHUNK_BUFFER =
            BufferUtils.createFloatBuffer(
                    CHUNK_SIZE *
                            SIZE_Y *
                            CHUNK_SIZE
            );


    private static final FloatBuffer SINGLE_VOXEL_BUFFER =
            BufferUtils.createFloatBuffer(1);

    private FogWorldVolume() {
    }

    public static void init() {

        if (texture != -1)
            return;

        texture = GL11.glGenTextures();

        GL11.glBindTexture(
                GL12.GL_TEXTURE_3D,
                texture
        );

        GL30.glTexImage3D(
                GL12.GL_TEXTURE_3D,
                0,
                GL30.GL_R16F,
                SIZE_X,
                SIZE_Y,
                SIZE_Z,
                0,
                GL11.GL_RED,
                GL11.GL_FLOAT,
                (ByteBuffer) null
        );

        GL11.glTexParameteri(
                GL12.GL_TEXTURE_3D,
                GL11.GL_TEXTURE_MIN_FILTER,
                GL11.GL_LINEAR
        );

        GL11.glTexParameteri(
                GL12.GL_TEXTURE_3D,
                GL11.GL_TEXTURE_MAG_FILTER,
                GL11.GL_LINEAR
        );

        GL11.glTexParameteri(
                GL12.GL_TEXTURE_3D,
                GL12.GL_TEXTURE_WRAP_S,
                GL12.GL_REPEAT
        );

        GL11.glTexParameteri(
                GL12.GL_TEXTURE_3D,
                GL12.GL_TEXTURE_WRAP_T,
                GL12.GL_CLAMP_TO_EDGE
        );

        GL11.glTexParameteri(
                GL12.GL_TEXTURE_3D,
                GL12.GL_TEXTURE_WRAP_R,
                GL12.GL_REPEAT
        );

        GL11.glBindTexture(
                GL12.GL_TEXTURE_3D,
                0
        );

        clear();
    }

    public static void clear() {

        CHUNK_BUFFER.clear();

        int size =
                CHUNK_SIZE *
                        SIZE_Y *
                        CHUNK_SIZE;

        for (int i = 0; i < size; i++)
            CHUNK_BUFFER.put(0.0f);

        CHUNK_BUFFER.flip();

        GL11.glBindTexture(
                GL12.GL_TEXTURE_3D,
                texture
        );

        for (int chunkZ = 0; chunkZ < CHUNKS_Z; chunkZ++) {

            for (int chunkX = 0; chunkX < CHUNKS_X; chunkX++) {

                uploadChunk(
                        chunkX,
                        chunkZ,
                        CHUNK_BUFFER
                );

                CHUNK_BUFFER.rewind();
            }
        }

        GL11.glBindTexture(
                GL12.GL_TEXTURE_3D,
                0
        );
    }

    public static void uploadChunk(
            int textureChunkX,
            int textureChunkZ,
            FloatBuffer data
    ) {
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, texture);

        // Сбрасываем ВСЕ pixel store параметры, которые мог оставить Minecraft
        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
        GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);

        GL30.glTexSubImage3D(
                GL12.GL_TEXTURE_3D,
                0,

                textureChunkX * CHUNK_SIZE,
                0,
                textureChunkZ * CHUNK_SIZE,

                CHUNK_SIZE,
                SIZE_Y,
                CHUNK_SIZE,

                GL11.GL_RED,
                GL11.GL_FLOAT,
                data
        );

        GL11.glBindTexture(GL12.GL_TEXTURE_3D, 0);
    }

    public static void updateSingleVoxel(
            int textureChunkX,
            int textureChunkZ,
            int localX,
            int localY,
            int localZ,
            float value
    ) {
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, texture);

        SINGLE_VOXEL_BUFFER.clear();
        SINGLE_VOXEL_BUFFER.put(value);
        SINGLE_VOXEL_BUFFER.flip();

        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
        GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);

        GL30.glTexSubImage3D(
                GL12.GL_TEXTURE_3D,
                0,
                textureChunkX * CHUNK_SIZE + localX,
                localY,
                textureChunkZ * CHUNK_SIZE + localZ,
                1, 1, 1,
                GL11.GL_RED,
                GL11.GL_FLOAT,
                SINGLE_VOXEL_BUFFER
        );

        GL11.glBindTexture(GL12.GL_TEXTURE_3D, 0);
    }

    public static void uploadZeros(int textureChunkX, int textureChunkZ) {
        FloatBuffer buffer = chunkBuffer();
        buffer.put(ZEROS_ARRAY);
        buffer.flip();
        uploadChunk(textureChunkX, textureChunkZ, buffer);
    }

    public static void uploadChunkFromArray(
            int textureChunkX,
            int textureChunkZ,
            float[] data
    ) {
        FloatBuffer buffer = chunkBuffer();
        buffer.put(data);
        buffer.flip();
        uploadChunk(textureChunkX, textureChunkZ, buffer);
    }

    public static FloatBuffer chunkBuffer() {

        CHUNK_BUFFER.clear();

        return CHUNK_BUFFER;
    }

    public static int getTexture() {
        return texture;
    }

}