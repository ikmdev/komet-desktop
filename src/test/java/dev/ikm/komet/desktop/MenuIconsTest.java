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

import javafx.application.Platform;
import javafx.scene.image.Image;
import javafx.scene.image.PixelReader;
import javafx.scene.image.PixelWriter;
import javafx.scene.image.WritableImage;
import javafx.scene.paint.Color;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The glyphs of Komet's menu commands as the pictures macOS shows beside them: each is drawn at one and at two
 * pixels to a point, in one colour for a light menu and one for a dark menu, and reaches a menu item as an
 * image file JavaFX can load.
 */
class MenuIconsTest {

    @BeforeAll
    static void startToolkit() throws InterruptedException {
        System.setProperty("glass.platform", "Monocle");
        System.setProperty("monocle.platform", "Headless");
        System.setProperty("prism.order", "sw");
        System.setProperty("prism.text", "t2k");
        CountDownLatch started = new CountDownLatch(1);
        try {
            Platform.startup(started::countDown);
        } catch (IllegalStateException alreadyStarted) {
            started.countDown();
        }
        assertTrue(started.await(10, TimeUnit.SECONDS), "the JavaFX toolkit did not start");
        Platform.setImplicitExit(false);
    }

    @Test
    void everyGlyphIsDrawnAtBothSizesAndInBothColours() {
        List<String> empty = new ArrayList<>();
        for (MenuGlyph glyph : MenuGlyph.values()) {
            for (int scale : List.of(1, 2)) {
                for (boolean dark : List.of(false, true)) {
                    WritableImage image = onFx(() -> MenuIcons.render(glyph, dark, scale));
                    assertEquals(MenuIcons.SIZE * scale, (int) image.getWidth(), glyph.name());
                    assertEquals(MenuIcons.SIZE * scale, (int) image.getHeight(), glyph.name());
                    Ink ink = ink(image);
                    if (ink.pixels < 8 * scale) {
                        empty.add(glyph + " x" + scale + (dark ? " dark" : " light") + ": " + ink.pixels + " pixels");
                    }
                    // Dark menus have light glyphs, light menus dark ones, and nothing else is drawn.
                    assertTrue(dark ? ink.brightest > 0.8 && ink.darkest > 0.8 : ink.brightest < 0.2,
                            glyph + (dark ? " dark: " : " light: ") + ink);
                }
            }
        }
        assertEquals(List.of(), empty, "glyphs that draw nothing, or next to nothing");
    }

    @Test
    void theTwoHalvesAndTheTwoArrangementsOfThemDiffer() {
        // A glyph that shows a place fills that part of its frame, so no two of them are the same picture.
        List<MenuGlyph> places = List.of(MenuGlyph.FILL, MenuGlyph.CENTER, MenuGlyph.LEFT, MenuGlyph.RIGHT, MenuGlyph.TOP,
                MenuGlyph.BOTTOM, MenuGlyph.TOP_LEFT, MenuGlyph.TOP_RIGHT, MenuGlyph.BOTTOM_LEFT,
                MenuGlyph.BOTTOM_RIGHT, MenuGlyph.LEFT_AND_RIGHT, MenuGlyph.RIGHT_AND_LEFT, MenuGlyph.TOP_AND_BOTTOM,
                MenuGlyph.BOTTOM_AND_TOP, MenuGlyph.QUARTERS);
        List<String> pictures = places.stream()
                .map(glyph -> java.util.Arrays.toString(onFx(() -> MenuIcons.pixels(glyph, false, 2))))
                .toList();
        assertEquals(pictures.size(), pictures.stream().distinct().count(), "two places share a picture");
    }

    @Test
    void aGlyphReachesAMenuItemAsAnImageOfItsSizeInPoints() {
        Image image = onFx(() -> MenuIcons.image(MenuGlyph.LEFT, false));
        assertNotNull(image, "the image could not be made; the log says why");
        assertFalse(image.isError());
        // Its size in points whatever the screen: twice the pixels on a Retina screen, at the same size.
        assertEquals(MenuIcons.SIZE, image.getWidth());
        assertEquals(MenuIcons.SIZE, image.getHeight());
        assertTrue(ink(image).pixels > 0);
        // One image for each glyph and appearance, however many menus show it.
        assertTrue(image == onFx(() -> MenuIcons.image(MenuGlyph.LEFT, false)));
        assertFalse(image == onFx(() -> MenuIcons.image(MenuGlyph.LEFT, true)));
    }

