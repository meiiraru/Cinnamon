package cinnamon.world.items;

import cinnamon.gui.Toast;
import cinnamon.math.Curve;
import cinnamon.math.MatrixStack;
import cinnamon.math.collision.Hit;
import cinnamon.model.GeometryHelper;
import cinnamon.registry.ItemModelRegistry;
import cinnamon.render.batch.VertexConsumer;
import cinnamon.text.Text;
import cinnamon.utils.Pair;
import cinnamon.vr.XrManager;
import cinnamon.world.entity.living.LivingEntity;
import cinnamon.world.entity.living.LocalPlayer;
import cinnamon.world.terrain.Terrain;
import cinnamon.world.world.custom.RollerCoasterWorld;
import org.joml.Vector3f;

import java.util.List;

import static cinnamon.Client.LOGGER;

public class CurveMaker extends Item {

    private final Curve curve = new Curve.BSpline().loop(true).steps(4);

    public CurveMaker(int count) {
        super(ItemModelRegistry.CURVE_MAKER.id, count, 1, ItemModelRegistry.CURVE_MAKER.resource);
    }

    @Override
    public Item copy() {
        return new CurveMaker(getCount());
    }

    @Override
    public ItemCategory getCategory() {
        return ItemCategory.TOOL;
    }

    @Override
    public void render(ItemRenderContext context, MatrixStack matrices, float delta) {
        boolean changed = context == ItemRenderContext.HUD;

        if (changed) {
            matrices.pushMatrix();
            matrices.rotateX(-35);
            matrices.rotateY(90);
        }

        super.render(context, matrices, delta);

        if (changed)
            matrices.popMatrix();
    }

    @Override
    public void worldRender(MatrixStack matrices, float delta) {
        super.worldRender(matrices, delta);

        //control points
        float s = 0.25f;
        for (Vector3f vec : curve.getControlPoints())
            VertexConsumer.WORLD_MAIN_EMISSIVE.consume(GeometryHelper.box(matrices, vec.x - s, vec.y - s, vec.z - s, vec.x + s, vec.y + s, vec.z + s, 0xFFFFFFFF));

        //curves
        renderCurve(matrices, curve.getInternalCurve(), 0xFF8888FF);
        renderCurve(matrices, curve.getExternalCurve(), 0xFF8888FF);
        renderCurve(matrices, curve.getCurve(), 0xFFFFFFFF);
    }

    private Vector3f getPos(LivingEntity source) {
        if (source instanceof LocalPlayer && XrManager.isInXR())
            return source.getHandDir(this).mul(0.5f).add(source.getHandPos(this));

        Pair<Hit, Terrain> terrain = source.getLookingTerrain(source.getPickRange());
        if (terrain != null)
            return terrain.first().position();

        return source.getLookDir().mul(source.getPickRange()).add(source.getEyePos());
    }

    private static void renderCurve(MatrixStack matrices, List<Vector3f> curve, int color) {
        int size = curve.size();
        for (int i = 0; i < size - 1; i++) {
            Vector3f a = curve.get(i);
            Vector3f b = curve.get(i + 1);
            VertexConsumer.WORLD_MAIN.consume(GeometryHelper.line(matrices, a.x, a.y, a.z, b.x, b.y, b.z, 0.02f, color));
        }
    }

    @Override
    public boolean fire() {
        boolean wasFiring = isFiring();
        super.fire();

        if (!wasFiring && isFiring()) {
            Vector3f pos = getPos(getSource());
            curve.addPoint(pos.x, pos.y, pos.z);
        }

        return true;
    }

    @Override
    public boolean use() {
        boolean wasUsing = isUsing();
        super.use();
        boolean trigger = !wasUsing && isUsing();

        if (!trigger || !(getSource().getWorld() instanceof RollerCoasterWorld rc))
            return true;

        try {
            rc.setCurve(this.curve);
            curve.clear();
        } catch (Exception e) {
            LOGGER.error("", e);
            Toast.addToast(Text.of(e.getMessage())).type(Toast.ToastType.ERROR);
        }

        return true;
    }

    @Override
    public void unselect() {
        super.unselect();
        curve.clear();
    }

    public Object getCountText() {
        return "\u256C";
    }
}
