package cinnamon.world.entity.living;

import cinnamon.Client;
import cinnamon.gui.Screen;
import cinnamon.math.Direction;
import cinnamon.math.Maths;
import cinnamon.math.collision.Hit;
import cinnamon.math.collision.shape.AABB;
import cinnamon.model.material.Material;
import cinnamon.registry.LivingModelRegistry;
import cinnamon.registry.MaterialRegistry;
import cinnamon.registry.TerrainRegistry;
import cinnamon.render.WorldRenderer;
import cinnamon.settings.Settings;
import cinnamon.utils.Pair;
import cinnamon.utils.Resource;
import cinnamon.vr.XrHandTransform;
import cinnamon.vr.XrManager;
import cinnamon.vr.XrRenderer;
import cinnamon.world.Abilities;
import cinnamon.world.WorldObject;
import cinnamon.world.entity.Entity;
import cinnamon.world.terrain.Terrain;
import cinnamon.world.world.WorldClient;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.UUID;

public class LocalPlayer extends Player {

    protected int interactCooldown = 0;
    protected int selectedTerrain = TerrainRegistry.BOX.ordinal();
    protected int selectedMaterial = MaterialRegistry.GRASS.ordinal();

    public LocalPlayer(String name) {
        this(name, Maths.randomArr(LivingModelRegistry.FOOD_MODELS));
    }

    public LocalPlayer(String name, LivingModelRegistry model) {
        this(name, model.resource, model.eyeHeight);
    }

    public LocalPlayer(String name, Resource model, float eyeHeight) {
        super(name, UUID.nameUUIDFromBytes(name.getBytes()), model, eyeHeight);
        this.getController().bindClick(
                "pick", Settings.pick.get(),
                clicks -> this.pick()
        );
    }

    @Override
    public void tick() {
        super.tick();

        if (interactCooldown > 0)
            interactCooldown--;
    }

    @Override
    public void tickPhysics() {
        if (!super.isRemoved())
            super.tickPhysics();
    }

    @Override
    protected void spawnDeathParticles() {
        if (((WorldClient) getWorld()).isThirdPerson())
            super.spawnDeathParticles();
    }

    @Override
    protected void spawnHealthChangeParticle(int amount, boolean crit) {
        if (((WorldClient) getWorld()).isThirdPerson())
            super.spawnHealthChangeParticle(amount, crit);
    }

    public int getSelectedTerrain() {
        return selectedTerrain;
    }

    public void setSelectedTerrain(int selectedTerrain) {
        this.selectedTerrain = selectedTerrain;
    }

    public int getSelectedMaterial() {
        return selectedMaterial;
    }

    public void setSelectedMaterial(int selectedMaterial) {
        this.selectedMaterial = selectedMaterial;
    }

    @Override
    public boolean attackAction() {
        //reset cooldown if not attacking
        if (!wasAttacking)
            interactCooldown = 0;

        //on cooldown - skip
        if (interactCooldown > 0)
            return false;

        //try to attack using holding item or looking entity
        if (super.attackAction()) {
            interactCooldown = getInteractCooldown();
            return true;
        }

        //could not attack so we try to break terrain if we can build
        if (!getAbilities().get(Abilities.Ability.CAN_BUILD))
            return false;

        Pair<Hit, ? extends WorldObject> hit = XrManager.isInXR() ? raycastHand(null, getPickRange()) : getLookingObject(getPickRange());
        if (hit != null && hit.second() instanceof Terrain t && t.canBreak(this)) {
            getWorld().removeTerrain(t);
            interactCooldown = getInteractCooldown();
            return true;
        }

        return false;
    }

