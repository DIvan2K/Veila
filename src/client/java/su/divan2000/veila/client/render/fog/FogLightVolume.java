package su.divan2000.veila.client.render.fog;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL31;
// No GL43 usage: keep compatibility with OpenGL 3.2

import java.nio.ByteBuffer;

public final class FogLightVolume {

    public static final int SIZE_X = FogWorldVolume.SIZE_X;
    public static final int SIZE_Z = FogWorldVolume.SIZE_Z;
    public static final int SIZE_Y = FogWorldVolume.SIZE_Y;
    public static final int CHUNK_SIZE = FogWorldVolume.CHUNK_SIZE;
    public static final int CHUNKS_X = FogWorldVolume.CHUNKS_X;
    public static final int CHUNKS_Z = FogWorldVolume.CHUNKS_Z;

    // Две отдельные одноканальные текстуры
    private static int blockLightTexture = -1;
    private static int skyLightTexture = -1;

    private static final byte DEFAULT_BLOCK_LIGHT = (byte) 0;
    private static final byte DEFAULT_SKY_LIGHT = (byte) 255;

    private static final byte[] DEFAULT_BLOCK_ARRAY;
    private static final byte[] DEFAULT_SKY_ARRAY;
    static {
        int sectionVoxels = CHUNK_SIZE * SIZE_Y * CHUNK_SIZE;
        DEFAULT_BLOCK_ARRAY = new byte[sectionVoxels];
        DEFAULT_SKY_ARRAY = new byte[sectionVoxels];
        java.util.Arrays.fill(DEFAULT_BLOCK_ARRAY, DEFAULT_BLOCK_LIGHT);
        java.util.Arrays.fill(DEFAULT_SKY_ARRAY, DEFAULT_SKY_LIGHT);
    }

    private static final ByteBuffer CHUNK_BUFFER =
            BufferUtils.createByteBuffer(CHUNK_SIZE * SIZE_Y * CHUNK_SIZE);

    private static final int MAX_CLEAR_SIZE = SIZE_X * SIZE_Y * SIZE_Z;

    // PBO для быстрой очистки
    private static int clearBlockPBO = -1;
    private static int clearSkyPBO = -1;
    // PBO для загрузки секций
    private static int uploadPBO = -1;

    // Буферы для загрузки секций
    private static final ByteBuffer BLOCK_SECTION_UPLOAD_BUFFER =
            BufferUtils.createByteBuffer(FogLightStreamer.SECTION_SIZE
                    * FogLightStreamer.SECTION_SIZE
                    * FogLightStreamer.SECTION_SIZE);

    private static final ByteBuffer SKY_SECTION_UPLOAD_BUFFER =
            BufferUtils.createByteBuffer(FogLightStreamer.SECTION_SIZE
                    * FogLightStreamer.SECTION_SIZE
                    * FogLightStreamer.SECTION_SIZE);

    private FogLightVolume() {
    }

    private static void initClearPBOs() {
        if (clearBlockPBO != -1) return;

        // Block light PBO
        clearBlockPBO = GL15.glGenBuffers();
        GL15.glBindBuffer(GL31.GL_PIXEL_UNPACK_BUFFER, clearBlockPBO);
        GL15.glBufferData(GL31.GL_PIXEL_UNPACK_BUFFER, MAX_CLEAR_SIZE, GL15.GL_STATIC_DRAW);
        ByteBuffer mapped = GL15.glMapBuffer(GL31.GL_PIXEL_UNPACK_BUFFER, GL15.GL_WRITE_ONLY);
        if (mapped != null) {
            for (int i = 0; i < SIZE_X * SIZE_Y * SIZE_Z; i++) {
                mapped.put(DEFAULT_BLOCK_LIGHT);
            }
            GL15.glUnmapBuffer(GL31.GL_PIXEL_UNPACK_BUFFER);
        }

        // Sky light PBO
        clearSkyPBO = GL15.glGenBuffers();
        GL15.glBindBuffer(GL31.GL_PIXEL_UNPACK_BUFFER, clearSkyPBO);
        GL15.glBufferData(GL31.GL_PIXEL_UNPACK_BUFFER, MAX_CLEAR_SIZE, GL15.GL_STATIC_DRAW);
        mapped = GL15.glMapBuffer(GL31.GL_PIXEL_UNPACK_BUFFER, GL15.GL_WRITE_ONLY);
        if (mapped != null) {
            for (int i = 0; i < SIZE_X * SIZE_Y * SIZE_Z; i++) {
                mapped.put(DEFAULT_SKY_LIGHT);
            }
            GL15.glUnmapBuffer(GL31.GL_PIXEL_UNPACK_BUFFER);
        }

        GL15.glBindBuffer(GL31.GL_PIXEL_UNPACK_BUFFER, 0);
    }

