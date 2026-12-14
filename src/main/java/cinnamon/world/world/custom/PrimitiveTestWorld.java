package cinnamon.world.world.custom;

import cinnamon.Client;
import cinnamon.gui.widgets.types.ProgressBar;
import cinnamon.math.Maths;
import cinnamon.math.MatrixStack;
import cinnamon.model.GeometryHelper;
import cinnamon.registry.MaterialRegistry;
import cinnamon.render.Camera;
import cinnamon.render.WaterRenderer;
import cinnamon.render.Window;
import cinnamon.render.batch.VertexConsumer;
import cinnamon.text.Style;
import cinnamon.text.Text;
import cinnamon.utils.Alignment;
import cinnamon.utils.Colors;
import cinnamon.utils.Resource;
import cinnamon.world.Abilities;
import cinnamon.world.entity.living.LivingEntity;
import cinnamon.world.entity.living.Player;
import cinnamon.world.gui.Hud;
import cinnamon.world.light.Light;
import cinnamon.world.light.Spotlight;
import cinnamon.world.terrain.PrimitiveTerrain;
import cinnamon.world.world.WorldClient;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

import static org.lwjgl.glfw.GLFW.GLFW_KEY_G;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;

public class PrimitiveTestWorld extends WorldClient {

    private final List<PrimitiveTerrain> primitives = new ArrayList<>();
    private final List<String> labels = new ArrayList<>();

    private boolean renderNormals = false;

