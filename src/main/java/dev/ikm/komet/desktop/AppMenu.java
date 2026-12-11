package dev.ikm.komet.desktop;

import dev.ikm.komet.desktop.alerts.WarningsAndErrorsWindow;
import dev.ikm.komet.desktop.storage.StorageWindow;

import com.sun.management.OperatingSystemMXBean;
import dev.ikm.komet.desktop.aboutdialog.AboutDialog;
import dev.ikm.komet.desktop.maintenance.ChangeSetSummaryWindow;
import dev.ikm.komet.desktop.maintenance.ChangeSetToolWindow;
import dev.ikm.komet.desktop.maintenance.ChangeSetUpgradeWindow;
import dev.ikm.tinkar.entity.changeset.ChangeSetCompaction;
import dev.ikm.tinkar.entity.changeset.ChangeSetExpansion;
import dev.ikm.tinkar.entity.changeset.ChangeSetInspection;
import dev.ikm.tinkar.entity.changeset.ChangeSetVerification;
import dev.ikm.komet.desktop.maintenance.DuplicateSemanticWithdrawerDialog;
import dev.ikm.komet.desktop.maintenance.LuceneIndexAnalysisWindow;
import dev.ikm.tinkar.provider.search.Indexer;
import dev.ikm.tinkar.provider.search.RecreateIndex;
import dev.ikm.tinkar.common.service.ServiceKeys;
import dev.ikm.tinkar.common.service.ServiceProperties;
import dev.ikm.komet.framework.preferences.KometPreferencesStage;
import dev.ikm.komet.framework.window.WindowSettings;
import dev.ikm.komet.kleditorapp.view.KLEditorMainScreenController;
import dev.ikm.komet.kview.mvvm.view.changeset.ExportController;
import dev.ikm.komet.kview.mvvm.view.changeset.ImportController;
import dev.ikm.komet.kview.mvvm.view.settings.SettingsDialog;
import dev.ikm.komet.preferences.KometPreferences;
import dev.ikm.komet.preferences.KometPreferencesImpl;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.Pane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.FileChooser;
import javafx.stage.Window;
import javafx.stage.WindowEvent;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.util.Duration;
import org.carlfx.cognitive.loader.Config;
import org.carlfx.cognitive.loader.FXMLMvvmLoader;
import org.carlfx.cognitive.loader.JFXNode;
//import org.scenicview.ScenicView;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.prefs.BackingStoreException;

import static dev.ikm.komet.desktop.App.*;
import static dev.ikm.komet.desktop.AppState.RUNNING;
import static dev.ikm.komet.kview.fxutils.FXUtils.getFocusedWindow;
import static dev.ikm.komet.kview.mvvm.view.changeset.exchange.GitTask.OperationMode.PULL;
import static dev.ikm.komet.kview.mvvm.view.changeset.exchange.GitTask.OperationMode.SYNC;
import static dev.ikm.komet.kview.mvvm.viewmodel.ViewModelKey.VIEW_PROPERTIES;
import static dev.ikm.komet.preferences.JournalWindowPreferences.MAIN_KOMET_WINDOW;

public class AppMenu {

    private static final Logger LOG = LoggerFactory.getLogger(AppMenu.class);

    /** IKE getting-started page, opened from Help &gt; Getting started in the OS default browser. */
    private static final String GETTING_STARTED_URL = "https://ike.network";

    private final App app;
    KometPreferencesStage kometPreferencesStage;

    private Stage overlayStage;
    private Timeline resourceUsageTimeline;

    public AppMenu(App app) {
        this.app = app;
    }

    /**
     * Gives a page of the main window the menu bar every Komet window has: the login, data source and
     * loading pages, which come before a knowledge base is open. Until one is, the menu bar has File,
     * Exchange and Help. The page is not listed in the Window menu; the landing page that follows it is.
     *
     * @param page the page's root, which the menu bar goes at the top of
     */
    void installMenuBar(Parent page) {
        MenuBar menuBar = menuBar(App.primaryStage, App.state.get() == RUNNING, List.of());
        if (page instanceof BorderPane borderPane) {
            borderPane.setTop(menuBar);
        } else if (page instanceof Pane pane) {
            pane.getChildren().addFirst(menuBar);
        }
    }

