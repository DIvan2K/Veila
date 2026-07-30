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

    private static final FloatBuffer CHUNK_BUFFER =
            BufferUtils.createFloatBuffer(
                    CHUNK_SIZE *
                            SIZE_Y *
                            CHUNK_SIZE
            );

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
                GL12.GL_CLAMP_TO_EDGE
        );

        GL11.glTexParameteri(
                GL12.GL_TEXTURE_3D,
                GL12.GL_TEXTURE_WRAP_T,
                GL12.GL_CLAMP_TO_EDGE
        );

        GL11.glTexParameteri(
                GL12.GL_TEXTURE_3D,
                GL12.GL_TEXTURE_WRAP_R,
                GL12.GL_CLAMP_TO_EDGE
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


        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, texture);
        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);

        System.out.println(
                data.remaining()
        );


        int error = GL11.glGetError();

        if (error != GL11.GL_NO_ERROR) {
            System.out.println("GL BEFORE = " + error);
        }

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

        error = GL11.glGetError();

        if (error != GL11.GL_NO_ERROR) {
            System.out.println("GL AFTER = " + error);
        }

        GL11.glBindTexture(GL12.GL_TEXTURE_3D, 0);
    }

    public static FloatBuffer chunkBuffer() {

        CHUNK_BUFFER.clear();

        return CHUNK_BUFFER;
    }

    public static int getTexture() {
        return texture;
    }

}