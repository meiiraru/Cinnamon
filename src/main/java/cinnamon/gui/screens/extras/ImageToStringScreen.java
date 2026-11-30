package cinnamon.gui.screens.extras;

import cinnamon.gui.ParentedScreen;
import cinnamon.gui.Screen;
import cinnamon.gui.Toast;
import cinnamon.gui.widgets.types.Button;
import cinnamon.gui.widgets.types.ComboBox;
import cinnamon.gui.widgets.types.Switch;
import cinnamon.math.Maths;
import cinnamon.math.MatrixStack;
import cinnamon.model.GeometryHelper;
import cinnamon.render.batch.VertexConsumer;
import cinnamon.render.texture.Texture;
import cinnamon.text.Style;
import cinnamon.text.Text;
import cinnamon.utils.Alignment;
import cinnamon.utils.FileDialog;
import cinnamon.utils.Resource;
import cinnamon.utils.TextureIO;
import org.joml.Math;

import java.nio.ByteBuffer;

import static cinnamon.Client.LOGGER;

public class ImageToStringScreen extends ParentedScreen {

    private static final Resource PREVIEW_PATH = new Resource("generated/image_to_string/preview.png");
    private Resource imagePath;

    private int size = 7;
    private boolean useHalfBlocks = true;

    private final ComboBox sizeBox = new ComboBox(0, 0, 0, 0);
    private Button exportButton;

    public ImageToStringScreen(Screen parentScreen) {
        super(parentScreen);
    }

    @Override
    public void init() {
        super.init();

        //open image
        Button openButton = new Button(4, 4, 16, 16, null, _ -> {
            String file = FileDialog.openFile(FileDialog.Filter.IMAGE_FILES);
            if (file != null)
                setImage(file);
        });
        openButton.setIcon(new Resource("textures/gui/icons/open.png"));
        openButton.setTooltip(Text.translated("gui.image_to_string.load"));
        addWidget(openButton);

        //output size
        sizeBox.setPos(24, 4);
        sizeBox.setDimensions(100, 16);
        sizeBox.setActive(imagePath != null);
        sizeBox.setTooltip(Text.translated("gui.image_to_string.size_tooltip"));
        addWidget(sizeBox);

        //export button
        exportButton = new Button(4, 24, 120, 16, Text.translated("gui.image_to_string.export"), _ -> {
            String output = exportImage();
            if (output != null) {
                client.window.copyToClipboard(output);
                Toast.addToast(Text.translated("gui.image_to_string.exported"));
            }
        });
        exportButton.setActive(imagePath != null);
        addWidget(exportButton);

        //full blocks / half blocks toggle
        Switch toggleButton = new Switch(4, 44, Text.translated("gui.image_to_string.half_blocks"));
        toggleButton.setTooltip(Text.translated("gui.image_to_string.half_blocks_tooltip"));
        toggleButton.setToggled(useHalfBlocks);
        toggleButton.setAction(_ -> useHalfBlocks = toggleButton.isToggled());
        addWidget(toggleButton);
    }

    @Override
    public void removed() {
        super.removed();
        //free textures
        Texture.free(imagePath);
        Texture.free(PREVIEW_PATH);
    }

    private void setImage(String path) {
        //free previous image
        Texture.free(imagePath);
        imagePath = null;

        //reset ui
        size = 7;
        sizeBox.setActive(false);
        sizeBox.clearEntries();
        exportButton.setActive(false);

        //try loading a new one
        try {
            //load the image and the preview
            imagePath = new Resource("", path);
            Texture tex = Texture.of(imagePath);
            updatePreview(size);

            //update ui
            exportButton.setActive(true);
            sizeBox.setActive(true);

            int w = tex.getWidth();
            int h = tex.getHeight();
            for (int i = 1; i <= 15; i++) {
                float scale = Maths.pow(2f, i - 7f);
                int scaledW = (int) (w * scale);
                int scaledH = (int) (h * scale);

                int max = Math.max(scaledW, scaledH);
                if (max <= 0) continue;
                if (max > 4096) break;

                int finalI = i;
                sizeBox.addEntry(Text.translated("gui.image_to_string.size", scaledW, scaledH, scale * 100f), null, _ -> updatePreview(finalI));
                if (scale == 1f)
                    sizeBox.setSelected(sizeBox.getEntryCount() - 1);
            }
        } catch (Exception e) {
            Toast.addToast(Text.translated("gui.image_to_string.load_failed")).type(Toast.ToastType.ERROR);
            LOGGER.error("Failed to load image: " + path, e);
        }
    }

    private void updatePreview(int size) {
        this.size = size;

        //free previous preview
        Texture.free(PREVIEW_PATH);

        //no image to preview
        if (imagePath == null)
            return;

        //generate preview
        TextureIO.ImageData imageData = TextureIO.getImageData(Texture.of(imagePath));

        float scale = Maths.pow(2f, size - 7f);
        int width = (int) (imageData.width * scale);
        int height = (int) (imageData.height * scale);

        TextureIO.ImageData previewData = TextureIO.resizeImage(imageData, width, height);
        imageData.close();

        //convert the buffer to a png
        ByteBuffer png = TextureIO.encodeRGBAtoPNG(previewData.buffer, previewData.width, previewData.height);
        Texture.of(PREVIEW_PATH, png);
        previewData.close();
    }

