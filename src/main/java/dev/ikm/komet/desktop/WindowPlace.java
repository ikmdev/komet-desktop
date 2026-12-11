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

import java.util.List;

/**
 * A place a window can take on its screen, as the macOS Window menu offers them: the whole of the area the
 * screen leaves to windows, the middle of it, a half or a quarter. A place is a share of that area, so it
 * suits any screen.
 */
enum WindowPlace {

    /** The whole area. */
    FILL("Fill", 0, 0, 1, 1),
    /** The middle of the area, at the window's own size. */
    CENTER("Center", 0, 0, 1, 1),
    LEFT("Left", 0, 0, 0.5, 1),
    RIGHT("Right", 0.5, 0, 0.5, 1),
    TOP("Top", 0, 0, 1, 0.5),
    BOTTOM("Bottom", 0, 0.5, 1, 0.5),
    TOP_LEFT("Top Left", 0, 0, 0.5, 0.5),
    TOP_RIGHT("Top Right", 0.5, 0, 0.5, 0.5),
    BOTTOM_LEFT("Bottom Left", 0, 0.5, 0.5, 0.5),
    BOTTOM_RIGHT("Bottom Right", 0.5, 0.5, 0.5, 0.5);

    /** The halves, in the order the menu lists them. */
    static final List<WindowPlace> HALVES = List.of(LEFT, RIGHT, TOP, BOTTOM);

    /** The quarters, in the order the menu lists them. */
    static final List<WindowPlace> QUARTERS = List.of(TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT);

    private final String title;
    private final double x;
    private final double y;
    private final double width;
    private final double height;

    WindowPlace(String title, double x, double y, double width, double height) {
        this.title = title;
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
    }

    /**
     * The place's name in the Window menu.
     *
     * @return the name
     */
    String title() {
        return title;
    }

    /**
     * The place as shares of the area: where it starts and how much it takes, each from 0 to 1. Center
     * has the whole area for its share, since where it puts a window depends on the window's size.
     *
     * @return the shares
     */
    Rectangle2D share() {
        return new Rectangle2D(x, y, width, height);
    }

    /**
     * The bounds this place gives a window.
     *
     * @param area   the part of the screen that windows may use: the screen without its menu bar and Dock
     * @param window the window's bounds now; Center keeps their size, shrunk to the area if it is larger
     * @return the bounds, in whole pixels
     */
    Rectangle2D bounds(Rectangle2D area, Rectangle2D window) {
        if (this == CENTER) {
            double centeredWidth = Math.min(window.getWidth(), area.getWidth());
            double centeredHeight = Math.min(window.getHeight(), area.getHeight());
            return new Rectangle2D(Math.rint(area.getMinX() + (area.getWidth() - centeredWidth) / 2),
                    Math.rint(area.getMinY() + (area.getHeight() - centeredHeight) / 2), centeredWidth, centeredHeight);
        }
        // Each edge is worked out once, from the area, so two halves share their edge: no gap and no overlap
        // on a screen with an odd number of pixels.
        double left = edge(area.getMinX(), area.getWidth(), x);
        double right = edge(area.getMinX(), area.getWidth(), x + width);
        double top = edge(area.getMinY(), area.getHeight(), y);
        double bottom = edge(area.getMinY(), area.getHeight(), y + height);
        return new Rectangle2D(left, top, right - left, bottom - top);
    }

    private static double edge(double start, double extent, double share) {
        return start + Math.rint(extent * share);
    }

    /**
     * Places for several windows at once: the window in front takes the first, the window used before it
     * the second, and so on.
     */
    enum Arrangement {

        LEFT_AND_RIGHT("Left & Right", LEFT, RIGHT),
        RIGHT_AND_LEFT("Right & Left", RIGHT, LEFT),
        TOP_AND_BOTTOM("Top & Bottom", TOP, BOTTOM),
        BOTTOM_AND_TOP("Bottom & Top", BOTTOM, TOP),
        QUARTERS("Quarters", TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT);

        private final String title;
        private final List<WindowPlace> places;

        Arrangement(String title, WindowPlace... places) {
            this.title = title;
            this.places = List.of(places);
        }

        /**
         * The arrangement's name in the Window menu.
         *
         * @return the name
         */
        String title() {
            return title;
        }

        /**
         * The places, the window in front's first.
         *
         * @return the places
         */
        List<WindowPlace> places() {
            return places;
        }
    }
}
