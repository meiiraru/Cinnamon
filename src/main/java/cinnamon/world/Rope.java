package cinnamon.world;

import cinnamon.math.Maths;
import cinnamon.math.MatrixStack;
import cinnamon.model.GeometryHelper;
import cinnamon.render.Camera;
import cinnamon.render.DebugRenderer;
import cinnamon.render.batch.VertexConsumer;
import cinnamon.utils.ColorUtils;
import org.joml.Math;
import org.joml.Vector3f;

public class Rope extends WorldObject {

    private final Vector3f endPos = new Vector3f();
    private int segments;
    private float stiffness;

    private boolean removed;
    private boolean visible = true;
    private float width = 0.05f;
    private float droop = 0.5f;
    private int renderMode = 1;
    private int color = 0x000000;

    public Rope(Vector3f startPos, Vector3f endPos, int segments, float stiffness) {
        this(startPos.x, startPos.y, startPos.z, endPos.x, endPos.y, endPos.z, segments, stiffness);
    }

    public Rope(float startX, float startY, float startZ, float endX, float endY, float endZ, int segments, float stiffness) {
        getTransform().setPos(startX, startY, startZ);
        this.endPos.set(endX, endY, endZ);
        this.segments = segments;
        this.stiffness = stiffness;
    }

    @Override
    public void render(Camera camera, MatrixStack matrices, float delta) {
        float w = getWidth();
        int color = getColor() | 0xFF000000;
        boolean box = getRenderMode() != 1;

        Vector3f a = getTransform().getPos();
        Vector3f b = getEndPos();

        int segs = Math.max(1, this.segments);
        float sag = getSag(a, b);

        //fast path
        if (segs == 1 || sag <= 0.0001f) {
            VertexConsumer.WORLD_MAIN.consume(GeometryHelper.line(
                    matrices,
                    a.x, a.y, a.z,
                    endPos.x, endPos.y, endPos.z,
                    w, box, color
            ));
            return;
        }

        Vector3f tempOld = new Vector3f(a);
        float dt = (this.world.getTime() + delta);

        for (int i = 1; i <= segs; i++) {
            float t = (float) i / segs;
            float curve = 4f * t * (1f - t); //0 at ends, 1 at midpoint

            Vector3f tempCurr = Maths.lerp(a, b, t);
            tempCurr.y -= sag * curve;

            //small wind sway in the x and z directions
            float sway = curve * 0.15f;
            tempCurr.x += Math.sin((dt + i + tempCurr.x) * 0.05f) * sway;
            tempCurr.z += Math.cos((dt + i + tempCurr.z) * 0.05f) * sway;

            VertexConsumer.WORLD_MAIN.consume(GeometryHelper.line(
                    matrices,
                    tempOld.x, tempOld.y, tempOld.z,
                    tempCurr.x, tempCurr.y, tempCurr.z,
                    w, box, color
            ));

            tempOld.set(tempCurr);
        }
    }

    protected float getSag(Vector3f startPos, Vector3f endPos) {
        float slack = Math.max(0f, 1f - getStiffness());
        if (slack <= 0f)
            return 0f;

        //scale sag by distance between endpoints
        float distance = startPos.distance(endPos);
        return distance * slack * getDroop();
    }

    public void renderDebugHitbox(MatrixStack matrices, float delta) {
        //aabb area
        DebugRenderer.renderAABB(matrices, getAABB(), 0xFFFFFFFF);
    }

    public float getRenderDistance() {
        return 96f * 96f;
    }

    @Override
    public boolean shouldRender(Camera camera) {
        return !isRemoved() && isVisible() && camera.getPos().distanceSquared(getTransform().getPos()) <= getRenderDistance() && super.shouldRender(camera);
    }

    @Override
    public void calculateBounds() {
        Vector3f a = getTransform().getPos();
        Vector3f b = getEndPos();

        float sag = getSag(a, b);
        float minY = Math.min(a.y, b.y) - sag;
        float maxY = Math.max(a.y, b.y);

        getAABB().set(a.x, minY, a.z, b.x, maxY, b.z);
    }

    public boolean isRemoved() {
        return removed;
    }

    public void remove() {
        removed = true;
    }

    public Rope setEndPos(Vector3f endPos) {
        return this.setEndPos(endPos.x, endPos.y, endPos.z);
    }

    public Rope setEndPos(float x, float y, float z) {
        this.endPos.set(x, y, z);
        calculateBounds();
        return this;
    }

    public Vector3f getEndPos() {
        return endPos;
    }

    public Rope setColor(Vector3f color) {
        return this.setColor(color.x, color.y, color.z);
    }

    public Rope setColor(float r, float g, float b) {
        return this.setColor(ColorUtils.rgbToInt(r, g, b));
    }

    public Rope setColor(int hex) {
        this.color = hex;
        return this;
    }

    public int getColor() {
        return color;
    }

    public Rope setSegments(int segments) {
        this.segments = segments;
        return this;
    }

    public int getSegments() {
        return segments;
    }

    public Rope setStiffness(float stiffness) {
        this.stiffness = stiffness;
        calculateBounds();
        return this;
    }

    public float getStiffness() {
        return stiffness;
    }

    public Rope setWidth(float width) {
        this.width = width;
        return this;
    }

    public float getWidth() {
        return width;
    }

    public Rope setDroop(float droop) {
        this.droop = droop;
        return this;
    }

    public float getDroop() {
        return droop;
    }

    public Rope setVisible(boolean visible) {
        this.visible = visible;
        return this;
    }

    public boolean isVisible() {
        return visible;
    }

    public Rope setRenderMode(int renderMode) {
        this.renderMode = renderMode;
        return this;
    }

    public int getRenderMode() {
        return renderMode;
    }

    @Override
    public RopeType getType() {
        return RopeType.ROPE;
    }

    public enum RopeType {
        ROPE,
        CHAIN
    }
}
