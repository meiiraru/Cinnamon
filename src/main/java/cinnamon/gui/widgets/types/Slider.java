package cinnamon.gui.widgets.types;

import cinnamon.Client;
import cinnamon.gui.widgets.GUIListener;
import cinnamon.gui.widgets.SelectableWidget;
import cinnamon.math.Maths;
import cinnamon.math.MatrixStack;
import cinnamon.model.GeometryHelper;
import cinnamon.model.Vertex;
import cinnamon.render.Window;
import cinnamon.render.batch.VertexConsumer;
import cinnamon.text.Style;
import cinnamon.text.Text;
import cinnamon.utils.Colors;
import cinnamon.utils.Resource;
import cinnamon.utils.TextUtils;
import cinnamon.utils.UIHelper;
import org.joml.Math;

import java.util.function.BiConsumer;
import java.util.function.BiFunction;

import static org.lwjgl.glfw.GLFW.*;

public class Slider extends SelectableWidget {

    public static final BiFunction<Float, Integer, Text> DEFAULT_TOOLTIP = (f, i) -> Text.of(i);

    private float value = 0f;
    private float clickValue = 0f;
    private int steps = 1;
    private float stepValue = 0.05f;
    private float scrollAmount = 0.05f;
    private int intValue = 0;
    private int min = 0;
    private int max = 100;
    private boolean vertical;
    private Integer color;
    private boolean showTooltip = true;
    private BiFunction<Float, Integer, Text> tooltipFunction = DEFAULT_TOOLTIP;
    private BiConsumer<Float, Integer> changeListener, updateListener;
    private Runnable dragStartListener, dragEndListener;
    private boolean mouseSelected;
    private float animationValue;
    private boolean showCurrentTooltip;
    private boolean previewHoverValue;
    private boolean invertY;
    private boolean warp;
    private boolean allowScroll = true;
    private boolean canRenderSteps = true;

    protected int handleSize = 8;
    protected int anchorX, anchorY;
    protected float anchorValue;

    public Slider(int x, int y, int size) {
        this(x, y, size, 8);
    }

    protected Slider(int x, int y, int width, int height) {
        super(x, y, width, height);
        setValue(0);
    }

    @Override
    public void renderWidget(MatrixStack matrices, int mouseX, int mouseY, float delta) {
        float d = UIHelper.tickDelta(0.4f);
        animationValue = Math.lerp(animationValue, value, d);

        matrices.pushMatrix();

        if (isVertical())
            renderVertical(matrices, mouseX, mouseY, delta);
        else
            renderHorizontal(matrices, mouseX, mouseY, delta);

        matrices.popMatrix();
    }

    protected void renderHorizontal(MatrixStack matrices, int mouseX, int mouseY, float delta) {
        int x = getX();
        int y = getY() + 2;
        int width = getWidth() - 8;
        float val = getAnimationValue();
        int state = getState();

        int left = Math.round((width * val) + 4);
        int right = Math.round((width * (1 - val)) + 4);

        int v = state * 4;

        float d = UIHelper.getDepthOffset();

        //background
        renderHorizontalBackground(matrices, x, y, width, left, right, v);

        //progress
        matrices.translate(0, 0, d);
        renderHorizontalProgress(matrices, x, y, width, left, right);

        //steps
        if (shouldRenderSteps())
            renderSteps(matrices, x, y - 2, width, 4, 8, state * 4f, 16f, state == 1);

        //button
        matrices.translate(0, 0, d);
        renderButton(matrices, x + left - 4, y - 2, state);
    }

    protected void renderHorizontalBackground(MatrixStack matrices, int x, int y, int width, int left, int right, float v) {
        //left
        renderHorizontalBar(matrices, x, y, left, 0f, v, 0xFFFFFFFF);
        //right
        renderHorizontalBar(matrices, x + width + 8 - right, y, right, 8f, v, 0xFFFFFFFF);
    }

