package dev.ikm.komet.desktop;

import dev.ikm.komet.desktop.alerts.WarningsAndErrorsWindow;
import dev.ikm.komet.desktop.storage.StorageWindow;

import com.sun.management.OperatingSystemMXBean;
import dev.ikm.komet.desktop.aboutdialog.AboutDialog;
import dev.ikm.komet.desktop.aboutdialog.BuildInfoProperties;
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
import dev.ikm.komet.layout.help.KlHelp;
import dev.ikm.komet.layout.help.KlHelpProvider;
import dev.ikm.komet.preferences.KometPreferences;
import dev.ikm.komet.preferences.KometPreferencesImpl;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.Pane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.FileChooser;
import javafx.stage.Window;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.util.Duration;
import network.ike.desktop.BuildInfo;
import network.ike.desktop.DesktopApp;
import network.ike.desktop.StandardGlyph;
import network.ike.desktop.StandardMenus;
import org.carlfx.cognitive.loader.Config;
import org.carlfx.cognitive.loader.FXMLMvvmLoader;
import org.carlfx.cognitive.loader.JFXNode;
//import org.scenicview.ScenicView;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.ServiceConfigurationError;
import java.util.function.Consumer;
import java.util.prefs.BackingStoreException;

import static dev.ikm.komet.desktop.App.*;
import static dev.ikm.komet.desktop.AppState.RUNNING;
import static dev.ikm.komet.kview.fxutils.FXUtils.getFocusedWindow;
import static dev.ikm.komet.kview.mvvm.view.changeset.exchange.GitTask.OperationMode.PULL;
import static dev.ikm.komet.kview.mvvm.view.changeset.exchange.GitTask.OperationMode.SYNC;
import static dev.ikm.komet.kview.mvvm.viewmodel.ViewModelKey.VIEW_PROPERTIES;
import static dev.ikm.komet.preferences.JournalWindowPreferences.MAIN_KOMET_WINDOW;

/**
 * Komet's menus. The menus every IKE desktop application has come from ike-desktop ({@link StandardMenus}):
 * File with Close Window, Settings… and Quit, Edit, Window, and Help with Report a Problem…, Reported Problems,
 * About the IKE Network and About, and on macOS the app menu that takes About, Settings… and Quit. This class
 * says what Komet is to that library ({@link DesktopApp}) and adds what is Komet's own: the dataset commands
 * and Classic Komet's preferences in File, the View, Tools and Exchange menus, and in Help a command for each
 * help book Komet has ({@link HelpWindows}): {@link UsingKomet}, the user guide's book, and any a plugin
 * provides. Komet has no getting-started page of its own, so its Help has no Getting started: the help books
 * are where a person starts.
 */
public class AppMenu {

    private static final Logger LOG = LoggerFactory.getLogger(AppMenu.class);

    private final App app;

    /** Komet as the standard menus know it: its name, and what Settings…, Quit and About do and how it opens a page. */
    private final DesktopApp desktopApp;

    /** The help books' windows, which the Help menu's book commands open. */
    private final HelpWindows helpWindows = new HelpWindows(this);

    /** The books the Help menu lists, read once: the plugins that provide them are loaded before any menu. */
    private List<KlHelpProvider> helpBooks;

    KometPreferencesStage kometPreferencesStage;

    private Stage overlayStage;
    private Timeline resourceUsageTimeline;

    public AppMenu(App app) {
        // HostServices hands the page to the operating system on a desktop, and to the person's
        // browser under JPro, where the computer Komet runs on is a server.
        this(app, page -> app.getHostServices().showDocument(page.toString()));
    }

