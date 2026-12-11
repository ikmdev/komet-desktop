/*
 * Copyright © 2015 Integrated Knowledge Management (support@ikm.dev)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package dev.ikm.komet.desktop;

import javafx.application.ColorScheme;
import javafx.application.Platform;
import javafx.geometry.Rectangle2D;
import javafx.scene.Node;
import javafx.scene.SnapshotParameters;
import javafx.scene.control.MenuItem;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.PixelReader;
import javafx.scene.image.WritableImage;
import javafx.scene.paint.Color;
import javafx.scene.transform.Transform;
import javafx.stage.Screen;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.zip.CRC32;
import java.util.zip.DeflaterOutputStream;

/**
 * Shows the glyphs of Komet's commands ({@link MenuGlyph}) in its menus on macOS, where the screen's menu bar
 * is the system's and its menus have a picture beside each command.
 *
 * <p>JavaFX hands a menu item's picture to macOS when the item's graphic is an image, and gives it the
 * image's own pixel scale, so a picture is sharp on a Retina screen only when its image was loaded at twice
 * the size. JavaFX loads an image at that scale from a file named {@code …@2x.png} beside the plain one, and
 * in no other way. So each glyph is drawn once at both sizes into a folder of its own for this run, and
 * loaded from there.
 *
 * <p>macOS draws these pictures as they are: it does not recolour them as it does its own symbols. So a
 * glyph is drawn dark for a light menu and light for a dark one, and every menu is given the other set when
 * the system's appearance changes. Under the highlight of the command the pointer is on, a glyph keeps its
 * colour.
 *
 * <p>Nothing here is needed for a menu to work: a glyph that cannot be drawn or loaded is logged once and
 * left out.
 */
final class MenuIcons {

    private static final Logger LOG = LoggerFactory.getLogger(MenuIcons.class);

    /** A glyph's width and height in a menu, in points. */
    static final int SIZE = 16;

    /** The key a command keeps its {@link MenuGlyph} under. */
    private static final String GLYPH = "komet.menuGlyph";

    /** The colour of a menu's text, which the glyph beside it shares: nearly black, or nearly white. */
    private static final Color ON_LIGHT = Color.color(0, 0, 0, 0.85);
    private static final Color ON_DARK = Color.color(1, 1, 1, 0.85);

    /** The loaded images, by glyph and appearance. */
    private static final Map<String, Image> IMAGES = new HashMap<>();

    /** The commands that show a glyph now, to be given the other set when the appearance changes. */
    private static final Set<MenuItem> SHOWING = Collections.newSetFromMap(new WeakHashMap<>());

    /** What else follows the appearance: the app menu's items, which are not JavaFX menu items. */
    private static final List<Runnable> FOLLOWERS = new ArrayList<>();

    private static Path folder;
    private static boolean following;
    private static boolean failed;

    private MenuIcons() {
    }

    /**
     * Whether Komet's menus show glyphs here: on macOS. In the menus Komet draws itself, in a window on
     * Windows and Linux, the commands have none.
     *
     * @return whether a command marked with a glyph shows it
     */
    static boolean inMenus() {
        return App.IS_MAC;
    }

    /**
     * Gives a command its glyph, and shows it where menus have glyphs.
     *
     * @param item  the command
     * @param glyph its glyph
     * @param <T>   the kind of menu item
     * @return the command
     */
    static <T extends MenuItem> T mark(T item, MenuGlyph glyph) {
        item.getProperties().put(GLYPH, glyph);
        if (inMenus()) {
            show(item);
        }
        return item;
    }

    /**
     * The glyph a command was given.
     *
     * @param item the command
     * @return its glyph, or {@code null} when it has none
     */
    static MenuGlyph glyphOf(MenuItem item) {
        return item.getProperties().get(GLYPH) instanceof MenuGlyph glyph ? glyph : null;
    }

    /**
     * Shows a command's glyph beside it, for the system's appearance as it is now.
     *
     * @param item a command that was given a glyph; any other is left as it is
     */
    static void show(MenuItem item) {
        MenuGlyph glyph = glyphOf(item);
        Image image = glyph == null ? null : image(glyph, dark());
        if (image == null) {
            return;
        }
        // A new view each time: JavaFX hands macOS the picture when the graphic changes, not when the
        // image inside a view does.
        item.setGraphic(new ImageView(image));
        SHOWING.add(item);
        followAppearance();
    }

    /**
     * Has something else follow the system's appearance, as the commands shown here do.
     *
     * @param follower what to do, on the JavaFX application thread, each time the appearance changes
     */
    static void whenAppearanceChanges(Runnable follower) {
        FOLLOWERS.add(follower);
        followAppearance();
    }

    /**
     * Whether the system's menus are dark now.
     *
     * @return whether to draw glyphs light
     */
    static boolean dark() {
        return Platform.getPreferences().getColorScheme() == ColorScheme.DARK;
    }

    /**
     * How many pixels to a point the glyphs of the app menu are drawn at: 2 where a screen is a Retina
     * screen, as JavaFX chooses for the images it loads.
     *
     * @return 1 or 2
     */
    static int scale() {
        return Screen.getScreens().stream().anyMatch(screen -> screen.getOutputScaleX() >= 1.5) ? 2 : 1;
    }

    private static void followAppearance() {
        if (following) {
            return;
        }
        following = true;
        Platform.getPreferences().colorSchemeProperty().addListener((_, _, _) -> {
            List.copyOf(SHOWING).forEach(MenuIcons::show);
            List.copyOf(FOLLOWERS).forEach(Runnable::run);
        });
    }

