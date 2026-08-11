package su.divan2000.veila.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.render.Camera;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.*;
import su.divan2000.veila.client.gl.DepthCopy;
import su.divan2000.veila.client.gl.FullscreenQuad;
import su.divan2000.veila.client.gl.GLProgram;
import su.divan2000.veila.client.gl.GLShader;
import su.divan2000.veila.client.gl.ResourceUtil;
import su.divan2000.veila.client.simulation.FogLightVolume;
import su.divan2000.veila.client.simulation.FogSimulationManager;
import su.divan2000.veila.client.simulation.FogSystem;
import su.divan2000.veila.client.simulation.FogWorldVolume;

import java.nio.FloatBuffer;

public class PostProcessingManager {

    private static GLProgram raymarchProgram;
    private static GLProgram compositeProgram;
    private static GLProgram depthDownsampleProgram;

    private static int dd_depthSamplerLocation;
    private static int dd_screenSizeLocation;

    // Фреймбуфер для scaled raymarching
    private static int scaledFBO;
    private static int scaledTexture;
    private static int scaledWidth;
    private static int scaledHeight;
    private static final float scale = 0.333f;

    private static final Matrix4f projection = new Matrix4f();
    private static final Matrix4f inverseProjection = new Matrix4f();
    private static final FloatBuffer projectionBuffer = BufferUtils.createFloatBuffer(16);
    private static final FloatBuffer inverseProjectionBuffer = BufferUtils.createFloatBuffer(16);

    private static final int[] previousViewport = new int[4];
    private static final int[] previousTexture2D = new int[5];
    private static final int[] previousTexture3D = new int[5];

    /*
     * Uniform locations - Raymarch Program
     */
    private static int rm_projectionLocation;
    private static int rm_inverseProjectionLocation;
    private static int rm_depthSamplerLocation;
    private static int rm_fogVolumeLocation;
    private static int rm_prevFogVolumeLocation;
    private static int rm_fogInterpolationLocation;
    private static int rm_skyLightVolumeLocation;
    private static int rm_blockLightVolumeLocation;
    private static int rm_fogOriginLocation;
    private static int rm_ringOffsetLocation;
    private static int rm_cameraPositionLocation;
    private static int rm_screenSizeLocation;
    private static int rm_viewLocation;
    private static int rm_inverseViewLocation;
    private static int rm_fogColorLocation;
    private static int rm_skyBrightnessLocation;

    /*
     * Uniform locations - Composite Program (JBU)
     */
    private static int comp_diffuseSamplerLocation;
    private static int comp_fogSamplerLocation;
    private static int comp_depthSamplerLocation;
    private static int comp_scaledDepthSamplerLocation;
    private static int comp_screenSizeLocation;
    private static int comp_scaledScreenSizeLocation;
    private static int comp_inverseProjectionLocation;

    private static int scaledDepthTexture;

    private static final Matrix4f view = new Matrix4f();
    private static final Matrix4f inverseView = new Matrix4f();
    private static final FloatBuffer viewBuffer = BufferUtils.createFloatBuffer(16);
    private static final FloatBuffer inverseViewBuffer = BufferUtils.createFloatBuffer(16);

    private static float fogR, fogG, fogB;

    public static void setFogColor(float r, float g, float b) {
        fogR = r;
        fogG = g;
        fogB = b;
    }