    /**
     * Komet's menus, opening pages a given way.
     *
     * @param app  the application
     * @param open how a page is opened in a browser: the IKE Network's, from Help's About the IKE Network
     */
    AppMenu(App app, Consumer<URI> open) {
        this.app = app;
        BuildInfoProperties recorded = new BuildInfoProperties();
        this.desktopApp = DesktopApp.of("Komet", new BuildInfo(recorded.version(), recorded.builtAt()))
                // One Settings… for the application, in every File menu and in the macOS app menu: it opens
                // on the window in front.
                .withSettings(() -> SettingsDialog.show(frontWindow(App.primaryStage)))
                .withQuit(() -> app.quit())
                // Komet keeps its own About box.
                .withAbout(this::showAboutDialog)
                .withOpen(open)
                .runningInBrowser(IS_BROWSER)
                // Help > Report a Problem… and Reported Problems: reports go to the IKE Network's issues on
                // GitHub, saying which Komet, system, Java and plugins they come from.
                .withProblemReports(KometReports.settings(() -> Boolean.getBoolean(App.PLUGINS_DISABLED_PROPERTY)
                        ? null : App.resolveRuntimeDirectory("plugins")));
    }

    /**
     * Gives a page of the main window the menu bar every Komet window has: the login, data source and
     * loading pages, which come before a knowledge base is open. Until one is, the menu bar has File,
     * Exchange and Help. The page is not listed in the Window menu; the landing page that follows it is.
     *
     * @param page the page's root, which the menu bar goes at the top of
     */
    void installMenuBar(Parent page) {
        MenuBar menuBar = menuBar(App.primaryStage, App.state.get() == RUNNING, List.of()).unlisted().build();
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
        placer.accept(menuBar(stage, true, List.of(windowItems)).build());
    }

    /**
     * The Layout Editor's Save Layout, the one command a window has of its own: first in the editor's File
     * menu, and enabled once the layout has a title.
     *
     * @param controller the editor, which saves the layout
     * @return the menu item
     */
    MenuItem saveLayoutItem(KLEditorMainScreenController controller) {
        MenuItem saveLayout = StandardGlyph.SAVE.on(new MenuItem("Save Layout"));
        saveLayout.setAccelerator(new KeyCodeCombination(KeyCode.S, KeyCombination.SHORTCUT_DOWN));
        saveLayout.setOnAction(_ -> controller.saveWindow());
        saveLayout.disableProperty().bind(controller.titleIsEmpty());
        return saveLayout;
    }

    /**
     * The menu bar of every Komet window, ready to be built. The standard menus define it once
     * ({@link StandardMenus}), so each window offers the same menus in the same order on every platform: in
     * the window on Windows and Linux (a journal has it in its header), and in the screen's menu bar on
     * macOS, which the window in front supplies.
     *
     * <p>With a knowledge base open it has File, Edit, View, Tools, Exchange, Window and Help. Before one is
     * open it has File, Exchange and Help.
     *
     * <p>Each command has a glyph, which the menus of macOS show beside it as the system's own menus do; the
     * menus Komet draws in a window on Windows and Linux leave it out. The standard commands have theirs
     * ({@link StandardGlyph}), and Komet's own have {@link KometGlyph}.
     *
     * <p>On macOS, About, Settings and Quit go in the app menu instead, the one named after the app, as on
     * every Mac app. Elsewhere, and on a Mac where the app menu cannot be reached, About is in Help and
     * Settings and Quit are in File.
     *
     * @param stage             the window the menu bar is for, which Close Window and the dialogs act on;
     *                          {@code null} when there is none yet
     * @param knowledgeBaseOpen whether a knowledge base is open
     * @param windowItems       the window's own commands, first in its File menu
     * @return the menu bar's builder
     */
    private StandardMenus.Builder menuBar(Stage stage, boolean knowledgeBaseOpen, List<MenuItem> windowItems) {
        StandardMenus.Builder menuBar = StandardMenus.menuBar(stage, desktopApp);
        List<MenuItem> fileItems = new ArrayList<>(windowItems);
        if (knowledgeBaseOpen) {
            if (!fileItems.isEmpty()) {
                fileItems.add(new SeparatorMenuItem());
            }
            MenuItem importDataset = StandardGlyph.IMPORT.on(new MenuItem("Import Dataset…"));
            importDataset.setOnAction(_ -> openImport(stage));
            MenuItem exportDataset = StandardGlyph.EXPORT.on(new MenuItem("Export Dataset…"));
            exportDataset.setOnAction(_ -> openExport(stage));
            fileItems.addAll(List.of(importDataset, exportDataset));
            menuBar.settingsItems(List.of(classicPreferencesItem()))
                    .menus(List.of(createViewMenu(stage), createToolsMenu(), createExchangeMenu(stage)));
        } else {
            // No text to edit yet, and no View or Tools without a knowledge base.
            menuBar.withoutEdit().menus(List.of(createExchangeMenu(stage)));
        }
        return menuBar.fileItems(fileItems).helpItems(helpItems());
    }

