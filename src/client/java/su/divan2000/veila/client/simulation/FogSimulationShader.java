package su.divan2000.veila.client.simulation;

import su.divan2000.veila.client.gl.FullscreenQuad;
import su.divan2000.veila.client.gl.GLProgram;
import su.divan2000.veila.client.gl.GLShader;
import su.divan2000.veila.client.gl.ResourceUtil;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

import java.nio.ByteBuffer;

import static org.lwjgl.opengl.GL11.GL_TEXTURE_BINDING_2D;
import static org.lwjgl.opengl.GL12.GL_TEXTURE_BINDING_3D;

public final class FogSimulationShader {

    private static GLProgram program;
    private static int fbo = -1;

    private static int worldInfoSamplerLocation;
    private static int fogReadSamplerLocation;
    private static int globalEmissionMultiplierLocation;
    private static int globalAbsorptionMultiplierLocation;
    private static int globalDecayLocation;
    private static int diffusionRateLocation;
    private static int upDiffusionLocation;
    private static int downDiffusionLocation;
    private static int horizontalDiffusionLocation;
    private static int voxelSizeLocation;
    private static int currentZLocation;
    private static int emissionMultiplierLocation;
    private static int targetDensityMultiplierLocation;
    private static int biomeParamsSamplerLocation;
    private static int fogDayRandomLocation;
    private static int rainMultiplierLocation;
    private static int heightFadeMaxLocation;
    private static int skyLightSamplerLocation;

    private FogSimulationShader() {
    }

    public static void init() {
        if (program != null) return;

        FullscreenQuad.init();

        GLShader vertex = new GLShader(
                GL20.GL_VERTEX_SHADER,
                ResourceUtil.load("shaders/fullscreen.vert")
        );

        GLShader fragment = new GLShader(
                GL20.GL_FRAGMENT_SHADER,
                ResourceUtil.load("shaders/sim.frag")
        );

        program = new GLProgram(vertex, fragment);

        worldInfoSamplerLocation = program.uniform("WorldInfoSampler");
        fogReadSamplerLocation = program.uniform("FogReadSampler");
        globalEmissionMultiplierLocation = program.uniform("GlobalEmissionMultiplier");
        globalAbsorptionMultiplierLocation = program.uniform("GlobalAbsorptionMultiplier");
        globalDecayLocation = program.uniform("GlobalDecay");
        diffusionRateLocation = program.uniform("DiffusionRate");
        upDiffusionLocation = program.uniform("UpDiffusion");
        downDiffusionLocation = program.uniform("DownDiffusion");
        horizontalDiffusionLocation = program.uniform("HorizontalDiffusion");
        voxelSizeLocation = program.uniform("VoxelSize");
        currentZLocation = program.uniform("CurrentZ");
        biomeParamsSamplerLocation = program.uniform("BiomeParamsSampler");
        emissionMultiplierLocation = program.uniform("EmissionMultiplier");
        targetDensityMultiplierLocation = program.uniform("TargetDensityMultiplier");
        fogDayRandomLocation = program.uniform("FogDayRandom");
        rainMultiplierLocation = program.uniform("RainMultiplier");
        heightFadeMaxLocation = program.uniform("HeightFadeMax");
        skyLightSamplerLocation = program.uniform("SkyLightSampler");

        fbo = GL30.glGenFramebuffers();

        vertex.delete();
        fragment.delete();
    }

    public static void simulate(
            float globalEmissionMultiplier,
            float globalAbsorptionMultiplier,
            float globalDecay,
            float diffusionRate,
            float upDiffusion,
            float downDiffusion,
            float horizontalDiffusion
    ) {
        simulateRange(
                0,
                FogWorldVolume.SIZE_Z,
                globalEmissionMultiplier,
                globalAbsorptionMultiplier,
                globalDecay,
                diffusionRate,
                upDiffusion,
                downDiffusion,
                horizontalDiffusion
        );
        FogDensityTextures.swap();
    }

