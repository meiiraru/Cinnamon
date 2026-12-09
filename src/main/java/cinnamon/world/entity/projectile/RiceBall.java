package cinnamon.world.entity.projectile;

import cinnamon.math.Maths;
import cinnamon.math.collision.Hit;
import cinnamon.registry.EntityModelRegistry;
import cinnamon.registry.EntityRegistry;
import cinnamon.world.particle.Particle;
import cinnamon.world.particle.SmokeParticle;
import cinnamon.world.terrain.Terrain;
import cinnamon.world.world.WorldClient;
import org.joml.Math;
import org.joml.Vector3f;

import java.util.UUID;

public class RiceBall extends Projectile {

    public static final int DAMAGE = 15;
    public static final int PIERCE = 1;
    public static final int LIFETIME = 2;
    public static final float SPEED = 1.25f;
    public static final float CRIT_CHANCE = 0.15f;
    public static final float SPREAD_ANGLE = 10;
    public static final int SPLIT_LIFE = 15;
    public static final int SPLIT_AMOUNT = 15;

    public RiceBall(UUID uuid, UUID owner) {
        super(uuid, EntityModelRegistry.RICE_BALL.resource, DAMAGE, PIERCE, LIFETIME, SPEED, 0f, owner);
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
    public void remove() {
        super.remove();

        if (lifetime > 0)
            return;

        //poof particle
        Vector3f pos = transform.getPos();
        if (getWorld().isClientside()) {
            Particle particle = new SmokeParticle(10, 0xFFFFFFFF);
            particle.setPos(pos);
            ((WorldClient) getWorld()).addParticle(particle);
        }

        //get rot
        Vector3f mot = new Vector3f(motion);
        if (mot.lengthSquared() > 0f)
            mot.normalize();

        Vector3f dir = motion.normalize(new Vector3f());
        for (int i = 0; i < SPLIT_AMOUNT; i++) {
            Projectile proj = new Rice(UUID.randomUUID(), owner, SPLIT_LIFE, this.speed, CRIT_CHANCE);

            //pos
            proj.setPos(pos);
            proj.setRot(Maths.dirToQuat(Maths.spread(dir, SPREAD_ANGLE, SPREAD_ANGLE)).rotateY(Math.PI_f));
            proj.impulse(0, 0, 1);

            //add
            world.addEntity(proj);
        }
    }

    @Override
    public EntityRegistry getType() {
        return EntityRegistry.RICE_BALL;
    }
}
