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
import javafx.scene.input.KeyCombination;
import javafx.scene.layout.BorderPane;
import javafx.stage.Stage;
import network.ike.desktop.Glyph;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.net.URI;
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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The menu bars of Komet's windows, in a headless toolkit. Every window's menu bar comes from one definition, so
 * each window offers the same menus and commands on every platform; on macOS the window in front supplies the
 * screen's menu bar, so a command missing from one window is out of reach while that window is in front.
 *
 * <p>The menus every IKE desktop application has come from ike-desktop, which tests them: what Edit does to the
 * text that has the focus, what the Window menu holds and where it puts a window, and About, Settings and Quit
 * leaving for the macOS app menu. These tests are of what Komet makes of them: which menus and commands a
 * window has, and that Komet's own commands are in step with the standard ones.
 */
class MenuBarTest {

    /** The menus of a window once a knowledge base is open. */
    private static final List<String> MENUS = List.of("File", "Edit", "View", "Tools", "Exchange", "Window", "Help");

    private static final List<String> EXCHANGE_COMMANDS = List.of("Info", "Pull", "Sync");

    /**
     * Help's commands: a command for each help book, About the IKE Network, and About; no Getting started,
     * since Komet has no getting-started page. The one book is {@link UsingKomet}, the user guide's
     * book this module provides.
     */
    private static final List<String> HELP_COMMANDS = List.of(UsingKomet.TITLE,
            "Report a Problem…", "Reported Problems", "About the IKE Network", "About Komet");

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
        assertEquals(HELP_COMMANDS, commands(journal, "Help"));
    }

    @Test
    void fileSetsAWindowsOwnCommandsTheDatasetCommandsAndTheSettingsApart() {
        AppMenu appMenu = new AppMenu(null);
        Window journal = onFx(Window::new);
        Window layoutEditor = onFx(Window::new);
        onFx(() -> {
            appMenu.installMenuBar(journal.stage, journal.root::setTop);
            appMenu.installMenuBar(layoutEditor.stage, layoutEditor.root::setTop, new MenuItem("Save Layout"));
            return null;
        });
        assertEquals(List.of("Import Dataset…", "Export Dataset…", "—", "Close Window", "—", "Settings…",
                "Classic Komet Preferences…", "—", "Quit"), withSeparators(journal, "File"));
        assertEquals(List.of("Save Layout", "—", "Import Dataset…", "Export Dataset…", "—", "Close Window", "—",
                "Settings…", "Classic Komet Preferences…", "—", "Quit"), withSeparators(layoutEditor, "File"));
    }

    @Test
    void beforeAKnowledgeBaseIsOpenAPageHasFileExchangeAndHelp() {
        Window page = onFx(Window::new);
        onFx(() -> {
            new AppMenu(null).installMenuBar(page.root);
            return null;
        });
        // No Window menu: the page is not one of the windows a person moves between.
        assertEquals(List.of("File", "Exchange", "Help"), menuNames(page));
        // The headless toolkit has no app menu, as Windows and Linux have none, so Settings and Quit are in
        // File and About is in Help.
        assertEquals(List.of("Close Window", "Settings…", "Quit"), commands(page, "File"));
        assertEquals(EXCHANGE_COMMANDS, commands(page, "Exchange"));
        assertEquals(HELP_COMMANDS, commands(page, "Help"));
    }

    @Test
    void helpListsTheHelpBooksAndSetsTheNetworkAndAboutApart() {
        Window journal = onFx(Window::new);
        onFx(() -> {
            new AppMenu(null).installMenuBar(journal.stage, journal.root::setTop);
            return null;
        });
        // A command for each help book, by title: here Using Komet, which this module provides.
        assertEquals(List.of(UsingKomet.TITLE, "—", "Report a Problem…", "Reported Problems", "—",
                "About the IKE Network", "—", "About Komet"),
                withSeparators(journal, "Help"));
    }

    @Test
    void aboutTheIkeNetworkOpensTheNetworksSite() {
        List<URI> opened = new ArrayList<>();
        Window journal = onFx(Window::new);
        onFx(() -> {
            new AppMenu(null, opened::add).installMenuBar(journal.stage, journal.root::setTop);
            return null;
        });
        Menu help = menu(journal, "Help");
        onFx(() -> {
            help.getItems().stream()
                    .filter(item -> "About the IKE Network".equals(item.getText()))
                    .findFirst().orElseThrow().fire();
            return null;
        });
        assertEquals(List.of(URI.create("https://ike.network")), opened);
    }

    @Test
    void aWindowIsListedInEveryWindowsWindowMenu() {
        AppMenu appMenu = new AppMenu(null);
        Window journal = onFx(Window::new);
        Window layoutEditor = onFx(Window::new);
        onFx(() -> {
            journal.stage.setTitle("A journal of its own");
            layoutEditor.stage.setTitle("An editor of its own");
            appMenu.installMenuBar(journal.stage, journal.root::setTop);
            appMenu.installMenuBar(layoutEditor.stage, layoutEditor.root::setTop);
            return null;
        });
        for (Window window : List.of(journal, layoutEditor)) {
            List<String> listed = commands(window, "Window");
            assertTrue(listed.containsAll(List.of("A journal of its own", "An editor of its own")), listed.toString());
        }
    }

    @Test
    void classicKometPreferencesWaitsForAClassicKometWindow() {
        Window journal = onFx(Window::new);
        onFx(() -> {
            new AppMenu(null).installMenuBar(journal.stage, journal.root::setTop);
            return null;
        });
        // Classic Komet's preferences exist once one of its windows has opened, and none has.
        Set<String> enabled = enabledWhenOpened(menu(journal, "File"));
        assertFalse(enabled.contains("Classic Komet Preferences…"), enabled.toString());
        assertTrue(enabled.containsAll(Set.of("Import Dataset…", "Settings…", "Quit")), enabled.toString());
    }

    @Test
    void noTwoCommandsShareAShortcut() {
        Window layoutEditor = onFx(Window::new);
        onFx(() -> {
            new AppMenu(null).installMenuBar(layoutEditor.stage, layoutEditor.root::setTop, new MenuItem("Save Layout"));
            return null;
        });
        menuNames(layoutEditor);
        // Komet's own shortcuts and the standard menus' together, the Window menu's among them.
        List<KeyCombination> shortcuts = onFx(() -> menuBar(layoutEditor).getMenus().stream()
                .flatMap(menu -> itemsWithin(menu).stream())
                .map(MenuItem::getAccelerator)
                .filter(Objects::nonNull)
                .toList());
        assertFalse(shortcuts.isEmpty(), "the menus have shortcuts");
        assertEquals(shortcuts.size(), new HashSet<>(shortcuts).size(), shortcuts.toString());
    }

    @Test
    void everyCommandHasAGlyph() {
        Window journal = onFx(Window::new);
        onFx(() -> {
            new AppMenu(null).installMenuBar(journal.stage, journal.root::setTop);
            return null;
        });
        menuNames(journal);
        // The Window menu is the library's, glyphs and all; its headings and its list of open windows have none.
        List<String> without = onFx(() -> menuBar(journal).getMenus().stream()
                .filter(menu -> !"Window".equals(menu.getText()))
                .flatMap(menu -> itemsWithin(menu).stream())
                .filter(item -> Glyph.beside(item).isEmpty())
                .map(MenuItem::getText)
                .toList());
        assertEquals(List.of(), without, "commands with no glyph");
    }

    /** A menu's items and those of its submenus: every item but the separators and the submenus themselves. */
    private static List<MenuItem> itemsWithin(Menu menu) {
        List<MenuItem> items = new ArrayList<>();
        for (MenuItem item : menu.getItems()) {
            if (item instanceof Menu submenu) {
                items.addAll(itemsWithin(submenu));
            } else if (!(item instanceof SeparatorMenuItem)) {
                items.add(item);
            }
        }
        return items;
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

    /** A menu's commands by name, with a dash where a separator stands. */
    private static List<String> withSeparators(Window window, String menuName) {
        Menu menu = menu(window, menuName);
        return onFx(() -> menu.getItems().stream()
                .map(item -> item instanceof SeparatorMenuItem ? "—" : item.getText())
                .toList());
    }

    private static Menu menu(Window window, String menuName) {
        menuNames(window);
        return onFx(() -> menuBar(window).getMenus().stream()
                .filter(menu -> menuName.equals(menu.getText()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no " + menuName + " menu")));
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
        return assertInstanceOf(MenuBar.class, window.root.getTop());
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
