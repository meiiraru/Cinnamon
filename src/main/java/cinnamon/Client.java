package cinnamon;

import cinnamon.events.Await;
import cinnamon.events.Events;
import cinnamon.gui.DebugScreen;
import cinnamon.gui.Screen;
import cinnamon.gui.Toast;
import cinnamon.gui.screens.MainMenu;
import cinnamon.logger.Logger;
import cinnamon.math.MatrixStack;
import cinnamon.math.Timer;
import cinnamon.messages.MessageCategory;
import cinnamon.messages.MessageManager;
import cinnamon.render.Camera;
import cinnamon.render.Window;
import cinnamon.render.batch.VertexConsumer;
import cinnamon.render.framebuffer.Framebuffer;
import cinnamon.render.shader.PostProcess;
import cinnamon.render.texture.AnimatedTexture;
import cinnamon.settings.ArgsOptions;
import cinnamon.settings.Settings;
import cinnamon.sound.SoundManager;
import cinnamon.text.ClickEvent;
import cinnamon.text.Style;
import cinnamon.text.Text;
import cinnamon.utils.SystemMonitor;
import cinnamon.utils.TextureIO;
import cinnamon.utils.Version;
import cinnamon.vr.XrManager;
import cinnamon.vr.XrRenderer;
import cinnamon.world.world.WorldClient;

import java.nio.file.Path;
import java.util.LinkedList;
import java.util.Queue;
import java.util.function.Supplier;

import static cinnamon.events.Events.*;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT;
import static org.lwjgl.opengl.GL11.glClear;

public class Client {

    private static final Client INSTANCE = new Client();
    public static final Logger LOGGER = Logger.getRootLogger();
    public static Supplier<Screen> mainScreen = MainMenu::new;

    private final Queue<Runnable> scheduledTicks = new LinkedList<>();

    private boolean initialized = false;
    public static final int TPS = 20;
    public final Timer timer = new Timer(TPS);
    public long ticks, frames;
    public int fps, ms;
    public int fpsLimit = -1;
    public static final int AFK_TIMEOUT = TPS * 600;
    public int afkTimer = AFK_TIMEOUT;

    public int postProcess = -1;
    public boolean anaglyph3D = false;
    public boolean hideHUD;
    public boolean lockBindings = false;

    //objects
    public MatrixStack matrices = new MatrixStack();
    public Window window;
    public Camera camera = new Camera();
    public Screen screen;
    public WorldClient world;

    private Client() {}

    public void init() {
        //opengl debug info
        LOGGER.info("Welcome to Cinnamon! v%s", Version.CLIENT_VERSION);
        LOGGER.info("OS: %s %s %s", SystemMonitor.OS_NAME, SystemMonitor.OS_VERSION, SystemMonitor.OS_ARCH);
        LOGGER.info("Java: %s %s", SystemMonitor.JAVA_VERSION, SystemMonitor.JAVA_VENDOR);
        LOGGER.info("Renderer: %s", Cinnamon.GPU_DETAILS);
        LOGGER.info("OpenGL Version: %s", Cinnamon.OPENGL_VERSION);
        LOGGER.info("LWJGL Version: %s", SystemMonitor.LWJGL_VERSION);
        LOGGER.info("GLFW Platform: %s", Cinnamon.GLFW_PLATFORM);

        //log supported OpenGL extensions
        LOGGER.debug("Supported OpenGL Extensions:");
        for (String ext : Cinnamon.OPENGL_EXTENSIONS.stream().sorted(String::compareToIgnoreCase).toList())
            LOGGER.debug("\u2022 %s", ext);

        //init settings
        Settings.load();

        //queue window first update
        this.windowResize(window.width, window.height);

        //init open xr
        if (Cinnamon.ENABLE_XR && !ArgsOptions.FORCE_DISABLE_XR.get())
            XrManager.init();

        //register and run init events
        Events.registerClientEvents();
        RESOURCE_INIT.invoker().run();
        CLIENT_INIT.invoker().run();
        initialized = true;

        //open the main menu
        this.setScreen(mainScreen.get());
    }

