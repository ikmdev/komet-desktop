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
import javafx.scene.control.CheckMenuItem;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuBar;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.TextField;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCombination;
import javafx.scene.layout.BorderPane;
import javafx.stage.Stage;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The menu bars of Komet's windows, in a headless toolkit. Every window's menu bar comes from one definition, so
 * each window offers the same menus and commands on every platform; on macOS the window in front supplies the
 * screen's menu bar, so a command missing from one window is out of reach while that window is in front.
 */
class MenuBarTest {

    /** The menus of a window once a knowledge base is open, Window inserted before Help. */
    private static final List<String> MENUS = List.of("File", "Edit", "View", "Tools", "Exchange", "Window", "Help");

    private static final List<String> EXCHANGE_COMMANDS = List.of("Info", "Pull", "Sync");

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
    void everyWindowHasTheSameMenusAndCommands() {
        AppMenu appMenu = new AppMenu(null);
        Window journal = onFx(Window::new);
        Window landingPage = onFx(Window::new);
        Window layoutEditor = onFx(Window::new);
        onFx(() -> {
            appMenu.installMenuBar(journal.stage, journal.root::setTop);
            appMenu.installMenuBar(landingPage.stage, landingPage.root::setTop);
            appMenu.installMenuBar(layoutEditor.stage, layoutEditor.root::setTop, new MenuItem("Save Layout"));
            return null;
        });

        for (Window window : List.of(journal, landingPage, layoutEditor)) {
            assertEquals(MENUS, menuNames(window));
        }
        // The Window menu lists the open windows, which change; every other menu is the same in each window.
        for (String menu : List.of("Edit", "View", "Tools", "Exchange", "Help")) {
            assertEquals(commands(journal, menu), commands(landingPage, menu), menu);
            assertEquals(commands(journal, menu), commands(layoutEditor, menu), menu);
        }
        assertEquals(EXCHANGE_COMMANDS, commands(journal, "Exchange"));
        assertEquals(List.of("Import Dataset…", "Export Dataset…", "Close Window", "Settings…",
                "Classic Komet Preferences…", "Quit"), commands(journal, "File"));
        assertEquals(commands(journal, "File"), commands(landingPage, "File"));
        // A window's own commands come first in File, before the ones every window has.
        assertEquals("Save Layout", commands(layoutEditor, "File").getFirst());
        assertEquals(commands(journal, "File"), commands(layoutEditor, "File").subList(1, commands(layoutEditor, "File").size()));
        assertEquals(List.of("Getting started", "About Komet"), commands(journal, "Help"));
    }

    @Test
    void beforeAKnowledgeBaseIsOpenAPageHasFileExchangeAndHelp() {
        Window page = onFx(Window::new);
        onFx(() -> {
            new AppMenu(null).installMenuBar(page.root);
            return null;
        });
        assertEquals(List.of("File", "Exchange", "Help"), menuNames(page));
        assertEquals(List.of("Close Window", "Settings…", "Quit"), commands(page, "File"));
        assertEquals(EXCHANGE_COMMANDS, commands(page, "Exchange"));
    }

    @Test
    void noTwoCommandsShareAShortcut() {
        Window layoutEditor = onFx(Window::new);
        onFx(() -> {
            new AppMenu(null).installMenuBar(layoutEditor.stage, layoutEditor.root::setTop, new MenuItem("Save Layout"));
            return null;
        });
        menuNames(layoutEditor);
        List<KeyCombination> shortcuts = onFx(() -> menuBar(layoutEditor).getMenus().stream()
                .flatMap(menu -> commandsWithin(menu).stream())
                .map(MenuItem::getAccelerator)
                .filter(Objects::nonNull)
                .toList());
        assertEquals(shortcuts.size(), new HashSet<>(shortcuts).size(), shortcuts.toString());
    }

