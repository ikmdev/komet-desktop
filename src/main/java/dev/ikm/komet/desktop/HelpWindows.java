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

import dev.ikm.komet.layout.help.KlHelp;
import dev.ikm.komet.layout.help.KlHelpProvider;
import dev.ikm.komet.layout.help.KlHelpViewer;
import javafx.scene.Scene;
import javafx.scene.layout.BorderPane;
import javafx.stage.Stage;
import javafx.stage.WindowEvent;

import java.util.HashMap;
import java.util.Map;

import static dev.ikm.komet.desktop.util.CssFile.KOMET_CSS;
import static dev.ikm.komet.desktop.util.CssFile.KVIEW_CSS;
import static dev.ikm.komet.desktop.util.CssUtils.addStylesheets;

/**
 * The help books' windows. A book command of the Help menu opens its book in a window of its own, in the
 * viewer a card's help drawer shows the book in ({@link KlHelp#viewer(KlHelpProvider)}), at the book's first
 * topic. From there the viewer's contents, search, and back and forward reach the rest.
 *
 * <p>A book has one window. Choosing the book again brings that window to the front, at the topic it was
 * left at. Closing the window ends it, and the book opens at its first topic the next time.
 *
 * <p>The windows also show a topic Komet is asked for ({@link #show(KlHelpProvider, String)}), as when the
 * Komet Assistant opens one for the person: the book's window opens at that topic, or turns to it, a step the
 * viewer's back button undoes.
 *
 * <p>The window has the menu bar every Komet window has, so Help and Close Window are in reach while it is
 * in front, and it is listed in every window's Window menu.
 */
final class HelpWindows {

    /** The size a help window opens at: a column of text a little wider than the help drawer's. */
    private static final double WIDTH = 620;
    private static final double HEIGHT = 720;

    private final AppMenu appMenu;

    /** A book's open window and the viewer in it. */
    private record Shown(Stage stage, KlHelpViewer viewer) {
    }

    /** The open windows, by their book's identifier. */
    private final Map<String, Shown> open = new HashMap<>();

    /**
     * @param appMenu Komet's menus, which give each window its menu bar
     */
    HelpWindows(AppMenu appMenu) {
        this.appMenu = appMenu;
    }

    /**
     * Shows a book's window, or brings it to the front if the book has one. Call on the JavaFX thread.
     *
     * @param book the book, which has at least one topic
     */
    void show(KlHelpProvider book) {
        show(book, null);
    }

    /**
     * Shows a topic in its book's window: opens the window at the topic, or brings it to the front turned to the
     * topic. Call on the JavaFX thread.
     *
     * @param book    the book, which has at least one topic
     * @param topicId the topic to show; {@code null} for the book's first topic in a new window, and the topic it
     *                was left at in an open one
     */
    void show(KlHelpProvider book, String topicId) {
        Shown shown = open.get(book.bookId());
        if (shown != null) {
            if (topicId != null) {
                shown.viewer().show(topicId);
            }
            shown.stage().setIconified(false);
            shown.stage().toFront();
            shown.stage().requestFocus();
            return;
        }
        KlHelpViewer viewer = KlHelp.viewer(book);
        BorderPane root = new BorderPane(viewer.fxObject());
        // The light panel the help drawer is.
        root.setStyle("-fx-background-color: white;");
        Scene scene = new Scene(root, WIDTH, HEIGHT);
        addStylesheets(scene, KOMET_CSS, KVIEW_CSS);

        Stage stage = new Stage();
        appMenu.windowIcon().ifPresent(icon -> stage.getIcons().setAll(icon));
        stage.setScene(scene);
        // The title before the menu bar: the Window menu lists the window by it.
        stage.setTitle(title(book));
        appMenu.installMenuBar(stage, root::setTop);
        Shown opened = new Shown(stage, viewer);
        stage.addEventHandler(WindowEvent.WINDOW_HIDDEN, _ -> open.remove(book.bookId(), opened));
        open.put(book.bookId(), opened);

        viewer.show(topicId != null ? topicId : book.contents().getFirst().topicId());
        stage.show();
    }

    /**
     * The title of a book's window.
     *
     * @param book the book
     * @return the title
     */
    static String title(KlHelpProvider book) {
        return "Help — " + book.title();
    }
}