    /**
     * Gives a window the menu bar every Komet window has, and lists the window in every window's Window
     * menu. Windows differ only in commands of their own, which come first in File: the Layout Editor's
     * Save Layout.
     *
     * @param stage       the window
     * @param placer      puts the menu bar in the window: at the top of its root, or in its header
     * @param windowItems the window's own commands, first in its File menu
     */
    void installMenuBar(Stage stage, Consumer<MenuBar> placer, MenuItem... windowItems) {
        MenuBar menuBar = menuBar(stage, true, List.of(windowItems));
        placer.accept(menuBar);
        // Inserts the live Window menu before Help.
        WindowMenuManager.addStage(stage, menuBar);
    }

    /**
     * The Layout Editor's Save Layout, the one command a window has of its own: first in the editor's File
     * menu, and enabled once the layout has a title.
     *
     * @param controller the editor, which saves the layout
     * @return the menu item
     */
    MenuItem saveLayoutItem(KLEditorMainScreenController controller) {
        MenuItem saveLayout = MenuGlyph.SAVE.on(new MenuItem("Save Layout"));
        saveLayout.setAccelerator(new KeyCodeCombination(KeyCode.S, KeyCombination.SHORTCUT_DOWN));
        saveLayout.setOnAction(_ -> controller.saveWindow());
        saveLayout.disableProperty().bind(controller.titleIsEmpty());
        return saveLayout;
    }

    /**
     * The menu bar of every Komet window. It is defined once, so each window offers the same menus in the
     * same order on every platform: in the window on Windows and Linux (a journal has it in its header), and
     * in the screen's menu bar on macOS, which the window in front supplies.
     *
     * <p>With a knowledge base open it has File, Edit, View, Tools, Exchange and Help, and the Window menu
     * that {@link WindowMenuManager} inserts before Help for a window it lists. Before one is open it has
     * File, Exchange and Help.
     *
     * <p>Each command has a glyph ({@link MenuGlyph}), which the menus of macOS show beside it as the system's
     * own menus do; the menus Komet draws in a window on Windows and Linux leave it out.
     *
     * <p>On macOS, About, Settings and Quit go in the app menu instead, the one named after the app, as on
     * every Mac app: {@link MacAppMenu} puts them there once the first window is shown, and each menu bar then
     * drops its own. Elsewhere, and on a Mac where the app menu cannot be reached, About is in Help and
     * Settings and Quit are in File.
     *
     * @param stage             the window the menu bar is for, which Close Window and the dialogs act on;
     *                          {@code null} when there is none yet
     * @param knowledgeBaseOpen whether a knowledge base is open
     * @param windowItems       the window's own commands, first in its File menu
     * @return the menu bar, set to use the system menu bar where the platform has one
     */
    MenuBar menuBar(Stage stage, boolean knowledgeBaseOpen, List<MenuItem> windowItems) {
        MenuBar menuBar = new MenuBar(createFileMenu(stage, knowledgeBaseOpen, windowItems));
        if (knowledgeBaseOpen) {
            menuBar.getMenus().addAll(createEditMenu(stage), createViewMenu(stage), createToolsMenu());
        }
        menuBar.getMenus().addAll(createExchangeMenu(stage), createHelpMenu());
        menuBar.setUseSystemMenuBar(true);
        MacAppMenu.whenInstalled(() -> withoutAppCommands(menuBar));
        MacAppMenu.installWhenShown(stage != null ? stage : App.primaryStage,
                this::showAboutDialog,
                () -> SettingsDialog.show(frontWindow(App.primaryStage)),
                () -> app.quit());
        return menuBar;
    }

    /**
     * The key About, Settings and Quit are marked with, the commands that go in the app menu on macOS.
     */
    private static final String APP_COMMAND = "komet.appCommand";

    private static MenuItem appCommand(MenuItem item) {
        item.getProperties().put(APP_COMMAND, true);
        return item;
    }

    /**
     * Takes About, Settings and Quit out of a menu bar, once the macOS app menu has them, with the separators
     * that set them apart.
     *
     * @param menuBar a menu bar from {@link #menuBar(Stage, boolean, List)}
     */
    static void withoutAppCommands(MenuBar menuBar) {
        for (Menu menu : menuBar.getMenus()) {
            if (menu.getItems().removeIf(item -> item.getProperties().containsKey(APP_COMMAND))) {
                List<MenuItem> items = menu.getItems();
                for (int index = items.size() - 1; index >= 0; index--) {
                    boolean separatesNothing = index == 0 || index == items.size() - 1
                            || items.get(index - 1) instanceof SeparatorMenuItem;
                    if (items.get(index) instanceof SeparatorMenuItem && separatesNothing) {
                        items.remove(index);
                    }
                }
            }
        }
    }