    public static void init() {
        if (raymarchProgram != null)
            return;

        setFogColor(0.75f, 0.80f, 0.90f);

        // Инициализация raymarch программы
        GLShader rmVertex = new GLShader(
                GL20.GL_VERTEX_SHADER,
                ResourceUtil.load("shaders/fullscreen.vert")
        );
        GLShader rmFragment = new GLShader(
                GL20.GL_FRAGMENT_SHADER,
                ResourceUtil.load("shaders/fog_raymarching.frag")
        );
        raymarchProgram = new GLProgram(rmVertex, rmFragment);

        rm_projectionLocation = raymarchProgram.uniform("Projection");
        rm_inverseProjectionLocation = raymarchProgram.uniform("InverseProjection");
        rm_depthSamplerLocation = raymarchProgram.uniform("DepthSampler");
        rm_fogVolumeLocation = raymarchProgram.uniform("FogVolume");
        rm_prevFogVolumeLocation = raymarchProgram.uniform("PrevFogVolume");
        rm_fogInterpolationLocation = raymarchProgram.uniform("FogInterpolation");
        rm_skyLightVolumeLocation = raymarchProgram.uniform("SkyLightVolume");
        rm_blockLightVolumeLocation = raymarchProgram.uniform("BlockLightVolume");
        rm_fogOriginLocation = raymarchProgram.uniform("FogOrigin");
        rm_ringOffsetLocation = raymarchProgram.uniform("RingBlockOffset");
        rm_cameraPositionLocation = raymarchProgram.uniform("CameraPosition");
        rm_screenSizeLocation = raymarchProgram.uniform("ScreenSize");
        rm_viewLocation = raymarchProgram.uniform("View");
        rm_inverseViewLocation = raymarchProgram.uniform("InverseView");
        rm_fogColorLocation = raymarchProgram.uniform("FogColor");
        rm_skyBrightnessLocation = raymarchProgram.uniform("SkyBrightness");

        rmVertex.delete();
        rmFragment.delete();

        // Инициализация composite программы с JBU
        GLShader compVertex = new GLShader(
                GL20.GL_VERTEX_SHADER,
                ResourceUtil.load("shaders/fullscreen.vert")
        );
        GLShader compFragment = new GLShader(
                GL20.GL_FRAGMENT_SHADER,
                ResourceUtil.load("shaders/fog_composite.frag")
        );
        compositeProgram = new GLProgram(compVertex, compFragment);

        comp_diffuseSamplerLocation = compositeProgram.uniform("DiffuseSampler");
        comp_fogSamplerLocation = compositeProgram.uniform("FogSampler");
        comp_depthSamplerLocation = compositeProgram.uniform("DepthSampler");
        comp_scaledDepthSamplerLocation = compositeProgram.uniform("ScaledDepthSampler");
        comp_screenSizeLocation = compositeProgram.uniform("ScreenSize");
        comp_scaledScreenSizeLocation = compositeProgram.uniform("ScaledScreenSize");
        comp_inverseProjectionLocation = compositeProgram.uniform("InverseProjection");

        compVertex.delete();
        compFragment.delete();

        GLShader ddVertex = new GLShader(
                GL20.GL_VERTEX_SHADER,
                ResourceUtil.load("shaders/fullscreen.vert")
        );
        GLShader ddFragment = new GLShader(
                GL20.GL_FRAGMENT_SHADER,
                ResourceUtil.load("shaders/depth_downsample.frag")
        );
        depthDownsampleProgram = new GLProgram(ddVertex, ddFragment);

        dd_depthSamplerLocation = depthDownsampleProgram.uniform("DepthSampler");
        dd_screenSizeLocation = depthDownsampleProgram.uniform("ScreenSize");

        ddVertex.delete();
        ddFragment.delete();

        FullscreenQuad.init();

        System.out.println("VEILA shaders compiled!");
    }

    private static void initScaledFramebuffer(int width, int height) {
        scaledWidth = (int)(width * scale);
        scaledHeight = (int)(height * scale);

        int previousFramebuffer = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
        int previousActiveTexture = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        int previousTexture0 = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);

