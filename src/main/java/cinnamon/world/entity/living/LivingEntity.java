package cinnamon.world.entity.living;

import cinnamon.Client;
import cinnamon.input.InputManager;
import cinnamon.math.Maths;
import cinnamon.math.MatrixStack;
import cinnamon.math.collision.Hit;
import cinnamon.math.collision.shape.AABB;
import cinnamon.render.Camera;
import cinnamon.settings.Settings;
import cinnamon.text.Style;
import cinnamon.text.Text;
import cinnamon.utils.Colors;
import cinnamon.utils.Pair;
import cinnamon.utils.Resource;
import cinnamon.world.WorldObject;
import cinnamon.world.effects.Effect;
import cinnamon.world.entity.DamageType;
import cinnamon.world.entity.Entity;
import cinnamon.world.entity.PhysEntity;
import cinnamon.world.entity.collectable.ItemEntity;
import cinnamon.world.items.Inventory;
import cinnamon.world.items.Item;
import cinnamon.world.items.ItemRenderContext;
import cinnamon.world.items.weapons.Weapon;
import cinnamon.world.particle.SmokeParticle;
import cinnamon.world.particle.TextParticle;
import cinnamon.world.terrain.Terrain;
import cinnamon.world.world.WorldClient;
import org.joml.Math;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public abstract class LivingEntity extends PhysEntity {

    private final Map<Effect.Type, Effect> activeEffects = new HashMap<>();
    protected final float eyeHeight;
    private final Inventory inventory;

    private int health;
    private int maxHealth;
    private boolean leftHanded = false;

    protected boolean wasAttacking, wasUsing;

    public LivingEntity(UUID uuid, Resource model, float eyeHeight, int maxHealth, int inventorySize) {
        super(uuid, model);
        this.health = this.maxHealth = maxHealth;
        this.eyeHeight = eyeHeight;
        this.inventory = new Inventory(inventorySize);
        this.addRenderFeature((source, camera, matrices, delta) -> renderHandItems(ItemRenderContext.THIRD_PERSON, matrices, delta));
        this.getController().bindVector3D(
                "movement",
                Settings.left.get(), Settings.right.get(),
                Settings.jump.get(), Settings.sneak.get(),
                Settings.forward.get(), Settings.backward.get(),
                this::impulse
        ).bindVector2D(
                "look", Settings.lookHorizontal.get(), Settings.lookVertical.get(),
                (x, y) -> this.rotate(y, x, 0f)
        ).bindVector2D(
                "look_2d", Settings.lookLeft.get(), Settings.lookRight.get(), Settings.lookUp.get(), Settings.lookDown.get(),
                (x, y) -> this.rotate(-y, x, 0f)
        ).bindClick(
                "prev_item_slot", Settings.prevSlot.get(), i -> this.setSelectedItem(this.getInventory().getSelectedIndex() - Math.signum(i))
        ).bindClick(
                "next_item_slot", Settings.nextSlot.get(), i -> this.setSelectedItem(this.getInventory().getSelectedIndex() + Math.signum(i))
        ).bindClick(
                "inv_offhand_swap", Settings.invOffhand.get(), i -> this.getInventory().swapSelectedOffHand()
        ).bindState(
                "attack", Settings.attack.get(),
                attacking -> {
                    if (attacking) {
                        this.attackAction();
                        wasAttacking = true;
                    } else if (wasAttacking) {
                        this.stopAttacking();
                        wasAttacking = false;
                    }
                }
        ).bindState(
                "use", Settings.use.get(),
                using -> {
                    if (using) {
                        this.useAction();
                        wasUsing = true;
                    } else if (wasUsing) {
                        this.stopUsing();
                        wasUsing = false;
                    }
                }
        ).bindClick(
                "interact", Settings.interact.get(),
                clicks -> this.interactAction()
        ).bindClick(
                "drop", Settings.drop.get(),
                clicks -> dropItem(-1, InputManager.isModsPressed(GLFW.GLFW_MOD_CONTROL) ? -1 : clicks)
        ).bindClick(
                "reload", Settings.reload.get(),
                clicks -> {
                    if (getHoldingItem() instanceof Weapon weapon)
                        weapon.reload();
                    else if (getOffhandItem() instanceof Weapon weapon)
                        weapon.reload();
                }
        ).bindClick(
                "inventory1", Settings.inv1.get(),
                clicks -> setSelectedItem(0)
        ).bindClick(
                "inventory2", Settings.inv2.get(),
                clicks -> setSelectedItem(1)
        ).bindClick(
                "inventory3", Settings.inv3.get(),
                clicks -> setSelectedItem(2)
        ).bindClick(
                "inventory4", Settings.inv4.get(),
                clicks -> setSelectedItem(3)
        ).bindClick(
                "inventory5", Settings.inv5.get(),
                clicks -> setSelectedItem(4)
        ).bindClick(
                "inventory6", Settings.inv6.get(),
                clicks -> setSelectedItem(5)
        ).bindClick(
                "inventory7", Settings.inv7.get(),
                clicks -> setSelectedItem(6)
        ).bindClick(
                "inventory8", Settings.inv8.get(),
                clicks -> setSelectedItem(7)
        ).bindClick(
                "inventory9", Settings.inv9.get(),
                clicks -> setSelectedItem(8)
        );
    }

    @Override
    public void tick() {
        super.tick();

        inventory.tick();

        for (Effect effect : activeEffects.values())
            effect.tick();
        activeEffects.entrySet().removeIf(entry -> entry.getValue().isDone());

        Effect heal = getEffect(Effect.Type.HEAL);
        if (heal != null && (int) (Client.getInstance().ticks % (20f / heal.getAmplitude())) == 0)
            heal(1);
    }

    @Override
    public float getPickRange() {
        return 5.5f;
    }

    @Override
    protected void applyModelPose(Camera camera, MatrixStack matrices, float delta) {
        if (this.riding != null) {
            Quaternionf ridingRot = riding.getRot(delta);
            float ridingYaw = Maths.getYaw(ridingRot);
            float ridingPitch = Maths.getPitch(ridingRot);
            matrices.rotateY(-ridingYaw);
            matrices.rotateX(-ridingPitch);
            matrices.rotateY(ridingYaw);
        }

        matrices.rotateY(-Maths.getYaw(getRot(delta)));
        matrices.scale(getScale(delta));
    }

    public void renderHandItems(ItemRenderContext context, MatrixStack matrices, float delta) {
        boolean lefty = isLeftHanded();
        renderHandItem(context, matrices, delta, getHoldingItem(), lefty);
        renderHandItem(context, matrices, delta, getInventory().getOffhand(), !lefty);
    }

    public void renderHandItem(ItemRenderContext context, MatrixStack matrices, float delta, Item item, boolean lefty) {
        if (item == null)
            return;

        matrices.pushMatrix();
        matrices.translate(getHandPos(lefty, delta));
        matrices.rotate(getHandRot(lefty, delta));
        matrices.scale(getScale(delta));

        item.render(context, matrices, delta);

        matrices.popMatrix();
    }

    @Override
    public boolean shouldRenderOutline() {
        return activeEffects.containsKey(Effect.Type.GLOWING) || super.shouldRenderOutline();
    }

    @Override
    protected Text getHeadText() {
        Text sup = super.getHeadText();
        Text health = Text.of(getHealth()).append(Text.of(" \u2764").withStyle(Style.EMPTY.color(Colors.RED)));
        return sup == null ? health : sup.append(Text.of("\n").append(health));
    }

    @Override
    protected void collideEntity(PhysEntity entity, Hit result, Vector3f toMove) {
        super.collideEntity(entity, result, toMove);

        if (!(entity instanceof LivingEntity le) || this.isRiding() || le.isRiding())
            return;

        //entity push
        Vector3f collision = pushEntity(le, result);
        this.motion.add(collision.x, 0, collision.z);
    }

    protected Vector3f pushEntity(LivingEntity entity, Hit result) {
        //get AABB
        AABB other = entity.getAABB();
        float force = getPushForce();

        //calculate collision
        return aabb.getOverlap(other).mul(force);
    }

    protected float getPushForce() {
        return 0.015f;
    }

    @Override
    public void impulse(float left, float up, float forwards) {
        if (riding != null)
            return;

        float l = Math.signum(left);
        float f = Math.signum(forwards);

        this.impulse.set(l, 0, -f);

        if (impulse.lengthSquared() > 1)
            impulse.normalize();
        impulse.mul(getMoveSpeed());

        //move the entity in facing direction
        this.impulse.rotateY(Math.toRadians(-Maths.getYaw(getTransform().getRot())));

        //anti ramp jump boost
        if (this.onGround && up > 0f) {
            float targetJump = getJumpStrength();

            //add only the difference with the current upwards motion to avoid stacking the velocity
            this.impulse.y = Math.max(targetJump - Math.max(0f, this.motion.y), 0f);
        } else {
            this.impulse.y = 0f;
        }
    }

    protected float getJumpStrength() {
        return 0.4f;
    }

    @Override
    protected float getStepHeight() {
        return 1f;
    }

    @Override
    protected float getClimbableSlopeAngle() {
        return 45f;
    }

    @Override
    protected float getWalkableSlopeAngle() {
        return 30f;
    }

    public boolean heal(int amount) {
        //cannot heal when full life
        if (this.health == this.maxHealth)
            return false;

        //heal
        this.health = Math.min(this.health + amount, this.maxHealth);

        //spawn particle
        if (getWorld().isClientside())
            spawnHealthChangeParticle(amount, false);

        //sync health
        syncHealth();

        //return that we did heal
        return true;
    }

    public boolean damage(Entity source, DamageType type, int amount, boolean crit) {
        if (health <= 0 || type == DamageType.EXPLOSION && this.hasEffect(Effect.Type.EXPLOSION_IMMUNITY))
            return false;

        //apply critical
        amount = crit ? Math.max((int) (amount * 1.5f), amount + 1) : amount;

        //damage
        this.health -= amount;

        //on kill, clamp health to 0, and flag it as removed
        if (health <= 0) {
            this.health = 0;
            this.onDeath();
        }

        //spawn particle
        if (getWorld().isClientside())
            spawnHealthChangeParticle(-amount, crit);

        //sync health
        syncHealth();

        return true;
    }

    public int getMeleeDamage() {
        return 1;
    }

    @Override
    public float getAttackRange() {
        return 1.5f;
    }

    @Override
    public boolean onAttacked(Entity source, Hit hit) {
        if (source instanceof LivingEntity le)
            return damage(source, DamageType.MELEE, le.getMeleeDamage(), false);
        return super.onAttacked(source, hit);
    }

    public void kill() {
        this.health = 0;
        onDeath();
        syncHealth();
    }

    protected void onDeath() {
        this.remove();
        if (getWorld().isClientside())
            this.spawnDeathParticles();
        stopUsing();
        stopAttacking();
        setMotion(0, 0, 0);
        dropAllInventory();
    }

    protected void spawnDeathParticles() {
        for (int i = 0; i < 20; i++) {
            SmokeParticle particle = new SmokeParticle((int) (Math.random() * 15) + 10, 0xFFFFFFFF);
            particle.setPos(aabb.getRandomPoint(new Vector3f()));
            ((WorldClient) getWorld()).addParticle(particle);
        }
    }

    protected void spawnHealthChangeParticle(int amount, boolean crit) {
        Colors color;
        String text = "";

        //healing
        if (amount > 0) {
            text += "+"; //add signal
            color = Colors.GREEN;
        }
        //no change
        else if (amount == 0)
            color = Colors.LIGHT_GRAY;
            //damage
        else
            color = Colors.RED;

        //add health difference
        text += amount;

        //add crit text
        if (crit)
            text += " \u2728";

        //spawn particle
        TextParticle p = new TextParticle(Text.of(text).withStyle(Style.EMPTY.color(color).outlined(true)), 20, aabb.getRandomPoint(new Vector3f()));
        p.setEmissive(true);
        ((WorldClient) getWorld()).addParticle(p);
    }

    private void syncHealth() {
        //if (!getWorld().isClientside())
        //    ServerConnection.connection.sendToAllUDP(new SyncHealth().entity(getUUID()).health(health));
    }

    public boolean attackAction() {
        //attack using holding item
        if (getHoldingItem() != null && getHoldingItem().fire())
            return true;

        //attack looking entity
        Pair<Hit, ? extends WorldObject> facingObject = getLookingObject(getAttackRange());
        return facingObject != null && facingObject.second() instanceof Entity e && e.onAttacked(this, facingObject.first());
    }

    public void stopAttacking() {
        Item i = getHoldingItem();
        if (i != null)
            i.stopFiring();
    }

    public boolean useAction() {
        //try using the mainhand item
        Item i = getHoldingItem();
        if (i != null && i.use())
            return true;

        //then fire the offhand item
        i = getOffhandItem();
        return i != null && i.fire();
    }

    public void stopUsing() {
        //stop using the mainhand item first
        Item i = getHoldingItem();
        if (i != null)
            i.stopUsing();

        //then stop firing the offhand item
        i = getOffhandItem();
        if (i != null)
            i.stopFiring();
    }

    public boolean interactAction() {
        //interact with object
        Pair<Hit, ? extends WorldObject> facingObject = getLookingObject(getPickRange());
        if (facingObject != null) {
            //use entity
            if (facingObject.second() instanceof Entity e && e.onInteracted(this, facingObject.first()))
                return true;
            //interact terrain
            if (facingObject.second() instanceof Terrain t && t.interact(this, facingObject.first()))
                return true;
        }

        //stop riding if riding
        if (isRiding()) {
            stopRiding();
            return true;
        }

        return false;
    }

    public int giveItem(Item item) {
        item.unselect();

        int added = inventory.putItem(item);

        //reselect the current item
        Item sel = inventory.getSelectedItem();
        if (sel != null) sel.select(this);

        //return if the item was entirely consumed
        return added;
    }

    @Override
    public float getEyeHeight(float delta) {
        return this.eyeHeight * getScale(delta).y;
    }

    @Override
    public float getEyeHeight() {
        return this.eyeHeight * getTransform().getScale().y;
    }

    @Override
    protected float getMoveSpeed() {
        float speed = super.getMoveSpeed();
        if (hasEffect(Effect.Type.SPEED))
            speed += 0.03f * (getEffect(Effect.Type.SPEED).getAmplitude() + 1);
        return speed;
    }

    public Inventory getInventory() {
        return inventory;
    }

    public void setSelectedItem(int index) {
        if (index != inventory.getSelectedIndex() && getHoldingItem() != null)
            getHoldingItem().unselect();

        inventory.setSelectedIndex(index);
        if (getHoldingItem() != null)
            getHoldingItem().select(this);
    }

    protected Item getItemToDrop(int index, int dropCount) {
        Inventory inv = getInventory();
        int itemIndex = index < 0 ? inv.getSelectedIndex() : index;
        Item i = inv.getItem(itemIndex);
        if (i == null)
            return null;

        Item drop = i.copy();
        int count = i.getCount();
        int droppedCount = dropCount < 0 ? count : Math.min(dropCount, count);
        drop.setCount(droppedCount);

        //reduce stack size or remove from inventory
        if (droppedCount != count) {
            i.setCount(count - droppedCount);
        } else {
            inv.setItem(itemIndex, null);
            i.unselect();
        }

        return drop;
    }

    public ItemEntity dropItem(int index, int count) {
        Item drop = getItemToDrop(index, count);
        return dropItem(drop);
    }

    public ItemEntity dropItem(Item drop) {
        if (drop == null || drop.getCount() <= 0)
            return null;

        Vector3f dir = Maths.spread(getLookDir(), 12.5f, 5f).mul(0.5f);
        Vector3f dropPos = getEyePos();

        ItemEntity entity = new ItemEntity(UUID.randomUUID(), drop);
        entity.setPos(dropPos);
        entity.setMotion(dir);

        getWorld().addEntity(entity);
        return entity;
    }

    public Item getHoldingItem() {
        return inventory.getSelectedItem();
    }

    public Item getOffhandItem() {
        return inventory.getOffhand();
    }

    public void setMaxHealth(int maxHealth) {
        this.maxHealth = maxHealth;
    }

    public int getMaxHealth() {
        return maxHealth;
    }

    public int getHealth() {
        return health;
    }

    public float getHealthProgress() {
        return (float) getHealth() / getMaxHealth();
    }

    public void setHealth(int health) {
        this.health = health;
        if (this.health <= 0)
            kill();
    }

    public boolean isDead() {
        return getHealth() <= 0;
    }

    public void giveEffect(Effect effect) {
        Effect old = activeEffects.get(effect.getType());
        //add effect if there was not an effect with the same id
        if (old == null) {
            activeEffects.put(effect.getType(), effect);
            return;
        }

        //if the new amplitude is greater, override old effect
        if (effect.getAmplitude() > old.getAmplitude()) {
            activeEffects.put(effect.getType(), effect);
            return;
        }

        //if amplitude is below, do nothing
        if (effect.getAmplitude() < old.getAmplitude())
            return;

        //amplitude is now guaranteed to be equals

        //if duration is greater, override old effect
        if (effect.getRemainingTime() > old.getRemainingTime())
            activeEffects.put(effect.getType(), effect);

        //at this point the duration is either below or equals, so nothing needs to be changed
    }

    public boolean hasEffect(Effect.Type type) {
        return activeEffects.containsKey(type);
    }

    public Effect getEffect(Effect.Type type) {
        return activeEffects.get(type);
    }

    public Collection<Effect> getActiveEffects() {
        return activeEffects.values();
    }

    public void removeEffect(Effect.Type type) {
        activeEffects.remove(type);
    }

    public void removeAllEffects() {
        activeEffects.clear();
    }

    @Override
    protected void checkWorldVoid() {
        if (getWorld() != null && transform.getPos().y < getWorld().bottomOfTheWorld)
            kill();
    }

    protected float clampPitch(float pitch) {
        return Math.max(Math.min(pitch, 90f - Maths.EPSILON), -90f + Maths.EPSILON);
    }

    @Override
    public void rotate(float pitch, float yaw, float roll) {
        Quaternionf rotation = this.getTransform().getRot();
        this.rotateTo(Maths.getPitch(rotation) + pitch, Maths.getYaw(rotation) + yaw, 0f);
    }

    @Override
    public void rotateTo(float pitch, float yaw, float roll) {
        super.rotateTo(clampPitch(pitch), yaw, roll);
    }

    @Override
    public void setRot(float pitch, float yaw, float roll) {
        super.setRot(clampPitch(pitch), yaw, roll);
    }

    public boolean isLeftHanded() {
        return leftHanded;
    }

    public void setLeftHanded(boolean leftHanded) {
        this.leftHanded = leftHanded;
    }

    public boolean getItemHand(Item item) {
        boolean lefty = isLeftHanded();
        if (item == getOffhandItem())
            lefty = !lefty;
        return lefty;
    }

    public Vector3f getHandPos(Item item) {
        return getHandPos(getItemHand(item), 1f);
    }

    public Vector3f getHandPos(boolean lefty, float delta) {
        Vector3f pos = getEyePos(delta);
        Vector3f scale = getScale(delta);
        float x = aabb.getWidth() * 0.5f + 0.15f * scale.x;

        Vector3f offset = new Vector3f(0, -0.25f, -0.4f);
        offset.mul(scale);
        offset.x += lefty ? -x : x;
        offset.rotate(getHandRot(lefty, delta));
        pos.add(offset);

        return pos;
    }

    public Quaternionf getHandRot(Item item) {
        return getHandRot(getItemHand(item), 1f);
    }

    public Quaternionf getHandRot(boolean lefty, float delta) {
        return new Quaternionf(getRot(delta));
    }

    public Vector3f getHandDir(Item item) {
        return getHandDir(getItemHand(item), 1f);
    }

    public Vector3f getHandDir(boolean lefty, float delta) {
        return Maths.quatToDir(getHandRot(lefty, delta));
    }

    public Vector3f getAimDir(Item item, float distance) {
        return getAimDir(getItemHand(item), 1f, distance);
    }

    public Vector3f getAimDir(boolean lefty, float delta, float range) {
        //get the position the entity is looking at
        Vector3f eyePos = getEyePos(delta);
        Vector3f lookDir = getLookDir(delta);

        //find something the entity is looking at within range, otherwise use the look direction
        Pair<Hit, ? extends WorldObject> lookHit = getLookingObject(range);
        Vector3f aimTarget = lookHit != null ? lookHit.first().position() : lookDir.mul(range * 2f).add(eyePos);

        //get the direction from the hand position to the target
        Vector3f handPos = getHandPos(lefty, delta);
        Vector3f aimDir = aimTarget.sub(handPos);

        //if the result is too small, just use the hand direction
        if (aimDir.lengthSquared() < 1f)
            return getHandDir(lefty, delta);

        return aimDir.normalize();
    }

    public Pair<Hit, Terrain> raycastHandTerrain(Item item, float distance) {
        return raycastHandTerrain(getItemHand(item), 1f, distance);
    }

    public Pair<Hit, Terrain> raycastHandTerrain(boolean lefty, float delta, float distance) {
        //prepare positions
        Vector3f pos = getHandPos(lefty, delta);
        Vector3f range = getHandDir(lefty, delta).mul(distance);
        AABB area = new AABB(pos).expand(range);

        //return hit
        return world.raycastTerrain(area, pos, range, t -> t.isSelectable(this));
    }

    public Pair<Hit, Entity> raycastHandEntity(Item item, float distance) {
        return raycastHandEntity(getItemHand(item), 1f, distance);
    }

    public Pair<Hit, Entity> raycastHandEntity(boolean lefty, float delta, float distance) {
        //prepare positions
        Vector3f pos = getHandPos(lefty, delta);
        Vector3f range = getHandDir(lefty, delta).mul(distance);
        AABB area = new AABB(pos).expand(range);

        //return hit
        return world.raycastEntity(area, pos, range, e -> e != this && e != this.riding && e.isTargetable());
    }

    public Pair<Hit, ? extends WorldObject> raycastHand(Item item, float distance) {
        return raycastHand(getItemHand(item), 1f, distance);
    }

    public Pair<Hit, ? extends WorldObject> raycastHand(boolean lefty, float delta, float distance) {
        Pair<Hit, Entity> entityHit = raycastHandEntity(lefty, delta, distance);
        Pair<Hit, Terrain> terrainHit = raycastHandTerrain(lefty, delta, distance);

        if (entityHit != null && (terrainHit == null || entityHit.first().tNear() < terrainHit.first().tNear()))
            return entityHit;

        return terrainHit;
    }

    protected Vector3f getRandomDropDirection(float force) {
        return Maths.rotToDir((float) Math.random() * 30f + 30f, (float) Math.random() * 360f).mul(force);
    }

    protected int dropAllInventory() {
        int count = 0;
        Vector3f originPos = getAABB().getCenter();

        for (int index = 0; index < inventory.getSize(); index++) {
            Item i = inventory.getItem(index);
            if (i == null)
                continue;

            inventory.setItem(index, null);
            i.unselect();

            //drop item
            Vector3f dir = getRandomDropDirection(0.5f);

            ItemEntity entity = new ItemEntity(UUID.randomUUID(), i);
            entity.setPos(originPos);
            entity.setMotion(dir);

            getWorld().addEntity(entity);
            count++;
        }

        return count;
    }
}
