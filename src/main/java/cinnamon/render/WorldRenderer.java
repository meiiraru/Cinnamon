package cinnamon.render;

import cinnamon.Client;
import cinnamon.math.Maths;
import cinnamon.math.MatrixStack;
import cinnamon.model.StaticGeometry;
import cinnamon.registry.CoreShadersRegistry;
import cinnamon.render.batch.VertexConsumer;
import cinnamon.render.framebuffer.Framebuffer;
import cinnamon.render.framebuffer.PBRDeferredFramebuffer;
import cinnamon.render.shader.PostProcess;
import cinnamon.render.shader.Shader;
import cinnamon.render.texture.Texture;
import cinnamon.settings.Settings;
import cinnamon.utils.Mask;
import cinnamon.vr.XrManager;
import cinnamon.vr.XrRenderer;
import cinnamon.world.Decal;
import cinnamon.world.Rope;
import cinnamon.world.entity.Entity;
import cinnamon.world.entity.living.LivingEntity;
import cinnamon.world.items.ItemRenderContext;
import cinnamon.world.light.Light;
import cinnamon.world.sky.Sky;
import cinnamon.world.world.WorldClient;
import org.joml.Math;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.List;

import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL14.glBlendFuncSeparate;

public class WorldRenderer {

    //properties
    public static final Camera camera = new Camera();
    private static Framebuffer targetBuffer;
    public static final PBRDeferredFramebuffer PBRFrameBuffer = new PBRDeferredFramebuffer();
    public static final Framebuffer outputBuffer = new Framebuffer(Framebuffer.HDR_COLOR_BUFFER | Framebuffer.DEPTH_BUFFER | Framebuffer.STENCIL_BUFFER);
    public static final Framebuffer lastFrameFramebuffer = new Framebuffer(Framebuffer.HDR_COLOR_BUFFER | Framebuffer.DEPTH_BUFFER);

    //rendering info
    private static boolean
            worldRendering    = false,
            outlineRendering  = false,
            heldItemRendering = false;
    private static int
            renderedEntities,
            renderedTerrain,
            renderedParticles,
            renderedLights,
            renderedShadows,
            renderedDecals,
            renderedRopes;

    //render mask
    public static final Mask passMask = new Mask(-1);
    public static Mask activeMask = passMask;

    //view bobbing
    private static float bobPhase, bobX, bobY, bobPitch;

    //render properties
    public static int
            renderDistance       = 192,
            entityRenderDistance = 144,
            shadowRenderDistance = 192,
            lightRenderDistance  = 96;

    public static boolean
            renderSSAO     = true,
            renderSSR      = true,
            renderLights   = true,
            renderShadows  = true,
            renderVolLight = true,
            renderSky      = true,
            renderBloom    = true,
            renderClouds   = true,
            renderFXAA     = true,
            renderDebug    = true,
            renderOutlines = true,
            renderDecals   = true,
            renderRopes    = true,
            renderRefract  = true;