        scaledFBO = GL30.glGenFramebuffers();
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, scaledFBO);

        scaledTexture = GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, scaledTexture);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA16F, scaledWidth, scaledHeight, 0, GL11.GL_RGBA, GL11.GL_FLOAT, 0);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);

        GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, scaledTexture, 0);

        // Half-res depth buffer
        scaledDepthTexture = GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, scaledDepthTexture);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_R32F, scaledWidth, scaledHeight, 0, GL11.GL_RED, GL11.GL_FLOAT, 0);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);

        GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT1, GL11.GL_TEXTURE_2D, scaledDepthTexture, 0);

        GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture0);
        GL13.glActiveTexture(previousActiveTexture);
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, previousFramebuffer);
    }

    public static void render(float tickDelta) {
        if (raymarchProgram == null)
            return;

        MinecraftClient client = MinecraftClient.getInstance();

        if (client.world == null)
            return;

        int previousProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int previousActiveTexture = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        int previousDrawFramebuffer = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int previousReadFramebuffer = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int previousDrawBuffer = GL11.glGetInteger(GL11.GL_DRAW_BUFFER);
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, previousViewport);

        for (int unit = 0; unit <= 4; unit++) {
            GL13.glActiveTexture(GL13.GL_TEXTURE0 + unit);
            previousTexture2D[unit] = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            previousTexture3D[unit] = GL11.glGetInteger(GL12.GL_TEXTURE_BINDING_3D);
        }
        GL13.glActiveTexture(previousActiveTexture);

        try {
            Framebuffer framebuffer = client.getFramebuffer();

            int width = framebuffer.textureWidth;
            int height = framebuffer.textureHeight;

            // Инициализация scaled фреймбуфера
            if (scaledFBO == 0 || scaledWidth != (int)(width * scale) || scaledHeight != (int)(height * scale)) {
                if (scaledFBO != 0) {
                    GL30.glDeleteFramebuffers(scaledFBO);
                    GL11.glDeleteTextures(scaledTexture);
                    GL11.glDeleteTextures(scaledDepthTexture);
                }
                initScaledFramebuffer(width, height);
            }

            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, framebuffer.fbo);

            DepthCopy.init(width, height);
            DepthCopy.copy(width, height);
            updateProjectionMatrices();

            renderDepthDownsample(width, height);

            // === Этап 1: Raymarching в scaled разрешении ===
            renderRaymarching(tickDelta, client);

            // === Этап 2: Композитинг с JBU в полном разрешении ===
            renderComposite(framebuffer, width, height);

            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, 0);
        } finally {
            for (int unit = 4; unit >= 0; unit--) {
                GL13.glActiveTexture(GL13.GL_TEXTURE0 + unit);
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture2D[unit]);
                GL11.glBindTexture(GL12.GL_TEXTURE_3D, previousTexture3D[unit]);
            }
            GL13.glActiveTexture(previousActiveTexture);
            GL20.glUseProgram(previousProgram);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, previousDrawFramebuffer);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previousReadFramebuffer);
            GL11.glDrawBuffer(previousDrawBuffer);
            GL11.glViewport(previousViewport[0], previousViewport[1], previousViewport[2], previousViewport[3]);
        }
    }

    private static void renderDepthDownsample(int width, int height) {
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, scaledFBO);

        // Настраиваем draw buffers для MRT
        GL30.glDrawBuffer(GL30.GL_COLOR_ATTACHMENT1);

        GL11.glViewport(0, 0, scaledWidth, scaledHeight);
        GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);

        depthDownsampleProgram.bind();

        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, DepthCopy.getTexture());
        GL20.glUniform1i(dd_depthSamplerLocation, 0);

        GL20.glUniform2f(dd_screenSizeLocation, width, height);

        FullscreenQuad.draw();

        depthDownsampleProgram.unbind();
    }

    private static void renderRaymarching(float tickDelta, MinecraftClient client) {
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, scaledFBO);

        // Настраиваем draw buffer для raymarching
        GL30.glDrawBuffer(GL30.GL_COLOR_ATTACHMENT0);

        GL11.glViewport(0, 0, scaledWidth, scaledHeight);
        GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);

        raymarchProgram.bind();

        // Depth
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, scaledDepthTexture);
        GL20.glUniform1i(rm_depthSamplerLocation, 0);

        // Fog Volume
        GL13.glActiveTexture(GL13.GL_TEXTURE1);
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, FogSimulationManager.getCurrentDensityTexture());
        GL20.glUniform1i(rm_fogVolumeLocation, 1);

        GL13.glActiveTexture(GL13.GL_TEXTURE2);
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, FogSimulationManager.getPreviousDensityTexture());
        GL20.glUniform1i(rm_prevFogVolumeLocation, 2);

        // Light Volume
        GL13.glActiveTexture(GL13.GL_TEXTURE3);
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, FogLightVolume.getSkyLightTexture());
        GL20.glUniform1i(rm_skyLightVolumeLocation, 3);

        GL13.glActiveTexture(GL13.GL_TEXTURE4);
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, FogLightVolume.getBlockLightTexture());
        GL20.glUniform1i(rm_blockLightVolumeLocation, 4);

        GL20.glUniform2i(rm_fogOriginLocation,
                FogSystem.originChunkX() * FogWorldVolume.CHUNK_SIZE,
                FogSystem.originChunkZ() * FogWorldVolume.CHUNK_SIZE);

        GL20.glUniform2i(rm_ringOffsetLocation,
                FogSystem.ringChunkOffsetX() * FogWorldVolume.CHUNK_SIZE,
                FogSystem.ringChunkOffsetZ() * FogWorldVolume.CHUNK_SIZE);

        // Матрицы
        GL20.glUniformMatrix4fv(rm_projectionLocation, false, projectionBuffer);
        GL20.glUniformMatrix4fv(rm_inverseProjectionLocation, false, inverseProjectionBuffer);
        GL20.glUniformMatrix4fv(rm_viewLocation, false, viewBuffer);
        GL20.glUniformMatrix4fv(rm_inverseViewLocation, false, inverseViewBuffer);

        // Камера
        Camera camera = client.gameRenderer.getCamera();
        Vec3d pos = camera.getPos();
        float localCameraX = (float) (pos.x - FogSystem.originChunkX() * FogWorldVolume.CHUNK_SIZE);
        float localCameraY = (float) (pos.y - FogWorldVolume.MIN_Y);
        float localCameraZ = (float) (pos.z - FogSystem.originChunkZ() * FogWorldVolume.CHUNK_SIZE);
        GL20.glUniform3f(rm_cameraPositionLocation, localCameraX, localCameraY, localCameraZ);

        // Размер экрана (scaled)
        GL20.glUniform2f(rm_screenSizeLocation, scaledWidth, scaledHeight);

        // Цвет тумана
        GL20.glUniform3f(rm_fogColorLocation, fogR, fogG, fogB);
        GL20.glUniform1f(rm_fogInterpolationLocation, FogSimulationManager.getFogInterpolationAlpha());

        // Яркость неба
        GL20.glUniform1f(rm_skyBrightnessLocation, client.world.getSkyBrightness(tickDelta));

        FullscreenQuad.draw();

        // Очистка текстур
        GL13.glActiveTexture(GL13.GL_TEXTURE3);
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, 0);
        GL13.glActiveTexture(GL13.GL_TEXTURE2);
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, 0);
        GL13.glActiveTexture(GL13.GL_TEXTURE1);
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, 0);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);

        raymarchProgram.unbind();
    }

    private static void renderComposite(Framebuffer framebuffer, int width, int height) {
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer.fbo);
        GL11.glViewport(0, 0, width, height);

        compositeProgram.bind();

        // Original scene (Diffuse)
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, framebuffer.getColorAttachment());
        GL20.glUniform1i(comp_diffuseSamplerLocation, 0);

        // Scaled fog results
        GL13.glActiveTexture(GL13.GL_TEXTURE1);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, scaledTexture);
        GL20.glUniform1i(comp_fogSamplerLocation, 1);

        // Full-res depth для JBU
        GL13.glActiveTexture(GL13.GL_TEXTURE2);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, DepthCopy.getTexture());
        GL20.glUniform1i(comp_depthSamplerLocation, 2);

        // Half-res depth для JBU
        GL13.glActiveTexture(GL13.GL_TEXTURE3);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, scaledDepthTexture);
        GL20.glUniform1i(comp_scaledDepthSamplerLocation, 3);

        // Матрицы для линеаризации depth
        GL20.glUniformMatrix4fv(comp_inverseProjectionLocation, false, inverseProjectionBuffer);

        // Screen size
        GL20.glUniform2f(comp_screenSizeLocation, width, height);
        GL20.glUniform2f(comp_scaledScreenSizeLocation, scaledWidth, scaledHeight);

        FullscreenQuad.draw();

        // Очистка
        // restore state once in render() finalizer

        compositeProgram.unbind();
    }

    private static void updateProjectionMatrices() {
        projection.set(RenderSystem.getProjectionMatrix());
        inverseProjection.set(projection).invert();

        projectionBuffer.clear();
        projection.get(projectionBuffer);

        inverseProjectionBuffer.clear();
        inverseProjection.get(inverseProjectionBuffer);
    }

    public static void updateViewMatrix(Matrix4f matrix) {
        view.set(matrix);
        inverseView.set(matrix).invert();

        viewBuffer.clear();
        view.get(viewBuffer);

        inverseViewBuffer.clear();
        inverseView.get(inverseViewBuffer);
    }
}