package cinnamon.gui;

import cinnamon.Cinnamon;
import cinnamon.Client;
import cinnamon.events.Await;
import cinnamon.gui.screens.MainMenu;
import cinnamon.logger.Level;
import cinnamon.logger.LogOutput;
import cinnamon.logger.LoggerConfig;
import cinnamon.math.Direction;
import cinnamon.math.Maths;
import cinnamon.math.MatrixStack;
import cinnamon.math.Transform;
import cinnamon.math.collision.Hit;
import cinnamon.messages.MessageCategory;
import cinnamon.messages.MessageManager;
import cinnamon.model.GeometryHelper;
import cinnamon.registry.MaterialRegistry;
import cinnamon.render.Camera;
import cinnamon.render.DebugRenderer;
import cinnamon.render.Window;
import cinnamon.render.WorldRenderer;
import cinnamon.render.batch.VertexConsumer;
import cinnamon.render.shader.PostProcess;
import cinnamon.settings.Settings;
import cinnamon.sound.SoundCategory;
import cinnamon.sound.SoundManager;
import cinnamon.text.Formatting;
import cinnamon.text.Style;
import cinnamon.text.Text;
import cinnamon.utils.*;
import cinnamon.vr.XrManager;
import cinnamon.world.Abilities;
import cinnamon.world.WorldObject;
import cinnamon.world.entity.Entity;
import cinnamon.world.entity.PhysEntity;
import cinnamon.world.entity.living.Player;
import cinnamon.world.terrain.Terrain;
import cinnamon.world.world.WorldClient;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;

import static cinnamon.Client.LOGGER;
import static org.lwjgl.glfw.GLFW.*;

public class DebugScreen {

    private static final Resource GUI_SKIN = new Resource("data/gui_skins/debug.json");
    private static final Style STYLE = Style.EMPTY.background(true).shadow(true).guiSkin(GUI_SKIN);

    private static final CircularQueue<String> LOG = new CircularQueue<>(20);
    public static final LogOutput LOG_OUTPUT = new LogOutput() {
        @Override
        public void write(Level level, String message, Throwable throwable) {
            switch (level) {
                case TRACE, DEBUG -> message = "&7" + message;
                case INFO  -> message = "&f" + message;
                case WARN  -> message = "&e" + message;
                case ERROR -> message = "&c" + message;
                case FATAL -> message = "&d" + message;
            }
            if (throwable != null) {
                message += "\t" + throwable.getMessage();
            }
            message = message.replaceAll("\r?\n$", "").replace("\t", "  ") + "&r";
            Collections.addAll(LOG, message.split("\n", 0));
        }
    };
    static {
        LOG_OUTPUT.setLevel(Level.DEBUG);
        LOG_OUTPUT.setFormatting("[%1$tT] [%2$s/%3$s] (%4$s) %5$s\n");
    }

    private static final List<Tab> selectedTabs = new ArrayList<>(Tab.values().length);
    static {
        selectedTabs.add(Tab.SYSTEM);
    }

    private static int hoveredTab;
    private static boolean active;
    private static boolean f3Pressed, f3Voided;
    private static int crashCountdown = -1;

    public static boolean pauseOnLostFocus = true;

    private static final CircularQueue<Integer> fpsBar = new CircularQueue<>(30);
    private static long lastUpdateTime = 0;

    public static void tick() {
        if (!active)
            return;

        Client c = Client.getInstance();
        if (c.ticks - lastUpdateTime >= Client.TPS) {
            lastUpdateTime = c.ticks;

            fpsBar.add(c.fps);

            if (isTabOpen(Tab.SYSTEM))
                SystemMonitor.updateAsync();
        }
    }