    /**
     * Shows a topic of a help book in the book's help window, as {@link dev.ikm.komet.layout.help.KlHelp.Presenter}
     * asks: Komet gives this to {@link KlHelp#presenter(KlHelp.Presenter)} as it starts. Call on the JavaFX thread.
     *
     * @param book    the book
     * @param topicId the topic, which the book has
     */
    void showHelp(KlHelpProvider book, String topicId) {
        helpWindows.show(book, topicId);
    }

    /**
     * Komet's own help, first in Help, before the library's About the IKE Network: a command for each help
     * book a plugin provides, by title, which opens the book in a window of its own. A book with no topics
     * has no command, since there is nothing to open it at.
     *
     * @return the commands
     */
    private List<MenuItem> helpItems() {
        List<MenuItem> items = new ArrayList<>();
        for (KlHelpProvider book : helpBooks()) {
            MenuItem bookItem = KometGlyph.HELP_BOOK.on(new MenuItem(book.title()));
            bookItem.setOnAction(_ -> helpWindows.show(book));
            items.add(bookItem);
        }
        return items;
    }

    /**
     * The books the Help menu lists. Help comes from plugins, and a plugin whose help cannot be read must
     * not cost a window its menu bar: the menu then lists the books that could be.
     */
    private List<KlHelpProvider> helpBooks() {
        if (helpBooks == null) {
            List<KlHelpProvider> books = new ArrayList<>();
            try {
                for (KlHelpProvider book : KlHelp.books()) {
                    if (!book.contents().isEmpty()) {
                        books.add(book);
                    }
                }
            } catch (RuntimeException | ServiceConfigurationError e) {
                LOG.warn("The Help menu lists {} of the help books; the rest could not be read", books.size(), e);
            }
            helpBooks = List.copyOf(books);
        }
        return helpBooks;
    }

    /**
     * The application's icon for a window's title bar, where the application has started.
     *
     * @return the icon, or empty before the application has one
     */
    Optional<Image> windowIcon() {
        return app == null ? Optional.empty() : Optional.ofNullable(app.appIcon);
    }

