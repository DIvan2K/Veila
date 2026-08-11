package su.divan2000.veila.client.gl;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

import java.nio.FloatBuffer;

import static org.lwjgl.opengl.GL11.glGetInteger;
import static org.lwjgl.opengl.GL30.GL_VERTEX_ARRAY_BINDING;

public final class FullscreenQuad {

    private static int vao = 0;
    private static int vbo = 0;

    public static void init() {

        if (vao != 0)
            return;

        float[] vertices = {
                -1f, -1f,
                1f, -1f,
                1f,  1f,

                -1f, -1f,
                1f,  1f,
                -1f,  1f
        };

        FloatBuffer buffer = BufferUtils.createFloatBuffer(vertices.length);
        buffer.put(vertices);
        buffer.flip();

        vao = GL30.glGenVertexArrays();
        vbo = GL15.glGenBuffers();

        int previous = glGetInteger(GL_VERTEX_ARRAY_BINDING);
        int previousArrayBuffer = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);

        GL30.glBindVertexArray(vao);

        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vbo);
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, buffer, GL15.GL_STATIC_DRAW);

        GL20.glEnableVertexAttribArray(0);
        GL20.glVertexAttribPointer(
                0,
                2,
                GL11.GL_FLOAT,
                false,
                2 * Float.BYTES,
                0
        );

        GL30.glBindVertexArray(previous);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, previousArrayBuffer);
    }

    public static void draw() {

        int previous = glGetInteger(GL_VERTEX_ARRAY_BINDING);

        GL30.glBindVertexArray(vao);

        GL11.glDrawArrays(
                GL11.GL_TRIANGLES,
                0,
                6
        );

        GL30.glBindVertexArray(previous);
    }
}