    public static void render(MatrixStack matrices, float delta) {
        Client c = Client.getInstance();

        //DebugRenderer.renderTextureOnScreen(matrices, WorldRenderer.outputBuffer.getDepthBuffer(), false);

        boolean fpsOnly = !active && Settings.showFPS.get() && (c.world == null || !c.hideHUD);
        if (!fpsOnly && !active)
            return;

        matrices.pushMatrix();
        matrices.translate(0f, 0f, 20f);

        if (fpsOnly) {
            String vsync = Settings.vsync.get() ? " (vsync)" : "";
            Text.of(c.fps + " fps @ " + c.ms + " ms" + vsync).withStyle(STYLE).render(VertexConsumer.MAIN, matrices, 4, 4);
            matrices.popMatrix();
            return;
        }

        renderDebugCrosshair(matrices, c);
        renderHeader(matrices, c);
        renderTabs(matrices, c);
        renderContent(matrices, c);
        renderFPSGraph(matrices, c);

        matrices.popMatrix();
    }

    public static boolean keyPress(int key, int scancode, int action, int mods) {
        if (action == GLFW_PRESS) {
            if (key == GLFW_KEY_F3) {
                f3Pressed = true;
                return true;
            } else if (!f3Pressed) {
                return false;
            }

            switch (key) {
                case GLFW_KEY_X -> XrManager.init();
                case GLFW_KEY_K -> LoggerConfig.debugLogLevels(LOGGER);
                case GLFW_KEY_R -> {
                    Client c = Client.getInstance();
                    c.queueTick(() -> {
                        if (c.screen != null)
                            c.screen.rebuild();
                    });
                }
                case GLFW_KEY_T -> Client.getInstance().reloadAssets();
                case GLFW_KEY_Q -> {
                    Client c = Client.getInstance();
                    c.disconnect();
                    c.queueTick(() -> c.setScreen(new MainMenu()));
                }
                case GLFW_KEY_D -> MessageManager.clearMessages();
                case GLFW_KEY_C -> {
                    crashCountdown = 10;
                    Toast.addToast("Debug crashing in...");
                    Runnable[] crashTask = new Runnable[1];
                    crashTask[0] = () -> {
                        if (crashCountdown <= -1)
                            return;

                        if (crashCountdown == 0) {
                            throw new RuntimeException("Manually triggered crash from debug command");
                        } else {
                            Toast.addToast(crashCountdown--);
                            new Await(Client.TPS, crashTask[0]);
                        }
                    };
                    crashTask[0].run();
                }
                case GLFW_KEY_E -> {
                    Client c = Client.getInstance();
                    if (c.world != null) {
                        Entity p = c.world.playerEntity;
                        if (p != null) {
                            Pair<Hit, ? extends WorldObject> looking = p.getLookingObject(p.getPickRange());
                            if (looking != null) {
                                String str;
                                if (looking.second() instanceof Entity e) {
                                    str = e.getUUID().toString();
                                } else {
                                    Vector3f pos = looking.first().position();
                                    str = String.format("%.3f %.3f %.3f", pos.x, pos.y, pos.z);
                                }

                                if (str != null)
                                    c.window.copyToClipboard(str);
                            }
                        }
                    }
                }
                case GLFW_KEY_P -> {
                    pauseOnLostFocus = !pauseOnLostFocus;
                    MessageManager.addMessage(
                            Text.of("Pause on lost focus: " + (pauseOnLostFocus ? "&aON" : "&cOFF"))
                                    .withStyle(Style.EMPTY.italic(false).color(0xFFFFFFFF)),
                            MessageCategory.SYSTEM, null
                    );
                }
                case GLFW_KEY_L -> {
                    Client c = Client.getInstance();
                    if (c.world != null)
                        c.world.reconstructWorld();
                }
                case GLFW_KEY_H -> MessageManager.addMessage(Text.of("""
                                [Debug Help]
                                &eF3 + &aX&r: Initialize XR system
                                &eF3 + &aK&r: Test all loggers level
                                &eF3 + &aR&r: Rebuild the current screen
                                &eF3 + &aT&r: Reload all assets
                                &eF3 + &aQ&r: Return to original main menu
                                &eF3 + &aD&r: Clear all chat messages
                                &eF3 + &aC&r: Crash the game (10 second countdown)
                                &eF3 + &aE&r: Copies to clipboard the player looking entity UUID or terrain position
                                &eF3 + &aP&r: Toggle pause on lost focus
                                &eF3 + &aL&r: Reconstructs the current world
                                &eF3 + &aH&r: Show this help message""").withStyle(Style.EMPTY.italic(false).color(0xFFFFFFFF)),
                        MessageCategory.SYSTEM, null
                );
                default -> {
                    return false;
                }
            }

            f3Voided = true;
            return true;
        }

        else if (action == GLFW_RELEASE) {
            switch (key) {
                case GLFW_KEY_F3 -> {
                    boolean wasPressed = f3Pressed;
                    f3Pressed = false;

                    if (wasPressed && !f3Voided) {
                        active = !active;
                        return true;
                    }
                    f3Voided = false;
                }
                case GLFW_KEY_C -> {
                    if (crashCountdown >= 0)
                        Toast.addToast("Debug crash cancelled");
                    crashCountdown = -1;
                }
            }
        }

        return false;
    }