    public static void renderWorld(WorldClient world, MatrixStack matrices, float delta) {
        //prepare for world rendering
        worldRendering = true;
        setupFramebuffer();
        Client client = Client.getInstance();
        float dt = client.timer.deltaTime();
        boolean xr = XrManager.isInXR();
        renderSSR &= !xr; //SSR is not supported in XR mode

        Runnable[] renderFunc = {
                () -> {
                    if (xr && client.screen == null)
                        renderXrHands(camera, matrices, delta);
                },
                () -> world.renderTerrain(camera, matrices, delta),
                () -> world.renderEntities(camera, matrices, delta),
                () -> world.renderParticles(camera, matrices, delta),
                () -> {
                    if (camera.getEntity() instanceof LivingEntity le)
                        world.renderItemExtra(le, matrices, delta);
                }
        };

        //3d anaglyph rendering
        if (client.anaglyph3D) {
            renderAsAnaglyph(world, matrices, delta, dt, renderFunc);
            worldRendering = false;
            return;
        }

        //prepare world renderer
        initExtraRenderers(camera, world.getTime() + delta);
        initGBuffer(camera);

        //render world
        renderFunc[0].run(); //xr hands
        renderedTerrain   = world.renderTerrain(camera, matrices, delta);   finishMaterials(camera);
        renderedDecals    = renderDecals(world, camera);                    finishMaterials(camera);
        renderedRopes     = renderRopes(world, camera, matrices, delta);    finishMaterials(camera);
        renderedEntities  = world.renderEntities(camera, matrices, delta);  finishMaterials(camera);
        renderedParticles = world.renderParticles(camera, matrices, delta); finishMaterials(camera);
        renderFunc[4].run(); finishMaterials(camera); //item extra

        //extra world rendering
        world.renderExtras(camera, matrices, delta);
        finishMaterials(camera);

        //render ssao
        renderSSAO(camera);

        //render ssr
        renderSSR(camera);

        //render the world lights
        renderLights(world.getLights(camera), camera, renderFunc);

        //bake world
        bakeDeferred(camera, world.getSky());

        //render the sky
        if (renderSky)
            world.getSky().render(camera, matrices);

        //render clouds
        renderClouds(world, camera, delta);

        //apply bloom
        applyBloom();

        //render refraction
        renderRefractions(world, world.getSky(), camera, matrices, delta);

        //render light postprocessing
        renderLightsPost(camera, dt);

        //render debug stuff
        if (renderDebug)
            world.renderDebug(camera, matrices, delta);

        //store current frame for later
        copyLastFrame(true, true);

        //render outlines
        renderOutlines(world, camera, matrices, delta);

        //fxaa
        applyFXAA();

        //color correction
        applyColorCorrection();

        //bake output buffer to the target buffer
        bake();

        worldRendering = false;
    }

    private static void renderAsAnaglyph(WorldClient world, MatrixStack matrices, float delta, float dt, Runnable[] renderFunc) {
        //render the sky before all
        if (renderSky)
            world.getSky().render(camera, matrices);

        camera.anaglyph3D(matrices, -1f / 64f, -1f, () -> {
            //render world
            initExtraRenderers(camera, world.getTime() + delta);
            initGBuffer(camera);

            renderFunc[0].run(); //xr hands
            renderedTerrain   = world.renderTerrain(camera, matrices, delta);   finishMaterials(camera);
            renderedDecals    = renderDecals(world, camera);                    finishMaterials(camera);
            renderedRopes     = renderRopes(world, camera, matrices, delta);    finishMaterials(camera);
            renderedEntities  = world.renderEntities(camera, matrices, delta);  finishMaterials(camera);
            renderedParticles = world.renderParticles(camera, matrices, delta); finishMaterials(camera);
            renderFunc[4].run(); finishMaterials(camera); //item extra

            //extra world rendering
            world.renderExtras(camera, matrices, delta);
            finishMaterials(camera);

            //effects
            renderSSAO(camera);
            renderSSR(camera);

            //lights
            renderLights(world.getLights(camera), camera, renderFunc);
        }, () -> {
            //bake world
            bakeDeferred(camera, world.getSky());

            //post bake renderer
            renderClouds(world, camera, delta);
            applyBloom();
            renderRefractions(world, world.getSky(), camera, matrices, delta);
            renderLightsPost(camera, dt);
            if (renderDebug) world.renderDebug(camera, matrices, delta);
        });

        //finish render
        copyLastFrame(true, true);

        //render outlines
        renderOutlines(world, camera, matrices, delta);

        applyFXAA();
        applyColorCorrection();

        bake();
    }


    // -- framebuffer -- //


    public static void setupFramebuffer() {
        setupFramebuffer(Framebuffer.activeFramebuffer);
    }

    public static void setupFramebuffer(Framebuffer buffer) {
        targetBuffer = buffer;
        outputBuffer.resizeTo(targetBuffer, Settings.renderScale.getTempOrValue());
        outputBuffer.useClear();
        outputBuffer.adjustViewPort();
    }

    public static void copyLastFrame(boolean color, boolean depth) {
        lastFrameFramebuffer.resizeTo(outputBuffer);
        lastFrameFramebuffer.use();
        outputBuffer.blit(lastFrameFramebuffer, color, depth, false);
        outputBuffer.use();
    }

    public static void bake() {
        glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
        outputBuffer.blit(targetBuffer);
        targetBuffer.use();
        targetBuffer.adjustViewPort();
        glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
        resetFlags();
    }

    public static void bakeQuad() {
        //framebuffer
        targetBuffer.use();
        targetBuffer.adjustViewPort();

        //shader
        Shader s = PostProcess.BLIT.getShader().use();
        s.setTexture("colorTex", outputBuffer.getColorBuffer(), 0);

        //render
        glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
        renderQuad();

        //clean
        glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
        Texture.unbindTex(0);
        resetFlags();
    }