    protected void renderHorizontalProgress(MatrixStack matrices, int x, int y, int width, int left, int right) {
        renderHorizontalBar(matrices, x, y, left, 0f, 12f, color == null ? getSkin().getInt("accent_color") : color);
    }

    protected void renderHorizontalBar(MatrixStack matrices, int x, int y, int width, float u, float v, int color) {
        UIHelper.horizontalQuad(VertexConsumer.MAIN, matrices, getSkin().getResource("slider_tex"),
                x, y, width, 4,
                u, v,
                8, 4,
                32, 32,
                color
        );
    }

    protected void renderVertical(MatrixStack matrices, int mouseX, int mouseY, float delta) {
        int x = getX() + 2;
        int y = getY();
        int height = getHeight() - 8;
        float val = getAnimationValue();
        int state = getState();

        int up = Math.round((height * val) + 4);
        int down = Math.round((height * (1 - val)) + 4);

        int u = state * 4 + 16;

        float d = UIHelper.getDepthOffset();

        //background
        renderVerticalBackground(matrices, x, y, height, up, down, u);

        //progress
        matrices.translate(0, 0, d);
        renderVerticalProgress(matrices, x, y, height, up, down);

        //steps
        if (shouldRenderSteps())
            renderSteps(matrices, x - 2, y, height, 8, 4, 24f, state * 4f + 16f, state == 1);

        //button
        matrices.translate(0, 0, d);
        renderButton(matrices, x - 2, y + up - 4, state);
    }

    protected void renderVerticalBackground(MatrixStack matrices, int x, int y, int height, int up, int down, float u) {
        //up
        renderVerticalBar(matrices, x, y, up, u, 0f, 0xFFFFFFFF);
        //down
        renderVerticalBar(matrices, x, y + height + 8 - down, down, u, 8f, 0xFFFFFFFF);
    }

    protected void renderVerticalProgress(MatrixStack matrices, int x, int y, int height, int up, int down) {
        renderVerticalBar(matrices, x, y, up, 28f, 0f, color == null ? getSkin().getInt("accent_color") : color);
    }

    protected void renderVerticalBar(MatrixStack matrices, int x, int y, int height, float u, float v, int color) {
        UIHelper.verticalQuad(VertexConsumer.MAIN, matrices, getSkin().getResource("slider_tex"),
                x, y, 4, height,
                u, v,
                4, 8,
                32, 32,
                color
        );
    }

    protected void renderSteps(MatrixStack matrices, int x, int y, int length, int width, int height, float u, float v, boolean customColor) {
        matrices.translate(0, 0, UIHelper.getDepthOffset());

        boolean vertical = isVertical();
        int color = this.color != null ? this.color : getSkin().getInt("accent_color");
        int x2 = x;
        int y2 = y;

        for (int i = 0; i < steps; i++) {
            int pos = Math.round(length * (stepValue * i) + 4 - 2f);
            if (vertical) y2 = y + pos;
            else x2 = x + pos;

            float u2 = u;
            float v2 = v;
            boolean applyColor = customColor && i <= getStepIndex();

            if (applyColor) {
                if (vertical) v2 = 28f;
                else u2 = 12f;
            }

            Vertex[] vertices = GeometryHelper.quad(
                    matrices, x2, y2, width, height,
                    u2, v2,
                    width, height,
                    32, 32
            );

            if (applyColor) {
                for (Vertex vertex : vertices)
                    vertex.color(color);
            }

            VertexConsumer.MAIN.consume(vertices, getSkin().getResource("slider_tex"));
        }
    }

    protected void renderButton(MatrixStack matrices, int x, int y, int state) {
        //button
        Resource tex = getSkin().getResource("slider_tex");
        Vertex[] vertices = GeometryHelper.quad(
                matrices, x, y, 8, 8,
                Math.min(state, 1) * 8, 24f,
                8, 8,
                32, 32
        );

        if (isActive()) {
            int color = this.color != null ? this.color : getSkin().getInt("accent_color");
            for (Vertex vertex : vertices)
                vertex.color(color);
        }

        VertexConsumer.MAIN.consume(vertices, tex);

        //hover overlay
        if (state == 2) {
            matrices.translate(0, 0, UIHelper.getDepthOffset());
            VertexConsumer.MAIN.consume(GeometryHelper.quad(
                    matrices, x, y, 8, 8,
                    16f, 24f,
                    8, 8,
                    32, 32
            ), tex);
        }
    }