    public void close() {
        //disconnect();
        if (screen != null) screen.removed();
        SoundManager.free();
        RESOURCE_FREE.invoker().run();
        CLIENT_EXIT.invoker().run();
        initialized = false;
    }

    public static Client getInstance() {
        return INSTANCE;
    }

    // -- events -- //

    public void tick() {
        ticks++;

        if (!XrManager.isInXR() && afkTimer > 0) {
            afkTimer--;
            if (Settings.dynamicFpsLimit.get()) {
                if (afkTimer == AFK_TIMEOUT - TPS * 60)
                    fpsLimit = 30;
                else if (afkTimer == 0)
                    fpsLimit = 10;
            }
        }

        runScheduledTicks();
        //ServerConnection.tick();
        Await.tick();

        SoundManager.tick(camera);
        if (Settings.animTextures.get())
            AnimatedTexture.tickAll(world != null && world.isPaused() ? 1 : 2);

        TICK_BEFORE_WORLD.invoker().run();

        if (world != null)
            world.tick();

        TICK_BEFORE_GUI.invoker().run();

        if (screen != null)
            screen.tick();

        DebugScreen.tick();

        TICK_END.invoker().run();
    }

    private void runScheduledTicks() {
        Runnable toRun;
        while ((toRun = scheduledTicks.poll()) != null)
            toRun.run();
    }

    public void queueTick(Runnable toRun) {
        scheduledTicks.add(toRun);
    }

    public void render() {
        frames++;
        float delta = timer.partialTick();

        matrices.pushMatrix();

        //run render events
        RENDER_BEFORE_WORLD.invoker().run(matrices, delta);

        //render world
        if (world != null)
            world.render(matrices, delta);

        //top of the world
        glClear(GL_DEPTH_BUFFER_BIT);

        //xr GUI transform
        if (XrManager.isInXR())
            XrRenderer.applyGUITransform(matrices);

        //run gui events
        RENDER_BEFORE_GUI.invoker().run(matrices, delta);

        //render screen
        if (this.screen != null)
            screen.render(matrices, window.mouseX, window.mouseY, delta);

        //render toasts
        if (world == null || !hideHUD)
            Toast.renderToasts(matrices, window.getGUIWidth(), window.getGUIHeight(), delta);

        //finish hud
        VertexConsumer.finishAllBatches(camera);

        //apply a global post-process
        if (postProcess != -1)
            PostProcess.apply(PostProcess.EFFECTS[postProcess]);

        //run post-render events
        RENDER_END.invoker().run(matrices, delta);

        //debug hud always on top
        glClear(GL_DEPTH_BUFFER_BIT);
        DebugScreen.render(matrices, delta);

        //finish rendering
        VertexConsumer.finishAllBatches(camera);
        matrices.popMatrix();

        //pop any forgotten matrices
        if (!matrices.isEmpty()) {
            LOGGER.warn("Forgot to pop the matrix stack! - Popping it for you!");
            while (!matrices.isEmpty()) matrices.popMatrix();
        }
    }

    public void setScreen(Screen s) {
        //remove the previous screen
        if (screen != null)
            screen.removed();

        //set the screen
        this.screen = s;

        if (s != null) {
            //init the new screen
            s.init(this, window.getGUIWidth(), window.getGUIHeight());

            //a screen has been added
            screen.added();
            LOGGER.debug("Set screen to \"%s\"", s.getClass().getSimpleName());

            //unlock mouse
            window.unlockMouse();

            //reset player input
            if (world != null)
                world.resetInput();
        } else if (window.lockMouse() && world != null) {
            //no screen, then lock the mouse and reset player input
            world.resetInput();
        }
    }

    public void disconnect() {
        //ClientConnection.disconnect();
        queueTick(() -> {
            if (this.world != null)
                this.world.close();
            this.world = null;
            Toast.clear(Toast.ToastType.WORLD);
            this.setScreen(mainScreen.get());
        });
    }

    public void reloadAssets() {
        queueTick(() -> {
            RESOURCE_FREE.invoker().run();
            RESOURCE_INIT.invoker().run();
            Toast.clearAll();
            Toast.addToast(Text.translated("debug.assets_reloaded"));
        });
    }

    public boolean isInitialized() {
        return initialized;
    }

