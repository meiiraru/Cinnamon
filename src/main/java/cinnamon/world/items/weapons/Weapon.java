package cinnamon.world.items.weapons;

import cinnamon.math.Maths;
import cinnamon.utils.Resource;
import cinnamon.world.entity.living.LivingEntity;
import cinnamon.world.entity.projectile.Projectile;
import cinnamon.world.items.CooldownItem;
import cinnamon.world.items.ItemCategory;
import cinnamon.world.world.World;
import org.joml.Math;

import java.util.UUID;

public abstract class Weapon extends CooldownItem {

    protected final int fireCooldown;
    protected final int maxAmmo;

    private int firing = 0;
    private int ammo;

    public Weapon(String id, Resource model, int maxAmmo, int fireCooldown, int reloadCooldown) {
        super(id, 1, 1, model, reloadCooldown);
        this.fireCooldown = fireCooldown;
        this.ammo = this.maxAmmo = maxAmmo;
    }

    @Override
    public ItemCategory getCategory() {
        return ItemCategory.WEAPON;
    }

    @Override
    public void tick() {
        if (isOnFireCooldown())
            firing--;
        else if (isFiring())
            shoot();
        super.tick();
    }

    @Override
    public boolean fire() {
        if (!super.fire())
            return false;

        if (isOnCooldown()) {
            if (ammo > 0 && !isOnFireCooldown()) {
                breakCooldown();
                shoot();
            }
            return true;
        }

        shoot();
        return true;
    }

    @Override
    public void onCooldownEnd() {
        super.onCooldownEnd();
        setAmmo(maxAmmo);
    }

    protected abstract Projectile newProjectile(UUID entity);

    protected Projectile spawnBullet() {
        LivingEntity source = getSource();
        World world = source.getWorld();
        Projectile projectile = newProjectile(source.getUUID());

        projectile.setPos(source.getHandPos(this));
        projectile.setRot(Maths.dirToQuat(source.getAimDir(this, 20f)).rotateY(Math.PI_f));
        projectile.impulse(0, 0, 1);

        world.addEntity(projectile);
        return projectile;
    }

    protected void shoot() {
        if (ammo <= 0) {
            reload();
            return;
        }

        if (isOnFireCooldown())
            return;

        setFireCooldown();

        //spawn new bullet
        spawnBullet();

        //use ammo
        ammo--;
    }

    public void reload() {
        if (!isOnCooldown() && !isFullAmmo())
            setOnCooldown();
    }

    protected void setFireCooldown() {
        this.firing = fireCooldown;
    }

    public int getFireCooldown() {
        return fireCooldown;
    }

    protected void setAmmo(int count) {
        this.ammo = count;
    }

    public int getAmmo() {
        return ammo;
    }

    public int getMaxAmmo() {
        return maxAmmo;
    }

    public boolean isFullAmmo() {
        return ammo >= maxAmmo;
    }

    public boolean isOnFireCooldown() {
        return this.firing > 0;
    }

    @Override
    public void unselect() {
        super.unselect();
        breakCooldown();
    }

    @Override
    public Object getCountText() {
        return ammo + "/" + maxAmmo;
    }
}