    public static boolean mousePress(int button, int action, int mods) {
        if (action == GLFW_PRESS && button == GLFW_MOUSE_BUTTON_1 && hoveredTab != -1) {
            click();
            return true;
        }
        return false;
    }

    public static boolean charTyped(char c, int mods) {
        return f3Pressed;
    }

    public static boolean xrTriggerPress(int button, float value, int hand, float lastValue) {
        if (button == 0 && lastValue < 0.5f && value >= 0.5f && hoveredTab != -1) {
            click();
            return true;
        }
        return false;
    }

    private static void click() {
        if (hoveredTab < 0) { //close button -2
            active = false;
        } else {
            Tab tab = Tab.values()[hoveredTab];
            if (selectedTabs.contains(tab))
                selectedTabs.remove(tab);
            else
                selectedTabs.addFirst(tab);
        }
    }

    private static void renderDebugCrosshair(MatrixStack matrices, Client c) {
        matrices.pushMatrix();
        matrices.translate(c.window.getGUIWidth() / 2f, c.window.getGUIHeight() / 2f, 0);
        if (c.world != null)
            matrices.scale(1, -1, 1);

        float len = 10, scale = 50f;
        Camera camera = c.world == null ? c.camera : WorldRenderer.camera;
        matrices.translate(0, 0, len);
        matrices.scale(scale);
        matrices.rotate(camera.getRot().invert(new Quaternionf()));

        float invLen = len / scale;
        DebugRenderer.renderArrow(matrices, 1, 0, 0, invLen, 0xFFFF0000);
        DebugRenderer.renderArrow(matrices, 0, 1, 0, invLen, 0xFF00FF00);
        DebugRenderer.renderArrow(matrices, 0, 0, 1, invLen, 0xFF0000FF);

        matrices.popMatrix();
    }

    private static void renderFPSGraph(MatrixStack matrices, Client c) {
        int w = 120;
        int h = 60;
        int x = c.window.getGUIWidth() - w - 4;
        int y = c.window.getGUIHeight() - h - 4;

        int bg = GUISkin.of(GUI_SKIN).getInt("text_background_color");
        VertexConsumer.MAIN.consume(GeometryHelper.rectangle(matrices, x, y, x + w, y + h, bg));

        if (fpsBar.isEmpty())
            return;

        int higher = 0;
        int average = 0;
        int last = fpsBar.getLast();
        for (int fps : fpsBar) {
            higher = Math.max(higher, fps);
            average += fps;
        }
        average /= fpsBar.size();

        int max = c.window.getCurrentRefreshRate();

        int green = 0xFF00FF00;
        int red   = 0xFFFF0000;

        float barWidth = (float) w / fpsBar.getCapacity();
        for (int i = 0; i < fpsBar.size(); i++) {
            int fps = fpsBar.get(i);
            float barHeight = Math.max(Math.min(fps / (float) max, 1f) * h, 1f);
            float barX = x + i * barWidth;
            float barY = y + h - barHeight;
            int color = ColorUtils.lerpRGBColorThroughHSV(red, green, Maths.clamp(fps / 60f, 0f, 1f));
            VertexConsumer.MAIN.consume(GeometryHelper.rectangle(matrices, barX, barY, barX + barWidth, y + h, color));
        }

        Text text = Text.of("hi: " + higher + " | avg: " + average + " | curr: " + last).withStyle(STYLE);
        text.render(VertexConsumer.MAIN, matrices, x + w, y - 2, Alignment.BOTTOM_RIGHT);
    }

