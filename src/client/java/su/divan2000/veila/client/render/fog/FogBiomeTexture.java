package su.divan2000.veila.client.render.fog;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.*;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;

public final class FogBiomeTexture {

    public static final int SIZE_X = FogWorldVolume.SIZE_X;
    public static final int SIZE_Z = FogWorldVolume.SIZE_Z;

    private static int texture = -1;

    private static final int[] uploadPBOs = new int[3];
    private static int uploadPBOIndex = 0;

    private static final int CHUNK_DATA_FLOATS =
            FogWorldVolume.CHUNK_SIZE * FogWorldVolume.CHUNK_SIZE * 4;
    private static final int CHUNK_DATA_BYTES = CHUNK_DATA_FLOATS * 4;

    // Буфер размером с ОДИН чанк
    private static final FloatBuffer CHUNK_BUFFER =
            BufferUtils.createFloatBuffer(CHUNK_DATA_FLOATS);

    // Данные одного чанка
    private static final float[] EMPTY_CHUNK = new float[CHUNK_DATA_FLOATS];

    // Данные одного пикселя (для clearRegions)
    private static final float[] EMPTY_PIXEL = {0.0f, 0.0f, 0.0f, 0.0f};

    private FogBiomeTexture() {
    }

    public static void init() {
        if (texture != -1) return;

        initUploadPBO();

        texture = GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);

        GL30.glTexImage2D(
                GL11.GL_TEXTURE_2D,
                0,
                GL30.GL_RGBA16F,
                SIZE_X,
                SIZE_Z,
                0,
                GL11.GL_RGBA,
                GL11.GL_FLOAT,
                (ByteBuffer) null
        );

        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_REPEAT);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_REPEAT);

        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);

        clear();
    }

    public static void clear() {
        // Кладем данные ОДНОГО чанка в буфер один раз
        CHUNK_BUFFER.clear();
        CHUNK_BUFFER.put(EMPTY_CHUNK);
        CHUNK_BUFFER.flip();

        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);

        // Для каждого чанка загружаем те же данные из буфера, делая rewind
        for (int z = 0; z < FogWorldVolume.CHUNKS_Z; z++) {
            for (int x = 0; x < FogWorldVolume.CHUNKS_X; x++) {
                GL11.glTexSubImage2D(
                        GL11.GL_TEXTURE_2D, 0,
                        x * FogWorldVolume.CHUNK_SIZE,
                        z * FogWorldVolume.CHUNK_SIZE,
                        FogWorldVolume.CHUNK_SIZE,
                        FogWorldVolume.CHUNK_SIZE,
                        GL11.GL_RGBA, GL11.GL_FLOAT,
                        CHUNK_BUFFER
                );
                CHUNK_BUFFER.rewind();  // ← важно: возвращаем позицию к началу
            }
        }

        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
    }

    public static void uploadChunk(int textureChunkX, int textureChunkZ, float[] data) {
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);

        int pbo = uploadPBOs[uploadPBOIndex % uploadPBOs.length];
        uploadPBOIndex++;

        GL15.glBindBuffer(GL31.GL_PIXEL_UNPACK_BUFFER, pbo);
        GL15.glBufferData(GL31.GL_PIXEL_UNPACK_BUFFER, CHUNK_DATA_BYTES, GL15.GL_STREAM_DRAW);

        ByteBuffer mapped = GL15.glMapBuffer(GL31.GL_PIXEL_UNPACK_BUFFER, GL15.GL_WRITE_ONLY);
        if (mapped != null) {
            FloatBuffer floatMapped = mapped.asFloatBuffer();
            floatMapped.put(data);
            GL15.glUnmapBuffer(GL31.GL_PIXEL_UNPACK_BUFFER);

            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
            GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);

            GL11.glTexSubImage2D(
                    GL11.GL_TEXTURE_2D,
                    0,
                    textureChunkX * FogWorldVolume.CHUNK_SIZE,
                    textureChunkZ * FogWorldVolume.CHUNK_SIZE,
                    FogWorldVolume.CHUNK_SIZE,
                    FogWorldVolume.CHUNK_SIZE,
                    GL11.GL_RGBA,
                    GL11.GL_FLOAT,
                    0L
            );
        }

        GL15.glBindBuffer(GL31.GL_PIXEL_UNPACK_BUFFER, 0);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
    }

    public static void clearRegions(
            int[] physX, int[] physZ,
            int[] widthChunks, int[] depthChunks,
            int count
    ) {
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);

        for (int i = 0; i < count; i++) {
            int w = widthChunks[i] * FogWorldVolume.CHUNK_SIZE;
            int d = depthChunks[i] * FogWorldVolume.CHUNK_SIZE;
            int totalPixels = w * d;

            FloatBuffer clearBuf = BufferUtils.createFloatBuffer(totalPixels * 4);
            // Кладем пустые пиксели (RGBA = 0,0,0,0) по одному
            for (int j = 0; j < totalPixels; j++) {
                clearBuf.put(EMPTY_PIXEL);
            }
            clearBuf.flip();

            GL11.glTexSubImage2D(
                    GL11.GL_TEXTURE_2D, 0,
                    physX[i] * FogWorldVolume.CHUNK_SIZE,
                    physZ[i] * FogWorldVolume.CHUNK_SIZE,
                    w, d,
                    GL11.GL_RGBA, GL11.GL_FLOAT,
                    clearBuf
            );
        }

        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
    }

    private static void initUploadPBO() {
        for (int i = 0; i < uploadPBOs.length; i++) {
            uploadPBOs[i] = GL15.glGenBuffers();
            GL15.glBindBuffer(GL31.GL_PIXEL_UNPACK_BUFFER, uploadPBOs[i]);
            GL15.glBufferData(GL31.GL_PIXEL_UNPACK_BUFFER, CHUNK_DATA_BYTES, GL15.GL_STREAM_DRAW);
        }
        GL15.glBindBuffer(GL31.GL_PIXEL_UNPACK_BUFFER, 0);
    }

    public static int getTexture() {
        return texture;
    }
}