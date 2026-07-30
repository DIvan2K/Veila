package su.divan2000.veila.client.gl;

import org.lwjgl.opengl.GL20;

public class GLProgram {

    private final int id;

    public GLProgram(GLShader vertex, GLShader fragment) {

        id = GL20.glCreateProgram();

        GL20.glBindAttribLocation(id, 0, "aPos");

        GL20.glAttachShader(id, vertex.id());
        GL20.glAttachShader(id, fragment.id());

        GL20.glLinkProgram(id);

        if (GL20.glGetProgrami(id, GL20.GL_LINK_STATUS) == GL20.GL_FALSE) {
            throw new RuntimeException(
                    "Program link failed:\n" +
                            GL20.glGetProgramInfoLog(id)
            );
        }
    }

    public void bind() {
        GL20.glUseProgram(id);
    }

    public void unbind() {
        GL20.glUseProgram(0);
    }

    public int id() {
        return id;
    }

    public void delete() {
        GL20.glDeleteProgram(id);
    }

    public int uniform(String name) {
        return GL20.glGetUniformLocation(id, name);
    }

    public void uniform1i(String name, int value) {
        GL20.glUniform1i(uniform(name), value);
    }

    public void uniform1f(String name, float value) {
        GL20.glUniform1f(uniform(name), value);
    }
}