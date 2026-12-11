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

import javafx.geometry.Rectangle2D;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The places of the Window menu as bounds on a screen: the halves and the quarters share the usable area out
 * with no gap and no overlap, Fill takes all of it, and Center keeps the window's size.
 */
class WindowPlaceTest {

    /** A screen's usable area below a menu bar and beside a Dock, odd in both directions. */
    private static final Rectangle2D AREA = new Rectangle2D(71, 25, 1369, 875);

    private static final Rectangle2D WINDOW = new Rectangle2D(300, 200, 640, 480);

    @Test
    void fillTakesTheWholeArea() {
        assertEquals(AREA, WindowPlace.FILL.bounds(AREA, WINDOW));
    }

    @Test
    void centerKeepsTheSizeAndPutsTheWindowInTheMiddle() {
        Rectangle2D centered = WindowPlace.CENTER.bounds(AREA, WINDOW);
        assertEquals(WINDOW.getWidth(), centered.getWidth());
        assertEquals(WINDOW.getHeight(), centered.getHeight());
        assertEquals(AREA.getMinX() + AREA.getWidth() / 2, centered.getMinX() + centered.getWidth() / 2, 0.5);
        assertEquals(AREA.getMinY() + AREA.getHeight() / 2, centered.getMinY() + centered.getHeight() / 2, 0.5);
    }

    @Test
    void centerShrinksAWindowLargerThanTheAreaToIt() {
        assertEquals(AREA, WindowPlace.CENTER.bounds(AREA, new Rectangle2D(0, 0, 4000, 3000)));
    }

    @Test
    void theHalvesShareTheAreaWithNoGapAndNoOverlap() {
        assertSharesOut(List.of(WindowPlace.LEFT, WindowPlace.RIGHT));
        assertSharesOut(List.of(WindowPlace.TOP, WindowPlace.BOTTOM));
        Rectangle2D left = WindowPlace.LEFT.bounds(AREA, WINDOW);
        Rectangle2D right = WindowPlace.RIGHT.bounds(AREA, WINDOW);
        assertEquals(left.getMaxX(), right.getMinX(), "the two halves meet");
        assertEquals(AREA.getHeight(), left.getHeight());
        Rectangle2D top = WindowPlace.TOP.bounds(AREA, WINDOW);
        assertEquals(top.getMaxY(), WindowPlace.BOTTOM.bounds(AREA, WINDOW).getMinY(), "the two halves meet");
        assertEquals(AREA.getWidth(), top.getWidth());
    }

    @Test
    void theQuartersShareTheAreaWithNoGapAndNoOverlap() {
        assertSharesOut(WindowPlace.QUARTERS);
        Rectangle2D topLeft = WindowPlace.TOP_LEFT.bounds(AREA, WINDOW);
        assertEquals(AREA.getMinX(), topLeft.getMinX());
        assertEquals(AREA.getMinY(), topLeft.getMinY());
        Rectangle2D bottomRight = WindowPlace.BOTTOM_RIGHT.bounds(AREA, WINDOW);
        assertEquals(AREA.getMaxX(), bottomRight.getMaxX());
        assertEquals(AREA.getMaxY(), bottomRight.getMaxY());
        // A quarter is the corner of two halves.
        assertEquals(WindowPlace.LEFT.bounds(AREA, WINDOW).getWidth(), topLeft.getWidth());
        assertEquals(WindowPlace.TOP.bounds(AREA, WINDOW).getHeight(), topLeft.getHeight());
    }

    @Test
    void everyPlaceIsInWholePixels() {
        for (WindowPlace place : WindowPlace.values()) {
            Rectangle2D bounds = place.bounds(AREA, WINDOW);
            for (double value : List.of(bounds.getMinX(), bounds.getMinY(), bounds.getWidth(), bounds.getHeight())) {
                assertEquals(Math.rint(value), value, place + ": " + bounds);
            }
        }
    }

    @Test
    void anArrangementGivesEachWindowAPlaceOfItsOwn() {
        for (WindowPlace.Arrangement arrangement : WindowPlace.Arrangement.values()) {
            assertSharesOut(arrangement.places());
        }
        assertEquals(List.of(WindowPlace.RIGHT, WindowPlace.LEFT), WindowPlace.Arrangement.RIGHT_AND_LEFT.places(),
                "the window in front takes the side named first");
    }

    @Test
    void aWindowIsOnTheScreenThatHoldsMostOfIt() {
        List<Rectangle2D> screens = List.of(new Rectangle2D(0, 0, 1440, 900), new Rectangle2D(1440, 0, 1920, 1080));
        assertEquals(0, WindowPlacer.mostCovered(new Rectangle2D(100, 100, 600, 400), screens));
        assertEquals(1, WindowPlacer.mostCovered(new Rectangle2D(1300, 100, 600, 400), screens));
        assertEquals(-1, WindowPlacer.mostCovered(new Rectangle2D(5000, 5000, 600, 400), screens));
    }

    /** The places cover the area exactly: their sizes add up to it, none leaves it, and no two overlap. */
    private static void assertSharesOut(List<WindowPlace> places) {
        List<Rectangle2D> bounds = places.stream().map(place -> place.bounds(AREA, WINDOW)).toList();
        double covered = 0;
        for (int index = 0; index < bounds.size(); index++) {
            Rectangle2D one = bounds.get(index);
            assertTrue(AREA.contains(one), places.get(index) + " leaves the area: " + one);
            covered += one.getWidth() * one.getHeight();
            for (int other = index + 1; other < bounds.size(); other++) {
                Rectangle2D two = bounds.get(other);
                boolean overlap = one.getMinX() < two.getMaxX() && two.getMinX() < one.getMaxX()
                        && one.getMinY() < two.getMaxY() && two.getMinY() < one.getMaxY();
                assertFalse(overlap, places.get(index) + " overlaps " + places.get(other));
            }
        }
        assertEquals(AREA.getWidth() * AREA.getHeight(), covered, places.toString());
    }
}
