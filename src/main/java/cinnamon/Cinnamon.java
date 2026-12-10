package cinnamon;

import cinnamon.input.JoystickManager;
import cinnamon.logger.LoggerConfig;
import cinnamon.render.Window;
import cinnamon.render.framebuffer.Framebuffer;
import cinnamon.render.shader.PostProcess;
import cinnamon.settings.ArgsOptions;
import cinnamon.settings.Settings;
import cinnamon.utils.CrashHandler;
import cinnamon.utils.FileDialog;
import cinnamon.utils.Resource;
import cinnamon.vr.XrManager;
import org.joml.Math;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWDropCallback;
import org.lwjgl.glfw.GLFWErrorCallback;
import org.lwjgl.glfw.GLFWVidMode;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.Platform;

import java.util.HashSet;
import java.util.Set;

import static cinnamon.Client.LOGGER;
import static org.lwjgl.glfw.Callbacks.glfwFreeCallbacks;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL14.glBlendFuncSeparate;
import static org.lwjgl.opengl.GL30.GL_NUM_EXTENSIONS;
import static org.lwjgl.opengl.GL30.glGetStringi;
import static org.lwjgl.opengl.GL32.GL_TEXTURE_CUBE_MAP_SEAMLESS;
import static org.lwjgl.system.MemoryUtil.NULL;

public class Cinnamon {

    //window settings
    public static int WIDTH = 854, HEIGHT = 480;
    public static String TITLE = "Cinnamon";
    public static String NAMESPACE = "cinnamon";
    public static Resource ICON = new Resource("textures/icon.png");
    public static boolean ENABLE_XR = false;

    //system properties
    public static final Platform PLATFORM = Platform.get();
    public static final Set<String> OPENGL_EXTENSIONS = new HashSet<>();
    public static String GPU_DETAILS = "";
    public static String OPENGL_VERSION = "";
    public static String GLFW_PLATFORM = "";
    public static boolean INITIALIZED = false;

    public static void main(String... args) {
        new Cinnamon(args).run();
    }

    public Cinnamon(String... args) {
        //initialize the global crash handler
        CrashHandler.init();

        //parse command line arguments
        ArgsOptions.parse(args);

        //initiate logger
        LoggerConfig.initialize();

        //render doc
        String doc = ArgsOptions.RENDER_DOC.get();
        if (!doc.isBlank()) {
            LOGGER.info("Loading render doc: %s", doc);
            System.load(doc);
        }
    }

    public void run() {
        try {
            init();
            loop();
            close();
        } catch (Throwable t) {
            CrashHandler.handleCrash(Thread.currentThread(), t);
        }
    }