    public void resetAFKTimer() {
        afkTimer = AFK_TIMEOUT;
        fpsLimit = -1;
    }

    // -- glfw events -- //

    // -- window events -- //

    public void windowMove(int x, int y) {
        window.updatePos(x, y);
        WINDOW_MOVE.invoker().run(x, y);
    }

    public void windowResize(int width, int height) {
        if (width <= 0 || height <= 0)
            return;

        window.updateSize(width, height, Settings.guiScale.get(), false);
        Framebuffer.DEFAULT_FRAMEBUFFER.resize(window.width, window.height);

        if (world != null)
            world.onWindowResize(window.width, window.height);

        queueTick(() -> {
            if (camera != null)
                camera.updateProjMatrix(window.scaledWidth, window.scaledHeight, Settings.fov.get());

            if (screen != null)
                screen.resize(window.scaledWidth, window.scaledHeight);
        });

        WINDOW_RESIZE.invoker().run(window.width, window.height);
    }

    public void windowFocused(boolean focused) {
        if (!focused && this.fpsLimit < 0 && Settings.dynamicFpsLimit.get() && !XrManager.isInXR())
            this.fpsLimit = 30;

        window.updateFocus(focused);

        if (screen != null) {
            screen.windowFocused(focused);
        } else if (world != null && !focused && !XrManager.isInXR()) {
            world.pause();
        }

        WINDOW_FOCUSED.invoker().run(focused);
    }

    public void filesDropped(String[] files) {
        if (screen != null)
            screen.filesDropped(files);

        FILES_DROPPED.invoker().run(files);
    }

    // -- keyboard events -- //

    public void keyPress(int key, int scancode, int action, int mods) {
        resetAFKTimer();
        window.updateModsMask(mods);

        if (!lockBindings && DebugScreen.keyPress(key, scancode, action, mods))
            return;

        if (!lockBindings && action == GLFW_PRESS) {
            switch (key) {
                case GLFW_KEY_F1 -> hideHUD = !hideHUD;
                case GLFW_KEY_F2 -> {
                    Path p = TextureIO.screenshot(window.width, window.height);
                    if (p != null) {
                        Toast.addToast(Text.of("Screenshot Taken!"));
                        MessageManager.addMessage(
                                Text.of("Screenshot saved to: ")
                                        .withStyle(Style.EMPTY.color(0xFFFFFFFF).italic(false))
                                        .append(Text.of(p.normalize().toAbsolutePath())
                                                .withStyle(Style.EMPTY.underlined(true).clickEvent(new ClickEvent.OpenFile(p)))),
                                MessageCategory.SYSTEM, null
                        );
                    }
                }
                case GLFW_KEY_F9 -> {
                    boolean shift = (mods & GLFW_MOD_SHIFT) != 0;
                    if (postProcess == -1)
                        postProcess = shift ? PostProcess.EFFECTS.length - 1 : 0;
                    else if ((postProcess == 0 && shift) || (postProcess == PostProcess.EFFECTS.length - 1 && !shift))
                        postProcess = -1;
                    else
                        postProcess += shift ? -1 : 1;
                }
                case GLFW_KEY_F10 -> anaglyph3D = !anaglyph3D;
                case GLFW_KEY_F11 -> window.toggleFullScreen();
                case GLFW_KEY_ENTER -> {if ((mods & GLFW_MOD_ALT) != 0) window.toggleFullScreen();}
            }
        }

        if (screen != null) {
            screen.keyPress(key, scancode, action, mods);
        } else if (world != null) {
            world.keyPress(key, scancode, action, mods);
        }

        KEY_PRESS.invoker().run(key, scancode, action, mods);
    }

    public void charTyped(char c, int mods) {
        window.updateModsMask(mods);

        if (DebugScreen.charTyped(c, mods))
            return;

        if (screen != null)
            screen.charTyped(c, mods);

        CHAR_TYPED.invoker().run(c, mods);
    }

    // -- mouse events -- //

    public void mousePress(int button, int action, int mods) {
        resetAFKTimer();
        window.updateModsMask(mods);

        if (DebugScreen.isActive() && DebugScreen.mousePress(button, action, mods))
            return;
        if (screen != null)
            screen.mousePress(button, action, mods);
        else if (world != null)
            world.mousePress(button, action, mods);

        MOUSE_PRESS.invoker().run(button, action, mods);
    }