    @Test
    void onMacAboutSettingsAndQuitLeaveEveryMenuBarForTheAppMenu() {
        AppMenu appMenu = new AppMenu(null);
        Window layoutEditor = onFx(Window::new);
        Window page = onFx(Window::new);
        onFx(() -> {
            appMenu.installMenuBar(layoutEditor.stage, layoutEditor.root::setTop, new MenuItem("Save Layout"));
            appMenu.installMenuBar(page.root);
            return null;
        });
        List<String> unchanged = List.of("Edit", "View", "Tools", "Exchange");
        List<List<String>> before = unchanged.stream().map(menu -> commands(layoutEditor, menu)).toList();

        // What each menu bar does once MacAppMenu has put the three in the app menu.
        onFx(() -> {
            AppMenu.withoutAppCommands(menuBar(layoutEditor));
            AppMenu.withoutAppCommands(menuBar(page));
            return null;
        });

        assertEquals(List.of("Save Layout", "Import Dataset…", "Export Dataset…", "Close Window",
                "Classic Komet Preferences…"), commands(layoutEditor, "File"));
        assertEquals(List.of("Getting started"), commands(layoutEditor, "Help"));
        assertEquals(List.of("Close Window"), commands(page, "File"));
        assertEquals(List.of("Getting started"), commands(page, "Help"));
        assertEquals(before, unchanged.stream().map(menu -> commands(layoutEditor, menu)).toList());
        // The separators that set them apart go with them.
        for (Window window : List.of(layoutEditor, page)) {
            for (String name : List.of("File", "Help")) {
                Menu menu = menu(window, name);
                assertTrue(separatorsSeparate(menu), () -> name + ": " + onFx(() -> menu.getItems().toString()));
            }
        }
    }

    @Test
    void withNoAppMenuToReachAboutSettingsAndQuitStayInHelpAndFile() {
        // The headless toolkit has no app menu, as Windows and Linux have none.
        assertFalse(MacAppMenu.reachable());
        Window page = onFx(Window::new);
        onFx(() -> {
            new AppMenu(null).installMenuBar(page.root);
            return null;
        });
        assertEquals(List.of("Close Window", "Settings…", "Quit"), commands(page, "File"));
        assertEquals(List.of("Getting started", "About Komet"), commands(page, "Help"));
    }

    @Test
    void theEditCommandsActOnTheTextThatHasTheFocus() {
        Window window = onFx(Window::new);
        TextField field = onFx(() -> {
            TextField text = new TextField("menus");
            window.root.setCenter(text);
            window.stage.show();
            text.requestFocus();
            // A text field selects its text as it takes the focus; start with nothing selected.
            text.deselect();
            new AppMenu(null).installMenuBar(window.stage, window.root::setTop);
            return text;
        });
        try {
            Menu edit = menu(window, "Edit");
            Set<String> enabled = enabledWhenOpened(edit);
            assertTrue(enabled.containsAll(Set.of("Paste", "Select All")), enabled.toString());
            assertFalse(enabled.contains("Copy") || enabled.contains("Cut"), "nothing is selected: " + enabled);

            onFx(() -> {
                item(edit, "Select All").fire();
                return null;
            });
            assertEquals("menus", onFx(field::getSelectedText));
            enabled = enabledWhenOpened(edit);
            assertTrue(enabled.containsAll(Set.of("Cut", "Copy", "Paste", "Select All")), enabled.toString());

            // With the focus away from any text, no Edit command applies.
            onFx(() -> {
                window.root.setCenter(null);
                window.root.requestFocus();
                return null;
            });
            assertEquals(Set.of(), enabledWhenOpened(edit));
        } finally {
            onFx(() -> {
                window.stage.hide();
                return null;
            });
        }
    }

    @Test
    void theWindowMenuHasTheSystemsCommandsAndThenTheOpenWindows() {
        Window journal = onFx(Window::new);
        onFx(() -> {
            journal.stage.setTitle("A journal of its own");
            new AppMenu(null).installMenuBar(journal.stage, journal.root::setTop);
            return null;
        });
        List<String> commands = commands(journal, "Window");
        List<String> systems = List.of("Close", "Minimize", "Zoom", "Fill", "Center", "Move & Resize",
                "Bring All to Front", "Cycle Through Windows");
        assertEquals(systems, commands.subList(0, systems.size()));
        // After them, the windows: every one that is listed, this one among them.
        List<String> windows = commands.subList(systems.size(), commands.size());
        assertTrue(windows.contains("A journal of its own"), windows.toString());
        assertTrue(separatorsSeparate(menu(journal, "Window")));

        Menu moveAndResize = submenu(menu(journal, "Window"), "Move & Resize");
        assertEquals(List.of("Halves", "Left", "Right", "Top", "Bottom",
                "Quarters", "Top Left", "Top Right", "Bottom Left", "Bottom Right",
                "Arrange", "Left & Right", "Right & Left", "Top & Bottom", "Bottom & Top", "Quarters",
                "Return to Previous Size"), onFx(() -> moveAndResize.getItems().stream()
                .filter(item -> !(item instanceof SeparatorMenuItem))
                .map(MenuItem::getText)
                .toList()));
        assertTrue(separatorsSeparate(moveAndResize));
        // The three headings name their groups and are no commands.
        assertEquals(List.of("Halves", "Quarters", "Arrange"), onFx(() -> moveAndResize.getItems().stream()
                .filter(item -> item.getProperties().containsKey(WindowMenuManager.HEADING))
                .peek(heading -> assertTrue(heading.isDisable(), heading.getText()))
                .map(MenuItem::getText)
                .toList()));
    }

