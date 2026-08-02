package su.divan2000.veila.client.render.fog;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL31;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;

public final class FogDensityTextures {

    private static int textureA = -1;
    private static int textureB = -1;
    private static int readIndex = 0;

    // PBO для быстрой очистки регионов (half float нули)
    private static int clearPBO = -1;
    private static final int MAX_CLEAR_SIZE = FogWorldVolume.SIZE_X * FogWorldVolume.SIZE_Y * FogWorldVolume.SIZE_Z;
    private static final int MAX_CLEAR_SIZE_BYTES = MAX_CLEAR_SIZE * 2; // 2 байта на half float

    private FogDensityTextures() {
    }

    private static void initClearPBO() {
        if (clearPBO != -1) return;

        clearPBO = GL15.glGenBuffers();
        GL15.glBindBuffer(GL31.GL_PIXEL_UNPACK_BUFFER, clearPBO);

        // Выделяем буфер в VRAM
        GL15.glBufferData(GL31.GL_PIXEL_UNPACK_BUFFER, MAX_CLEAR_SIZE_BYTES, GL15.GL_STATIC_DRAW);

        // Заполняем нулями (half float 0.0 = 2 нулевых байта: 0x0000)
        ByteBuffer mapped = GL15.glMapBuffer(GL31.GL_PIXEL_UNPACK_BUFFER, GL15.GL_WRITE_ONLY);
        if (mapped != null) {
            // Заполняем нулями - это даст half float 0.0
            for (int i = 0; i < MAX_CLEAR_SIZE_BYTES; i++) {
                mapped.put((byte) 0);
            }
            GL15.glUnmapBuffer(GL31.GL_PIXEL_UNPACK_BUFFER);
        }

        GL15.glBindBuffer(GL31.GL_PIXEL_UNPACK_BUFFER, 0);
    }

    public static void init() {
        if (textureA != -1) return;

        // Инициализируем PBO ДО создания текстур
        initClearPBO();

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
                GL30.GL_HALF_FLOAT,  // Исправлено: GL_HALF_FLOAT для 16-bit float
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
     * Очищает несколько непрерывных физических регионов в обеих density текстурах через PBO.
     */
    public static void clearRegions(
            int[] physX, int[] physZ,
            int[] widthChunks, int[] depthChunks,
            int count
    ) {
        clearRegionsInTexture(textureA, physX, physZ, widthChunks, depthChunks, count);
        clearRegionsInTexture(textureB, physX, physZ, widthChunks, depthChunks, count);
    }

    private static void clearRegionsInTexture(
            int texture,
            int[] physX, int[] physZ,
            int[] widthChunks, int[] depthChunks,
            int count
    ) {
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, texture);
        GL15.glBindBuffer(GL31.GL_PIXEL_UNPACK_BUFFER, clearPBO);

        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
        GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);

        for (int i = 0; i < count; i++) {
            int w = widthChunks[i] * FogWorldVolume.CHUNK_SIZE;
            int h = FogWorldVolume.SIZE_Y;
            int d = depthChunks[i] * FogWorldVolume.CHUNK_SIZE;

            // 0L = offset 0 внутри PBO (начало буфера)
            GL12.glTexSubImage3D(
                    GL12.GL_TEXTURE_3D,
                    0,
                    physX[i] * FogWorldVolume.CHUNK_SIZE,
                    0,
                    physZ[i] * FogWorldVolume.CHUNK_SIZE,
                    w, h, d,
                    GL11.GL_RED,
                    GL30.GL_HALF_FLOAT,
                    0L  // ← long offset вместо ByteBuffer
            );
        }

        GL15.glBindBuffer(GL31.GL_PIXEL_UNPACK_BUFFER, 0);
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, 0);
    }
}