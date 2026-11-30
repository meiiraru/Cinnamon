package cinnamon.gui.screens.extras;

import cinnamon.gui.ParentedScreen;
import cinnamon.gui.Screen;
import cinnamon.gui.Toast;
import cinnamon.gui.widgets.types.Button;
import cinnamon.gui.widgets.types.ComboBox;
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
            int max = Math.max(w, h);
            for (int i = 1; i <= 15 && max > 0 && max < 4096; i++) {
                float scale = Maths.pow(2f, i - 7f);
                int scaledW = (int) (w * scale);
                int scaledH = (int) (h * scale);
                max = Math.max(scaledW, scaledH);
                int finalI = i;
                sizeBox.addEntry(Text.translated("gui.image_to_string.size", scaledW, scaledH, scale * 100f), null, _ -> updatePreview(finalI));
            }
            sizeBox.setSelected(6);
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

        //per pixel: \e[38;2;{r};{g};{b}m{\u2588\u2588}
        //end of line: \e[0m\n

        int width = image.width;
        int height = image.height;
        ByteBuffer buffer = image.buffer;
        StringBuilder sb = new StringBuilder();

        int lastColor = -1;

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int i = (x + y * width) * 4;
                int r = buffer.get(i) & 0xFF;
                int g = buffer.get(i + 1) & 0xFF;
                int b = buffer.get(i + 2) & 0xFF;
                int a = buffer.get(i + 3) & 0xFF;

                int color = (a << 24) | (r << 16) | (g << 8) | b;
                if (color == lastColor) {
                    sb.append("\u2588\u2588");
                    continue;
                }

                lastColor = color;

                if (a < 128) {
                    sb.append("\\e[38;2;0;0;0m\u2588\u2588");
                    continue;
                }

                sb.append("\\e[38;2;").append(r).append(";").append(g).append(";").append(b).append("m\u2588\u2588");
            }
            sb.append("\\e[0m\n");
            lastColor = -1;
        }

        return sb.toString();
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