    @Override
    public GUIListener mousePress(int button, int action, int mods) {
        boolean wasSelected = mouseSelected;
        mouseSelected = isActive() && isHovered() && action == GLFW_PRESS && button == GLFW_MOUSE_BUTTON_1;
        Window w = Client.getInstance().window;

        if (mouseSelected) {
            if (dragStartListener != null)
                dragStartListener.run();

            clickValue = value;

            if (updateValueOnClick())
                updatePercentage(getValueAtMouse(w.mouseX, w.mouseY));

            anchorX = w.mouseX;
            anchorY = w.mouseY;
            anchorValue = getPercentage();

            return this;
        } else {
            updateHover(w.mouseX, w.mouseY);
            if (wasSelected) {
                setPercentage(value); //just call the update to run the listeners
                if (dragEndListener != null)
                    dragEndListener.run();
                return this;
            }
        }

        return super.mousePress(button, action, mods);
    }

    @Override
    public GUIListener mouseMove(int x, int y) {
        showCurrentTooltip = false;

        if (this.mouseSelected) {
            int delta;
            int size;

            if (isVertical()) {
                delta = y - anchorY;
                size = getHeight() - handleSize;
            } else {
                delta = x - anchorX;
                size = getWidth() - handleSize;
            }

            updatePercentage(anchorValue + (float) delta / size);
            return this;
        }

        return super.mouseMove(x, y);
    }

    @Override
    public GUIListener mouseScroll(double x, double y) {
        if (isActive() && isHovered() && allowScroll()) {
            return forceScroll(x, y);
        }
        return super.mouseScroll(x, y);
    }

    public GUIListener forceScroll(double x, double y) {
        showCurrentTooltip = true;
        float val = steps == 1 ? scrollAmount : stepValue;
        float xx = (float) Math.signum(x) * val;
        float yy = (float) Math.signum(invertY ? -y : y) * val;
        setPercentage(value + xx + yy);
        return this;
    }

    @Override
    public GUIListener keyPress(int key, int scancode, int action, int mods) {
        if (isActive() && isHoveredOrFocused()) {
            switch (key) {
                case GLFW_KEY_LEFT -> {return selectNext(true, action, mods);}
                case GLFW_KEY_RIGHT -> {return selectNext(false, action, mods);}
                case GLFW_KEY_DOWN, GLFW_KEY_PAGE_DOWN -> {return selectNext(!invertY, action, mods);}
                case GLFW_KEY_UP, GLFW_KEY_PAGE_UP -> {return selectNext(invertY, action, mods);}
                case GLFW_KEY_HOME -> {updateValue(min); return this;}
                case GLFW_KEY_END -> {updateValue(max); return this;}
                case GLFW_KEY_ESCAPE -> {
                    if (mouseSelected) {
                        mouseSelected = false;
                        updatePercentage(clickValue);
                        if (dragEndListener != null)
                            dragEndListener.run();
                        return this;
                    }
                }
            }
        }

        return super.keyPress(key, scancode, action, mods);
    }

    protected Slider selectNext(boolean backwards, int action, int mods) {
        showCurrentTooltip = true;

        if (action == GLFW_RELEASE) {
            setPercentage(value);
            return this;
        }

        if (steps == 1) {
            boolean shift = (mods & GLFW_MOD_SHIFT) != 0;
            boolean ctrl = (mods & GLFW_MOD_CONTROL) != 0;
            int amount = shift || ctrl ? Math.max(getMax() / (shift ? 10 : 50), 1) : 1;
            updateValue(intValue + (backwards ? -amount : amount));
        } else {
            updatePercentage(value + (backwards ? -stepValue : stepValue));
        }

        return this;
    }