    /**
     * A glyph as an image a menu item can show: {@link #SIZE} points wide and high, and at twice the
     * pixels where the screen has them.
     *
     * @param glyph the glyph
     * @param dark  whether the menu is dark, and the glyph so drawn light
     * @return the image, or {@code null} when it could not be made, which is logged once
     */
    static Image image(MenuGlyph glyph, boolean dark) {
        String name = glyph.name().toLowerCase() + (dark ? "-dark" : "-light");
        Image known = IMAGES.get(name);
        if (known != null || failed) {
            return known;
        }
        try {
            Path plain = folder().resolve(name + ".png");
            write(plain, png(render(glyph, dark, 1)));
            write(folder().resolve(name + "@2x.png"), png(render(glyph, dark, 2)));
            Image image = new Image(plain.toUri().toString());
            if (image.isError()) {
                throw new IllegalStateException("could not load " + plain, image.getException());
            }
            IMAGES.put(name, image);
            return image;
        } catch (RuntimeException failure) {
            failed = true;
            LOG.warn("Komet's menus are shown without pictures: the one for {} could not be made", glyph, failure);
            return null;
        }
    }

    /**
     * A glyph's pixels for a menu item that is not JavaFX's: the app menu's.
     *
     * @param glyph the glyph
     * @param dark  whether the menu is dark
     * @param scale how many pixels to a point: 1, or 2 for a Retina screen
     * @return the pixels row by row, each alpha, red, green and blue with the colours multiplied by the
     *         alpha, {@code SIZE * scale} to a row
     */
    static int[] pixels(MenuGlyph glyph, boolean dark, int scale) {
        WritableImage image = render(glyph, dark, scale);
        int side = SIZE * scale;
        int[] pixels = new int[side * side];
        image.getPixelReader().getPixels(0, 0, side, side, PixelFormat.getIntArgbPreInstance(), pixels, 0, side);
        return pixels;
    }

    /** Draws a glyph. On the JavaFX application thread, as every snapshot is. */
    static WritableImage render(MenuGlyph glyph, boolean dark, int scale) {
        Node node = glyph.draw(dark ? ON_DARK : ON_LIGHT);
        SnapshotParameters parameters = new SnapshotParameters();
        parameters.setFill(Color.TRANSPARENT);
        parameters.setTransform(Transform.scale(scale, scale));
        parameters.setViewport(new Rectangle2D(0, 0, SIZE * scale, SIZE * scale));
        return node.snapshot(parameters, new WritableImage(SIZE * scale, SIZE * scale));
    }

    private static Path folder() {
        if (folder == null) {
            try {
                folder = Files.createTempDirectory("komet-menu-icons");
                folder.toFile().deleteOnExit();
                LOG.info("Komet's menus show a glyph beside each command, drawn for a {} menu bar at {} to a point, from {}",
                        dark() ? "dark" : "light", scale() == 1 ? "1 pixel" : "2 pixels", folder);
            } catch (IOException failure) {
                throw new UncheckedIOException(failure);
            }
        }
        return folder;
    }

    private static void write(Path file, byte[] bytes) {
        try {
            Files.write(file, bytes);
            // Registered after its folder, so deleted before it when Komet quits.
            file.toFile().deleteOnExit();
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    /**
     * An image as a PNG file's bytes: eight bits each of red, green, blue and alpha, rows unfiltered. Written
     * here, in a few lines, so that drawing a menu's pictures does not load the desktop toolkit that Java's
     * own image writer belongs to.
     *
     * @param image the image
     * @return the file's bytes
     */
    static byte[] png(Image image) {
        int width = (int) image.getWidth();
        int height = (int) image.getHeight();
        PixelReader reader = image.getPixelReader();
        try {
            ByteArrayOutputStream rows = new ByteArrayOutputStream();
            try (DeflaterOutputStream packed = new DeflaterOutputStream(rows)) {
                for (int y = 0; y < height; y++) {
                    packed.write(0);
                    for (int x = 0; x < width; x++) {
                        int argb = reader.getArgb(x, y);
                        packed.write(argb >> 16);
                        packed.write(argb >> 8);
                        packed.write(argb);
                        packed.write(argb >>> 24);
                    }
                }
            }
            ByteArrayOutputStream header = new ByteArrayOutputStream();
            DataOutputStream fields = new DataOutputStream(header);
            fields.writeInt(width);
            fields.writeInt(height);
            // Bit depth 8, colour type 6 (red, green, blue, alpha), then the only compression, filter and
            // interlace methods there are, the last being none.
            fields.write(new byte[] {8, 6, 0, 0, 0});

            ByteArrayOutputStream file = new ByteArrayOutputStream();
            file.write(new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n'});
            chunk(file, "IHDR", header.toByteArray());
            chunk(file, "IDAT", rows.toByteArray());
            chunk(file, "IEND", new byte[0]);
            return file.toByteArray();
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private static void chunk(ByteArrayOutputStream file, String type, byte[] data) throws IOException {
        byte[] name = type.getBytes(StandardCharsets.US_ASCII);
        CRC32 check = new CRC32();
        check.update(name);
        check.update(data);
        DataOutputStream out = new DataOutputStream(file);
        out.writeInt(data.length);
        out.write(name);
        out.write(data);
        out.writeInt((int) check.getValue());
    }
}