    @Test
    void thePngWrittenForAGlyphHoldsItsPixels() {
        WritableImage drawn = onFx(() -> MenuIcons.render(MenuGlyph.QUARTERS, false, 2));
        Image read = new Image(new ByteArrayInputStream(MenuIcons.png(drawn)));
        assertFalse(read.isError(), () -> String.valueOf(read.getException()));
        assertEquals(drawn.getWidth(), read.getWidth());
        assertEquals(drawn.getHeight(), read.getHeight());
        PixelReader expected = drawn.getPixelReader();
        PixelReader actual = read.getPixelReader();
        for (int y = 0; y < drawn.getHeight(); y++) {
            for (int x = 0; x < drawn.getWidth(); x++) {
                int want = expected.getArgb(x, y);
                int got = actual.getArgb(x, y);
                // A pixel that shows nothing has no colour worth comparing.
                if ((want >>> 24) != 0 || (got >>> 24) != 0) {
                    assertEquals(Integer.toHexString(want), Integer.toHexString(got), "pixel " + x + "," + y);
                }
            }
        }
    }

    /**
     * Writes every glyph to one picture, on a light and on a dark ground at twice the size, for a person to
     * look over: {@code target/menu-glyphs.png}.
     */
    @Test
    void theGlyphsCanBeLookedOverInOnePicture() throws IOException {
        MenuGlyph[] glyphs = MenuGlyph.values();
        int scale = 4;
        int cell = (MenuIcons.SIZE + 8) * scale;
        int columns = 12;
        int rows = (glyphs.length + columns - 1) / columns;
        WritableImage sheet = new WritableImage(columns * cell, rows * cell * 2);
        PixelWriter writer = sheet.getPixelWriter();
        for (int half = 0; half < 2; half++) {
            boolean dark = half == 1;
            Color ground = dark ? Color.web("#2b2b2d") : Color.web("#f4f4f6");
            for (int y = 0; y < rows * cell; y++) {
                for (int x = 0; x < columns * cell; x++) {
                    writer.setColor(x, half * rows * cell + y, ground);
                }
            }
            for (int index = 0; index < glyphs.length; index++) {
                MenuGlyph glyph = glyphs[index];
                WritableImage image = onFx(() -> MenuIcons.render(glyph, dark, scale));
                PixelReader reader = image.getPixelReader();
                int left = (index % columns) * cell + 4 * scale;
                int top = half * rows * cell + (index / columns) * cell + 4 * scale;
                for (int y = 0; y < image.getHeight(); y++) {
                    for (int x = 0; x < image.getWidth(); x++) {
                        Color ink = reader.getColor(x, y);
                        writer.setColor(left + x, top + y, ground.interpolate(
                                Color.color(ink.getRed(), ink.getGreen(), ink.getBlue()), ink.getOpacity()));
                    }
                }
            }
        }
        Path file = Path.of("target", "menu-glyphs.png");
        Files.createDirectories(file.getParent());
        Files.write(file, MenuIcons.png(sheet));
        assertTrue(Files.size(file) > 1000);
    }

    /** What an image shows: how many pixels are drawn at all, and how light and dark the drawn ones are. */
    private record Ink(int pixels, double brightest, double darkest) {
    }

    private static Ink ink(Image image) {
        PixelReader reader = image.getPixelReader();
        int pixels = 0;
        double brightest = 0;
        double darkest = 1;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                Color color = reader.getColor(x, y);
                if (color.getOpacity() > 0.2) {
                    pixels++;
                    brightest = Math.max(brightest, color.getBrightness());
                    darkest = Math.min(darkest, color.getBrightness());
                }
            }
        }
        return new Ink(pixels, brightest, darkest);
    }

    private static <T> T onFx(Supplier<T> action) {
        CompletableFuture<T> result = new CompletableFuture<>();
        Platform.runLater(() -> {
            try {
                result.complete(action.get());
            } catch (Throwable failure) {
                result.completeExceptionally(failure);
            }
        });
        return result.orTimeout(10, TimeUnit.SECONDS).join();
    }
}
