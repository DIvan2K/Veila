package su.divan2000.veila.client.render.fog;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;

public final class FogDensityTextures {

    private static int textureA = -1;
    private static int textureB = -1;
    private static int readIndex = 0;

    // Float буфер с нулями для одного столбца 16×384×16
    private static final FloatBuffer ZEROS_BUFFER =
            BufferUtils.createFloatBuffer(
                    FogWorldVolume.CHUNK_SIZE *
                            FogWorldVolume.SIZE_Y *
                            FogWorldVolume.CHUNK_SIZE
            );

    static {
        int size = FogWorldVolume.CHUNK_SIZE * FogWorldVolume.SIZE_Y * FogWorldVolume.CHUNK_SIZE;
        for (int i = 0; i < size; i++) {
            ZEROS_BUFFER.put(0.0f);
        }
        ZEROS_BUFFER.flip();
    }

    private FogDensityTextures() {
    }

    public static void init() {
        if (textureA != -1) return;

        textureA = createDensityTexture();
        textureB = createDensityTexture();
    }

    private static int createDensityTexture() {
        int texture = GL11.glGenTextures();

        GL11.glBindTexture(GL12.GL_TEXTURE_3D, texture);

        GL30.glTexImage3D(
                GL12.GL_TEXTURE_3D,
                0,
                GL30.GL_R16F,
                FogWorldVolume.SIZE_X,
                FogWorldVolume.SIZE_Y,
                FogWorldVolume.SIZE_Z,
                0,
                GL11.GL_RED,
                GL11.GL_FLOAT,
                (ByteBuffer) null
        );

        GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);

        GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL12.GL_TEXTURE_WRAP_S, GL12.GL_REPEAT);
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL12.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL12.GL_TEXTURE_WRAP_R, GL12.GL_REPEAT);

        GL11.glBindTexture(GL12.GL_TEXTURE_3D, 0);

        return texture;
    }

    public static void swap() {
        readIndex = 1 - readIndex;
    }

    public static int getReadTexture() {
        return readIndex == 0 ? textureA : textureB;
    }

    public static int getWriteTexture() {
        return readIndex == 0 ? textureB : textureA;
    }

    /**
     * Обнуляет столбец (один чанк) в ОБОИХ density текстурах.
     * Вызывается при смене окна, чтобы не было фантомного тумана.
     */
    public static void clearColumn(int textureChunkX, int textureChunkZ) {
        clearColumnInTexture(textureA, textureChunkX, textureChunkZ);
        clearColumnInTexture(textureB, textureChunkX, textureChunkZ);
    }

    private static void clearColumnInTexture(int texture, int textureChunkX, int textureChunkZ) {
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, texture);

        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
        GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);

        // Сбрасываем position буфера
        ZEROS_BUFFER.rewind();

        GL30.glTexSubImage3D(
                GL12.GL_TEXTURE_3D,
                0,
                textureChunkX * FogWorldVolume.CHUNK_SIZE,
                0,
                textureChunkZ * FogWorldVolume.CHUNK_SIZE,
                FogWorldVolume.CHUNK_SIZE,
                FogWorldVolume.SIZE_Y,
                FogWorldVolume.CHUNK_SIZE,
                GL11.GL_RED,
                GL11.GL_FLOAT,
                ZEROS_BUFFER
        );

        GL11.glBindTexture(GL12.GL_TEXTURE_3D, 0);
    }
}