    public int getValue() {
        return this.intValue;
    }

    public void setValue(int value) {
        this.setPercentage(Maths.ratio(value, min, max));
    }

    public void updateValue(int value) {
        this.updatePercentage(Maths.ratio(value, min, max));
    }

    public float getPercentage() {
        return value;
    }

    public void setPercentage(float value) {
        updatePercentage(value);

        if (changeListener != null)
            changeListener.accept(this.value, this.intValue);
    }

    public void updatePercentage(float value) {
        //update value
        value = snapToClosestStep(value);
        value = warp ? Maths.clampWarp(value, 0f, 1f) : Maths.clamp(value, 0f, 1f);

        if (this.value == value)
            return;

        this.value = value;
        this.intValue = Math.round(Math.lerp(min, max, value));

        if (showTooltip)
            super.setTooltip(tooltipFunction.apply(this.value, this.intValue));

        if (updateListener != null)
            updateListener.accept(this.value, this.intValue);
    }

    protected float snapToClosestStep(float value) {
        if (steps == 1)
            return value;

        int mul = Math.round((value - min) / stepValue);
        return stepValue * mul + min;
    }

    public boolean isVertical() {
        return vertical;
    }

    public void setVertical(boolean vertical) {
        if (this.vertical != vertical) {
            setDimensions(getHeight(), getWidth());
            this.vertical = vertical;
        }
    }

    public int getStepCount() {
        return steps;
    }

    public void setStepCount(int steps) {
        this.steps = Math.max(steps, 1);
        this.stepValue = this.steps > 1 ? (1f / (this.steps - 1)) : 0.05f;
        setPercentage(value);
    }

    public int getMin() {
        return min;
    }

    public void setMin(int min) {
        this.min = min;
        updateValue(intValue);
    }

    public int getMax() {
        return max;
    }

    public void setMax(int max) {
        this.max = max;
        updateValue(intValue);
    }

    public Integer getColor() {
        return color;
    }

    public void setColor(Colors color) {
        this.setColor(color.argb);
    }

    public void setColor(Integer color) {
        this.color = color;
    }

    public boolean hasValueTooltip() {
        return showTooltip;
    }

    public void showValueTooltip(boolean bool) {
        showTooltip = bool;
        if (!showTooltip) super.setTooltip(null);
    }

    public void setTooltipFunction(BiFunction<Float, Integer, Text> tooltipFunction) {
        this.tooltipFunction = tooltipFunction;
        super.setTooltip(tooltipFunction.apply(this.value, this.intValue));
    }

    @Override
    public void setTooltip(Text tooltip) {
        showValueTooltip(false);
        super.setTooltip(tooltip);
    }

    public void setChangeListener(BiConsumer<Float, Integer> changeListener) {
        this.changeListener = changeListener;
    }

    public void setUpdateListener(BiConsumer<Float, Integer> updateListener) {
        this.updateListener = updateListener;
    }

    public void setDragStartListener(Runnable dragStartListener) {
        this.dragStartListener = dragStartListener;
    }

    public void setDragEndListener(Runnable dragEndListener) {
        this.dragEndListener = dragEndListener;
    }

    public float getAnimationValue() {
        return animationValue;
    }

    public int getStepIndex() {
        return steps == 1 ? intValue : Math.round(value / stepValue);
    }

    public boolean isDragged() {
        return mouseSelected;
    }

    public void setScrollAmount(float scrollAmount) {
        this.scrollAmount = scrollAmount;
    }

    public boolean isHandleHovered() {
        if (!super.isHovered())
            return false;

        Window w = Client.getInstance().window;
        if (isVertical()) {
            int y = getY() + Math.round((getHeight() - handleSize) * getPercentage());
            return w.mouseY >= y && w.mouseY < y + handleSize;
        } else {
            int x = getX() + Math.round((getWidth() - handleSize) * getPercentage());
            return w.mouseX >= x && w.mouseX < x + handleSize;
        }
    }