    public static void simulateRange(
            int startZ,
            int endZ,
            float globalEmissionMultiplier,
            float globalAbsorptionMultiplier,
            float globalDecay,
            float diffusionRate,
            float upDiffusion,
            float downDiffusion,
            float horizontalDiffusion
    ) {
        if (program == null) return;

        int fogRead = FogDensityTextures.getReadTexture();
        int fogWrite = FogDensityTextures.getWriteTexture();
        int worldInfo = FogWorldVolume.getTexture();

        // ========================================
        // ПОЛНОЕ СОХРАНЕНИЕ СОСТОЯНИЯ OPENGL
        // ========================================

        // FBO и viewport
        int previousFBO = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
        int[] previousViewport = new int[4];
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, previousViewport);

        // Program
        int previousProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);

        // VAO
        int previousVAO = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);

        // Активный текстурный юнит
        int previousActiveTexture = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);

        // Привязки текстур для юнитов (2D и 3D)
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        int previousTex0_2D = GL11.glGetInteger(GL_TEXTURE_BINDING_2D);
        int previousTex0_3D = GL11.glGetInteger(GL_TEXTURE_BINDING_3D);

        GL13.glActiveTexture(GL13.GL_TEXTURE1);
        int previousTex1_2D = GL11.glGetInteger(GL_TEXTURE_BINDING_2D);
        int previousTex1_3D = GL11.glGetInteger(GL_TEXTURE_BINDING_3D);

        GL13.glActiveTexture(GL13.GL_TEXTURE2);
        int previousTex2_2D = GL11.glGetInteger(GL_TEXTURE_BINDING_2D);
        int previousTex2_3D = GL11.glGetInteger(GL_TEXTURE_BINDING_3D);

        GL13.glActiveTexture(GL13.GL_TEXTURE3);
        int previousTex3_2D = GL11.glGetInteger(GL_TEXTURE_BINDING_2D);
        int previousTex3_3D = GL11.glGetInteger(GL_TEXTURE_BINDING_3D);

        // Blend state (на всякий случай)
        boolean previousBlend = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean previousDepthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean previousCullFace = GL11.glIsEnabled(GL11.GL_CULL_FACE);

        // Color mask
        ByteBuffer previousColorMask = org.lwjgl.BufferUtils.createByteBuffer(4);
        GL11.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, previousColorMask);

        // Depth mask
        boolean previousDepthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);

        // ========================================
        // НАСТРОЙКА СОСТОЯНИЯ ДЛЯ СИМУЛЯЦИИ
        // ========================================

        // Отключаем всё лишнее
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glColorMask(true, true, true, true);
        GL11.glDepthMask(false);

        // Привязываем framebuffer
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);

        // Настраиваем viewport
        GL11.glViewport(0, 0, FogWorldVolume.SIZE_X, FogWorldVolume.SIZE_Y);

        // Привязываем программу
        program.bind();

        // Привязываем текстуры
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, worldInfo);
        GL20.glUniform1i(worldInfoSamplerLocation, 0);

        GL13.glActiveTexture(GL13.GL_TEXTURE1);
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, fogRead);
        GL20.glUniform1i(fogReadSamplerLocation, 1);

        GL13.glActiveTexture(GL13.GL_TEXTURE2);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, FogBiomeTexture.getTexture());
        GL20.glUniform1i(biomeParamsSamplerLocation, 2);

        GL13.glActiveTexture(GL13.GL_TEXTURE3);
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, FogLightVolume.getSkyLightTexture());
        GL20.glUniform1i(skyLightSamplerLocation, 3);

        // Устанавливаем параметры
        GL20.glUniform1f(globalEmissionMultiplierLocation, globalEmissionMultiplier);
        GL20.glUniform1f(globalAbsorptionMultiplierLocation, globalAbsorptionMultiplier);
        GL20.glUniform1f(globalDecayLocation, globalDecay);
        GL20.glUniform1f(diffusionRateLocation, diffusionRate);
        GL20.glUniform1f(upDiffusionLocation, upDiffusion);
        GL20.glUniform1f(downDiffusionLocation, downDiffusion);
        GL20.glUniform1f(horizontalDiffusionLocation, horizontalDiffusion);
        GL20.glUniform1f(emissionMultiplierLocation, FogEnvironmentContext.getEmissionMultiplier());
        GL20.glUniform1f(targetDensityMultiplierLocation, FogEnvironmentContext.getTargetDensityMultiplier());
        GL20.glUniform1f(fogDayRandomLocation, FogEnvironmentContext.getFogDayRandom());
        GL20.glUniform1f(rainMultiplierLocation, FogEnvironmentContext.getRainMultiplier());
        GL20.glUniform1f(heightFadeMaxLocation, FogEnvironmentContext.getHeightFadeMax());

        GL20.glUniform3f(voxelSizeLocation,
                1.0f / FogWorldVolume.SIZE_X,
                1.0f / FogWorldVolume.SIZE_Y,
                1.0f / FogWorldVolume.SIZE_Z
        );

        // ========================================
        // РЕНДЕРИНГ
        // ========================================

        int clampedStartZ = Math.max(0, Math.min(FogWorldVolume.SIZE_Z, startZ));
        int clampedEndZ = Math.max(clampedStartZ, Math.min(FogWorldVolume.SIZE_Z, endZ));

        for (int z = clampedStartZ; z < clampedEndZ; z++) {
            GL30.glFramebufferTexture3D(
                    GL30.GL_FRAMEBUFFER,
                    GL30.GL_COLOR_ATTACHMENT0,
                    GL12.GL_TEXTURE_3D,
                    fogWrite,
                    0,
                    z
            );

            GL20.glUniform1f(currentZLocation, (float) (z + 0.5f) / FogWorldVolume.SIZE_Z);

            FullscreenQuad.draw();
        }

        // ========================================
        // ПОЛНОЕ ВОССТАНОВЛЕНИЕ СОСТОЯНИЯ
        // ========================================

        // Отвязываем программу
        GL20.glUseProgram(previousProgram);

        // Отвязываем FBO
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, previousFBO);

        // Восстанавливаем viewport
        GL11.glViewport(previousViewport[0], previousViewport[1],
                previousViewport[2], previousViewport[3]);

        // Восстанавливаем VAO
        GL30.glBindVertexArray(previousVAO);

        // Восстанавливаем текстуры
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTex0_2D);
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, previousTex0_3D);

        GL13.glActiveTexture(GL13.GL_TEXTURE1);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTex1_2D);
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, previousTex1_3D);

        GL13.glActiveTexture(GL13.GL_TEXTURE2);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTex2_2D);
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, previousTex2_3D);

        GL13.glActiveTexture(GL13.GL_TEXTURE3);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTex3_2D);
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, previousTex3_3D);

        // Восстанавливаем активный текстурный юнит
        GL13.glActiveTexture(previousActiveTexture);

        // Восстанавливаем blend/depth/cull
        if (previousBlend) GL11.glEnable(GL11.GL_BLEND);
        else GL11.glDisable(GL11.GL_BLEND);

        if (previousDepthTest) GL11.glEnable(GL11.GL_DEPTH_TEST);
        else GL11.glDisable(GL11.GL_DEPTH_TEST);

        if (previousCullFace) GL11.glEnable(GL11.GL_CULL_FACE);
        else GL11.glDisable(GL11.GL_CULL_FACE);

        // Восстанавливаем color mask
        GL11.glColorMask(
                previousColorMask.get(0) != 0,
                previousColorMask.get(1) != 0,
                previousColorMask.get(2) != 0,
                previousColorMask.get(3) != 0
        );

        // Восстанавливаем depth mask
        GL11.glDepthMask(previousDepthMask);

    }
}