    public static void init() {
        if (blockLightTexture != -1) return;

        initClearPBOs();
        initUploadPBO();

        // Block light texture
        blockLightTexture = GL11.glGenTextures();
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, blockLightTexture);
        GL30.glTexImage3D(
                GL12.GL_TEXTURE_3D, 0, GL30.GL_R8,
                SIZE_X, SIZE_Y, SIZE_Z, 0,
                GL11.GL_RED, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null
        );
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL12.GL_TEXTURE_WRAP_S, GL12.GL_REPEAT);
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL12.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL12.GL_TEXTURE_WRAP_R, GL12.GL_REPEAT);
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, 0);

        // Sky light texture
        skyLightTexture = GL11.glGenTextures();
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, skyLightTexture);
        GL30.glTexImage3D(
                GL12.GL_TEXTURE_3D, 0, GL30.GL_R8,
                SIZE_X, SIZE_Y, SIZE_Z, 0,
                GL11.GL_RED, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null
        );
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL12.GL_TEXTURE_WRAP_S, GL12.GL_REPEAT);
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL12.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL12.GL_TEXTURE_WRAP_R, GL12.GL_REPEAT);
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, 0);

        clear();
    }

    public static void clear() {
        // Clear block light texture
        CHUNK_BUFFER.clear();
        CHUNK_BUFFER.put(DEFAULT_BLOCK_ARRAY);
        CHUNK_BUFFER.flip();

        GL11.glBindTexture(GL12.GL_TEXTURE_3D, blockLightTexture);
        for (int chunkZ = 0; chunkZ < CHUNKS_Z; chunkZ++) {
            for (int chunkX = 0; chunkX < CHUNKS_X; chunkX++) {
                uploadChunkInternal(blockLightTexture, chunkX, chunkZ, CHUNK_BUFFER);
                CHUNK_BUFFER.rewind();
            }
        }
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, 0);

        // Clear sky light texture
        CHUNK_BUFFER.clear();
        CHUNK_BUFFER.put(DEFAULT_SKY_ARRAY);
        CHUNK_BUFFER.flip();

        GL11.glBindTexture(GL12.GL_TEXTURE_3D, skyLightTexture);
        for (int chunkZ = 0; chunkZ < CHUNKS_Z; chunkZ++) {
            for (int chunkX = 0; chunkX < CHUNKS_X; chunkX++) {
                uploadChunkInternal(skyLightTexture, chunkX, chunkZ, CHUNK_BUFFER);
                CHUNK_BUFFER.rewind();
            }
        }
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, 0);
    }

    private static void uploadChunkInternal(int texture, int textureChunkX, int textureChunkZ, ByteBuffer data) {
        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
        GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);

        GL30.glTexSubImage3D(
                GL12.GL_TEXTURE_3D, 0,
                textureChunkX * CHUNK_SIZE, 0, textureChunkZ * CHUNK_SIZE,
                CHUNK_SIZE, SIZE_Y, CHUNK_SIZE,
                GL11.GL_RED, GL11.GL_UNSIGNED_BYTE, data
        );
    }

    public static void uploadBlockLightSection(
            int textureSectionX, int textureSectionY, int textureSectionZ, byte[] data
    ) {
        BLOCK_SECTION_UPLOAD_BUFFER.clear();
        BLOCK_SECTION_UPLOAD_BUFFER.put(data);
        BLOCK_SECTION_UPLOAD_BUFFER.flip();

        beginUpload(blockLightTexture);
        GL30.glTexSubImage3D(
                GL12.GL_TEXTURE_3D, 0,
                textureSectionX * CHUNK_SIZE, textureSectionY * 16, textureSectionZ * CHUNK_SIZE,
                16, 16, 16,
                GL11.GL_RED, GL11.GL_UNSIGNED_BYTE, BLOCK_SECTION_UPLOAD_BUFFER
        );
        endUpload();
    }

    public static void uploadSkyLightSection(
            int textureSectionX, int textureSectionY, int textureSectionZ, byte[] data
    ) {
        SKY_SECTION_UPLOAD_BUFFER.clear();
        SKY_SECTION_UPLOAD_BUFFER.put(data);
        SKY_SECTION_UPLOAD_BUFFER.flip();

        beginUpload(skyLightTexture);
        GL30.glTexSubImage3D(
                GL12.GL_TEXTURE_3D, 0,
                textureSectionX * CHUNK_SIZE, textureSectionY * 16, textureSectionZ * CHUNK_SIZE,
                16, 16, 16,
                GL11.GL_RED, GL11.GL_UNSIGNED_BYTE, SKY_SECTION_UPLOAD_BUFFER
        );
        endUpload();
    }

    public static void uploadBlockLightSectionNoBind(
            int textureSectionX, int textureSectionY, int textureSectionZ, byte[] data
    ) {
        // Try to upload via PBO to avoid CPU->GPU stalls
        if (uploadPBO != -1) {
            GL15.glBindBuffer(GL31.GL_PIXEL_UNPACK_BUFFER, uploadPBO);
            GL15.glBufferData(GL31.GL_PIXEL_UNPACK_BUFFER, BLOCK_SECTION_UPLOAD_BUFFER.capacity(), GL15.GL_STREAM_DRAW);
            ByteBuffer mapped = GL15.glMapBuffer(GL31.GL_PIXEL_UNPACK_BUFFER, GL15.GL_WRITE_ONLY);
            if (mapped != null) {
                mapped.put(data);
                GL15.glUnmapBuffer(GL31.GL_PIXEL_UNPACK_BUFFER);

                GL30.glTexSubImage3D(
                        GL12.GL_TEXTURE_3D, 0,
                        textureSectionX * CHUNK_SIZE, textureSectionY * 16, textureSectionZ * CHUNK_SIZE,
                        16, 16, 16,
                        GL11.GL_RED, GL11.GL_UNSIGNED_BYTE, 0L
                );
            }
            GL15.glBindBuffer(GL31.GL_PIXEL_UNPACK_BUFFER, 0);
        } else {
            BLOCK_SECTION_UPLOAD_BUFFER.clear();
            BLOCK_SECTION_UPLOAD_BUFFER.put(data);
            BLOCK_SECTION_UPLOAD_BUFFER.flip();
            GL30.glTexSubImage3D(
                    GL12.GL_TEXTURE_3D, 0,
                    textureSectionX * CHUNK_SIZE, textureSectionY * 16, textureSectionZ * CHUNK_SIZE,
                    16, 16, 16,
                    GL11.GL_RED, GL11.GL_UNSIGNED_BYTE, BLOCK_SECTION_UPLOAD_BUFFER
            );
        }
    }

    public static void uploadSkyLightSectionNoBind(
            int textureSectionX, int textureSectionY, int textureSectionZ, byte[] data
    ) {
        if (uploadPBO != -1) {
            GL15.glBindBuffer(GL31.GL_PIXEL_UNPACK_BUFFER, uploadPBO);
            GL15.glBufferData(GL31.GL_PIXEL_UNPACK_BUFFER, SKY_SECTION_UPLOAD_BUFFER.capacity(), GL15.GL_STREAM_DRAW);
            ByteBuffer mapped = GL15.glMapBuffer(GL31.GL_PIXEL_UNPACK_BUFFER, GL15.GL_WRITE_ONLY);
            if (mapped != null) {
                mapped.put(data);
                GL15.glUnmapBuffer(GL31.GL_PIXEL_UNPACK_BUFFER);

                GL30.glTexSubImage3D(
                        GL12.GL_TEXTURE_3D, 0,
                        textureSectionX * CHUNK_SIZE, textureSectionY * 16, textureSectionZ * CHUNK_SIZE,
                        16, 16, 16,
                        GL11.GL_RED, GL11.GL_UNSIGNED_BYTE, 0L
                );
            }
            GL15.glBindBuffer(GL31.GL_PIXEL_UNPACK_BUFFER, 0);
        } else {
            SKY_SECTION_UPLOAD_BUFFER.clear();
            SKY_SECTION_UPLOAD_BUFFER.put(data);
            SKY_SECTION_UPLOAD_BUFFER.flip();

            GL30.glTexSubImage3D(
                    GL12.GL_TEXTURE_3D, 0,
                    textureSectionX * CHUNK_SIZE, textureSectionY * 16, textureSectionZ * CHUNK_SIZE,
                    16, 16, 16,
                    GL11.GL_RED, GL11.GL_UNSIGNED_BYTE, SKY_SECTION_UPLOAD_BUFFER
            );
        }
    }

    public static void beginUpload(int texture) {
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, texture);
        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
        GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
    }

    public static void endUpload() {
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, 0);
    }

    public static int getBlockLightTexture() {
        return blockLightTexture;
    }

    public static int getSkyLightTexture() {
        return skyLightTexture;
    }

    public static void clearRegions(
            int[] physX, int[] physZ,
            int[] widthChunks, int[] depthChunks,
            int count
    ) {
        // Use PBO-based clears for OpenGL 3.2 compatibility
        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
        GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);

        // Clear block light
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, blockLightTexture);
        GL15.glBindBuffer(GL31.GL_PIXEL_UNPACK_BUFFER, clearBlockPBO);
        for (int i = 0; i < count; i++) {
            int w = widthChunks[i] * CHUNK_SIZE;
            int h = SIZE_Y;
            int d = depthChunks[i] * CHUNK_SIZE;
            GL30.glTexSubImage3D(
                    GL12.GL_TEXTURE_3D, 0,
                    physX[i] * CHUNK_SIZE, 0, physZ[i] * CHUNK_SIZE,
                    w, h, d,
                    GL11.GL_RED, GL11.GL_UNSIGNED_BYTE, 0L
            );
        }
        GL15.glBindBuffer(GL31.GL_PIXEL_UNPACK_BUFFER, 0);
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, 0);

        // Clear sky light
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, skyLightTexture);
        GL15.glBindBuffer(GL31.GL_PIXEL_UNPACK_BUFFER, clearSkyPBO);
        for (int i = 0; i < count; i++) {
            int w = widthChunks[i] * CHUNK_SIZE;
            int h = SIZE_Y;
            int d = depthChunks[i] * CHUNK_SIZE;
            GL30.glTexSubImage3D(
                    GL12.GL_TEXTURE_3D, 0,
                    physX[i] * CHUNK_SIZE, 0, physZ[i] * CHUNK_SIZE,
                    w, h, d,
                    GL11.GL_RED, GL11.GL_UNSIGNED_BYTE, 0L
            );
        }
        GL15.glBindBuffer(GL31.GL_PIXEL_UNPACK_BUFFER, 0);
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, 0);
    }

    private static void initUploadPBO() {
        if (uploadPBO != -1) return;
        uploadPBO = GL15.glGenBuffers();
        GL15.glBindBuffer(GL31.GL_PIXEL_UNPACK_BUFFER, uploadPBO);
        GL15.glBufferData(GL31.GL_PIXEL_UNPACK_BUFFER, BLOCK_SECTION_UPLOAD_BUFFER.capacity(), GL15.GL_STREAM_DRAW);
        GL15.glBindBuffer(GL31.GL_PIXEL_UNPACK_BUFFER, 0);
    }
}