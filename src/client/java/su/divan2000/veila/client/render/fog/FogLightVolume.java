package su.divan2000.veila.client.render.fog;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL31;

import java.nio.ByteBuffer;

import static su.divan2000.veila.client.render.fog.FogLightStreamer.SECTION_SIZE;

public final class FogLightVolume {

    public static final int SIZE_X = FogWorldVolume.SIZE_X;
    public static final int SIZE_Z = FogWorldVolume.SIZE_Z;
    public static final int SIZE_Y = FogWorldVolume.SIZE_Y;
    public static final int CHUNK_SIZE = FogWorldVolume.CHUNK_SIZE;
    public static final int CHUNKS_X = FogWorldVolume.CHUNKS_X;
    public static final int CHUNKS_Z = FogWorldVolume.CHUNKS_Z;

    private static int texture = -1;

    // Упаковка: bits 0-3 = BlockLight, bits 4-7 = SkyLight
    public static final byte DEFAULT_LIGHT = packLight(0, 15); // Темно, полное небо

    private static final byte[] ZEROS_ARRAY;
    static {
        ZEROS_ARRAY = new byte[CHUNK_SIZE * SIZE_Y * CHUNK_SIZE];
        java.util.Arrays.fill(ZEROS_ARRAY, DEFAULT_LIGHT);
    }

    private static final ByteBuffer CHUNK_BUFFER =
            BufferUtils.createByteBuffer(CHUNK_SIZE * SIZE_Y * CHUNK_SIZE);

    private static final ByteBuffer SINGLE_VOXEL_BUFFER =
            BufferUtils.createByteBuffer(1);

    // PBO для быстрой очистки (как в FogWorldVolume)
    private static int clearPBO = -1;
    private static final int MAX_CLEAR_SIZE = SIZE_X * SIZE_Y * SIZE_Z;

    private FogLightVolume() {
    }

    public static byte packLight(int blockLight, int skyLight) {
        return (byte) (((skyLight & 0xF) << 4) | (blockLight & 0xF));
    }

    public static int unpackBlockLight(byte packed) {
        return packed & 0xF;
    }

    public static int unpackSkyLight(byte packed) {
        return (packed >> 4) & 0xF;
    }

    private static void initClearPBO() {
        if (clearPBO != -1) return;

        clearPBO = GL15.glGenBuffers();
        GL15.glBindBuffer(GL31.GL_PIXEL_UNPACK_BUFFER, clearPBO);

        GL15.glBufferData(GL31.GL_PIXEL_UNPACK_BUFFER, MAX_CLEAR_SIZE, GL15.GL_STATIC_DRAW);

        ByteBuffer mapped = GL15.glMapBuffer(GL31.GL_PIXEL_UNPACK_BUFFER, GL15.GL_WRITE_ONLY);
        if (mapped != null) {
            for (int i = 0; i < MAX_CLEAR_SIZE; i++) {
                mapped.put(DEFAULT_LIGHT);
            }
            GL15.glUnmapBuffer(GL31.GL_PIXEL_UNPACK_BUFFER);
        }

        GL15.glBindBuffer(GL31.GL_PIXEL_UNPACK_BUFFER, 0);
    }

    public static void init() {
        if (texture != -1) return;

        initClearPBO();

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

    public static ByteBuffer chunkBuffer() {
        CHUNK_BUFFER.clear();
        return CHUNK_BUFFER;
    }

    public static int getTexture() {
        return texture;
    }

    public static void clearRegions(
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
            int w = widthChunks[i] * CHUNK_SIZE;
            int h = SIZE_Y;
            int d = depthChunks[i] * CHUNK_SIZE;

            GL30.glTexSubImage3D(
                    GL12.GL_TEXTURE_3D,
                    0,
                    physX[i] * CHUNK_SIZE,
                    0,
                    physZ[i] * CHUNK_SIZE,
                    w, h, d,
                    GL30.GL_RED_INTEGER,
                    GL11.GL_UNSIGNED_BYTE,
                    0L
            );
        }

        GL15.glBindBuffer(GL31.GL_PIXEL_UNPACK_BUFFER, 0);
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, 0);
    }

    // Статический буфер для одной секции (4096 байт)
    private static final ByteBuffer SECTION_BUFFER =
            BufferUtils.createByteBuffer(SECTION_SIZE * SECTION_SIZE * SECTION_SIZE);

    /**
     * Загружает одну секцию (16×16×16) в указанную позицию текстуры.
     * textureSectionX/Z - в чанках (0-15), textureSectionY - индекс секции по Y (0-23).
     */
    public static void uploadSection(
            int textureSectionX,
            int textureSectionY,
            int textureSectionZ,
            byte[] data
    ) {
        SECTION_BUFFER.clear();
        SECTION_BUFFER.put(data);
        SECTION_BUFFER.flip();

        GL11.glBindTexture(GL12.GL_TEXTURE_3D, texture);

        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
        GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);

        GL30.glTexSubImage3D(
                GL12.GL_TEXTURE_3D,
                0,
                textureSectionX * CHUNK_SIZE,
                textureSectionY * SECTION_SIZE,
                textureSectionZ * CHUNK_SIZE,
                SECTION_SIZE,
                SECTION_SIZE,
                SECTION_SIZE,
                GL30.GL_RED_INTEGER,
                GL11.GL_UNSIGNED_BYTE,
                SECTION_BUFFER
        );

        GL11.glBindTexture(GL12.GL_TEXTURE_3D, 0);
    }
}