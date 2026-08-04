package su.divan2000.veila.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.render.Camera;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.LightType;
import org.joml.Matrix4f;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.*;
import su.divan2000.veila.client.gl.DepthCopy;
import su.divan2000.veila.client.gl.FullscreenQuad;
import su.divan2000.veila.client.gl.GLProgram;
import su.divan2000.veila.client.gl.GLShader;
import su.divan2000.veila.client.gl.ResourceUtil;
import su.divan2000.veila.client.render.fog.FogLightVolume;
import su.divan2000.veila.client.render.fog.FogSimulationManager;
import su.divan2000.veila.client.render.fog.FogSystem;
import su.divan2000.veila.client.render.fog.FogWorldVolume;

import java.nio.FloatBuffer;

public class PostProcessingManager {

    private static GLProgram program;

    /*
     * Матрицы
     */

    private static final Matrix4f projection = new Matrix4f();
    private static final Matrix4f inverseProjection = new Matrix4f();

    private static final FloatBuffer projectionBuffer =
            BufferUtils.createFloatBuffer(16);

    private static final FloatBuffer inverseProjectionBuffer =
            BufferUtils.createFloatBuffer(16);

    /*
     * Uniform locations
     */

    private static int projectionLocation;
    private static int inverseProjectionLocation;

    private static int diffuseSamplerLocation;
    private static int depthSamplerLocation;

    private static int cameraPositionLocation;
    private static int screenSizeLocation;

    private static final Matrix4f view = new Matrix4f();
    private static final Matrix4f inverseView = new Matrix4f();

    private static final FloatBuffer viewBuffer =
            BufferUtils.createFloatBuffer(16);

    private static final FloatBuffer inverseViewBuffer =
            BufferUtils.createFloatBuffer(16);

    private static int viewLocation;
    private static int inverseViewLocation;

    private static int fogVolumeLocation;
    private static int lightVolumeLocation;

    private static int fogOriginLocation;
    private static int ringOffsetLocation;

    private static float fogR, fogG, fogB;
    private static int fogColorLocation;
    private static int skyBrightnessLocation;

    public static void setFogColor(float r, float g, float b) {
        fogR = r;
        fogG = g;
        fogB = b;
    }

    public static void init() {

        if (program != null)
            return;

        setFogColor(0.75f, 0.80f, 0.90f);

        GLShader vertex = new GLShader(
                GL20.GL_VERTEX_SHADER,
                ResourceUtil.load("shaders/fullscreen.vert")
        );

        GLShader fragment = new GLShader(
                GL20.GL_FRAGMENT_SHADER,
                ResourceUtil.load("shaders/fog_raymarching.frag")
        );

        program = new GLProgram(vertex, fragment);

        projectionLocation = program.uniform("Projection");
        inverseProjectionLocation = program.uniform("InverseProjection");

        diffuseSamplerLocation = program.uniform("DiffuseSampler");
        depthSamplerLocation = program.uniform("DepthSampler");

        fogVolumeLocation = program.uniform("FogVolume");
        lightVolumeLocation = program.uniform("LightVolume");

        fogOriginLocation = program.uniform("FogOrigin");
        ringOffsetLocation = program.uniform("RingBlockOffset");

        cameraPositionLocation = program.uniform("CameraPosition");
        screenSizeLocation = program.uniform("ScreenSize");

        viewLocation = program.uniform("View");
        inverseViewLocation = program.uniform("InverseView");

        fogColorLocation = program.uniform("FogColor");
        skyBrightnessLocation = program.uniform("SkyBrightness");

        FullscreenQuad.init();

        vertex.delete();
        fragment.delete();

        System.out.println("VEILA shader compiled!");
    }