    /**
     * Creates the menu of the change set exchange. Every window's menu bar has one: on macOS the window in front
     * supplies the menu bar, so a menu that only the landing page has cannot be reached from the other windows.
     *
     * @param stage the window whose menu bar this is, which the exchange's dialogs open in
     * @return the menu
     */
    Menu createExchangeMenu(Stage stage) {
        Menu exchangeMenu = new Menu("Exchange");

        MenuItem infoMenuItem = MenuGlyph.INFO.on(new MenuItem("Info"));
        infoMenuItem.setOnAction(actionEvent -> app.appGithub.infoAction(stage));
        MenuItem pullMenuItem = MenuGlyph.PULL.on(new MenuItem("Pull"));
        pullMenuItem.setOnAction(actionEvent -> app.appGithub.executeGitTask(PULL, stage));
        MenuItem pushMenuItem = MenuGlyph.SYNC.on(new MenuItem("Sync"));
        pushMenuItem.setOnAction(actionEvent -> app.appGithub.executeGitTask(SYNC, stage));

        exchangeMenu.getItems().addAll(infoMenuItem, pullMenuItem, pushMenuItem);
        return exchangeMenu;
    }

    /*
    // This can be used to add a developer menu with Scenic View
    // This is very useful for debugging JavaFX applications.
    // Therefore this comment shouldn't be deleted
    Menu createDevMenu(Parent node) {
        Menu devMenu = new Menu("Dev");

        MenuItem reloadMenuItem = new MenuItem("Scenic View");
        reloadMenuItem.setOnAction(actionEvent -> {
            var stage2 = new Stage();
            if(WebAPI.isBrowser()) {
                WebAPI.getWebAPI(node.getScene()).openStageAsPopup(stage2);
            }
            ScenicView.show(node, stage2);
        });
        // Add shortcut Ctrl+Shift+S to open Scenic View
        KeyCombination scenicViewKeyCombo = new KeyCodeCombination(KeyCode.S, KeyCombination.CONTROL_DOWN, KeyCombination.SHIFT_DOWN);
        reloadMenuItem.setAccelerator(scenicViewKeyCombo);
        devMenu.getItems().add(reloadMenuItem);
        return devMenu;
    }*/

    public void showAboutDialog() {
        AboutDialog aboutDialog = new AboutDialog();
        aboutDialog.showAndWait();
    }

    private Menu createToolsMenu() {
        Menu toolsMenu = new Menu("Tools");
        MenuItem withdrawDuplicatesItem = MenuGlyph.VALIDATE.on(new MenuItem("Validate Single-Semantic Patterns…"));
        withdrawDuplicatesItem.setOnAction(actionEvent -> openDuplicateSemanticWithdrawer());
        MenuItem summarizeChangeSetItem = MenuGlyph.SUMMARIZE.on(new MenuItem("Summarize Change Set…"));
        summarizeChangeSetItem.setOnAction(actionEvent -> openChangeSetSummary());
        MenuItem inspectChangeSetItem = MenuGlyph.INSPECT.on(new MenuItem("Inspect Change Set…"));
        inspectChangeSetItem.setOnAction(actionEvent -> openChangeSetTool("Change Set Inspection",
                changeSet -> new ChangeSetInspection(changeSet).call().text()));
        MenuItem verifyChangeSetItem = MenuGlyph.VERIFY.on(new MenuItem("Verify Change Set…"));
        verifyChangeSetItem.setOnAction(actionEvent -> openChangeSetTool("Change Set Verification",
                changeSet -> new ChangeSetVerification(changeSet).call().text()));
        MenuItem expandChangeSetItem = MenuGlyph.EXPAND.on(new MenuItem("Expand Change Set…"));
        expandChangeSetItem.setOnAction(actionEvent -> openChangeSetRewrite("Change Set Expansion", "-expanded",
                (changeSet, target) -> new ChangeSetExpansion(changeSet, target).call().text()));
        MenuItem compactChangeSetItem = MenuGlyph.COMPACT.on(new MenuItem("Compact Change Set…"));
        compactChangeSetItem.setOnAction(actionEvent -> openChangeSetRewrite("Change Set Compaction", "-compact",
                (changeSet, target) -> new ChangeSetCompaction(changeSet, target).call().text()));
        MenuItem upgradeChangeSetsItem = MenuGlyph.UPGRADE.on(new MenuItem("Upgrade Change Sets…"));
        upgradeChangeSetsItem.setOnAction(actionEvent -> openChangeSetUpgrade());
        MenuItem analyzeLuceneItem = MenuGlyph.ANALYZE.on(new MenuItem("Analyze Lucene Index…"));
        analyzeLuceneItem.setOnAction(actionEvent -> openLuceneIndexAnalysis());
        toolsMenu.getItems().addAll(withdrawDuplicatesItem, summarizeChangeSetItem, inspectChangeSetItem,
                verifyChangeSetItem, expandChangeSetItem, compactChangeSetItem, upgradeChangeSetsItem, analyzeLuceneItem);
        return toolsMenu;
    }