    @Test
    void theWindowMenuPutsItsWindowInAPlaceAndTakesItBack() {
        Window window = onFx(Window::new);
        Rectangle2D start = new Rectangle2D(130, 150, 420, 310);
        onFx(() -> {
            show(window, start);
            new AppMenu(null).installMenuBar(window.stage, window.root::setTop);
            return null;
        });
        try {
            Menu windowMenu = menu(window, "Window");
            Menu moveAndResize = submenu(windowMenu, "Move & Resize");
            Rectangle2D area = onFx(() -> WindowPlacer.areaOf(window.stage));

            assertFalse(enabledWhenOpened(windowMenu, moveAndResize).contains("Return to Previous Size"),
                    "no place was chosen yet, so there is no size to go back to");

            fire(moveAndResize, "Left");
            assertEquals(WindowPlace.LEFT.bounds(area, start), bounds(window));
            fire(windowMenu, "Fill");
            assertEquals(area, bounds(window));
            assertTrue(enabledWhenOpened(windowMenu, moveAndResize).contains("Return to Previous Size"));

            fire(moveAndResize, "Return to Previous Size");
            assertEquals(start, bounds(window));
            assertFalse(enabledWhenOpened(windowMenu, moveAndResize).contains("Return to Previous Size"));

            fire(windowMenu, "Center");
            Rectangle2D centered = bounds(window);
            assertEquals(start.getWidth(), centered.getWidth());
            assertEquals(start.getHeight(), centered.getHeight());
            assertEquals(area.getMinX() + area.getWidth() / 2, centered.getMinX() + centered.getWidth() / 2, 0.5);
        } finally {
            hide(window);
        }
    }

    @Test
    void anArrangementNeedsASecondWindowAndPlacesThisWindowFirst() {
        Window front = onFx(Window::new);
        Window behind = onFx(Window::new);
        Rectangle2D start = new Rectangle2D(100, 120, 400, 300);
        onFx(() -> {
            show(front, start);
            new AppMenu(null).installMenuBar(front.stage, front.root::setTop);
            return null;
        });
        try {
            Menu windowMenu = menu(front, "Window");
            Menu moveAndResize = submenu(windowMenu, "Move & Resize");
            Set<String> alone = enabledWhenOpened(windowMenu, moveAndResize);
            assertFalse(alone.contains("Left & Right") || alone.contains("Top & Bottom"), alone.toString());
            assertTrue(alone.containsAll(Set.of("Left", "Right", "Top Left")), alone.toString());

            onFx(() -> {
                show(behind, new Rectangle2D(160, 180, 380, 280));
                new AppMenu(null).installMenuBar(behind.stage, behind.root::setTop);
                return null;
            });
            // A new window rebuilds every Window menu.
            Menu rebuilt = submenu(menu(front, "Window"), "Move & Resize");
            Set<String> together = enabledWhenOpened(menu(front, "Window"), rebuilt);
            assertTrue(together.containsAll(Set.of("Left & Right", "Right & Left", "Top & Bottom", "Bottom & Top")),
                    together.toString());

            Rectangle2D area = onFx(() -> WindowPlacer.areaOf(front.stage));
            fire(rebuilt, "Right & Left");
            assertEquals(WindowPlace.RIGHT.bounds(area, start), bounds(front));
            assertEquals(WindowPlace.LEFT.bounds(area, start), bounds(behind));
        } finally {
            hide(front);
            hide(behind);
        }
    }

    @Test
    void everyCommandHasAGlyph() {
        Window journal = onFx(Window::new);
        onFx(() -> {
            new AppMenu(null).installMenuBar(journal.stage, journal.root::setTop);
            return null;
        });
        menuNames(journal);
        List<String> without = onFx(() -> menuBar(journal).getMenus().stream()
                .flatMap(menu -> commandsWithin(menu).stream())
                // The open windows are listed with a check mark for the one in front, as the system lists them.
                .filter(item -> !(item instanceof CheckMenuItem))
                .filter(item -> MenuIcons.glyphOf(item) == null)
                .map(MenuItem::getText)
                .toList());
        assertEquals(List.of(), without, "commands with no glyph");

        // Where the menus are the system's, on macOS, each command shows its glyph as an image, the one
        // kind of graphic JavaFX hands on to the system's menu.
        List<String> notShown = onFx(() -> menuBar(journal).getMenus().stream()
                .flatMap(menu -> commandsWithin(menu).stream())
                .filter(item -> MenuIcons.glyphOf(item) != null)
                .filter(item -> (item.getGraphic() instanceof ImageView) != MenuIcons.inMenus())
                .map(MenuItem::getText)
                .toList());
        assertEquals(List.of(), notShown, "glyphs shown on macOS and nowhere else");
    }