    private static void renderHeader(MatrixStack matrices, Client c) {
        Text text = TextUtils.parseColorFormatting(
                Text.of("Cinnamon v&e%s&r\n&e%s&r fps @ &e%s&r ms"
                        .formatted(Version.CLIENT_VERSION, c.fps, c.ms))
                        .withStyle(STYLE.background(false)));

        int bg = GUISkin.of(GUI_SKIN).getInt("text_background_color");
        float x = 4;
        float y = 4;
        float w = TextUtils.getWidth(text);
        float h = TextUtils.getHeight(text);

        VertexConsumer.MAIN.consume(GeometryHelper.rectangle(matrices, x, y, x + w, y + h, bg));

        matrices.pushMatrix();
        matrices.translate(0, 0, UIHelper.getDepthOffset());
        text.render(VertexConsumer.MAIN, matrices, x, y);
        matrices.popMatrix();
    }

    private static void renderTabs(MatrixStack matrices, Client c) {
        int spacing = 16;
        float x = 8;
        float y = 8 + 20;

        int mouseX = c.window.mouseX;
        int mouseY = c.window.mouseY;
        boolean hasMouse = !c.window.isMouseLocked();

        hoveredTab = -1;
        Tab[] tabs = Tab.values();
        for (int i = 0; i < tabs.length; i++) {
            Text tabText = Text.of(tabs[i].name);
            float yy = y + i * spacing;
            if (hoveredTab == -1 && hasMouse &&
                    mouseX >= x && mouseX <= x + TextUtils.getWidth(tabText) &&
                    mouseY >= yy && mouseY <= yy + TextUtils.getHeight(tabText)) {
                hoveredTab = i;
            }

            Style s = STYLE.shadow(true);
            if (i == hoveredTab) s = s.backgroundColor(0xAAFFFFFF);
            if (selectedTabs.contains(tabs[i])) s = s.formatted(Formatting.YELLOW);
            tabText.withStyle(s).render(VertexConsumer.MAIN, matrices, x, yy);
        }

        //special case for the "close" button
        Style s = STYLE.outlined(true).formatted(Formatting.RED);
        Text close = Text.of(" x ");
        int xx = 100;
        if (hoveredTab == -1 && hasMouse &&
                mouseX >= xx && mouseX <= xx + TextUtils.getWidth(close) &&
                mouseY >= 8 && mouseY <= 8 + TextUtils.getHeight(close)) {
            hoveredTab = -2;
            s = s.backgroundColor(0xAAFFFFFF);
        }
        close.withStyle(s).render(VertexConsumer.MAIN, matrices, xx, 8);
    }

    private static void renderContent(MatrixStack matrices, Client c) {
        if (selectedTabs.isEmpty())
            return;

        float x = 8 + 50;
        float y = 8 + 20;

        for (Tab selectedTab : selectedTabs) {
            String result = selectedTab.function.apply(c);
            if (result == null)
                continue;

            Text text = TextUtils
                    .parseColorFormatting(Text.of(result))
                    .withStyle(STYLE.background(false));

            //List<Text> out = new ArrayList<>();
            //float maxWidth = c.window.getGUIWidth() - x - 8;
            //for (Text split : TextUtils.split(text, "\n"))
            //    out.addAll(TextUtils.warpToWidth(split, maxWidth));
            //text = TextUtils.join(out);

            int bg = GUISkin.of(GUI_SKIN).getInt("text_background_color");
            float w = TextUtils.getWidth(text);
            float h = TextUtils.getHeight(text);

            VertexConsumer.MAIN.consume(GeometryHelper.rectangle(matrices, x - 4, y - 4, x + w + 4, y + h + 4, bg));

            matrices.pushMatrix();
            matrices.translate(0, 0, UIHelper.getDepthOffset());
            text.render(VertexConsumer.MAIN, matrices, x, y);
            matrices.popMatrix();

            y += h + 8 + 4; //height + border + spacing
        }
    }

