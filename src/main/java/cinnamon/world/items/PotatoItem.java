package cinnamon.world.items;

import cinnamon.registry.ItemModelRegistry;
import cinnamon.world.entity.living.LivingEntity;
import cinnamon.world.entity.projectile.Potato;

import java.util.UUID;

public class PotatoItem extends Item {

    public PotatoItem(int count) {
        super(ItemModelRegistry.POTATO.id, count, 99, ItemModelRegistry.POTATO.resource);
    }

    @Override
    public Item copy() {
        return new PotatoItem(getCount());
    }

    @Override
    public ItemCategory getCategory() {
        return ItemCategory.WEAPON;
    }

    @Override
    public boolean fire() {
        boolean wasFiring = isFiring();
        super.fire();

        if (wasFiring || !isFiring())
            return true;

        setCount(getCount() - 1);
        LivingEntity src = getSource();
        Potato potato = new Potato(UUID.randomUUID(), src.getUUID());
        potato.setPos(src.getHandPos(this));
        potato.setMotion(src.getAimDir(this, 20f));
        src.getWorld().addEntity(potato);
        return true;
    }
}
