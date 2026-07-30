package su.divan2000.veila.client.gl;

import org.lwjgl.opengl.GL20;

public class GLShader {

    private final int id;

    public GLShader(int type, String source) {
        id = GL20.glCreateShader(type);

        GL20.glShaderSource(id, source);
        GL20.glCompileShader(id);

        if (GL20.glGetShaderi(id, GL20.GL_COMPILE_STATUS) == GL20.GL_FALSE) {
            throw new RuntimeException(
                    "Shader compile failed:\n" +
                            GL20.glGetShaderInfoLog(id)
            );
        }
    }

    public int id() {
        return id;
    }

    public void delete() {
        GL20.glDeleteShader(id);
    }
}