    /**
     * Classic Komet Preferences…, after Settings… in File. Classic Komet's preferences exist once a Classic
     * Komet window has been opened, so the command is enabled as its menu opens if one has.
     */
    private MenuItem classicPreferencesItem() {
        MenuItem classicPreferences = StandardGlyph.PREFERENCES.on(new MenuItem("Classic Komet Preferences…"));
        classicPreferences.setOnAction(_ -> kometPreferencesStage.showPreferences());
        classicPreferences.setDisable(kometPreferencesStage == null);
        classicPreferences.parentMenuProperty().subscribe(menu -> {
            if (menu != null) {
                menu.addEventHandler(Menu.ON_SHOWING, _ -> classicPreferences.setDisable(kometPreferencesStage == null));
            }
        });
        return classicPreferences;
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

        MenuItem infoMenuItem = KometGlyph.INFO.on(new MenuItem("Info"));
        infoMenuItem.setOnAction(actionEvent -> app.appGithub.infoAction(stage));
        MenuItem pullMenuItem = KometGlyph.PULL.on(new MenuItem("Pull"));
        pullMenuItem.setOnAction(actionEvent -> app.appGithub.executeGitTask(PULL, stage));
        MenuItem pushMenuItem = KometGlyph.SYNC.on(new MenuItem("Sync"));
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
        MenuItem withdrawDuplicatesItem = KometGlyph.VALIDATE.on(new MenuItem("Validate Single-Semantic Patterns…"));
        withdrawDuplicatesItem.setOnAction(actionEvent -> openDuplicateSemanticWithdrawer());
        MenuItem summarizeChangeSetItem = KometGlyph.SUMMARIZE.on(new MenuItem("Summarize Change Set…"));
        summarizeChangeSetItem.setOnAction(actionEvent -> openChangeSetSummary());
        MenuItem inspectChangeSetItem = KometGlyph.INSPECT.on(new MenuItem("Inspect Change Set…"));
        inspectChangeSetItem.setOnAction(actionEvent -> openChangeSetTool("Change Set Inspection",
                changeSet -> new ChangeSetInspection(changeSet).call().text()));
        MenuItem verifyChangeSetItem = KometGlyph.VERIFY.on(new MenuItem("Verify Change Set…"));
        verifyChangeSetItem.setOnAction(actionEvent -> openChangeSetTool("Change Set Verification",
                changeSet -> new ChangeSetVerification(changeSet).call().text()));
        MenuItem expandChangeSetItem = KometGlyph.EXPAND.on(new MenuItem("Expand Change Set…"));
        expandChangeSetItem.setOnAction(actionEvent -> openChangeSetRewrite("Change Set Expansion", "-expanded",
                (changeSet, target) -> new ChangeSetExpansion(changeSet, target).call().text()));
        MenuItem compactChangeSetItem = KometGlyph.COMPACT.on(new MenuItem("Compact Change Set…"));
        compactChangeSetItem.setOnAction(actionEvent -> openChangeSetRewrite("Change Set Compaction", "-compact",
                (changeSet, target) -> new ChangeSetCompaction(changeSet, target).call().text()));
        MenuItem upgradeChangeSetsItem = KometGlyph.UPGRADE.on(new MenuItem("Upgrade Change Sets…"));
        upgradeChangeSetsItem.setOnAction(actionEvent -> openChangeSetUpgrade());
        MenuItem analyzeLuceneItem = KometGlyph.ANALYZE.on(new MenuItem("Analyze Lucene Index…"));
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
        MenuItem landingPage = KometGlyph.LANDING_PAGE.on(new MenuItem("Landing Page"));
        landingPage.setAccelerator(new KeyCodeCombination(KeyCode.L, KeyCombination.SHORTCUT_DOWN));
        landingPage.setOnAction(_ -> app.appPages.launchLandingPage(App.primaryStage, userProperty.get()));
        // The landing page loads afresh when it is opened, so it does not open itself.
        landingPage.setDisable(IS_BROWSER || (stage != null && stage == App.primaryStage));

        MenuItem classicKomet = KometGlyph.CLASSIC_KOMET.on(new MenuItem("Classic Komet"));
        // No shortcut: ⌘K is a stamped document's Link, and on macOS the menu bar would take it first.
        classicKomet.setOnAction(_ -> {
            try {
                app.appClassicKomet.launchClassicKomet();
            } catch (IOException | BackingStoreException e) {
                throw new RuntimeException(e);
            }
        });
        MenuItem warningsAndErrorsItem = KometGlyph.WARNINGS.on(new MenuItem("Warnings and Errors"));
        warningsAndErrorsItem.setOnAction(_ -> WarningsAndErrorsWindow.show());
        MenuItem storageItem = KometGlyph.STORAGE.on(new MenuItem("Storage"));
        storageItem.setOnAction(_ -> StorageWindow.show());
        viewMenu.getItems().addAll(landingPage, classicKomet, new SeparatorMenuItem(),
                createResourceUsageItem(), warningsAndErrorsItem, storageItem);
        return viewMenu;
    }

    public void openImport(Stage owner) {
        KometPreferences appPreferences = KometPreferencesImpl.getConfigurationRootPreferences();
        KometPreferences windowPreferences = appPreferences.node(MAIN_KOMET_WINDOW);
        WindowSettings windowSettings = new WindowSettings(windowPreferences);
        // What an import writes, such as an IKE Document, is written by the person signed in.
        if (App.userProperty.get() != null) {
            windowSettings.getView().editCoordinate().authorForChangesProperty().setValue(App.userProperty.get());
        }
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
        MenuItem resourceUsageItem = KometGlyph.RESOURCE_USAGE.on(new MenuItem("Resource Usage"));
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