    private static String getTargetedObjString(Pair<Hit, ? extends WorldObject> hit) {
        if (hit == null)
            return "---";

        Object obj = hit.second();
        Transform transform = ((WorldObject) obj).getTransform();
        Vector3f pos = transform.getPos();
        Quaternionf rot = transform.getRot();
        float pitch = Maths.getPitch(rot);
        float yaw = Maths.getYaw(rot);
        float roll = Maths.getRoll(rot);
        Vector3f scale = transform.getScale();
        Vector3f hPos = hit.first().position();
        Vector3f normal = hit.first().normal();
        float distance = hit.first().tNear();
        String type = (obj instanceof Entity) ? "entity" : (obj instanceof Terrain) ? "terrain" : "unknown";
        String typeEnum = ((WorldObject) obj).getType().name().toLowerCase();
        String extra = (obj instanceof Entity e) ? "\n" + getExtraDebugForEntity(e) : (obj instanceof Terrain t) ? "\n" + getExtraDebugForTerrain(t) : "";
        return String.format("""
                x &c%.3f&r y &a%.3f&r z &b%.3f&r
                pitch &e%.3f&r yaw &e%.3f&r roll &e%.3f&r
                x &e%.3f&r y &e%.3f&r z &e%.3f&r w &e%.3f&r
                sx &c%.3f&r sy &a%.3f&r sz &b%.3f&r
                hit pos x &c%.3f&r y &a%.3f&r z &b%.3f&r
                hit normal x &c%.3f&r y &a%.3f&r z &b%.3f&r
                hit distance &e%.3fm&r
                type &e%s&r:&e%s&r%s""",

                pos.x, pos.y, pos.z,
                pitch, yaw, roll,
                rot.x, rot.y, rot.z, rot.w,
                scale.x, scale.y, scale.z,

                hPos.x, hPos.y, hPos.z,
                normal.x, normal.y, normal.z,
                distance,
                type, typeEnum,

                extra
        );
    }

    private static String getExtraDebugForEntity(Entity e) {
        return String.format("""
                %s""",

                e.getUUID()
        );
    }

    private static String getExtraDebugForTerrain(Terrain t) {
        MaterialRegistry mat = MaterialRegistry.findByMaterial(t.getMaterial());

        return String.format("""
                material &e%s&r""",

                mat != null ? mat.name() : "none"
        );
    }

    public static boolean isActive() {
        return active;
    }

    public static boolean isTabOpen(Tab... tabs) {
        if (!active)
            return false;
        for (Tab tab : tabs)
            if (selectedTabs.contains(tab))
                return true;
        return false;
    }