    private void openLuceneIndexAnalysis() {
        // The analyzer operates on the live Indexer.indexWriter() — the running
        // search provider's writer. We pass the data store root so the report
        // can show the full lucene/ path, plus a rebuild callback that the
        // user can invoke via the "Wipe & Rebuild" choice in the confirmation
        // dialog. The window itself decides which option to pass to the analyzer.
        Optional<File> dataStoreRoot = ServiceProperties.get(ServiceKeys.DATA_STORE_ROOT);
        Stage owner = (Stage) getFocusedWindow();
        LuceneIndexAnalysisWindow.openWithConfirmation(
                dataStoreRoot.orElse(null), owner, AppMenu::rebuildLuceneFromEntityStore);
    }

    /**
     * Default Lucene rebuild callback for the desktop app: wraps the active
     * static {@link Indexer} state and runs {@link RecreateIndex}, which walks
     * every entity in parallel and indexes via the existing per-entity logic.
     *
     * <p>{@code Indexer.wrapActiveState()} returns a transient handle pointing
     * at the same singleton state the search provider initialized at startup —
     * we are not opening a second writer or replacing the static fields. The
     * writer the analyzer wiped is the same writer this rebuild populates.
     */
    private static void rebuildLuceneFromEntityStore(
            org.apache.lucene.index.IndexWriter writer,
            dev.ikm.tinkar.provider.search.maintenance.LuceneIndexAnalyzer.ProgressCallback progress) throws Exception {
        progress.update("Walking entity store for parallel reindex", -1);
        Indexer activeHandle = Indexer.wrapActiveState();
        RecreateIndex task = new RecreateIndex(activeHandle);
        // TrackingCallable implements Callable; call() runs the task
        // synchronously on this thread (we're already on a background
        // analyzer thread, not the JavaFX UI thread).
        task.call();
    }

    private void openDuplicateSemanticWithdrawer() {
        KometPreferences appPreferences = KometPreferencesImpl.getConfigurationRootPreferences();
        KometPreferences windowPreferences = appPreferences.node(MAIN_KOMET_WINDOW);
        WindowSettings windowSettings = new WindowSettings(windowPreferences);
        DuplicateSemanticWithdrawerDialog dialog =
                new DuplicateSemanticWithdrawerDialog(windowSettings.getView());
        dialog.show();
    }

    private void openChangeSetSummary() {
        Stage owner = (Stage) getFocusedWindow();
        File selected = chooseChangeSet(owner);
        if (selected == null) return;
        ChangeSetSummaryWindow.openFor(selected, owner);
    }

    /** A tool that reads a change set and reports. */
    @FunctionalInterface
    private interface ChangeSetTool {
        String run(File changeSet) throws Exception;
    }

    /** A tool that writes a change set from another and reports. */
    @FunctionalInterface
    private interface ChangeSetRewrite {
        String run(File changeSet, File target) throws Exception;
    }

    private void openChangeSetTool(String title, ChangeSetTool tool) {
        Stage owner = (Stage) getFocusedWindow();
        File selected = chooseChangeSet(owner);
        if (selected == null) return;
        ChangeSetToolWindow.open(title, selected, () -> tool.run(selected), owner);
    }