    public static void renderQuad() {
        glDisable(GL_DEPTH_TEST);
        StaticGeometry.QUAD.render();
        glEnable(GL_DEPTH_TEST);
    }

    public static void finishMaterials(Camera camera) {
        MaterialApplier.cleanup();
        VertexConsumer.finishAllBatches(camera);
    }


    // -- main rendering -- //


    public static void initGBuffer(Camera camera) {
        //setup pbr framebuffer
        PBRFrameBuffer.resizeTo(targetBuffer);
        PBRFrameBuffer.useClear();
        PBRFrameBuffer.adjustViewPort();
        targetBuffer.blit(PBRFrameBuffer, false, true, true);

        //setup gbuffer shader
        Shader s = CoreShadersRegistry.GBUFFER_WORLD_PBR.getShader().use();
        s.setup(camera);
        s.setVec3("camPos", camera.getPosition());
        s.setInt("frameIndex", (int) Client.getInstance().frames);
    }

    public static void bakeDeferred(Camera camera, Sky sky) {
        //world uniforms
        outputBuffer.use();
        outputBuffer.adjustViewPort();
        Shader s = CoreShadersRegistry.DEFERRED_WORLD_PBR.getShader().use();

        //camera
        s.setupInverse(camera);

        //apply gbuffer textures and the lightmap
        int i = 0;
        s.setTexture("gAlbedo",   PBRFrameBuffer.getAlbedo(),      i++);
        s.setTexture("gNormal",   PBRFrameBuffer.getNormal(),      i++);
        s.setTexture("gORM",      PBRFrameBuffer.getORM(),         i++);
        s.setTexture("gEmissive", PBRFrameBuffer.getEmissive(),    i++);
        s.setTexture("gDepth",    PBRFrameBuffer.getDepthBuffer(), i++);
        s.setTexture("lightTex",  LightRenderer.getTexture(),      i++);
        s.setTexture("ssaoTex",   SSAORenderer.getTexture(),       i++);
        s.setTexture("ssrTex",    SSRRenderer.getTexture(),        i++);

        s.setFloat("lightFactor", renderLights && renderedLights > 0 ? 1f : 0f);
        s.setFloat("ssaoFactor", renderSSAO && Settings.ssaoLevel.getTempOrValue() >= 0 ? 1f : 0f);
        s.setFloat("ssrFactor", renderSSR && Settings.ssrLevel.getTempOrValue() >= 0 ? 1f : 0f);

        //apply sky
        sky.applyUniforms(s, camera);
        sky.bind(s, i);

        //render to the output framebuffer the final scene
        //and blit the remaining depth and stencil to the main
        renderQuad();
        PBRFrameBuffer.blit(outputBuffer, false, true, true);

        //cleanup textures
        Texture.unbindAll(i);
        sky.unbind(i);
    }


    // -- effects -- //


    public static void initExtraRenderers(Camera camera, float time) {
        //init wave shader
        Shader waveSh = CoreShadersRegistry.GBUFFER_WORLD_PBR_WAVE.getShader().use();
        waveSh.setup(camera);
        waveSh.setVec3("camPos", camera.getPosition());
        waveSh.setFloat("time", time * 0.1f);

        //init water
        WaterRenderer.initWaterRenderer(camera, time);

        //init fire
        FireRenderer.initFireRenderer(camera, time);
    }

    public static void renderSSAO(Camera camera) {
        int ssaoLevel = Settings.ssaoLevel.getTempOrValue();
        if (renderSSAO && ssaoLevel >= 0) {
            SSAORenderer.renderSSAO(PBRFrameBuffer, camera, ssaoLevel, 0.5f);
            if (ssaoLevel > 0)
                SSAORenderer.blurSSAO();
        }
    }

    public static void renderSSR(Camera camera) {
        int ssrLevel = Settings.ssrLevel.getTempOrValue();
        if (renderSSR && ssrLevel >= 0)
            SSRRenderer.render(PBRFrameBuffer, lastFrameFramebuffer, camera, ssrLevel);
    }