    @Override
    protected void levelLoad() {
        this.enableDebugKeys = true;

        this.hud = new PrimitiveWorldHud();
        this.hud.init();

        int rooms = 11;
        float roomSize = 10f;
        float len = rooms * roomSize;
        float width = 10f;
        float height = 5f;

        //floor
        addTerrain(new PrimitiveTerrain(GeometryHelper.plane(null, 0f, 0f, 0f, width, len, 1, 1, Colors.DARK_GRAY.argb)));

        //walls
        //back
        addTerrain(new PrimitiveTerrain(GeometryHelper.box(null, 0f, 0f, -0.5f, width, 1.5f, 0f, Colors.WHITE.argb)));
        //right
        addTerrain(new PrimitiveTerrain(GeometryHelper.box(null, -0.5f, 0f, 0f, 0f, 1.5f, len, Colors.WHITE.argb)));
        //end
        addTerrain(new PrimitiveTerrain(GeometryHelper.box(null, 0f, 0f, len, width, 1.5f, len + 0.5f, Colors.WHITE.argb)));

        //pillars
        for (int i = 0; i <= len; i += 5) {
            float x = width * 0.8f;
            float y = height - 0.5f;
            float z = i - 0.25f;
            if (i % roomSize != 0) {
                x = width / 2f;
                y += 0.5f;
            }

            //upper pillars
            addTerrain(new PrimitiveTerrain(GeometryHelper.box(null, 0f, 0f, z, 0.5f, y, z + 0.5f, Colors.WHITE.argb)));
            addTerrain(new PrimitiveTerrain(GeometryHelper.box(null, 0f, y, z, x, y + 0.5f, z + 0.5f, Colors.WHITE.argb)));
        }

        //rooms
        float cx = width * 0.75f;
        float cz = roomSize / 2f;

        for (int i = 0; i < rooms; i++) {
            float z = i * roomSize;
            //left wall
            addTerrain(new PrimitiveTerrain(GeometryHelper.box(null, width * 0.8f, 0f, z, width, height, z + 1f, Colors.LIGHT_GRAY.argb)));
            //right wall
            addTerrain(new PrimitiveTerrain(GeometryHelper.box(null, width * 0.8f, 0f, z + roomSize - 1f, width, height, z + roomSize, Colors.LIGHT_GRAY.argb)));
            //back wall
            addTerrain(new PrimitiveTerrain(GeometryHelper.box(null, width, 0f, z, width + 1f, height, z + roomSize, Colors.LIGHT_GRAY.argb)));
            //ceiling
            addTerrain(new PrimitiveTerrain(GeometryHelper.box(null, width / 2f, height, z, width, height + 0.5f, z + roomSize, Colors.LIGHT_GRAY.argb)));

            //carpet
            PrimitiveTerrain carpet = new PrimitiveTerrain(GeometryHelper.plane(null, width / 2f, 0.01f, z + 1f, width, z + roomSize - 1f, 1, 1, Colors.RED.argb));
            addTerrain(carpet);
            //carpet.getCollisionMask().setExcludeMask(0, true);

            //lamp
            addLight(new Spotlight().angle(40, 45).falloff(width / 4f).pos(width / 2f, height - 0.5f, z + cz).direction(0.75f, -1, 0).color(0xFFFFCC).intensity(2f));
        }

        //add each primitive geometry
        float y = 0.25f;
        float r = 0.5f;
        int q = 24;
        float p = 1f;
        boolean c = true;

        labels.clear();
        primitives.clear();

        //plane
        labels.add("Plane");
        primitives.add(new PrimitiveTerrain(GeometryHelper.plane(null, cx - r, y, cz - r, cx + r, cz + r, 1, 1, Colors.WHITE.argb), false));
        cz += roomSize;

        //line
        labels.add("Line");
        primitives.add(new PrimitiveTerrain(GeometryHelper.line(null, cx, y, cz - r - r, cx, y + r + r, cz + r + r, 0.1f, Colors.WHITE.argb), false));
        primitives.add(new PrimitiveTerrain(GeometryHelper.line(null, cx - r - r, y + r + r, cz - r - r, cx + r + r, y + r * 3, cz + r + r, 0.1f, false, Colors.WHITE.argb), false));
        cz += roomSize;

        //cross
        labels.add("Cross");
        primitives.add(new PrimitiveTerrain(GeometryHelper.cross(null, cx - r, y, cz - r, cx + r, y + r + r, cz + r, Colors.WHITE.argb), false));
        cz += roomSize;

        //box
        labels.add("Box");
        primitives.add(new PrimitiveTerrain(GeometryHelper.box(null, cx - r, y, cz - r, cx + r, y + r + r, cz + r, Colors.WHITE.argb), false));
        cz += roomSize;

        //pyramid
        labels.add("Pyramid");
        primitives.add(new PrimitiveTerrain(GeometryHelper.pyramid(null, cx - r, y, cz - r, cx + r, y + r + r, cz + r, c, Colors.WHITE.argb), false));
        cz += roomSize;

        //cone
        labels.add("Cone");
        primitives.add(new PrimitiveTerrain(GeometryHelper.cone(null, cx, y, cz, r + r, r, q, p, c, Colors.WHITE.argb), false));
        cz += roomSize;

        //cylinder
        labels.add("Cylinder");
        primitives.add(new PrimitiveTerrain(GeometryHelper.cylinder(null, cx, y, cz, r, r, r, q, p, c, Colors.WHITE.argb), false));
        cz += roomSize;

        //tube
        labels.add("Tube");
        primitives.add(new PrimitiveTerrain(GeometryHelper.tube(null, cx, y, cz, r, r, r / 2f, q, p, c, Colors.WHITE.argb), false));
        cz += roomSize;

        //sphere
        labels.add("Sphere");
        primitives.add(new PrimitiveTerrain(GeometryHelper.sphere(null, cx, y + r, cz, r, q, q, p, p, Colors.WHITE.argb), false));
        cz += roomSize;

        //capsule
        labels.add("Capsule");
        primitives.add(new PrimitiveTerrain(GeometryHelper.capsule(null, cx, y, cz, r * 3, r * 0.75f, q, q, p, Colors.WHITE.argb), false));
        cz += roomSize;

        //torus
        labels.add("Torus");
        primitives.add(new PrimitiveTerrain(GeometryHelper.torus(null, cx, y + r / 2, cz, r * 1.5f, r / 2, q, q, p, p, Colors.WHITE.argb), false));

        //add primitives
        for (PrimitiveTerrain pt : primitives) {
            pt.setMaterial(MaterialRegistry.DEBUG_UV.getMaterial());
            pt.getCollisionMask().setExcludeMask(0, true);
            //pt.setColor(Colors.randomRainbow().argb);
            addTerrain(pt);
        }
    }