    private String exportImage() {
        if (imagePath == null)
            return null;

        TextureIO.ImageData image = TextureIO.getImageData(Texture.of(PREVIEW_PATH));

        //read the image data and convert its rgb pixels to a string

        //escape char: \u001B (ESC - 27)
        //top pixel (y) -> background: [48;2;{r};{g};{b}m
        //bottom pixel (y+1) -> foreground: [38;2;{r};{g};{b}m
        //char: \u2584 (or \u2580*)
        //end of line: \e[0m\n

        int width = image.width;
        int height = image.height;
        ByteBuffer buffer = image.buffer;
        StringBuilder sb = new StringBuilder();

        //alt style full blocks: \u2588\u2588
        if (!useHalfBlocks) {
            for (int y = 0; y < height; y++) {
                int lastColor = -1;

                for (int x = 0; x < width; x++) {
                    //grab the pixel color
                    int color = getPixelColor(buffer, width, x, y);
                    if (color != lastColor) {
                        appendColor(sb, 38, color);
                        lastColor = color;
                    }

                    //draw the full block character twice
                    sb.append("\u2588\u2588");
                }

                //end of line, reset colors
                sb.append("\u001B[0m\n");
            }

            //free the image and return
            image.close();
            return sb.toString();
        }

        for (int y = 0; y < height; y += 2) {
            int lastTop = -1;
            int lastBottom = -1;
            boolean hasBottomRow = y + 1 < height;

            for (int x = 0; x < width; x++) {
                int topColor = getPixelColor(buffer, width, x, y);

                //odd height, draw the final single row using upper half block (\u2580)
                if (!hasBottomRow) {
                    if (topColor != lastTop) {
                        appendColor(sb, 38, topColor);
                        lastTop = topColor;
                    }

                    //draw the upper half block character
                    sb.append('\u2580');
                    continue;
                }

                int bottomColor = getPixelColor(buffer, width, x, y + 1);

                //append background for top and foreground for bottom
                if (topColor != lastTop) {
                    appendColor(sb, 48, topColor);
                    lastTop = topColor;
                }
                if (bottomColor != lastBottom) {
                    appendColor(sb, 38, bottomColor);
                    lastBottom = bottomColor;
                }

                //draw the lower half block character
                sb.append('\u2584');
            }

            //end of line, reset colors
            sb.append("\u001B[0m\n");
        }

        //free the image and return
        image.close();
        return sb.toString();
    }

    private int getPixelColor(ByteBuffer buffer, int width, int x, int y) {
        int i = (x + y * width) * 4;
        int a = buffer.get(i + 3) & 0xFF;
        if (a < 128)
            return 0;

        int r = buffer.get(i) & 0xFF;
        int g = buffer.get(i + 1) & 0xFF;
        int b = buffer.get(i + 2) & 0xFF;
        return (r << 16) | (g << 8) | b;
    }

    private void appendColor(StringBuilder sb, int mode, int rgb) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        sb.append("\u001B[").append(mode).append(";2;").append(r).append(';').append(g).append(';').append(b).append('m');
    }

    @Override
    protected void renderChildren(MatrixStack matrices, int mouseX, int mouseY, float delta) {
        super.renderChildren(matrices, mouseX, mouseY, delta);

        //no images
        if (imagePath == null) {
            Text.translated("gui.image_to_string.no_image").withStyle(Style.EMPTY.outlined(true))
                    .render(VertexConsumer.MAIN, matrices, width / 2f, height / 2f, Alignment.CENTER);
            return;
        }

        //draw images
        float x = width / 2f;
        float y = (height - 128) / 2f + 12;
        int w = 128;
        int h = 128;

        renderImage(matrices, x - 4 - w, y, w, h, imagePath, "gui.image_to_string.original");
        renderImage(matrices, x + 4, y, w, h, PREVIEW_PATH, "gui.image_to_string.preview");
    }

    private void renderImage(MatrixStack matrices, float x, float y, int width, int height, Resource texture, String label) {
        Texture tex = Texture.of(texture);
        float aspectRatio = tex.getWidth() / (float) tex.getHeight();
        float imageW = aspectRatio > 1 ? width : width * aspectRatio;
        float imageH = aspectRatio > 1 ? height / aspectRatio : height;

        Text.translated(label, tex.getWidth(), tex.getHeight()).withStyle(Style.EMPTY.outlined(true))
                .render(VertexConsumer.MAIN, matrices, x + 64, y - 8, Alignment.CENTER);
        VertexConsumer.MAIN.consume(GeometryHelper.quad(matrices, x + (width - imageW) / 2f, y + (height - imageH) / 2f, imageW, imageH), texture);
    }

    @Override
    public boolean filesDropped(String[] files) {
        for (String file : files) {
            if (FileDialog.Filter.IMAGE_FILES.isValidFile(file)) {
                setImage(file);
                return true;
            }
        }
        return super.filesDropped(files);
    }
}