    private void openChangeSetRewrite(String title, String suffix, ChangeSetRewrite rewrite) {
        Stage owner = (Stage) getFocusedWindow();
        File selected = chooseChangeSet(owner);
        if (selected == null) return;
        FileChooser save = new FileChooser();
        save.setTitle("Write Change Set");
        save.getExtensionFilters().add(new FileChooser.ExtensionFilter("Change Set ZIP", "*.zip"));
        if (selected.getParentFile() != null) {
            save.setInitialDirectory(selected.getParentFile());
        }
        String name = selected.getName();
        int dot = name.lastIndexOf('.');
        save.setInitialFileName((dot > 0 ? name.substring(0, dot) : name) + suffix + ".zip");
        File target = save.showSaveDialog(owner);
        if (target == null) return;
        ChangeSetToolWindow.open(title, selected, () -> rewrite.run(selected, target), owner);
    }

    /** Upgrades change sets against the open knowledge base (IKE-Network/ike-issues#1313). */
    private void openChangeSetUpgrade() {
        Window owner = getFocusedWindow();
        Optional<File> dataStoreRoot = ServiceProperties.get(ServiceKeys.DATA_STORE_ROOT);
        if (dataStoreRoot.isEmpty()) {
            Alert alert = new Alert(Alert.AlertType.INFORMATION,
                    "Change sets upgrade against the open knowledge base, and this one has no folder.");
            alert.setHeaderText(null);
            alert.setTitle("Upgrade Change Sets");
            alert.showAndWait();
            return;
        }
        ChangeSetUpgradeWindow.open(dataStoreRoot.get().toPath(), owner);
    }

