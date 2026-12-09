package cinnamon.world.entity.misc;

import cinnamon.gui.DebugScreen;
import cinnamon.math.MatrixStack;
import cinnamon.model.GeometryHelper;
import cinnamon.model.Vertex;
import cinnamon.registry.EntityRegistry;
import cinnamon.render.Camera;
import cinnamon.render.batch.VertexConsumer;
import cinnamon.utils.UIHelper;
import cinnamon.world.entity.Entity;
import org.joml.Math;
import org.joml.Vector3f;

import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;

public class Spawner<E extends Entity> extends Entity {

    private final Vector3f extents = new Vector3f();
    private final int delay;
    private final Supplier<E> entitySupplier;
    private final Predicate<E> respawnPredicate;

    private int time;
    private E entity;

    private boolean renderCooldown = false;

    public Spawner(UUID uuid, int delay, Supplier<E> entitySupplier) {
        this(uuid, delay, entitySupplier, Entity::isRemoved);
    }

    public Spawner(UUID uuid, int delay, Supplier<E> entitySupplier, Predicate<E> respawnPredicate) {
        super(uuid, null);
        this.delay = Math.max(delay, 1);
        this.entitySupplier = entitySupplier;
        this.respawnPredicate = respawnPredicate;
        this.addRenderFeature((source, camera, matrices, delta) -> {
            if (entity == null && (renderCooldown || DebugScreen.isTabOpen(DebugScreen.Tab.ENTITIES)))
                renderCountdowns(camera, matrices, delta);
        });
    }

    @Override
    public void tick() {
        super.tick();

        if (checkRespawn() && time-- <= 0) {
            time = delay;
            entity = entitySupplier.get();
            entity.setPos(aabb.getRandomPoint(new Vector3f()));
            entity.setRot(getTransform().getRot());
            getWorld().addEntity(entity);
        }
    }

    public void renderCountdowns(Camera camera, MatrixStack matrices, float delta) {
        matrices.pushMatrix();
        matrices.translate(getPos(delta));
        matrices.scale(1f, -1f, 1f);
        matrices.rotateY(180f);
        camera.billboard(matrices);

        Vertex[] vertices = GeometryHelper.circle(matrices, 0, 0, 0.15f, 1, 16, 0x88000000);
        VertexConsumer.WORLD_MAIN.consume(vertices);

        matrices.translate(0, 0, UIHelper.getDepthOffset());

        vertices = GeometryHelper.circle(matrices, 0, 0, 0.15f * 0.85f, 1f - (time - delta + 1) / delay, 16, 0xAAFFFFFF);
        VertexConsumer.WORLD_MAIN.consume(vertices);

        matrices.popMatrix();
    }

    @Override
    public void calculateBounds() {
        this.aabb.set(transform.getPos()).inflate(extents);
    }

    @Override
    public EntityRegistry getType() {
        return EntityRegistry.SPAWNER;
    }

    public void setRenderCooldown(boolean renderCooldown) {
        this.renderCooldown = renderCooldown;
    }

    protected boolean checkRespawn() {
        boolean predicate = entity == null || respawnPredicate.test(entity);
        if (predicate) entity = null;
        return predicate;
    }

    public void setExtents(Vector3f extents) {
        this.setExtents(extents.x, extents.y, extents.z);
    }

    public void setExtents(float x, float y, float z) {
        this.extents.set(x, y, z);
        calculateBounds();
    }

    public Vector3f getExtents() {
        return extents;
    }

    @Override
    public boolean isTargetable() {
        return false;
    }
}
