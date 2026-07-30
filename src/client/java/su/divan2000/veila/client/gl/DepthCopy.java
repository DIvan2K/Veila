package su.divan2000.veila.client.gl;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import java.nio.ByteBuffer;

public class DepthCopy {

    private static int texture = -1;

    private static int width = -1;
    private static int height = -1;


    public static void init(int newWidth, int newHeight) {

        if (texture != -1 &&
                width == newWidth &&
                height == newHeight) {
            return;
        }


        if (texture != -1) {
            GL11.glDeleteTextures(texture);
        }


        texture = GL11.glGenTextures();

        GL11.glBindTexture(
                GL11.GL_TEXTURE_2D,
                texture
        );


        GL11.glTexImage2D(
                GL11.GL_TEXTURE_2D,
                0,
                GL30.GL_DEPTH_COMPONENT32F,
                newWidth,
                newHeight,
                0,
                GL11.GL_DEPTH_COMPONENT,
                GL11.GL_FLOAT,
                (ByteBuffer)null
        );


        GL11.glTexParameteri(
                GL11.GL_TEXTURE_2D,
                GL11.GL_TEXTURE_MIN_FILTER,
                GL11.GL_NEAREST
        );

        GL11.glTexParameteri(
                GL11.GL_TEXTURE_2D,
                GL11.GL_TEXTURE_MAG_FILTER,
                GL11.GL_NEAREST
        );


        GL11.glBindTexture(
                GL11.GL_TEXTURE_2D,
                0
        );


        width = newWidth;
        height = newHeight;


        System.out.println(
                "Depth texture resized: "
                        + width + "x" + height
        );
    }


    public static void copy(int width, int height) {

        GL11.glBindTexture(
                GL11.GL_TEXTURE_2D,
                texture
        );


        GL11.glCopyTexSubImage2D(
                GL11.GL_TEXTURE_2D,
                0,
                0,
                0,
                0,
                0,
                width,
                height
        );


        GL11.glBindTexture(
                GL11.GL_TEXTURE_2D,
                0
        );
    }


    public static int getTexture() {
        return texture;
    }
}