    public static void applyBloom() {
        float bloom = Settings.bloomStrength.getTempOrValue();
        if (renderBloom && bloom > 0f)
            BloomRenderer.applyBloom(outputBuffer, PBRFrameBuffer.getEmissive(), 1.5f, bloom);
    }

    public static void renderLights(List<Light> lights, Camera camera, Runnable[] renderFunc) {
        renderedLights = renderedShadows = 0;
        if (renderLights) {
            LightRenderer.renderLights(PBRFrameBuffer, lights, camera, renderShadows, renderVolLight, () -> {
                for (Runnable r : renderFunc)
                    r.run();
            });
            renderedLights = LightRenderer.getRenderedLightsCount();
            renderedShadows = LightRenderer.getRenderedShadowsCount();
        }
    }

    public static void renderLightsPost(Camera camera, float deltaTime) {
        if (renderLights)
            LightRenderer.renderLightsPost(outputBuffer, camera, deltaTime);
    }

    public static void renderClouds(WorldClient world, Camera camera, float delta) {
        if (renderClouds)
            CloudRenderer.renderClouds(outputBuffer, camera, world.getTime() + delta, world.getSky());
    }

    public static void renderOutlines(WorldClient world, Camera camera, MatrixStack matrices, float delta) {
        if (!renderOutlines)
            return;

        List<Entity> entitiesToOutline = world.getOutlines(camera);
        if (entitiesToOutline.isEmpty())
            return;

        //init outline renderer
        outlineRendering = true;
        OutlineRenderer.prepareRenderer(outputBuffer, camera);

        Shader main = CoreShadersRegistry.MAIN_PASS.getShader();
        Shader model = CoreShadersRegistry.MODEL_PASS.getShader();

        //render entities
        for (Entity entity : entitiesToOutline) {
            int color = entity.getOutlineColor();
            model.use().applyColorRGBA(color);
            entity.render(camera, matrices, delta);
            MaterialApplier.cleanup();

            //finish vertex consumers here because color
            main.use().applyColorRGBA(color);
            VertexConsumer.finishAllBatches(main, camera);
        }

        //bake outlines to the target buffer
        OutlineRenderer.bakeOutlines(null);
        outlineRendering = false;
    }

    public static int renderDecals(WorldClient world, Camera camera) {
        if (!renderDecals)
            return 0;

        List<Decal> decals = world.getDecals(camera);
        if (decals.isEmpty())
            return 0;

        //render decals
        DecalRenderer.renderDecals(PBRFrameBuffer, camera, decals);

        return decals.size();
    }

    public static int renderRopes(WorldClient world, Camera camera, MatrixStack matrices, float delta) {
        if (!renderRopes)
            return 0;

        int count = 0;

        //render ropes
        List<Rope> ropes = world.getRopes(camera);
        for (Rope rope : ropes) {
            rope.render(camera, matrices, delta);
            count++;
        }

        return count;
    }

    public static void applyFXAA() {
        if (renderFXAA && Settings.fxaa.getTempOrValue())
            PostProcess.apply(PostProcess.FXAA);
    }

    public static void renderRefractions(WorldClient world, Sky sky, Camera camera, MatrixStack matrices, float delta) {
        float refractStrength = Settings.refractStrength.getTempOrValue();
        if (renderRefract && refractStrength > 0f)
            RefractionRenderer.renderRefractions(world, refractStrength, PBRFrameBuffer, outputBuffer, renderLights, sky, camera, matrices, delta);
    }

    public static void applyColorCorrection() {
        PostProcess.apply(PostProcess.COLOR_CORRECTION.getShader(), (fb, s) -> {
            s.setFloat("brightness", Settings.brightness.getTempOrValue());
            s.setFloat("contrast",   Settings.contrast.getTempOrValue());
            s.setFloat("gamma",      Settings.gamma.getTempOrValue());
            s.setFloat("saturation", Settings.saturation.getTempOrValue());
            return PostProcess.COLOR_CORRECTION.uniformFunction().apply(fb, s);
        }, false);
    }


    // -- other -- //


    public static void renderXrHands(Camera camera, MatrixStack matrices, float delta) {
        matrices.pushMatrix();
        matrices.translate(camera.getEntity().getEyePos(delta));
        matrices.rotate(camera.getEntity().getRot(delta));
        XrRenderer.renderHands(matrices);
        matrices.popMatrix();
    }