    /** The change set a tool reads, chosen from the writer's folder when there is one. */
    private File chooseChangeSet(Window owner) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Open Change Set");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Change Set ZIP", "*.zip"));
        // Default to the directory the change-set writer uses, so the most recent
        // exports are one open away. Falls through to FileChooser's default
        // (last-used directory) when the data store root isn't set or the
        // changeSets path doesn't exist yet.
        Optional<File> dataStoreRoot = ServiceProperties.get(ServiceKeys.DATA_STORE_ROOT);
        dataStoreRoot.ifPresent(root -> {
            File changeSetsDir = root.toPath().resolve("changeSets")
                    .resolve("src").resolve("main").resolve("resources").toFile();
            if (changeSetsDir.isDirectory()) {
                chooser.setInitialDirectory(changeSetsDir);
            }
        });
        return chooser.showOpenDialog(owner);
    }

    /**
     * File: the window's own commands, the dataset commands once a knowledge base is open, Close Window,
     * the settings, and Quit. On macOS Settings and Quit leave for the app menu (see {@link MacAppMenu}).
     */
    private Menu createFileMenu(Stage stage, boolean knowledgeBaseOpen, List<MenuItem> windowItems) {
        Menu fileMenu = new Menu("File");
        if (!windowItems.isEmpty()) {
            fileMenu.getItems().addAll(windowItems);
            fileMenu.getItems().add(new SeparatorMenuItem());
        }
        if (knowledgeBaseOpen) {
            MenuItem importDataset = MenuGlyph.IMPORT.on(new MenuItem("Import Dataset…"));
            importDataset.setOnAction(_ -> openImport(stage));
            MenuItem exportDataset = MenuGlyph.EXPORT.on(new MenuItem("Export Dataset…"));
            exportDataset.setOnAction(_ -> openExport(stage));
            fileMenu.getItems().addAll(importDataset, exportDataset, new SeparatorMenuItem());
        }

        MenuItem closeWindow = MenuGlyph.CLOSE.on(new MenuItem("Close Window"));
        closeWindow.setAccelerator(new KeyCodeCombination(KeyCode.W, KeyCombination.SHORTCUT_DOWN));
        // The request the window's close button makes, so the window does what it does then.
        closeWindow.setOnAction(_ -> stage.fireEvent(new WindowEvent(stage, WindowEvent.WINDOW_CLOSE_REQUEST)));
        closeWindow.setDisable(IS_BROWSER || stage == null);
        fileMenu.getItems().addAll(closeWindow, new SeparatorMenuItem());

        MenuItem settings = MenuGlyph.SETTINGS.on(appCommand(new MenuItem("Settings…")));
        settings.setAccelerator(new KeyCodeCombination(KeyCode.COMMA, KeyCombination.SHORTCUT_DOWN));
        settings.setOnAction(_ -> SettingsDialog.show(stage));
        fileMenu.getItems().add(settings);
        if (knowledgeBaseOpen) {
            // Classic Komet's preferences exist once a Classic Komet window has been opened.
            MenuItem classicPreferences = MenuGlyph.PREFERENCES.on(new MenuItem("Classic Komet Preferences…"));
            classicPreferences.setOnAction(_ -> kometPreferencesStage.showPreferences());
            classicPreferences.setDisable(kometPreferencesStage == null);
            fileMenu.setOnShowing(_ -> classicPreferences.setDisable(kometPreferencesStage == null));
            fileMenu.getItems().add(classicPreferences);
        }

        MenuItem quit = MenuGlyph.QUIT.on(appCommand(new MenuItem("Quit")));
        quit.setAccelerator(new KeyCodeCombination(KeyCode.Q, KeyCombination.SHORTCUT_DOWN));
        quit.setOnAction(_ -> app.quit());
        fileMenu.getItems().addAll(new SeparatorMenuItem(), quit);
        return fileMenu;
    }

    /**
     * Edit: Undo, Redo, Cut, Copy, Paste and Select All, done to the text field or area that has the focus,
     * each enabled as the menu opens when it applies to that text. They have no shortcuts: a text field takes
     * its own keys, and on macOS a shortcut in the menu bar reaches the menu first, away from controls with
     * keys of their own, such as a definition tree's undo.
     */
    private Menu createEditMenu(Stage stage) {
        Menu editMenu = new Menu("Edit");
        editMenu.getItems().addAll(
                textCommand(stage, MenuGlyph.UNDO, "Undo", TextInputControl::isUndoable, TextInputControl::undo),
                textCommand(stage, MenuGlyph.REDO, "Redo", TextInputControl::isRedoable, TextInputControl::redo),
                new SeparatorMenuItem(),
                textCommand(stage, MenuGlyph.CUT, "Cut", text -> text.isEditable() && hasSelection(text), TextInputControl::cut),
                textCommand(stage, MenuGlyph.COPY, "Copy", AppMenu::hasSelection, TextInputControl::copy),
                textCommand(stage, MenuGlyph.PASTE, "Paste", TextInputControl::isEditable, TextInputControl::paste),
                new SeparatorMenuItem(),
                textCommand(stage, MenuGlyph.SELECT_ALL, "Select All", text -> text.getLength() > 0, TextInputControl::selectAll));
        editMenu.setOnShowing(_ -> {
            Optional<TextInputControl> focused = focusedText(stage);
            editMenu.getItems().forEach(item -> {
                if (item.getProperties().get(TEXT_COMMAND) instanceof TextCommand command) {
                    item.setDisable(focused.filter(command.applies()).isEmpty());
                }
            });
        });
        return editMenu;
    }

    /** The key an Edit item keeps its {@link TextCommand} under, for the menu to enable it as it opens. */
    private static final String TEXT_COMMAND = "komet.textCommand";

    /** An Edit command: when it applies to a text field or area, and what it does to it. */
    private record TextCommand(Predicate<TextInputControl> applies, Consumer<TextInputControl> action) {
    }

    private static MenuItem textCommand(Stage stage, MenuGlyph glyph, String name,
                                        Predicate<TextInputControl> applies, Consumer<TextInputControl> action) {
        MenuItem item = glyph.on(new MenuItem(name));
        item.getProperties().put(TEXT_COMMAND, new TextCommand(applies, action));
        item.setOnAction(_ -> focusedText(stage).filter(applies).ifPresent(action));
        item.setDisable(true);
        return item;
    }

    private static boolean hasSelection(TextInputControl text) {
        return text.getSelection().getLength() > 0;
    }

    /**
     * The text field or area that has the focus in the window in front, or, when no window is, in the menu
     * bar's own window. A menu's popup is not a stage, so it never counts as the window in front.
     */
    private static Optional<TextInputControl> focusedText(Stage stage) {
        Window window = frontWindow(stage);
        if (window == null || window.getScene() == null) {
            return Optional.empty();
        }
        return window.getScene().getFocusOwner() instanceof TextInputControl text ? Optional.of(text) : Optional.empty();
    }

    /**
     * The window in front: the stage that has the focus, or {@code fallback} when none has. A menu's popup is
     * not a stage, so it never counts as the window in front.
     */
    private static Window frontWindow(Stage fallback) {
        return Window.getWindows().stream()
                .filter(candidate -> candidate instanceof Stage && candidate.isFocused())
                .findFirst()
                .orElse(fallback);
    }

    /** View: the landing page and Classic Komet, then the windows that report on Komet itself. */
    private Menu createViewMenu(Stage stage) {
        Menu viewMenu = new Menu("View");
        MenuItem landingPage = MenuGlyph.LANDING_PAGE.on(new MenuItem("Landing Page"));
        landingPage.setAccelerator(new KeyCodeCombination(KeyCode.L, KeyCombination.SHORTCUT_DOWN));
        landingPage.setOnAction(_ -> app.appPages.launchLandingPage(App.primaryStage, userProperty.get()));
        // The landing page loads afresh when it is opened, so it does not open itself.
        landingPage.setDisable(IS_BROWSER || (stage != null && stage == App.primaryStage));

        MenuItem classicKomet = MenuGlyph.CLASSIC_KOMET.on(new MenuItem("Classic Komet"));
        // No shortcut: ⌘K is a stamped document's Link, and on macOS the menu bar would take it first.
        classicKomet.setOnAction(_ -> {
            try {
                app.appClassicKomet.launchClassicKomet();
            } catch (IOException | BackingStoreException e) {
                throw new RuntimeException(e);
            }
        });
        MenuItem warningsAndErrorsItem = MenuGlyph.WARNINGS.on(new MenuItem("Warnings and Errors"));
        warningsAndErrorsItem.setOnAction(_ -> WarningsAndErrorsWindow.show());
        MenuItem storageItem = MenuGlyph.STORAGE.on(new MenuItem("Storage"));
        storageItem.setOnAction(_ -> StorageWindow.show());
        viewMenu.getItems().addAll(landingPage, classicKomet, new SeparatorMenuItem(),
                createResourceUsageItem(), warningsAndErrorsItem, storageItem);
        return viewMenu;
    }

    /** Help: the getting-started page, and About Komet, which on macOS leaves for the app menu. */
    private Menu createHelpMenu() {
        Menu helpMenu = new Menu("Help");
        MenuItem gettingStarted = MenuGlyph.GETTING_STARTED.on(new MenuItem("Getting started"));
        // Open the IKE getting-started page in the OS default web browser (works on desktop and
        // under JPro). HostServices delegates to the operating system's registered URL handler.
        gettingStarted.setOnAction(event -> app.getHostServices().showDocument(GETTING_STARTED_URL));
        MenuItem about = MenuGlyph.ABOUT.on(appCommand(new MenuItem("About Komet")));
        about.setOnAction(_ -> showAboutDialog());
        helpMenu.getItems().addAll(gettingStarted, new SeparatorMenuItem(), about);
        return helpMenu;
    }



    public void openImport(Stage owner) {
        KometPreferences appPreferences = KometPreferencesImpl.getConfigurationRootPreferences();
        KometPreferences windowPreferences = appPreferences.node(MAIN_KOMET_WINDOW);
        WindowSettings windowSettings = new WindowSettings(windowPreferences);
        Stage importStage = new Stage(StageStyle.TRANSPARENT);
        importStage.initOwner(owner);
        //set up ImportViewModel
        Config importConfig = new Config(ImportController.class.getResource("import.fxml"))
                .updateViewModel("importViewModel", (importViewModel) ->
                        importViewModel.setPropertyValue(VIEW_PROPERTIES,
                                windowSettings.getView().makeOverridableViewProperties("AppMenu.openImport")));
        JFXNode<Pane, ImportController> importJFXNode = FXMLMvvmLoader.make(importConfig);

        Pane importPane = importJFXNode.node();
        Scene importScene = new Scene(importPane, Color.TRANSPARENT);
        importStage.setScene(importScene);
        importStage.show();
    }

    public void openExport(Stage owner) {
        KometPreferences appPreferences = KometPreferencesImpl.getConfigurationRootPreferences();
        KometPreferences windowPreferences = appPreferences.node(MAIN_KOMET_WINDOW);
        WindowSettings windowSettings = new WindowSettings(windowPreferences);
        Stage exportStage = new Stage(StageStyle.TRANSPARENT);
        exportStage.initOwner(owner);
        //set up ExportViewModel
        Config exportConfig = new Config(ExportController.class.getResource("export.fxml"))
                .updateViewModel("exportViewModel", (exportViewModel) ->
                        exportViewModel.setPropertyValue(VIEW_PROPERTIES,
                                windowSettings.getView().makeOverridableViewProperties("AppMenu.openExport")));
        JFXNode<Pane, ExportController> exportJFXNode = FXMLMvvmLoader.make(exportConfig);

        Pane exportPane = exportJFXNode.node();
        Scene exportScene = new Scene(exportPane, Color.TRANSPARENT);
        exportStage.setScene(exportScene);
        exportStage.show();
    }


    /**
     * Create a Resource Usage overlay to display metrics
     *
     * @return The menu item for launching the resource usage overlay.
     */
    private MenuItem createResourceUsageItem() {
        MenuItem resourceUsageItem = MenuGlyph.RESOURCE_USAGE.on(new MenuItem("Resource Usage"));
        KeyCombination classicKometKeyCombo = new KeyCodeCombination(KeyCode.R, KeyCombination.CONTROL_DOWN);
        resourceUsageItem.setOnAction(actionEvent -> {
            if (overlayStage != null && overlayStage.isShowing()) {
                overlayStage.hide();
            } else {
                showResourceUsageOverlay();
            }
        });
        resourceUsageItem.setAccelerator(classicKometKeyCombo);
        return resourceUsageItem;
    }

    /**
     * Show the resource usage overlay.
     */
    private void showResourceUsageOverlay() {
        overlayStage = new Stage();
        overlayStage.initOwner(getFocusedWindow());
        overlayStage.initModality(Modality.APPLICATION_MODAL);
        overlayStage.initStyle(StageStyle.TRANSPARENT);

        VBox overlayContent = new VBox();
        overlayContent.setAlignment(Pos.CENTER);
        overlayContent.setStyle("-fx-background-color: rgba(0, 0, 0, 0.5); -fx-padding: 20;");

        Label cpuUsageLabel = new Label();
        Label memoryUsageLabel = new Label();
        cpuUsageLabel.setTextFill(Color.WHITE);
        memoryUsageLabel.setTextFill(Color.WHITE);
        overlayContent.getChildren().addAll(cpuUsageLabel, memoryUsageLabel);

        Scene overlayScene = new Scene(overlayContent, 300, 200, Color.TRANSPARENT);
        overlayStage.setScene(overlayScene);

        // Set custom close request handler
        overlayStage.setOnCloseRequest(event -> {
            if (resourceUsageTimeline != null) {
                resourceUsageTimeline.stop(); // Stop the timeline
            }
            overlayStage.hide(); // Hide the stage
        });
        overlayStage.show();

        // Create and start the timeline to update resource usage
        resourceUsageTimeline = new Timeline(new KeyFrame(Duration.seconds(1), event -> {
            updateResourceUsage(cpuUsageLabel, memoryUsageLabel);
        }));
        resourceUsageTimeline.setCycleCount(Timeline.INDEFINITE);
        resourceUsageTimeline.play();
    }

    /**
     * Update the resource usage labels with CPU and memory usage.
     *
     * @param cpuUsageLabel the label to be used for the CPU usage
     * @param memoryUsageLabel the label to be used for the memory usage
     */
    private void updateResourceUsage(final Label cpuUsageLabel, final Label memoryUsageLabel) {
        java.lang.management.OperatingSystemMXBean osBean = ManagementFactory.getOperatingSystemMXBean();
        double cpuLoad = -1;
        if (osBean instanceof OperatingSystemMXBean sunOsBean) {
            cpuLoad = sunOsBean.getCpuLoad() * 100;

            long totalMemory = Runtime.getRuntime().totalMemory();
            long freeMemory = Runtime.getRuntime().freeMemory();
            long usedMemory = totalMemory - freeMemory;

            cpuUsageLabel.setText("CPU Usage: %.2f%%".formatted(cpuLoad));
            memoryUsageLabel.setText("Memory Usage: %,d MB / %,d MB".formatted(
                    usedMemory / (1024 * 1024), totalMemory / (1024 * 1024)));
        }
    }
}
