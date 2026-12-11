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
import javafx.geometry.Rectangle2D;
import javafx.stage.Screen;
import javafx.stage.Stage;

import java.util.List;

/**
 * Puts windows in the places of the Window menu ({@link WindowPlace}) and takes one back to the size it had
 * before. macOS does this itself for an app whose Window menu it manages; JavaFX's menus are not that menu,
 * so Komet moves its own windows, on every platform alike.
 *
 * <p>The size to go back to is the one the reader last gave the window: its bounds when the first place was
 * chosen, or its bounds when a later place was chosen after the reader had moved or resized it again. A
 * window that was zoomed then goes back to being zoomed, not to the size it had under the zoom.
 */
final class WindowPlacer {

    /** The key a window keeps what to go back to under, a {@link Previous}. */
    private static final String PREVIOUS = "komet.windowPlacer.previous";

    /**
     * What a window goes back to.
     *
     * @param bounds    its bounds on the screen
     * @param maximized whether it was zoomed to the screen, which it then is again
     */
    private record Previous(Rectangle2D bounds, boolean maximized) {
    }

    /** The key a window keeps the bounds a place last gave it under. */
    private static final String PLACED = "komet.windowPlacer.placed";

    private WindowPlacer() {
    }

    /**
     * Puts a window in a place on the screen it is on.
     *
     * @param stage the window
     * @param place the place
     */
    static void place(Stage stage, WindowPlace place) {
        place(stage, place, areaOf(stage));
    }

    /**
     * Puts a window in a place of an area. A full-screen window stays as it is: it has no place but the
     * screen.
     *
     * @param stage the window
     * @param place the place
     * @param area  the part of a screen that windows may use
     */
    static void place(Stage stage, WindowPlace place, Rectangle2D area) {
        if (stage.isFullScreen()) {
            return;
        }
        // The window as the reader sees it, read before a zoom is undone: undoing it brings back the size
        // the window had under the zoom, which the reader may never have seen.
        Rectangle2D seen = boundsOf(stage);
        boolean maximized = stage.isMaximized();
        boolean whereAPlacePutIt = !maximized
                && stage.getProperties().get(PLACED) instanceof Rectangle2D placed && near(placed, seen);
        if (!whereAPlacePutIt || !canReturn(stage)) {
            stage.getProperties().put(PREVIOUS, new Previous(seen, maximized));
        }
        if (maximized) {
            stage.setMaximized(false);
        }
        Rectangle2D target = place.bounds(area, seen);
        moveTo(stage, target);
        stage.getProperties().put(PLACED, target);
        // A window does not go below its smallest size, so it may not be exactly where it was sent. What it
        // settles at is what "where a place put it" means the next time.
        Platform.runLater(() -> {
            if (stage.getProperties().get(PLACED) == target) {
                stage.getProperties().put(PLACED, boundsOf(stage));
            }
        });
    }

    /**
     * Arranges windows on the screen of the first: each takes the arrangement's next place, and the first
     * ends in front. Windows beyond the arrangement's places stay where they are.
     *
     * @param frontFirst  the windows, the one in front first, then by how recently each was used
     * @param arrangement the arrangement
     */
    static void arrange(List<Stage> frontFirst, WindowPlace.Arrangement arrangement) {
        if (frontFirst.isEmpty()) {
            return;
        }
        Rectangle2D area = areaOf(frontFirst.getFirst());
        int count = Math.min(frontFirst.size(), arrangement.places().size());
        for (int index = 0; index < count; index++) {
            place(frontFirst.get(index), arrangement.places().get(index), area);
        }
        for (int index = count - 1; index >= 0; index--) {
            frontFirst.get(index).toFront();
        }
    }

    /**
     * Whether a window has a size to go back to: a place was chosen for it since it last went back.
     *
     * @param stage the window
     * @return whether Return to Previous Size applies
     */
    static boolean canReturn(Stage stage) {
        return stage.getProperties().get(PREVIOUS) instanceof Previous;
    }

    /**
     * Takes a window back to the bounds it had before a place was chosen for it, or to being zoomed if it
     * was.
     *
     * @param stage the window
     */
    static void returnToPreviousSize(Stage stage) {
        if (stage.isFullScreen() || !(stage.getProperties().get(PREVIOUS) instanceof Previous previous)) {
            return;
        }
        if (previous.maximized()) {
            stage.setMaximized(true);
        } else {
            if (stage.isMaximized()) {
                stage.setMaximized(false);
            }
            moveTo(stage, previous.bounds());
        }
        stage.getProperties().remove(PREVIOUS);
        stage.getProperties().remove(PLACED);
    }

    /**
     * The part of its screen a window may use: the visual bounds of the screen that holds most of the
     * window, or of the primary screen when the window is on none.
     *
     * @param stage the window
     * @return the area
     */
    static Rectangle2D areaOf(Stage stage) {
        List<Screen> screens = Screen.getScreens();
        int index = mostCovered(boundsOf(stage), screens.stream().map(Screen::getBounds).toList());
        return (index < 0 ? Screen.getPrimary() : screens.get(index)).getVisualBounds();
    }

    /**
     * Which screen holds most of a window.
     *
     * @param window  the window's bounds
     * @param screens the screens' bounds
     * @return the index of the screen the window covers most of, or -1 when it is on none
     */
    static int mostCovered(Rectangle2D window, List<Rectangle2D> screens) {
        int best = -1;
        double bestCover = 0;
        for (int index = 0; index < screens.size(); index++) {
            Rectangle2D screen = screens.get(index);
            double coveredWidth = Math.min(window.getMaxX(), screen.getMaxX()) - Math.max(window.getMinX(), screen.getMinX());
            double coveredHeight = Math.min(window.getMaxY(), screen.getMaxY()) - Math.max(window.getMinY(), screen.getMinY());
            double cover = coveredWidth > 0 && coveredHeight > 0 ? coveredWidth * coveredHeight : 0;
            if (cover > bestCover) {
                best = index;
                bestCover = cover;
            }
        }
        return best;
    }

    /**
     * A window's bounds on the screen.
     *
     * @param stage the window
     * @return its bounds
     */
    static Rectangle2D boundsOf(Stage stage) {
        return new Rectangle2D(stage.getX(), stage.getY(), stage.getWidth(), stage.getHeight());
    }

    private static void moveTo(Stage stage, Rectangle2D bounds) {
        stage.setX(bounds.getMinX());
        stage.setY(bounds.getMinY());
        stage.setWidth(bounds.getWidth());
        stage.setHeight(bounds.getHeight());
    }

    /** Whether two bounds are the same to within a pixel, which rounding on a scaled screen can cost. */
    private static boolean near(Rectangle2D one, Rectangle2D other) {
        return Math.abs(one.getMinX() - other.getMinX()) <= 1 && Math.abs(one.getMinY() - other.getMinY()) <= 1
                && Math.abs(one.getWidth() - other.getWidth()) <= 1 && Math.abs(one.getHeight() - other.getHeight()) <= 1;
    }
}
