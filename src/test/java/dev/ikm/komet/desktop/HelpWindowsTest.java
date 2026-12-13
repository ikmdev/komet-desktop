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
import javafx.scene.Scene;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuBar;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.TextArea;
import javafx.scene.layout.BorderPane;
import javafx.stage.Stage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The windows the Help menu opens its help books in, in a headless toolkit. The book is the tests' own
 * ({@link DesktopTestHelpBook}), found as a service the way a plugin's is. No plugin with a help viewer is on
 * this module's class path, so the window shows the book in the viewer Komet falls back to, which shows a
 * topic's source as text: enough to tell which topic the window is at.
 */
class HelpWindowsTest {

    private static final String TITLE = "Help — " + DesktopTestHelpBook.TITLE;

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

    @AfterEach
    void closeTheHelpWindows() {
        onFx(() -> {
            helpWindows().forEach(Stage::hide);
            return null;
        });
    }

    @Test
    void aBookCommandOpensTheBookInAWindowOfItsOwnAtItsFirstTopic() {
        Menu help = helpMenuOfANewWindow();
        assertEquals(List.of(), onFx(HelpWindowsTest::helpWindows), "no help window before the command");

        fire(help, DesktopTestHelpBook.TITLE);

        List<Stage> windows = onFx(HelpWindowsTest::helpWindows);
        assertEquals(1, windows.size());
        Stage window = windows.getFirst();
        assertTrue(onFx(window::isShowing));
        BorderPane root = assertInstanceOf(BorderPane.class, onFx(() -> window.getScene().getRoot()));
        TextArea topic = assertInstanceOf(TextArea.class, onFx(root::getCenter));
        String shown = onFx(topic::getText);
        assertTrue(shown.startsWith("= The first topic"), shown);
        assertFalse(onFx(topic::isEditable));
    }

    @Test
    void aHelpWindowHasTheMenuBarEveryWindowHasAndIsListedInTheWindowMenu() {
        Menu help = helpMenuOfANewWindow();
        fire(help, DesktopTestHelpBook.TITLE);

        Stage window = onFx(HelpWindowsTest::helpWindows).getFirst();
        MenuBar menuBar = assertInstanceOf(MenuBar.class,
                onFx(() -> ((BorderPane) window.getScene().getRoot()).getTop()));
        // What adding the menus left for later has run by the next turn of the toolkit.
        onFx(() -> null);
        assertEquals(List.of("File", "Edit", "View", "Tools", "Exchange", "Window", "Help"),
                onFx(() -> menuBar.getMenus().stream().map(Menu::getText).toList()));
        // Help is in reach from the help window too, as every window has it: the book's command, the IKE
        // Network's site and About, and no Getting started.
        Menu helpOfTheHelpWindow = onFx(() -> menuBar.getMenus().getLast());
        assertEquals(List.of(DesktopTestHelpBook.TITLE, "About the IKE Network", "About Komet"),
                onFx(() -> helpOfTheHelpWindow.getItems().stream()
                        .filter(item -> !(item instanceof SeparatorMenuItem))
                        .map(MenuItem::getText)
                        .toList()));
        Menu windowMenu = onFx(() -> menuBar.getMenus().stream()
                .filter(menu -> "Window".equals(menu.getText())).findFirst().orElseThrow());
        assertTrue(onFx(() -> windowMenu.getItems().stream().map(MenuItem::getText).toList()).contains(TITLE));
    }

    @Test
    void choosingTheBookAgainKeepsItsOneWindow() {
        Menu help = helpMenuOfANewWindow();
        fire(help, DesktopTestHelpBook.TITLE);
        Stage first = onFx(HelpWindowsTest::helpWindows).getFirst();

        fire(help, DesktopTestHelpBook.TITLE);

        List<Stage> windows = onFx(HelpWindowsTest::helpWindows);
        assertEquals(1, windows.size());
        assertSame(first, windows.getFirst());
        assertTrue(onFx(first::isShowing));
    }

    @Test
    void aBookWhoseWindowWasClosedOpensAgain() {
        Menu help = helpMenuOfANewWindow();
        fire(help, DesktopTestHelpBook.TITLE);
        Stage first = onFx(HelpWindowsTest::helpWindows).getFirst();
        onFx(() -> {
            first.hide();
            return null;
        });
        assertEquals(List.of(), onFx(HelpWindowsTest::helpWindows));

        fire(help, DesktopTestHelpBook.TITLE);

        List<Stage> windows = onFx(HelpWindowsTest::helpWindows);
        assertEquals(1, windows.size());
        assertNotSame(first, windows.getFirst());
        assertTrue(onFx(() -> windows.getFirst().isShowing()));
    }

    @Test
    void aTopicAskedForOpensItsBooksWindowAtItOrTurnsTheOpenWindowToIt() {
        AppMenu menu = onFx(() -> new AppMenu(null));
        DesktopTestHelpBook book = new DesktopTestHelpBook();
        onFx(() -> {
            menu.showHelp(book, "second");
            return null;
        });
        List<Stage> windows = onFx(HelpWindowsTest::helpWindows);
        assertEquals(1, windows.size());
        Stage window = windows.getFirst();
        assertTrue(shownIn(window).startsWith("= The second topic"), shownIn(window));

        onFx(() -> {
            menu.showHelp(book, "first");
            return null;
        });
        assertEquals(List.of(window), onFx(HelpWindowsTest::helpWindows), "the book keeps its one window");
        assertTrue(shownIn(window).startsWith("= The first topic"), shownIn(window));
    }

    /** The topic a help window shows, as the source viewer of a Komet with no viewer service shows it. */
    private static String shownIn(Stage window) {
        BorderPane root = assertInstanceOf(BorderPane.class, onFx(() -> window.getScene().getRoot()));
        TextArea topic = assertInstanceOf(TextArea.class, onFx(root::getCenter));
        return onFx(topic::getText);
    }

    /** The Help menu of a window with Komet's menu bar, as a journal has it. */
    private static Menu helpMenuOfANewWindow() {
        BorderPane root = new BorderPane();
        onFx(() -> {
            Stage stage = new Stage();
            stage.setScene(new Scene(root, 400, 300));
            stage.setTitle("A journal");
            new AppMenu(null).installMenuBar(stage, root::setTop);
            return null;
        });
        onFx(() -> null);
        return onFx(() -> ((MenuBar) root.getTop()).getMenus().getLast());
    }

    private static void fire(Menu menu, String command) {
        onFx(() -> {
            menu.getItems().stream()
                    .filter(item -> command.equals(item.getText()))
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("no " + command + " in " + menu.getText()))
                    .fire();
            return null;
        });
    }

    /** The help windows that are open: the showing windows with the book's window title. */
    private static List<Stage> helpWindows() {
        return javafx.stage.Window.getWindows().stream()
                .filter(window -> window instanceof Stage stage && TITLE.equals(stage.getTitle()))
                .map(Stage.class::cast)
                .toList();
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
