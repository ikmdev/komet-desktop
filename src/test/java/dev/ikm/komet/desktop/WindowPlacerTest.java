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
import javafx.scene.Scene;
import javafx.scene.layout.BorderPane;
import javafx.stage.Stage;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Windows moved to the places of the Window menu, in a headless toolkit: a window goes where its place is,
 * and Return to Previous Size takes it back to the bounds the reader last gave it.
 */
class WindowPlacerTest {

    /** An area inside the headless screen. */
    private static final Rectangle2D AREA = new Rectangle2D(0, 20, 1000, 600);

    private static final Rectangle2D START = new Rectangle2D(120, 140, 400, 300);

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
    void aWindowGoesToItsPlaceAndBackToTheSizeItHad() {
        Stage stage = shown(START);
        try {
            assertFalse(onFx(() -> WindowPlacer.canReturn(stage)), "nothing to go back to before a place is chosen");

            place(stage, WindowPlace.LEFT);
            assertEquals(new Rectangle2D(0, 20, 500, 600), bounds(stage));
            assertTrue(onFx(() -> WindowPlacer.canReturn(stage)));

            // A second place straight after the first keeps the size to go back to.
            place(stage, WindowPlace.TOP_RIGHT);
            assertEquals(new Rectangle2D(500, 20, 500, 300), bounds(stage));

            onFx(() -> {
                WindowPlacer.returnToPreviousSize(stage);
                return null;
            });
            assertEquals(START, bounds(stage));
            assertFalse(onFx(() -> WindowPlacer.canReturn(stage)), "it went back; there is nothing further back");
        } finally {
            hide(stage);
        }
    }

    @Test
    void theSizeToGoBackToIsTheOneTheReaderLastGaveTheWindow() {
        Stage stage = shown(START);
        try {
            place(stage, WindowPlace.LEFT);
            // The reader drags the window somewhere else and resizes it, then chooses another place.
            Rectangle2D dragged = new Rectangle2D(60, 80, 520, 360);
            onFx(() -> {
                stage.setX(dragged.getMinX());
                stage.setY(dragged.getMinY());
                stage.setWidth(dragged.getWidth());
                stage.setHeight(dragged.getHeight());
                return null;
            });
            place(stage, WindowPlace.FILL);
            assertEquals(AREA, bounds(stage));

            onFx(() -> {
                WindowPlacer.returnToPreviousSize(stage);
                return null;
            });
            assertEquals(dragged, bounds(stage));
        } finally {
            hide(stage);
        }
    }

    @Test
    void aZoomedWindowGoesBackToBeingZoomed() {
        Stage stage = shown(START);
        try {
            onFx(() -> {
                stage.setMaximized(true);
                return null;
            });
            assertTrue(onFx(stage::isMaximized));

            place(stage, WindowPlace.LEFT);
            assertFalse(onFx(stage::isMaximized), "a window in a place is not zoomed");
            assertEquals(new Rectangle2D(0, 20, 500, 600), bounds(stage));

            onFx(() -> {
                WindowPlacer.returnToPreviousSize(stage);
                return null;
            });
            assertTrue(onFx(stage::isMaximized), "it was zoomed before the place was chosen, and is again");
            assertFalse(onFx(() -> WindowPlacer.canReturn(stage)));
        } finally {
            hide(stage);
        }
    }

    @Test
    void centerKeepsTheSize() {
        Stage stage = shown(START);
        try {
            place(stage, WindowPlace.CENTER);
            assertEquals(new Rectangle2D(300, 170, 400, 300), bounds(stage));
        } finally {
            hide(stage);
        }
    }

    @Test
    void anArrangementPlacesTheWindowInFrontFirst() {
        Stage front = shown(START);
        Stage other = shown(new Rectangle2D(200, 220, 420, 320));
        Stage third = shown(new Rectangle2D(240, 260, 300, 200));
        try {
            Rectangle2D area = onFx(() -> WindowPlacer.areaOf(front));
            onFx(() -> {
                WindowPlacer.arrange(List.of(front, other, third), WindowPlace.Arrangement.RIGHT_AND_LEFT);
                return null;
            });
            assertEquals(WindowPlace.RIGHT.bounds(area, START), bounds(front));
            assertEquals(WindowPlace.LEFT.bounds(area, START), bounds(other));
            // Two places, three windows: the third stays where it was.
            assertEquals(new Rectangle2D(240, 260, 300, 200), bounds(third));
            assertFalse(onFx(() -> WindowPlacer.canReturn(third)));
        } finally {
            hide(front);
            hide(other);
            hide(third);
        }
    }

    private static void place(Stage stage, WindowPlace place) {
        onFx(() -> {
            WindowPlacer.place(stage, place, AREA);
            return null;
        });
    }

    private static Stage shown(Rectangle2D at) {
        return onFx(() -> {
            Stage stage = new Stage();
            stage.setScene(new Scene(new BorderPane(), 200, 100));
            stage.setX(at.getMinX());
            stage.setY(at.getMinY());
            stage.setWidth(at.getWidth());
            stage.setHeight(at.getHeight());
            stage.show();
            return stage;
        });
    }

    private static void hide(Stage stage) {
        onFx(() -> {
            stage.hide();
            return null;
        });
    }

    /** The window's bounds once the toolkit has run what the last change left for later. */
    private static Rectangle2D bounds(Stage stage) {
        onFx(() -> null);
        return onFx(() -> WindowPlacer.boundsOf(stage));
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