    public void mouseMove(double x, double y) {
        if (window.focused)
            resetAFKTimer();

        window.updateMosuePos(x, y);

        if (screen != null) {
            screen.mouseMove(window.mouseX, window.mouseY);
        } else if (world != null) {
            world.mouseMove(x, y);
        }

        MOUSE_MOVE.invoker().run(x, y);
    }

    public void mouseScroll(double x, double y) {
        resetAFKTimer();

        if (screen != null)
            screen.mouseScroll(x, y);
        else if (world != null)
            world.mouseScroll(x, y);

        MOUSE_SCROLL.invoker().run(x, y);
    }

    // -- xr events -- //

    public void xrButtonPress(int button, boolean pressed, int hand) {
        resetAFKTimer();

        if (screen != null) {
            screen.xrButtonPress(button, pressed, hand);
        } else if (world != null) {
            world.xrButtonPress(button, pressed, hand);
        }

        XR_BUTTON_PRESS.invoker().run(button, pressed, hand);
    }

    public void xrTriggerPress(int button, float value, int hand, float lastValue) {
        resetAFKTimer();

        if (DebugScreen.isActive() && DebugScreen.xrTriggerPress(button, value, hand, lastValue))
            return;
        if (screen != null) {
            screen.xrTriggerPress(button, value, hand, lastValue);
        } else if (world != null) {
            world.xrTriggerPress(button, value, hand, lastValue);
        }

        XR_TRIGGER_PRESS.invoker().run(button, value, hand, lastValue);
    }

    public void xrJoystickMove(float x, float y, int hand, float lastX, float lastY) {
        resetAFKTimer();

        if (screen != null) {
            screen.xrJoystickMove(x, y, hand, lastX, lastY);
        } else if (world != null) {
            world.xrJoystickMove(x, y, hand, lastX, lastY);
        }

        XR_JOYSTICK_MOVE.invoker().run(x, y, hand, lastX, lastY);
    }

    // -- joystick/gamepad events -- //

    public void joystickButtonPress(int button, boolean pressed, int joystick) {
        resetAFKTimer();

        if (screen != null) {
            screen.joystickButtonPress(button, pressed, joystick);
        } else if (world != null) {
            world.joystickButtonPress(button, pressed, joystick);
        }

        JOYSTICK_BUTTON_PRESS.invoker().run(button, pressed, joystick);
    }

    public void joystickAxisMove(int axis, float value, int joystick, float lastValue) {
        resetAFKTimer();

        if (screen != null) {
            screen.joystickAxisMove(axis, value, joystick, lastValue);
        } else if (world != null) {
            world.joystickAxisMove(axis, value, joystick, lastValue);
        }

        JOYSTICK_AXIS_MOVE.invoker().run(axis, value, joystick, lastValue);
    }

    public void joystickHatMove(int hat, byte hatState, int joystick, byte lastValue) {
        resetAFKTimer();

        if (screen != null) {
            screen.joystickHatMove(hat, hatState, joystick, lastValue);
        } else if (world != null) {
            world.joystickHatMove(hat, hatState, joystick, lastValue);
        }

        JOYSTICK_HAT_MOVE.invoker().run(hat, hatState, joystick, lastValue);
    }

    public void gamepadButtonPress(int button, boolean pressed, int joystick) {
        resetAFKTimer();

        if (screen != null) {
            screen.gamepadButtonPress(button, pressed, joystick);
        } else if (world != null) {
            world.gamepadButtonPress(button, pressed, joystick);
        }

        GAMEPAD_BUTTON_PRESS.invoker().run(button, pressed, joystick);
    }

    public void gamepadAxisMove(int axis, float value, int joystick, float lastValue) {
        resetAFKTimer();

        if (screen != null) {
            screen.gamepadAxisMove(axis, value, joystick, lastValue);
        } else if (world != null) {
            world.gamepadAxisMove(axis, value, joystick, lastValue);
        }

        GAMEPAD_AXIS_MOVE.invoker().run(axis, value, joystick, lastValue);
    }
}