    /** A menu's commands and those of its submenus: every item but separators, headings and the submenus. */
    private static List<MenuItem> commandsWithin(Menu menu) {
        List<MenuItem> commands = new ArrayList<>();
        for (MenuItem item : menu.getItems()) {
            if (item instanceof Menu submenu) {
                commands.addAll(commandsWithin(submenu));
            } else if (!(item instanceof SeparatorMenuItem) && !item.getProperties().containsKey(WindowMenuManager.HEADING)) {
                commands.add(item);
            }
        }
        return commands;
    }

    private static Menu submenu(Menu menu, String name) {
        return (Menu) onFx(() -> item(menu, name));
    }

    /** Does a command of a menu, as choosing it does. */
    private static void fire(Menu menu, String name) {
        onFx(() -> {
            item(menu, name).fire();
            return null;
        });
    }

    /** Puts a window on the screen at the given bounds. */
    private static void show(Window window, Rectangle2D at) {
        window.stage.setX(at.getMinX());
        window.stage.setY(at.getMinY());
        window.stage.setWidth(at.getWidth());
        window.stage.setHeight(at.getHeight());
        window.stage.show();
    }

    private static void hide(Window window) {
        onFx(() -> {
            window.stage.hide();
            return null;
        });
    }

    /** The window's bounds once the toolkit has run what the last change left for later. */
    private static Rectangle2D bounds(Window window) {
        onFx(() -> null);
        return onFx(() -> WindowPlacer.boundsOf(window.stage));
    }

    /** The commands of a submenu that are enabled when the menu it is in opens. */
    private static Set<String> enabledWhenOpened(Menu menu, Menu submenu) {
        return onFx(() -> {
            menu.show();
            Set<String> enabled = submenu.getItems().stream()
                    .filter(item -> !(item instanceof SeparatorMenuItem) && !item.isDisable())
                    .map(MenuItem::getText)
                    .collect(Collectors.toSet());
            menu.hide();
            return enabled;
        });
    }

    /** The menus once the toolkit has run what adding them left for later. */
    private static List<String> menuNames(Window window) {
        onFx(() -> null);
        return onFx(() -> menuBar(window).getMenus().stream().map(Menu::getText).toList());
    }

    /** A menu's commands by name, separators left out. */
    private static List<String> commands(Window window, String menuName) {
        Menu menu = menu(window, menuName);
        return onFx(() -> menu.getItems().stream()
                .filter(item -> !(item instanceof SeparatorMenuItem))
                .map(MenuItem::getText)
                .toList());
    }

    private static Menu menu(Window window, String menuName) {
        menuNames(window);
        return onFx(() -> menuBar(window).getMenus().stream()
                .filter(menu -> menuName.equals(menu.getText()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no " + menuName + " menu")));
    }

    private static MenuItem item(Menu menu, String name) {
        return menu.getItems().stream()
                .filter(item -> name.equals(item.getText()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no " + name + " in " + menu.getText()));
    }

    /** Whether every separator in the menu stands between two commands: none first, last or after another. */
    private static boolean separatorsSeparate(Menu menu) {
        return onFx(() -> {
            List<MenuItem> items = menu.getItems();
            for (int index = 0; index < items.size(); index++) {
                if (items.get(index) instanceof SeparatorMenuItem && (index == 0 || index == items.size() - 1
                        || items.get(index - 1) instanceof SeparatorMenuItem)) {
                    return false;
                }
            }
            return true;
        });
    }

    /** The commands enabled when the menu opens, as it opens in a window or in the screen's menu bar. */
    private static Set<String> enabledWhenOpened(Menu menu) {
        return onFx(() -> {
            menu.show();
            Set<String> enabled = menu.getItems().stream()
                    .filter(item -> !(item instanceof SeparatorMenuItem) && !item.isDisable())
                    .map(MenuItem::getText)
                    .collect(Collectors.toSet());
            menu.hide();
            return enabled;
        });
    }

    private static MenuBar menuBar(Window window) {
        return (MenuBar) window.root.getTop();
    }

    private static final class Window {
        private final BorderPane root = new BorderPane();
        private final Stage stage = new Stage();

        private Window() {
            stage.setScene(new Scene(root, 400, 300));
            stage.setTitle("Window");
        }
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
