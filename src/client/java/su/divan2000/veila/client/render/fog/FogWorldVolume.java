package su.divan2000.veila.client.render.fog;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL31;
// No GL43 usage: keep compatibility with OpenGL 3.2

import java.nio.ByteBuffer;

public final class FogWorldVolume {

    public static final int SIZE_X = 256;
    public static final int SIZE_Z = 256;

    public static final int MIN_Y = -64;
    public static final int MAX_Y = 320;
    public static final int SIZE_Y = MAX_Y - MIN_Y;

    public static final int CHUNK_SIZE = 16;

    public static final int CHUNKS_X = SIZE_X / CHUNK_SIZE;
    public static final int CHUNKS_Z = SIZE_Z / CHUNK_SIZE;

    private static int texture = -1;

    private static final byte AIR_VALUE = new FogBlockProperties(false, 0, 0).pack();

    private static final byte[] ZEROS_ARRAY;
    static {
        ZEROS_ARRAY = new byte[CHUNK_SIZE * SIZE_Y * CHUNK_SIZE];
        java.util.Arrays.fill(ZEROS_ARRAY, AIR_VALUE);
    }

    private static final ByteBuffer CHUNK_BUFFER =
            BufferUtils.createByteBuffer(CHUNK_SIZE * SIZE_Y * CHUNK_SIZE);

    private static final ByteBuffer SINGLE_VOXEL_BUFFER =
            BufferUtils.createByteBuffer(1);

    // PBO для быстрой очистки регионов
    private static int clearPBO = -1;
    // Ring of PBOs for chunk uploads to avoid overwriting a buffer while the GPU is still using it
    private static final int[] uploadPBOs = new int[3];
    private static int uploadPBOIndex = 0;
    private static final int MAX_CLEAR_SIZE = SIZE_X * SIZE_Y * SIZE_Z;

    private FogWorldVolume() {
    }

    private static void initClearPBO() {
        if (clearPBO != -1) return;

        clearPBO = GL15.glGenBuffers();
        GL15.glBindBuffer(GL31.GL_PIXEL_UNPACK_BUFFER, clearPBO);

        // Выделяем буфер в VRAM
        GL15.glBufferData(GL31.GL_PIXEL_UNPACK_BUFFER, MAX_CLEAR_SIZE, GL15.GL_STATIC_DRAW);

        // Заполняем AIR_VALUE через mapping
        ByteBuffer mapped = GL15.glMapBuffer(GL31.GL_PIXEL_UNPACK_BUFFER, GL15.GL_WRITE_ONLY);
        if (mapped != null) {
            for (int i = 0; i < MAX_CLEAR_SIZE; i++) {
                mapped.put(AIR_VALUE);
            }
            GL15.glUnmapBuffer(GL31.GL_PIXEL_UNPACK_BUFFER);
        }

        GL15.glBindBuffer(GL31.GL_PIXEL_UNPACK_BUFFER, 0);
    }

    public static void init() {
        if (texture != -1) return;

        // Инициализируем PBO ДО создания текстуры
        initClearPBO();
        initUploadPBO();

        texture = GL11.glGenTextures();

        GL11.glBindTexture(GL12.GL_TEXTURE_3D, texture);

        GL30.glTexImage3D(
                GL12.GL_TEXTURE_3D,
                0,
                GL30.GL_R8UI,
                SIZE_X,
                SIZE_Y,
                SIZE_Z,
                0,
                GL30.GL_RED_INTEGER,
                GL11.GL_UNSIGNED_BYTE,
                (ByteBuffer) null
        );

        GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);

        GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL12.GL_TEXTURE_WRAP_S, GL12.GL_REPEAT);
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL12.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL12.GL_TEXTURE_WRAP_R, GL12.GL_REPEAT);

        GL11.glBindTexture(GL12.GL_TEXTURE_3D, 0);

        clear();
    }

    public static void clear() {
        CHUNK_BUFFER.clear();
        CHUNK_BUFFER.put(ZEROS_ARRAY);
        CHUNK_BUFFER.flip();

        GL11.glBindTexture(GL12.GL_TEXTURE_3D, texture);

        for (int chunkZ = 0; chunkZ < CHUNKS_Z; chunkZ++) {
            for (int chunkX = 0; chunkX < CHUNKS_X; chunkX++) {
                uploadChunk(chunkX, chunkZ, CHUNK_BUFFER);
                CHUNK_BUFFER.rewind();
            }
        }

        GL11.glBindTexture(GL12.GL_TEXTURE_3D, 0);
    }

    public static void uploadChunk(int textureChunkX, int textureChunkZ, ByteBuffer data) {
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, texture);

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
                GL30.GL_RED_INTEGER,
                GL11.GL_UNSIGNED_BYTE,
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
            byte value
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
                GL30.GL_RED_INTEGER,
                GL11.GL_UNSIGNED_BYTE,
                SINGLE_VOXEL_BUFFER
        );

        GL11.glBindTexture(GL12.GL_TEXTURE_3D, 0);
    }

    public static void uploadZeros(int textureChunkX, int textureChunkZ) {
        ByteBuffer buffer = chunkBuffer();
        buffer.put(ZEROS_ARRAY);
        buffer.flip();
        uploadChunk(textureChunkX, textureChunkZ, buffer);
    }

    public static void uploadChunkFromArray(
            int textureChunkX,
            int textureChunkZ,
            byte[] data
    ) {
        ByteBuffer buffer = chunkBuffer();
        buffer.put(data);
        buffer.flip();
        uploadChunk(textureChunkX, textureChunkZ, buffer);
    }

    public static void beginUpload() {
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, texture);
        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
        GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
    }

    public static void uploadChunkFromArrayNoBind(
            int textureChunkX,
            int textureChunkZ,
            byte[] data
    ) {
        // Use a ring of PBOs so one upload never overwrites another still pending on the GPU
        if (uploadPBOs[0] != 0) {
            int pbo = uploadPBOs[uploadPBOIndex % uploadPBOs.length];
            uploadPBOIndex++;
            GL15.glBindBuffer(GL31.GL_PIXEL_UNPACK_BUFFER, pbo);
            GL15.glBufferData(GL31.GL_PIXEL_UNPACK_BUFFER, CHUNK_SIZE * SIZE_Y * CHUNK_SIZE, GL15.GL_STREAM_DRAW);
            ByteBuffer mapped = GL15.glMapBuffer(GL31.GL_PIXEL_UNPACK_BUFFER, GL15.GL_WRITE_ONLY);
            if (mapped != null) {
                mapped.put(data);
                GL15.glUnmapBuffer(GL31.GL_PIXEL_UNPACK_BUFFER);

                GL30.glTexSubImage3D(
                        GL12.GL_TEXTURE_3D,
                        0,
                        textureChunkX * CHUNK_SIZE,
                        0,
                        textureChunkZ * CHUNK_SIZE,
                        CHUNK_SIZE,
                        SIZE_Y,
                        CHUNK_SIZE,
                        GL30.GL_RED_INTEGER,
                        GL11.GL_UNSIGNED_BYTE,
                        0L
                );
            }
            GL15.glBindBuffer(GL31.GL_PIXEL_UNPACK_BUFFER, 0);
        } else {
            ByteBuffer buffer = chunkBuffer();
            buffer.put(data);
            buffer.flip();
            GL30.glTexSubImage3D(
                    GL12.GL_TEXTURE_3D,
                    0,
                    textureChunkX * CHUNK_SIZE,
                    0,
                    textureChunkZ * CHUNK_SIZE,
                    CHUNK_SIZE,
                    SIZE_Y,
                    CHUNK_SIZE,
                    GL30.GL_RED_INTEGER,
                    GL11.GL_UNSIGNED_BYTE,
                    buffer
            );
        }
    }

    public static void endUpload() {
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, 0);
    }

    private static void initUploadPBO() {
        for (int i = 0; i < uploadPBOs.length; i++) {
            uploadPBOs[i] = GL15.glGenBuffers();
            GL15.glBindBuffer(GL31.GL_PIXEL_UNPACK_BUFFER, uploadPBOs[i]);
            GL15.glBufferData(GL31.GL_PIXEL_UNPACK_BUFFER, CHUNK_SIZE * SIZE_Y * CHUNK_SIZE, GL15.GL_STREAM_DRAW);
        }
        GL15.glBindBuffer(GL31.GL_PIXEL_UNPACK_BUFFER, 0);
    }

    public static ByteBuffer chunkBuffer() {
        CHUNK_BUFFER.clear();
        return CHUNK_BUFFER;
    }

    public static int getTexture() {
        return texture;
    }

    /**
     * Очищает несколько непрерывных физических регионов через PBO (асинхронно).
     * Размеры widthChunks и depthChunks задаются в чанках (не в блоках!).
     */
    public static void clearRegions(
            int[] physX, int[] physZ,
            int[] widthChunks, int[] depthChunks,
            int count
    ) {
        // Use PBO-based clears for OpenGL 3.2 compatibility
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, texture);
        GL15.glBindBuffer(GL31.GL_PIXEL_UNPACK_BUFFER, clearPBO);

        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
        GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);

        for (int i = 0; i < count; i++) {
            int w = widthChunks[i] * CHUNK_SIZE;
            int h = SIZE_Y;
            int d = depthChunks[i] * CHUNK_SIZE;

            // 0L = offset 0 внутри PBO (начало буфера)
            GL12.glTexSubImage3D(
                    GL12.GL_TEXTURE_3D,
                    0,
                    physX[i] * CHUNK_SIZE,
                    0,
                    physZ[i] * CHUNK_SIZE,
                    w, h, d,
                    GL30.GL_RED_INTEGER,
                    GL11.GL_UNSIGNED_BYTE,
                    0L  // ← long offset вместо ByteBuffer
            );
        }

        GL15.glBindBuffer(GL31.GL_PIXEL_UNPACK_BUFFER, 0);
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, 0);
    }
}