    @Override
    public void tick() {
        super.tick();

        if (isPaused())
            return;

        Vector3f playerPos = playerEntity.getTransform().getPos();
        for (Light light : lights) {
            if (light.getType() != Light.Type.DIRECTIONAL) {
                //grab player distance to light
                float dist = light.getTransform().getPos().distance(playerPos);
                float f = Maths.clamp(1f - ((dist - 5f) / 5f), 0f, 1f) * 2f;
                light.intensity(f);
                light.glareIntensity(f);
                if (light instanceof Spotlight spot)
                    spot.volumetricStrength(f);
            }
        }
    }

    @Override
    public int renderTerrain(Camera camera, MatrixStack matrices, float delta) {
        int sup = super.renderTerrain(camera, matrices, delta);

        //render labels
        float width = 10f;
        float roomSize = 10f;

        for (int i = 0; i < labels.size(); i++) {
            float z = i * roomSize + roomSize / 2f;
            matrices.pushMatrix();

            matrices.translate(width - 1f, 4f, z);
            matrices.scale(-1 / 48f);
            camera.billboard(matrices);

            Text.of(labels.get(i))
                    .withStyle(Style.EMPTY.outlined(true))
                    .render(VertexConsumer.WORLD_MAIN_EMISSIVE, matrices, 0, 0, Alignment.CENTER, 48);

            matrices.popMatrix();
        }

        //render normals
        if (renderNormals)
            for (PrimitiveTerrain pt : primitives)
                pt.renderDebugNormals(matrices);

        return sup;
    }

    @Override
    public void renderExtras(Camera camera, MatrixStack matrices, float delta) {
        super.renderExtras(camera, matrices, delta);
        WaterRenderer.bindRenderer();
        WaterRenderer.renderWaterPlane(camera, matrices, -0.02f, getSky().fogEnd);
    }

    @Override
    public void respawn(boolean init) {
        super.respawn(init);

        Player player = (Player) playerEntity;
        player.setVisible(false);
        player.addRenderFeature((source, camera, matrices, delta) -> {
            Vector3f playerPos = source.getPos(delta);
            Vector3f playerDim = source.getAABB().getDimensions();
            VertexConsumer.WORLD_MAIN.consume(GeometryHelper.capsule(matrices, playerPos.x, playerPos.y, playerPos.z, playerDim.y, playerDim.x / 2f, 12, Colors.PINK.argb));
        });
        player.getAbilities().set(Abilities.Ability.CAN_BUILD, false);

        player.setPos(3.75f, 0.5f, 1f);
        player.setRot(0f, 180f, 0f);
    }

    @Override
    public void keyPress(int key, int scancode, int action, int mods) {
        if (action == GLFW_PRESS && key == GLFW_KEY_G)
            renderNormals = !renderNormals;
        super.keyPress(key, scancode, action, mods);
    }

    public static class PrimitiveWorldHud extends Hud {
        @Override
        public void init() {
            super.init();
            health = new ProgressBar(0, 0, 200, 8, 1f);
            health.setSkin(new Resource("data/gui_skins/minimal_dark.json"));
            health.setColor(Colors.RED);
        }

        @Override
        public void render(MatrixStack matrices, float delta) {
            Client c = Client.getInstance();
            if (c.world == null || !(c.world.playerEntity instanceof LivingEntity entity))
                return;

            drawHealth(matrices, entity, delta);
            VertexConsumer.finishAllBatches(c.camera);
        }

        @Override
        protected void drawHealth(MatrixStack matrices, LivingEntity entity, float delta) {
            matrices.pushMatrix();

            Window w = Client.getInstance().window;
            matrices.translate(w.getGUIWidth() / 2f - 100, w.getGUIHeight() - 10f, 0);

            Text.empty().withStyle(Style.EMPTY.outlined(true))
                    .append(Text.of("\u2764").withStyle(Style.EMPTY.color(Colors.RED)))
                    .append(" ")
                    .append(entity.getHealth())
                    .render(VertexConsumer.MAIN, matrices, 0, -1, Alignment.BOTTOM_LEFT);

            float hp = entity.getHealthProgress();
            health.setProgress(hp);
            health.render(matrices, w.mouseX, w.mouseY, delta);

            matrices.popMatrix();
        }
    }
}