    private void init() {
        //init the client instance
        Client client = Client.getInstance();

        //error callback
        GLFWErrorCallback.createPrint(System.err).set();

        //glfw platform
        String glfwPlatform = ArgsOptions.FORCE_GLFW_PLATFORM.get();
        if (!glfwPlatform.isBlank()) {
            try {
                glfwInitHint(GLFW.GLFW_PLATFORM, GLFW.class.getField("GLFW_PLATFORM_" + glfwPlatform.toUpperCase()).getInt(null));
            } catch (Exception ignored) {}
        }

        //init GLFW
        if (!glfwInit())
            throw new IllegalStateException("Unable to initialize GLFW");

        //grab platform
        switch (glfwGetPlatform()) {
            case GLFW_PLATFORM_WIN32   -> GLFW_PLATFORM = "Win32";
            case GLFW_PLATFORM_COCOA   -> GLFW_PLATFORM = "Cocoa";
            case GLFW_PLATFORM_X11     -> GLFW_PLATFORM = "X11";
            case GLFW_PLATFORM_WAYLAND -> GLFW_PLATFORM = "Wayland";
            default -> GLFW_PLATFORM = "Other";
        }

        //create window parameters
        int width = WIDTH;
        int height = HEIGHT;

        //try to create the desired OpenGL 4.6 context
        glfwWindowHint(GLFW_CLIENT_API, GLFW_OPENGL_API);
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 4);
        glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 6);
        glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE);
        long window = glfwCreateWindow(width, height, TITLE, NULL, NULL);

        //if failed, try to create the minimum supported OpenGL 4.3 context
        if (window == NULL) {
            LOGGER.warn("Failed to create OpenGL 4.6 context, using OpenGL 4.3 context instead");
            glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 4);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3);
            window = glfwCreateWindow(width, height, TITLE, NULL, NULL);
        }

        //no window could be created - exit with error
        if (window == NULL)
            throw new RuntimeException("Failed to create the GLFW window, OpenGL 4.3 or higher is required");

        //store the window and set its icon
        client.window = new Window(window, width, height);
        client.window.setIcon(ICON);

        //make the OpenGL context current
        glfwMakeContextCurrent(window);

        //vsync
        glfwSwapInterval(0);

        //set window size and position
        glfwSetWindowSizeLimits(window, 320, 240, GLFW_DONT_CARE, GLFW_DONT_CARE);

        long primaryMonitor = glfwGetPrimaryMonitor();
        GLFWVidMode vidMode = glfwGetVideoMode(primaryMonitor);
        if (vidMode != null) {
            int[] x = new int[1], y = new int[1];
            glfwGetMonitorPos(primaryMonitor, x, y);

            int ww = vidMode.width();
            int wh = vidMode.height();
            width = Math.min(width, ww);
            height = Math.min(height, wh);

            client.window.setSize(width, height);
            client.window.setPos(x[0] + (ww - width) / 2, y[0] + (wh - height) / 2);
        }

        //and then show the window
        glfwShowWindow(window);
        glfwRequestWindowAttention(window);

        //register input callbacks
        glfwSetKeyCallback(window, (win, key, scancode, action, mods) -> client.keyPress(key, scancode, action, mods));
        glfwSetCharModsCallback(window, (win, key, mods) -> {
            for (char c : Character.toChars(key))
                client.charTyped(c, mods);
        });
        glfwSetMouseButtonCallback(window, (win, button, action, mods) -> client.mousePress(button, action, mods));
        glfwSetCursorPosCallback(window, (win, x, y) -> client.mouseMove(x, y));
        glfwSetScrollCallback(window, (win, x, y) -> client.mouseScroll(x, y));
        glfwSetWindowPosCallback(window, (win, x, y) -> client.windowMove(x, y));
        glfwSetWindowSizeCallback(window, (win, w, h) -> client.windowResize(w, h));
        glfwSetWindowFocusCallback(window, (win, focused) -> client.windowFocused(focused));
        glfwSetDropCallback(window, (win, count, names) -> {
            String[] nameArray = new String[count];
            for (int i = 0; i < count; i++)
                nameArray[i] = GLFWDropCallback.getName(names, i).replaceAll("\\\\", "/");
            client.filesDropped(nameArray);
        });
        glfwSetJoystickCallback(JoystickManager::joystickConnectEvent);

        //finishes the initialization process
        GL.createCapabilities();

        //save detected extensions
        int numExt = glGetInteger(GL_NUM_EXTENSIONS);
        for (int i = 0; i < numExt; i++)
            OPENGL_EXTENSIONS.add(glGetStringi(GL_EXTENSIONS, i));

        GPU_DETAILS = glGetString(GL_RENDERER);
        OPENGL_VERSION = glGetString(GL_VERSION);

        //init the client
        INITIALIZED = true;
        client.init();
    }

    private void loop() {
        Client client = Client.getInstance();
        long window = client.window.getHandle();

        //flags
        glEnable(GL_CULL_FACE);
        glEnable(GL_TEXTURE_CUBE_MAP_SEAMLESS);

        glEnable(GL_BLEND);
        glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA);

        glEnable(GL_DEPTH_TEST);
        glDepthFunc(GL_LEQUAL);

        glLineWidth(2.5f);

        //fps count
        double prevSecond = glfwGetTime();
        int fps = 0;
        double ms = 0d;
        boolean showInWindow = ArgsOptions.WINDOW_TITLE_FPS.get();

        //render loop
        while (!glfwWindowShouldClose(window)) {
            double frameStartTime = glfwGetTime();

            //fps counter
            if (frameStartTime - prevSecond >= 1) {
                client.fps = fps;
                client.ms = fps > 0 ? (int) (ms / fps) : 0; //average ms per second
                fps = 0;
                ms = 0d;
                prevSecond = frameStartTime;
                if (showInWindow)
                    client.window.setTitle(TITLE + " | " + client.fps + " fps @ " + client.ms + " ms");
            }

            //process input events
            glfwPollEvents();
            JoystickManager.poll();

            //tick client
            int ticksToUpdate = client.timer.update();
            for (int j = 0; j < Math.min(20, ticksToUpdate); j++)
                client.tick();

            //render client
            if (!XrManager.render(client::render)) {
                Framebuffer.DEFAULT_FRAMEBUFFER.useClear();
                Framebuffer.DEFAULT_FRAMEBUFFER.adjustViewPort();
                client.render();
            }

            //end render
            PostProcess.finishFrame();
            Framebuffer.DEFAULT_FRAMEBUFFER.blit(0);
            glfwSwapBuffers(window);

            //ms counter
            double frameEndTime = glfwGetTime();
            double frameDuration = frameEndTime - frameStartTime;
            ms += frameDuration * 1000;
            fps++;

            //limit fps
            int frameCap = Settings.fpsLimit.get();
            int clientCap = client.fpsLimit;
            if (frameCap > 0 || clientCap > 0) {
                int cap = frameCap > 0 && clientCap > 0 ? Math.min(frameCap, clientCap) : Math.max(frameCap, clientCap);
                double targetDuration = 1d / cap;

                if (frameDuration < targetDuration) {
                    double timeRemaining = targetDuration - frameDuration;
                    //coarse sleep
                    if (timeRemaining > 0.0015d) {
                        try {
                            long sleepMs = (long) ((timeRemaining - 0.001d) * 1000);
                            if (sleepMs > 0)
                                Thread.sleep(sleepMs);
                        } catch (InterruptedException e) {
                            LOGGER.warn("Thread interrupted during coarse sleep", e);
                        }
                    }

                    //precise spin wait
                    while (glfwGetTime() - frameStartTime < targetDuration)
                        Thread.onSpinWait();
                }
            }
        }
    }

    private void close() {
        glFinish();

        //close client
        Client client = Client.getInstance();
        client.close();
        LOGGER.info("Now leaving... bye!");

        //close xr
        XrManager.close();

        //close joystick manager
        JoystickManager.close();

        //close the file dialog
        FileDialog.close();

        //free the window callbacks and destroy the window
        long window = client.window.getHandle();
        glfwFreeCallbacks(window);
        glfwDestroyWindow(window);

        //terminate GLFW and free the error callback
        glfwTerminate();
        glfwSetErrorCallback(null).free();

        //close program
        System.exit(0);
    }
}