    @Override
    public boolean useAction() {
        //reset cooldown if not using
        if (!wasUsing)
            interactCooldown = 0;

        //on cooldown - skip
        if (interactCooldown > 0)
            return false;

        //try to use holding item or looking entity/terrain
        //but if the player is sneaking and can build, we will try to build instead
        boolean canBuild = getAbilities().get(Abilities.Ability.CAN_BUILD);
        if ((!pressingSneak || !canBuild) && super.useAction()) {
            interactCooldown = getInteractCooldown();
            return true;
        }

        //could not use so we try to place terrain if we can build
        if (!canBuild)
            return false;

        Pair<Hit, ? extends WorldObject> hit = XrManager.isInXR() ? raycastHand(null, getPickRange()) : getLookingObject(getPickRange());
        if (hit != null && hit.second() instanceof Terrain t) {
            Vector3f tpos = new Vector3f(hit.first().position()).floor();
            if (tpos.equals(t.getTransform().getPos()))
                tpos.add(hit.first().normal());

            AABB entities = new AABB().translate(tpos).expand(1f, 1f, 1f);
            for (Entity entity : getWorld().getEntities(entities)) {
                if (entity instanceof LivingEntity)
                    return false;
            }

            Terrain tt = TerrainRegistry.values()[selectedTerrain].getFactory().get();
            tt.setMaterial(MaterialRegistry.values()[selectedMaterial].getMaterial());
            tt.setRotation(0f, Direction.fromRotation(Maths.getYaw(getTransform().getRot())).yaw + 180, 0f);
            tt.setPos(tpos.x, tpos.y, tpos.z);
            getWorld().addTerrain(tt);

            interactCooldown = getInteractCooldown();
            return true;
        }

        return false;
    }

    public void pick() {
        if (!getAbilities().get(Abilities.Ability.CAN_BUILD))
            return;

        Pair<Hit, ? extends WorldObject> hit = getLookingObject(getPickRange());
        if (hit != null && hit.second() instanceof Terrain t && t.getType() != TerrainRegistry.CUSTOM) {
            selectedTerrain = t.getType().ordinal();
            Material material = t.getMaterial();
            if (material != null) {
                MaterialRegistry mat = MaterialRegistry.findByMaterial(material);
                selectedMaterial = mat != null ? mat.ordinal() : MaterialRegistry.DEFAULT.ordinal();
            } else {
                selectedMaterial = MaterialRegistry.DEFAULT.ordinal();
            }
        }
    }

    private int getInteractCooldown() {
        return getAbilities().get(Abilities.Ability.GOD_MODE) ? 5 : 7;
    }

    @Override
    protected void onDeath() {
        super.onDeath();
        Screen death = ((WorldClient) getWorld()).deathScreen.get();
        if (death != null)
            Client.getInstance().setScreen(death);
    }

    @Override
    public Vector3f getLookDir() {
        Vector3f dir = super.getLookDir();
        return XrManager.isInXR() ? dir.rotate(WorldRenderer.camera.getXrRot()) : dir;
    }

    @Override
    public Vector3f getLookDir(float delta) {
        Vector3f dir = super.getLookDir(delta);
        return XrManager.isInXR() ? dir.rotate(WorldRenderer.camera.getXrRot()) : dir;
    }

    @Override
    public Vector3f getHandPos(boolean lefty, float delta) {
        if (!XrManager.isInXR())
            return super.getHandPos(lefty, delta);

        XrHandTransform transform = XrRenderer.getHandTransform(lefty ? 0 : 1);
        Vector3f tPos = new Vector3f(transform.pos());
        Quaternionf rot = getHandRot(lefty, delta).mul(new Quaternionf(transform.rot()).invert());
        tPos.rotate(rot);
        return getEyePos(delta).add(tPos);

    }

    @Override
    public Quaternionf getHandRot(boolean lefty, float delta) {
        if (!XrManager.isInXR())
            return super.getHandRot(lefty, delta);

        XrHandTransform transform = XrRenderer.getHandTransform(lefty ? 0 : 1);
        return new Quaternionf(getRot(delta)).mul(transform.rot());
    }

    @Override
    public Vector3f getAimDir(boolean lefty, float delta, float range) {
        return XrManager.isInXR() ? getHandDir(lefty, delta) : super.getAimDir(lefty, delta, range);
    }

    @Override
    public boolean shouldRenderOutline() {
        return true;
    }

    @Override
    public int getOutlineColor() {
        return super.shouldRenderOutline() ? super.getOutlineColor() : 0xFF000000;
    }
}