    public enum Tab {
        SYSTEM(c -> String.format("""
                [&bjava&r]
                java version &e%s&r
                mem &e%s&r%% &e%s&r/&e%s&r
                allocated &e%s&r%% &e%s&r

                [&bproperties&r]
                date &e%tT %tF&r
                OS &e%s %s %s&r
                Renderer &e%s&r
                LWJGL &e%s&r
                OpenGL &e%s&r
                GLFW Platform &e%s&r""",

                SystemMonitor.JAVA_VERSION,
                SystemMonitor.memUsedPercent, Maths.prettyByteSize(SystemMonitor.memUsed), Maths.prettyByteSize(SystemMonitor.memMax),
                SystemMonitor.memAllocatedPercent, Maths.prettyByteSize(SystemMonitor.memTotal),

                SystemMonitor.millis, SystemMonitor.millis,
                SystemMonitor.OS_NAME, SystemMonitor.OS_VERSION, SystemMonitor.OS_ARCH,
                Cinnamon.GPU_DETAILS,
                SystemMonitor.LWJGL_VERSION,
                Cinnamon.OPENGL_VERSION,
                Cinnamon.GLFW_PLATFORM
        )),
        RENDER(c -> {
            Window w = c.window;
            PostProcess post = c.postProcess == -1 ? null : PostProcess.EFFECTS[c.postProcess];
            Camera camera = c.world == null ? c.camera : WorldRenderer.camera;

            Quaternionf crot = camera.getRotation();
            Vector3f cpos = camera.getPosition();
            Vector3f forwards = camera.getForwards();
            Vector3f up = camera.getUp();
            float pitch = Maths.getPitch(crot);
            float yaw = Maths.getYaw(crot);
            float roll = Maths.getRoll(crot);
            String face = Direction.fromRotation(yaw).name;

            return String.format("""
                    [&bwindow&r]
                    &e%s&r x &e%s&r gui scale &e%s&r fullscreen &e%s&r
                    vsync &e%s&r FPS limit &e%s&r @ &e%s&rhz
                    ticks &e%s&r frames &e%s&r

                    [&beffects&r]
                    post process &e%s&r
                    3D anaglyph &e%s&r XR &e%s&r
                    
                    [&bcamera&r]
                    x &c%.3f&r y &a%.3f&r z &b%.3f&r
                    pitch &e%.3f&r yaw &e%.3f&r roll &e%.3f&r
                    x &e%.3f&r y &e%.3f&r z &e%.3f&r w &e%.3f&r
                    forwards x &c%.3f&r y &a%.3f&r z &b%.3f&r
                    up x &c%.3f&r y &a%.3f&r z &b%.3f&r
                    facing &e%s&r""",

                    w.width, w.height, w.guiScale, w.isFullscreen() ? (w.borderlessFullscreen ? "borderless" : "on") : "off",
                    Settings.vsync.get() ? "on" : "off", Settings.fpsLimit.get() <= 0 ? "unlimited" : Settings.fpsLimit.get() + " fps", w.getCurrentRefreshRate(),
                    c.ticks, c.frames,

                    post == null ? "none" : post.name(),
                    c.anaglyph3D ? "on" : "off", XrManager.isInXR() ? "on" : "off",

                    cpos.x, cpos.y, cpos.z,
                    pitch, yaw, roll,
                    crot.x, crot.y, crot.z, crot.w,
                    forwards.x, forwards.y, forwards.z,
                    up.x, up.y, up.z,

                    face
            );
        }),
        SOUND(c -> {
            if (!SoundManager.isInitialized())
                return "&cSound system not initialized&r";

            StringBuilder buffer = new StringBuilder();
            for (SoundCategory category : SoundCategory.values()) {
                int vol = (int) (category.getVolume() * 100f);
                int soundCount = SoundManager.getSoundCount(cat -> cat == category);
                buffer.append(String.format("%s: &e%d%%&r / &e%s&r\n", category.name(), vol, soundCount));
            }

            return String.format("""
                    [&bcategories&r]
                    &e%s&r / &e%s&r sounds playing

                    %s
                    [&bdevice&r]
                    %s
                    OpenAL &e%s&r""",
                    SoundManager.getSoundCount(), SoundManager.MAX_SOUND_INSTANCES,
                    buffer,
                    SoundManager.getCurrentDevice().replaceFirst("^OpenAL Soft on ", ""),
                    SoundManager.getALVersion()
            );
        }),
        PLAYER(c -> {
            WorldClient w = c.world;
            if (w == null)
                return "&cNo world loaded&r";

            Entity     e  = w.playerEntity;
            PhysEntity py = e instanceof PhysEntity ? (PhysEntity) e : null;
            Player     pl = e instanceof Player     ? (Player)     e : null;

            Abilities abilities = pl != null ? pl.getAbilities() : null;
            Transform t = e.getTransform();

            Vector3f epos = t.getPos();
            Quaternionf rot = t.getRot();
            float pitch = Maths.getPitch(rot);
            float yaw = Maths.getYaw(rot);
            float roll = Maths.getRoll(rot);
            Vector3f scale = t.getScale();
            Vector3f emot = py != null ? py.getMotion() : new Vector3f();
            Vector3f eye = e.getEyePos();

            String face = Direction.fromRotation(yaw).name;

            float range = e.getPickRange();
            String object = getTargetedObjString(e.getLookingObject(range));

            return String.format("""
                    [&bentity&r]
                    &e%s&r
                    %s
                    x &c%.3f&r y &a%.3f&r z &b%.3f&r
                    pitch &e%.3f&r yaw &e%.3f&r roll &e%.3f&r
                    x &e%.3f&r y &e%.3f&r z &e%.3f&r w &e%.3f&r
                    sx &c%.3f&r sy &a%.3f&r sz &b%.3f&r
                    motion &c%.3f &a%.3f &b%.3f&r
                    eye x &c%.3f&r y &a%.3f&r z &b%.3f&r
                    facing &e%s&r on ground &e%s&r
                    flying &e%s&r sprinting &e%s&r sneaking &e%s&r
                    noclip &e%s&r god mode &e%s&r
                    can fly &e%s&r can build &e%s&r

                    [&btargeted object&r]
                    %s""",

                    e.getName(), e.getUUID(),
                    epos.x, epos.y, epos.z,
                    pitch, yaw, roll,
                    rot.x, rot.y, rot.z, rot.w,
                    scale.x, scale.y, scale.z,

                    emot.x, emot.y, emot.z,
                    eye.x, eye.y, eye.z,

                    face, py != null && py.isOnGround() ? "yes" : "no",
                    pl != null && pl.isFlying(), pl != null && pl.isSprinting(), pl != null && pl.isSneaking(),
                    abilities != null && abilities.get(Abilities.Ability.NOCLIP)    ? "on" : "off",
                    abilities != null && abilities.get(Abilities.Ability.GOD_MODE)  ? "on" : "off",
                    abilities != null && abilities.get(Abilities.Ability.CAN_FLY)   ? "on" : "off",
                    abilities != null && abilities.get(Abilities.Ability.CAN_BUILD) ? "on" : "off",

                    object
            );
        }),
        WORLD(c -> {
            WorldClient w = c.world;
            if (w == null)
                return "&cNo world loaded&r";

            String camera = switch (w.getCameraMode()) {
                case 0 -> "First Person";
                case 1 -> "Third Person (back)";
                case 2 -> "Third Person (front)";
                default -> "unknown";
            };

            return String.format("""
                    time &e%s&rt &e%07.2f&rm &e%s&rh
                    day &e%s&r %s
                    camera &e%s&r
                    &e%s&r light sources
                    &e%s&r shadow casters
                    &e%s&r particles
                    &e%s&r decals
                    &e%s&r ropes""",

                    w.getTime(), w.getDayMinutes(0f), w.getDayTime(),
                    w.getDay(), w.isNight() ? "(night)" : "(day)",
                    camera,
                    WorldRenderer.getLightsCount(),
                    WorldRenderer.getShadowsCount(),
                    WorldRenderer.getRenderedParticles(),
                    WorldRenderer.getDecalsCount(),
                    WorldRenderer.getRopesCount()
            );
        }),
        TERRAIN(c -> {
            WorldClient w = c.world;
            if (w == null)
                return "&cNo world loaded&r";

            return String.format("""
                    &e%s&r terrain""",
                    WorldRenderer.getRenderedTerrain()
            );
        }),
        ENTITIES(c -> {
            WorldClient w = c.world;
            if (w == null)
                return "&cNo world loaded&r";

            return String.format("""
                    &e%s&r entities""",
                    WorldRenderer.getRenderedEntities()
            );
        }),
        LOGGER(c -> {
            StringBuilder sb = new StringBuilder();
            for (String log : LOG) {
                if (!sb.isEmpty())
                    sb.append('\n');
                sb.append(log);
            }
            return sb.toString();
        });

        public final String name;
        private final Function<Client, String> function;

        Tab(Function<Client, String> function) {
            this.name = this.name().charAt(0) + this.name().substring(1).toLowerCase();
            this.function = function;
        }
    }
}