    public static void render(float tickDelta) {

        if (program == null)
            return;

        MinecraftClient client = MinecraftClient.getInstance();

        if (client.world == null)
            return;

        Framebuffer framebuffer = client.getFramebuffer();

        int width = framebuffer.textureWidth;
        int height = framebuffer.textureHeight;

        GL30.glBindFramebuffer(
                GL30.GL_READ_FRAMEBUFFER,
                framebuffer.fbo
        );

        DepthCopy.init(width, height);
        DepthCopy.copy(width, height);

        program.bind();

        /*
         * Diffuse
         */

        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        GL11.glBindTexture(
                GL11.GL_TEXTURE_2D,
                framebuffer.getColorAttachment()
        );
        GL20.glUniform1i(diffuseSamplerLocation, 0);

        /*
         * Depth
         */

        GL13.glActiveTexture(GL13.GL_TEXTURE1);
        GL11.glBindTexture(
                GL11.GL_TEXTURE_2D,
                DepthCopy.getTexture()
        );
        GL20.glUniform1i(depthSamplerLocation, 1);

        GL13.glActiveTexture(GL13.GL_TEXTURE2);

        GL11.glBindTexture(
                GL12.GL_TEXTURE_3D,
                FogSimulationManager.getCurrentDensityTexture()
        );

        GL20.glUniform1i(
                fogVolumeLocation,
                2
        );

        GL13.glActiveTexture(GL13.GL_TEXTURE3);
        GL11.glBindTexture(
                GL12.GL_TEXTURE_3D,
                FogLightVolume.getTexture()
        );
        GL20.glUniform1i(lightVolumeLocation, 3);

        GL20.glUniform2i(
                fogOriginLocation,
                FogSystem.originChunkX() * FogWorldVolume.CHUNK_SIZE,
                FogSystem.originChunkZ() * FogWorldVolume.CHUNK_SIZE
        );

        GL20.glUniform2i(
                ringOffsetLocation,
                FogSystem.ringChunkOffsetX() * FogWorldVolume.CHUNK_SIZE,
                FogSystem.ringChunkOffsetZ() * FogWorldVolume.CHUNK_SIZE
        );

        /*
         * Матрицы
         */

        updateProjectionMatrices();

        GL20.glUniformMatrix4fv(
                projectionLocation,
                false,
                projectionBuffer
        );

        GL20.glUniformMatrix4fv(
                inverseProjectionLocation,
                false,
                inverseProjectionBuffer
        );

        GL20.glUniformMatrix4fv(
                viewLocation,
                false,
                viewBuffer
        );

        GL20.glUniformMatrix4fv(
                inverseViewLocation,
                false,
                inverseViewBuffer
        );

        /*
         * Камера
         */

        Camera camera = client.gameRenderer.getCamera();
        Vec3d pos = camera.getPos();

        GL20.glUniform3f(
                cameraPositionLocation,
                (float) pos.x,
                (float) pos.y,
                (float) pos.z
        );

        /*
         * Размер экрана
         */

        GL20.glUniform2f(
                screenSizeLocation,
                width,
                height
        );

        /*
         * Цвет тумана
         */

        GL20.glUniform3f(
                fogColorLocation,
                fogR,
                fogG,
                fogB
        );

        /*
         * Яркость тумана
         */

        GL20.glUniform1f(
                skyBrightnessLocation,
                client.world.getSkyBrightness(tickDelta)*0.75f+0.25f
        );

        FullscreenQuad.draw();

        GL13.glActiveTexture(GL13.GL_TEXTURE3);
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, 0);

        GL13.glActiveTexture(GL13.GL_TEXTURE2);
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, 0);

        GL13.glActiveTexture(GL13.GL_TEXTURE1);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);

        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);

        program.unbind();

        GL30.glBindFramebuffer(
                GL30.GL_READ_FRAMEBUFFER,
                0
        );

        GL13.glActiveTexture(GL13.GL_TEXTURE0);
    }

    private static void updateProjectionMatrices() {

        projection.set(RenderSystem.getProjectionMatrix());

        inverseProjection
                .set(projection)
                .invert();

        projectionBuffer.clear();
        projection.get(projectionBuffer);

        inverseProjectionBuffer.clear();
        inverseProjection.get(inverseProjectionBuffer);
    }

    public static void updateViewMatrix(Matrix4f matrix) {

        view.set(matrix);

        inverseView
                .set(matrix)
                .invert();

        viewBuffer.clear();
        view.get(viewBuffer);

        inverseViewBuffer.clear();
        inverseView.get(inverseViewBuffer);
    }

}