    public static void renderHoldingItems(Camera camera, MatrixStack matrices, float delta) {
        if (!(camera.getEntity() instanceof LivingEntity le) || (le.getHoldingItem() == null && le.getOffhandItem() == null))
            return;

        //set rendering flag
        heldItemRendering = true;
        renderSSR = false;

        WorldClient world = (WorldClient) le.getWorld();
        Runnable renderFunc = () -> le.renderHandItems(XrManager.isInXR() ? ItemRenderContext.XR : ItemRenderContext.FIRST_PERSON, matrices, delta);

        //setup gbuffer
        setupFramebuffer();
        initGBuffer(camera);

        //render item
        renderFunc.run();
        finishMaterials(camera);

        //apply ssao
        renderSSAO(camera);

        //apply lights
        int renderedLightsBak = renderedLights;
        int renderedShadowsBak = renderedShadows;
        renderedLights = renderedShadows = 0;
        LightRenderer.renderLights(PBRFrameBuffer, world.getLights(camera), camera, renderShadows, false, renderFunc);
        renderedLights = renderedLightsBak;
        renderedShadows = renderedShadowsBak;

        //bake item into deferred
        bakeDeferred(camera, world.getSky());

        //apply bloom
        applyBloom();

        //render as a quad
        bakeQuad();

        //reset flag
        heldItemRendering = false;
    }

    public static void viewBobbing(Camera camera, float deltaTime) {
        float strength = Settings.viewBobbingStrength.getTempOrValue();
        if (strength <= 0f)
            return;

        float speed = 0f;
        if (camera.getEntity() instanceof LivingEntity le && !le.isDead() && le.isOnGround() && !le.isRiding()) {
            Vector3f impulse = le.getImpulse();
            speed = Math.sqrt(impulse.x * impulse.x + impulse.z * impulse.z);
        }

        if (speed > Maths.EPSILON) {
            float freq = 50f;
            bobPhase += (freq * speed) * deltaTime;
            if (bobPhase > Math.PI_TIMES_2_f)
                bobPhase -= Math.PI_TIMES_2_f;

            float amplitude = 0.02f * strength;
            float pitchAmplitude = 0.5f * strength;

            float targetX = Math.sin(bobPhase) * amplitude;
            float targetY = Math.abs(Math.cos(bobPhase)) * amplitude;
            float targetPitch = Math.abs(Math.cos(bobPhase)) * pitchAmplitude;

            float smoothing = 0.2f;

            bobX += (targetX - bobX) * smoothing;
            bobY += (targetY - bobY) * smoothing;
            bobPitch += (targetPitch - bobPitch) * smoothing;
        } else {
            float decay = 15f;
            bobX += -bobX * decay * deltaTime;
            bobY += -bobY * decay * deltaTime;
            bobPitch += -bobPitch * decay * deltaTime;
        }

        Vector3f camPos = camera.getPos();
        Quaternionf camRot = camera.getRot()
                .rotateX(Math.toRadians(bobPitch));

        Vector3f bob = new Vector3f(bobX, bobY, 0f).rotate(camRot);
        camera.setPos(camPos.x + bob.x, camPos.y + bob.y, camPos.z + bob.z);

        camera.setRot(camRot);
    }


    // -- checks -- //


    public static void resetFlags() {
        renderSSAO     =
        renderSSR      =
        renderLights   =
        renderShadows  =
        renderVolLight =
        renderSky      =
        renderBloom    =
        renderClouds   =
        renderDebug    =
        renderOutlines =
        renderDecals   =
        renderFXAA     =
        renderRefract  = true;
    }

    public static boolean isShadowRendering() {
        return LightRenderer.getShadowLight() != null;
    }

    public static boolean isWorldRendering() {
        return worldRendering;
    }

    public static boolean isOutlineRendering() {
        return outlineRendering;
    }

    public static boolean isHeldItemRendering() {
        return heldItemRendering;
    }

    public static int getRenderedTerrain() {
        return renderedTerrain;
    }

    public static int getRenderedEntities() {
        return renderedEntities;
    }

    public static int getRenderedParticles() {
        return renderedParticles;
    }

    public static int getLightsCount() {
        return renderedLights;
    }

    public static int getShadowsCount() {
        return renderedShadows;
    }

    public static int getDecalsCount() {
        return renderedDecals;
    }

    public static int getRopesCount() {
        return renderedRopes;
    }
}