    protected float getValueAtMouse(int mouseX, int mouseY) {
        int pos;
        int size;

        if (isVertical()) {
            pos = mouseY - getY() - handleSize / 2;
            size = getHeight() - handleSize;
        } else {
            pos = mouseX - getX() - handleSize / 2;
            size = getWidth() - handleSize;
        }

        float value = (float) pos / size;
        value = snapToClosestStep(value);
        return Maths.clamp(value, 0f, 1f);
    }

    protected boolean updateValueOnClick() {
        return true;
    }

    public void invertY(boolean invert) {
        this.invertY = invert;
    }

    public void setPreviewHoverValueTooltip(boolean bool) {
        this.previewHoverValue = bool;
    }

    public void setWarp(boolean warp) {
        this.warp = warp;
    }

    public void setAllowScroll(boolean allowScroll) {
        this.allowScroll = allowScroll;
    }

    public boolean allowScroll() {
        return allowScroll;
    }

    public void setCanRenderSteps(boolean canRenderSteps) {
        this.canRenderSteps = canRenderSteps;
    }

    public boolean shouldRenderSteps() {
        return canRenderSteps && steps > 1;
    }

    @Override
    public void renderTooltip(MatrixStack matrices, int mouseX, int mouseY, float delta) {
        if (!showTooltip || !isHovered()) {
            super.renderTooltip(matrices, mouseX, mouseY, delta);
            return;
        }

        //grab text
        Window window = Client.getInstance().window;
        float value = showCurrentTooltip || !previewHoverValue ? getAnimationValue() : getValueAtMouse(window.mouseX, window.mouseY);
        Text tooltip = tooltipFunction.apply(value, Math.round(Math.lerp(min, max, value)));

        if (tooltip == null)
            return;

        //style
        tooltip = Text.empty().withStyle(Style.EMPTY.guiSkin(getSkinRes())).append(tooltip);

        //dimensions
        int w = TextUtils.getWidth(tooltip);
        int h = TextUtils.getHeight(tooltip);

        int wx = getX();
        int wy = getY();
        int cx = getCenterX();
        int cy = getCenterY();

        int screenW = window.getGUIWidth();
        int screenH = window.getGUIHeight();

        float targetWidth = (screenW - 8) * 0.75f;
        if (w > targetWidth) {
            tooltip = TextUtils.join(TextUtils.warpToWidth(tooltip, targetWidth));
            w = TextUtils.getWidth(tooltip);
            h = TextUtils.getHeight(tooltip);
        }

        int b = getSkin().getInt("tooltip_border");

        if (isVertical()) {
            int animY = Math.round((getHeight() - handleSize) * value) + handleSize / 2;
            boolean left = false;
            int x = wx + getWidth() + b + 4;
            int y = wy - h / 2 + animY;

            //boundaries test
            if (x + w + b > screenW && cx > screenW / 2) {
                x = wx - w - b - 4;
                left = true;
            }
            x = Maths.clamp(x, b, screenW - w - b);
            y = Maths.clamp(y, b, screenH - h - b);

            //render
            UIHelper.renderTooltip(matrices, x, y, w, h, cx, wy + animY, (byte) (left ? 1 : 0), tooltip, getSkin());
        } else {
            int animX = Math.round((getWidth() - handleSize) * value) + handleSize / 2;
            boolean bottom = false;
            int x = wx - w / 2 + animX;
            int y = wy - h - b - 4;

            //boundaries test
            if (y < b && cy < screenH / 2) {
                y = wy + (int) getSkin().getFont().lineHeight + b + 4;
                bottom = true;
            }
            x = Maths.clamp(x, b, screenW - w - b);
            y = Maths.clamp(y, b, screenH - h - b);

            //render
            UIHelper.renderTooltip(matrices, x, y, w, h, wx + animX, cy, (byte) (bottom ? 3 : 2), tooltip, getSkin());
        }
    }
}
