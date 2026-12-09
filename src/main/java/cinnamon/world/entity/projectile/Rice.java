package cinnamon.world.entity.projectile;

import cinnamon.math.Maths;
import cinnamon.math.MatrixStack;
import cinnamon.math.collision.Hit;
import cinnamon.registry.EntityModelRegistry;
import cinnamon.registry.EntityRegistry;
import cinnamon.render.Camera;
import cinnamon.world.terrain.Terrain;
import org.joml.Vector3f;

import java.util.UUID;

public class Rice extends Projectile {

    public static final int DAMAGE = 2;
    public static final int PIERCE = 1;

    public Rice(UUID uuid, UUID owner, int lifetime, float speed, float critChance) {
        super(uuid, EntityModelRegistry.RICE.resource, DAMAGE, PIERCE, lifetime, speed, critChance, owner);
    }

    public Rice(UUID uuid, UUID owner) {
        this(uuid, owner, 1, 1, 0);
    }

    @Override
    protected void motionFallout() {
        //no fallout
    }

    @Override
    protected void collideTerrain(Terrain terrain, Hit hit, Vector3f velocity, Vector3f move) {
        if (!isRemoved())
            remove();
    }

    @Override
    protected void applyModelPose(Camera camera, MatrixStack matrices, float delta) {
        super.applyModelPose(camera, matrices, delta);
        matrices.scale(Maths.clamp((this.lifetime - delta) / 5f, 0, 1));
    }

    @Override
    public EntityRegistry getType() {
        return EntityRegistry.RICE;
    }
}
