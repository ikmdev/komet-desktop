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

import com.jpro.webapi.WebAPI;
import dev.ikm.komet.desktop.aboutdialog.BuildInfoProperties;
import dev.ikm.komet.framework.KometVersion;
import dev.ikm.komet.framework.ScreenInfo;
import dev.ikm.komet.framework.graphics.LayoutWatchdog;
import dev.ikm.komet.framework.graphics.LoadFonts;
import dev.ikm.komet.framework.preferences.PrefX;
import dev.ikm.komet.framework.settings.KometSettings;
import dev.ikm.komet.framework.settings.KonceptGlyphSettings;
import dev.ikm.komet.framework.settings.TextSizeStylesheet;
import dev.ikm.komet.kview.events.CreateJournalEvent;
import dev.ikm.komet.kview.events.CreateKLEditorWindowEvent;
import dev.ikm.komet.kview.events.SignInUserEvent;
import dev.ikm.komet.kview.mvvm.model.GitHubPreferencesDao;
import dev.ikm.komet.kview.mvvm.view.journal.JournalController;
import dev.ikm.komet.kview.mvvm.view.landingpage.LandingPageController;
import dev.ikm.komet.preferences.KometPreferences;
import dev.ikm.komet.preferences.KometPreferencesImpl;
import dev.ikm.komet.preferences.Preferences;
import dev.ikm.komet.executor.AlertDialogSubscriber;
import dev.ikm.tinkar.common.alert.AlertLog;
import dev.ikm.tinkar.common.alert.AlertObject;
import dev.ikm.tinkar.common.alert.AlertStreams;
import dev.ikm.tinkar.common.service.PrimitiveData;
import dev.ikm.tinkar.common.service.TinkExecutor;
import dev.ikm.tinkar.common.service.plugin.IkeServiceManager;
import dev.ikm.tinkar.events.Evt;
import dev.ikm.tinkar.events.EvtBus;
import dev.ikm.tinkar.events.EvtBusFactory;
import dev.ikm.tinkar.events.Subscriber;
import dev.ikm.tinkar.terms.ConceptFacade;
import dev.ikm.tinkar.terms.KernelConcept;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.value.ObservableValue;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.image.Image;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import one.jpro.platform.utils.CommandRunner;
import one.jpro.platform.utils.PlatformUtils;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.config.Configurator;
import org.eclipse.collections.api.factory.Lists;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Path;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.prefs.BackingStoreException;

import static dev.ikm.komet.desktop.AppState.LOADING_DATA_SOURCE;
import static dev.ikm.komet.desktop.AppState.LOGIN;
import static dev.ikm.komet.desktop.AppState.RUNNING;
import static dev.ikm.komet.desktop.AppState.SELECT_DATA_SOURCE;
import static dev.ikm.komet.desktop.AppState.SHUTDOWN;
import static dev.ikm.komet.desktop.AppState.STARTING;
import static dev.ikm.komet.desktop.LoginFeatureFlag.ENABLED_WEB_ONLY;
import static dev.ikm.komet.desktop.util.CssFile.KOMET_CSS;
import static dev.ikm.komet.desktop.util.CssFile.KVIEW_CSS;
import static dev.ikm.komet.desktop.util.CssUtils.addStylesheets;
import static dev.ikm.komet.kview.events.EventTopics.JOURNAL_TOPIC;
import static dev.ikm.komet.kview.events.EventTopics.KL_TOPIC;
import static dev.ikm.komet.kview.events.EventTopics.USER_TOPIC;
import static dev.ikm.komet.preferences.JournalWindowPreferences.JOURNALS;
import static dev.ikm.komet.preferences.JournalWindowPreferences.JOURNAL_IDS;
import static dev.ikm.tinkar.events.FrameworkTopics.IMPORT_TOPIC;

/**
 * Main application class for the Komet application, extending JavaFX {@link Application}.
 * <p>The {@code WebApp} class serves as the entry point for launching the Komet application,
 * which is a JavaFX-based application supporting both desktop and web platforms via JPro.
 * It manages initialization, startup, and shutdown processes, and handles various application states
 * such as starting, login, data source selection, running, and shutdown.
 * <p><p><b>Platform-Specific Features:</b></p>
 * <ul>
 *   <li><strong>Web Support:</strong> Utilizes JPro's {@link WebAPI} to support running the application in a web browser.</li>
 *   <li><strong>macOS Integration:</strong> Configures macOS-specific properties and menus.</li>
 * </ul>
 * <p><p><b>Event Bus and Subscriptions:</b></p>
 * The application uses an event bus ({@link EvtBus}) for inter-component communication. It subscribes to various events like
 * {@code CreateJournalEvent} and {@code SignInUserEvent} to handle user actions and state changes.
 *
 * @see Application
 * @see AppState
 * @see LoginFeatureFlag
 * @see KometPreferences
 */
public class App extends Application {

    private static final Logger LOG = LoggerFactory.getLogger(App.class);
    public static final String ICON_LOCATION = "/icons/Komet.png";
    public static final SimpleObjectProperty<AppState> state = new SimpleObjectProperty<>(STARTING);
    public static final SimpleObjectProperty<ConceptFacade> userProperty = new SimpleObjectProperty<>();

    // Shutdown coordination flags - using AtomicBoolean for thread-safe check-and-set
    private static final Object SHUTDOWN_LOCK = new Object();
    static volatile boolean shutdownInProgress = false;
    private static volatile boolean primitiveDataStopped = false;

    /**
     * Ceiling for the background data-service shutdown. Well above a healthy close
     * (seconds) and above the data store's own bounded flush waits, so it only fires
     * when shutdown is truly wedged — then the process exits instead of lingering
     * as an unkillable, half-closed application (ike-issues#1064).
     */
    private static final Duration DATA_SHUTDOWN_DEADLINE = Duration.ofMinutes(5);

    private Stage shutdownProgressStage;

    private static AlertDialogSubscriber alertDialogSubscriber;

    static Stage primaryStage;

    WebAPI webAPI;
    static final boolean IS_BROWSER = WebAPI.isBrowser();
    static final boolean IS_DESKTOP = !IS_BROWSER && PlatformUtils.isDesktop();
    static final boolean IS_MAC = !IS_BROWSER && PlatformUtils.isMac();
    final StackPane rootPane = createRootPane();
    Image appIcon;
    LandingPageController landingPageController;
    EvtBus kViewEventBus;

    AppGithub appGithub;
    AppClassicKomet appClassicKomet;
    AppMenu appMenu;
    AppPages appPages;

    /**
     * An entry point to launch the newer UI panels.
     */
    private MenuItem createJournalViewMenuItem;

    /**
     * This is a list of new windows that have been launched. During shutdown, the application close each stage gracefully.
     */
    final List<JournalController> journalControllersList = new ArrayList<>();

    /** The journals and KL editor windows to reopen at the next launch (ike-issues#1151). */
    final OpenWindowTracker openWindowTracker = new OpenWindowTracker();

    /** Windows are reopened once per process, at the first landing page, never on a later one. */
    private boolean windowsReopened = false;

    /**
     * GitHub preferences data access object.
     */
    final GitHubPreferencesDao gitHubPreferencesDao = new GitHubPreferencesDao();

    /**
     * Fallback entry point when this class is launched directly.
     *
     * <p>The process entry point is {@link KometLauncher}. Do not add pre-toolkit setup
     * (system properties such as {@code prism.order}) here: because {@code App} extends
     * {@link Application}, the JDK launcher starts the JavaFX toolkit before this method
     * runs, so such setup would be silently ignored. Put it in {@link KometLauncher} instead.
     *
     * @param args Command line arguments for the application.
     */
    public static void main(String[] args) {
        launch(args);
    }

    /**
     * Configures system properties specific to macOS to ensure proper integration
     * with the macOS application menu.
     */
    private static void configureMacOSProperties() {
        // Ensures that the macOS application menu is used instead of a screen menu bar
        System.setProperty("apple.laf.useScreenMenuBar", "false");

        // Sets the name of the application in the macOS application menu
        System.setProperty("com.apple.mrj.application.apple.menu.about.name", "Komet");
    }

    /**
     * Adds a shutdown hook to the Java Virtual Machine (JVM) to ensure that data is saved and resources
     * are released gracefully before the application exits.
     * This method should be called during the application's initialization phase to ensure that the shutdown
     * hook is registered before the application begins execution. By doing so, it guarantees that critical
     * cleanup operations are performed even if the application is terminated unexpectedly.
     */
    private static void addShutdownHook() {
    LOG.info("Adding shutdown hook");
    Runtime.getRuntime().addShutdownHook(new Thread(() -> {
        LOG.info("Starting shutdown hook");

        // Synchronize to prevent concurrent execution with quit()
        synchronized (SHUTDOWN_LOCK) {
            // Only run shutdown hook cleanup if quit() hasn't already been called
            if (shutdownInProgress) {
                LOG.info("quit() already in progress - shutdown hook exiting early");
                return;
            }

            // Mark that we're shutting down
            shutdownInProgress = true;
        }

        // Only stop PrimitiveData in the shutdown hook if it hasn't been stopped already
        // Use synchronized block to ensure atomic check-and-set
        synchronized (SHUTDOWN_LOCK) {
            if (!primitiveDataStopped) {
                LOG.info("PrimitiveData not yet stopped - performing emergency shutdown");
                primitiveDataStopped = true; // Set BEFORE calling stop()
                try {
                    PrimitiveData.stop();
                    LOG.info("PrimitiveData stopped in shutdown hook");
                } catch (Throwable t) {
                    LOG.error("Error stopping PrimitiveData in shutdown hook", t);
                }
            } else {
                LOG.info("PrimitiveData already stopped - shutdown hook skipping");
            }
        }
    }, "Komet-Shutdown-Hook"));
}
    /**
     * Initializes log4j2 from {@code conf/log4j2.xml} next to the runtime image.
     *
     * <p>Resolution order, first hit wins:
     * <ol>
     *   <li>the launcher-supplied {@code -Dlog4j.configurationFile} — jreleaser sets
     *       this to {@code $APP_HOME/conf/log4j2.xml} (with {@code $APP_HOME} already
     *       expanded) for both the jlink image and the jpackage {@code .app}, so it is
     *       the authoritative path in a packaged install;</li>
     *   <li>{@code conf/log4j2.xml} located with {@link #resolveRuntimeDirectory(String)},
     *       the same probing used for {@code plugins/} ({@code ./conf}, {@code ../conf},
     *       {@code $JAVA_HOME}-relative siblings) — covers a bare jlink image;</li>
     *   <li>the {@code log4j2.xml} bundled on the classpath — covers IDE and dev runs.</li>
     * </ol>
     *
     * <p>The earlier implementation resolved a CWD-relative {@code ../conf/log4j2.xml}.
     * A Finder-launched {@code .app} runs with {@code CWD=/}, so that path became
     * {@code /conf/log4j2.xml} (missing), and initializing log4j2 from a non-existent
     * file silently installs its console-only default — dropping the RollingFile
     * appenders that write {@code ~/Solor/komet/logs}. That is the regression reported
     * in ikmdev/komet-desktop#74. If nothing is found here, log4j2 is left to its own
     * auto-configuration rather than being forced to that default.
     */
    public static void initLog4J2FromConf() {
        URI configUri = null;
        String source = null;

        // 1. Honor the launcher-provided -Dlog4j.configurationFile (authoritative for
        //    both the jlink image and the jpackage .app; $APP_HOME is already expanded).
        String configFileProperty = System.getProperty("log4j.configurationFile");
        if (configFileProperty != null && !configFileProperty.isBlank()) {
            Path cfg = Path.of(configFileProperty).toAbsolutePath();
            if (Files.isRegularFile(cfg)) {
                configUri = cfg.toUri();
                source = cfg.toString();
            }
        }

        // 2. Otherwise locate conf/log4j2.xml the way plugins/ is located.
        if (configUri == null) {
            Path confDir = resolveRuntimeDirectory("conf");
            if (confDir != null) {
                Path cfg = confDir.resolve("log4j2.xml").toAbsolutePath();
                if (Files.isRegularFile(cfg)) {
                    configUri = cfg.toUri();
                    source = cfg.toString();
                }
            }
        }

        // 3. Fall back to the log4j2.xml bundled on the classpath (IDE / dev runs).
        if (configUri == null) {
            URL bundled = App.class.getClassLoader().getResource("log4j2.xml");
            if (bundled != null) {
                try {
                    configUri = bundled.toURI();
                    source = "classpath:log4j2.xml";
                } catch (URISyntaxException e) {
                    System.err.println("Could not resolve bundled log4j2.xml URI: " + e.getMessage());
                }
            }
        }

        if (configUri == null) {
            // Nothing found anywhere — leave log4j2 to auto-configure rather than
            // forcing the console-only default.
            System.err.println("No log4j2.xml found via -Dlog4j.configurationFile, conf/, "
                    + "or the classpath; leaving log4j2 to auto-configure");
            return;
        }

        // Initialize BEFORE any logger is used.
        LoggerContext context = Configurator.initialize("app-log4j2", null, configUri);
        context.getLogger("console").info("Log4j2 configuration loaded from {}", source);
        context.getLogger("rollingFile").info("Log4j2 configuration loaded from {}", source);
    }

    private static void logStartupInfo() {
        BuildInfoProperties buildInfo = new BuildInfoProperties();
        // Said once, here, for whatever cannot read this module: a plugin reads KometVersion.current().
        KometVersion running = new KometVersion(buildInfo.version(), buildInfo.builtAt());
        KometVersion.publish(running);

        LOG.info("Komet version: {}", running.known() ? running.version() : "none recorded (a development tree)");
        LOG.info("Komet PID: {}", ProcessHandle.current().pid());
        LOG.info("Build time: {}", running.builtAt().isBlank() ? "not recorded" : running.builtAt());
        LOG.info("Runtime: java={}, javafx={}, os={}, arch={}, platform={}",
                System.getProperty("java.version"),
                System.getProperty("javafx.runtime.version"),
                System.getProperty("os.name"),
                System.getProperty("os.arch"),
                IS_BROWSER ? "browser" : (IS_DESKTOP ? "desktop" : "unknown"));
        // The requested Prism pipeline order decides whether the native Metal library can be
        // loaded at all on macOS (ikmdev/komet-desktop#183), so record it in every session log.
        LOG.info("Prism pipeline order: {}",
                System.getProperty("prism.order", "<JavaFX default for this platform>"));
    }

    /**
     * System property that, when set to {@code true}, disables initialization
     * of the plugin service loader. Useful for debugging or restricted-environment
     * launches.
     */
    static final String PLUGINS_DISABLED_PROPERTY = "ike.plugins.disabled";

    /**
     * Resolves a runtime-image sibling directory by probing, in order:
     * <ol>
     *   <li>{@code ./<name>} relative to user.dir</li>
     *   <li>{@code ../<name>} (typical when launched from {@code bin/})</li>
     *   <li>{@code <user.dir>/target/<name>} — the local Maven build, where the
     *       {@code stage-dev-*} executions in this module's POM place the plugin
     *       layer for an IDE run with {@code user.dir=komet-desktop/}; mirrors
     *       {@code IkeServiceManager.pluginServiceLoaderCandidates}, which already
     *       probes {@code <user.dir>/target/plugin-service-loader}</li>
     *   <li>{@code $JAVA_HOME/<name>} and two parent levels above</li>
     * </ol>
     *
     * @param name the directory name to find (e.g. {@code plugins})
     * @return the first matching directory that exists, or {@code null} if none found
     */
    static Path resolveRuntimeDirectory(String name) {
        List<Path> candidates = new ArrayList<>();
        candidates.add(Path.of(name));
        candidates.add(Path.of("..", name));
        candidates.add(Path.of("target", name));

        String javaHome = System.getProperty("java.home");
        if (javaHome != null && !javaHome.isBlank()) {
            Path javaHomePath = Path.of(javaHome);
            candidates.add(javaHomePath.resolve(name));
            candidates.add(javaHomePath.resolve("..").resolve(name));
            candidates.add(javaHomePath.resolve("..").resolve("..").resolve(name));
        }

        for (Path dir : candidates) {
            if (Files.isDirectory(dir)) {
                return dir;
            }
        }
        return null;
    }

    /**
     * Initializes the IKE plugin service loader. Resolves a {@code plugins/}
     * directory adjacent to the runtime image (or the working directory during
     * local runs), then hands it to {@link IkeServiceManager#setPluginDirectory(Path)}.
     *
     * <p>Honors the {@value #PLUGINS_DISABLED_PROPERTY} system property as a
     * kill switch. If no {@code plugins/} directory is found, startup continues
     * without plugins.
     *
     * <p>Must run before any code that relies on
     * {@link dev.ikm.tinkar.common.service.PluggableService#load(Class)} seeing
     * plugin-provided services — in particular, before any FXML controller
     * that touches {@code ServiceLifecycleManager}.
     */
    static void initializePluginSystem() {
        if (Boolean.getBoolean(PLUGINS_DISABLED_PROPERTY)) {
            LOG.info("Plugin system disabled via -D{}=true", PLUGINS_DISABLED_PROPERTY);
            return;
        }
        Path pluginsDir = resolveRuntimeDirectory("plugins");
        if (pluginsDir == null) {
            LOG.info("No plugins directory found; continuing without plugins");
            return;
        }
        LOG.info("Initializing plugin system from: {}", pluginsDir.toAbsolutePath());
        try {
            IkeServiceManager.setPluginDirectory(pluginsDir);
        } catch (RuntimeException e) {
            LOG.error("Plugin system initialization failed; continuing without plugins", e);
        }
    }

    @Override
    public void init() throws Exception {
        initLog4J2FromConf();
        // From here on, this run's warnings and errors are kept for Help > Report a Problem…, which offers them.
        RecentWarnings.install();

        LOG.info("Starting Komet");
        logStartupInfo();

        // Plugin init must run before any FXML controller (e.g. SelectDataSourceController)
        // that calls ServiceLifecycleManager.discoverServices() — otherwise plugin-provided
        // service implementations won't be in the discovered set.
        initializePluginSystem();

        // Set system properties for macOS look and feel and application name in the menu bar
        configureMacOSProperties();

        // Add a shutdown hook to ensure resources are saved and properly cleaned up before the application exits
        addShutdownHook();

        // Load custom fonts required by the application
        LoadFonts.load();

        // Load the application icon
        appIcon = new Image(App.class.getResource(ICON_LOCATION).toString(), true);

        // Initialize the event bus for inter-component communication
        kViewEventBus = EvtBusFactory.getInstance(EvtBus.class);

        // Create a subscriber for handling CreateJournalEvent
        Subscriber<CreateJournalEvent> summonJournalWindowSubscriber = evt -> {
            final PrefX journalWindowSettingsObjectMap = evt.getWindowSettingsObjectMap();
            final UUID journalTopic = journalWindowSettingsObjectMap.getValue(JOURNAL_TOPIC);
            // Check if a window for this journal (by topic) is already open
            journalControllersList.stream()
                    .filter(journalController ->
                            journalController.getJournalTopic().equals(journalTopic))
                    .findFirst()
                    .ifPresentOrElse(journalController -> {
                                if (IS_BROWSER) {
                                    // Similar to the desktop version, bring the existing tab to the front
                                    Stage journalStage = (Stage) journalController.getJournalRootPane().getScene().getWindow();
                                    webAPI.openStageAsTab(journalStage, journalController.getJournalDirName());
                                } else {
                                    // Bring the existing window to the front
                                    journalController.windowToFront();
                                }
                            },
                            () -> appPages.launchJournalViewPage(journalWindowSettingsObjectMap, userProperty.get()));
        };

        // Subscribe the subscriber to the JOURNAL_TOPIC
        kViewEventBus.subscribe(JOURNAL_TOPIC, CreateJournalEvent.class, summonJournalWindowSubscriber);

        // Create a subscriber for handling KL Window Event
        Subscriber<CreateKLEditorWindowEvent> createKLEditorWindowEventSubscriber = evt -> {
            final PrefX journalWindowSettingsObjectMap = evt.getWindowSettingsObjectMap();
            appPages.launchKLEditorViewPage(journalWindowSettingsObjectMap, userProperty.get(), evt.getWindowToLoad(),
                    evt.isStandardWindow());
        };

        // Subscribe the subscriber to the KL_TOPIC
        kViewEventBus.subscribe(KL_TOPIC, CreateKLEditorWindowEvent.class, createKLEditorWindowEventSubscriber);

        Subscriber<SignInUserEvent> signInUserEventSubscriber = evt -> {
            final ConceptFacade loggedInUser = (ConceptFacade) evt.getLoggedInUser();
            userProperty.set(loggedInUser);

            if (state.get() == RUNNING) {
                appPages.launchLandingPage(primaryStage, loggedInUser);
            } else {
                state.set(AppState.SELECT_DATA_SOURCE);
                state.addListener(this::appStateChangeListener);
                appPages.launchSelectDataSourcePage(primaryStage);
            }
        };

        // Subscribe the subscriber to the USER_TOPIC
        kViewEventBus.subscribe(USER_TOPIC, SignInUserEvent.class, signInUserEventSubscriber);

        //Pops up the import dialog window on any events received on the IMPORT_TOPIC
        Subscriber<Evt> importSubscriber = _ -> {
            appMenu.openImport(primaryStage);
        };
        kViewEventBus.subscribe(IMPORT_TOPIC, Evt.class, importSubscriber);
    }

    @Override
    public void start(Stage stage) {
        appGithub = new AppGithub(this);
        appClassicKomet = new AppClassicKomet(this);
        appMenu = new AppMenu(this);
        // A plugin opens a help topic, as the Komet Assistant does, in the help windows the Help menu opens.
        dev.ikm.komet.layout.help.KlHelp.presenter(appMenu::showHelp);
        appPages = new AppPages(this);

        // --kb, --user, --password-file and --no-restore, or their -Dkomet.* fallbacks (ike-issues#1139, #1151).
        LaunchOptions.setCurrent(LaunchOptions.resolve(getParameters().getNamed(), getParameters().getUnnamed(),
                System::getProperty));

        // Every window shown from here on carries the user's text size and glyph choices.
        TextSizeStylesheet.install(KometSettings.get());
        KonceptGlyphSettings.install(KometSettings.get());
        // A node that lays itself out over and over shows nothing but CPU, so the log names it.
        LayoutWatchdog.install();
        // A rich text area's caret blink otherwise runs for good and keeps JavaFX pulsing at idle.
        RichTextCaretRest.install();

        try {
            App.primaryStage = stage;
            // Every alert is recorded for the Warnings and Errors list, from here on.
            AlertLog.root();
            // Show error dialogs for uncaught exceptions on any thread
            alertDialogSubscriber = new AlertDialogSubscriber();
            Thread.setDefaultUncaughtExceptionHandler((thread, exception) -> {
                AlertStreams.getRoot().dispatch(AlertObject.makeError(exception));
                LOG.error("Uncaught exception in thread {}", thread.getName(), exception);
            });
            Thread.currentThread().setUncaughtExceptionHandler((thread, exception) -> {
                AlertStreams.getRoot().dispatch(AlertObject.makeError(exception));
                LOG.error("Uncaught exception in thread {}", thread.getName(), exception);
            });

            // Initialize the JPro WebAPI
            if (IS_BROWSER) {
                webAPI = WebAPI.getWebAPI(stage);
            }

            // Set the application icon
            stage.getIcons().setAll(appIcon);

            Scene scene = new Scene(rootPane);
            addStylesheets(scene, KOMET_CSS, KVIEW_CSS);
            stage.setScene(scene);

            // Handle the login feature based on the platform and the provided feature flag
            handleLoginFeature(ENABLED_WEB_ONLY, stage);

            addEventFilters(stage);

            // This is called only when the user clicks the close button on the window
            stage.setOnCloseRequest(windowEvent -> state.set(SHUTDOWN));

            // Show stage and set initial state
            stage.show();
        } catch (Exception ex) {
            LOG.error("Failed to initialize the application", ex);
            Platform.exit();
        }
    }

    /**
     * Handles the login feature based on the provided {@link LoginFeatureFlag} and platform.
     *
     * @param loginFeatureFlag the current state of the login feature
     * @param stage            the current application stage
     */
    public void handleLoginFeature(LoginFeatureFlag loginFeatureFlag, Stage stage) {
        switch (loginFeatureFlag) {
            case ENABLED_WEB_ONLY -> {
                if (IS_BROWSER) {
                    startLogin(stage);
                } else {
                    startSelectDataSource(stage);
                }
            }
            case ENABLED_DESKTOP_ONLY -> {
                if (IS_DESKTOP) {
                    startLogin(stage);
                } else {
                    startSelectDataSource(stage);
                }
            }
            case ENABLED -> startLogin(stage);
            case DISABLED -> startSelectDataSource(stage);
        }
    }

    /**
     * Initiates the login process by setting the application state to {@link AppState#LOGIN}
     * and launching the login page.
     *
     * @param stage the current application stage
     */
    private void startLogin(Stage stage) {
        state.set(LOGIN);
        appPages.launchLoginPage(stage);
    }

    /**
     * Initiates the data source selection process by setting the application state
     * to {@link AppState#SELECT_DATA_SOURCE}, adding a state change listener, and launching
     * the data source selection page.
     *
     * @param stage the current application stage
     */
    private void startSelectDataSource(Stage stage) {
        state.set(SELECT_DATA_SOURCE);
        state.addListener(this::appStateChangeListener);
        // --kb opens a knowledge base with no picker; if it cannot, the picker opens (ike-issues#1139).
        if (!appPages.openLaunchKnowledgeBase(stage)) {
            appPages.launchSelectDataSourcePage(stage);
        }
    }

    @Override
    public void stop() {
        LOG.info("Stopping application\n\n###############\n\n");

        // Set shutdown flag to prevent further state transitions
        shutdownInProgress = true;

        appGithub.disconnectFromGithub();

        if (IS_DESKTOP) {
            // close all journal windows
            // Immutable copy, since we are getting: ConcurrentModificationException
            Lists.immutable.ofAll(journalControllersList).forEach(JournalController::close);
        }
    }

    private StackPane createRootPane(Node... children) {
        return new StackPane(children) {

            @Override
            protected void layoutChildren() {
                if (IS_BROWSER) {
                    Scene scene = primaryStage.getScene();
                    if (scene != null) {
                        webAPI.layoutRoot(scene);
                    }
                }
                super.layoutChildren();
            }
        };
    }



    private void addEventFilters(Stage stage) {
        stage.addEventFilter(MouseEvent.MOUSE_PRESSED, event -> {
            ScreenInfo.mouseIsPressed(true);
            ScreenInfo.mouseWasDragged(false);
        });
        stage.addEventFilter(MouseEvent.MOUSE_RELEASED, event -> {
            ScreenInfo.mouseIsPressed(false);
            ScreenInfo.mouseIsDragging(false);
        });
        stage.addEventFilter(MouseEvent.DRAG_DETECTED, event -> {
            ScreenInfo.mouseIsDragging(true);
            ScreenInfo.mouseWasDragged(true);
        });
    }


    /**
     * Saves the current state of the journals and its windows to the application's preferences system.
     * <p>     * This method persists all journal-related data, including:
     * <ul>
     *   <li>All open window states (via {@link JournalController#saveWindows(KometPreferences)})</li>
     *   <li>Journal metadata (topic UUID, title, directory name)</li>
     *   <li>Window geometry (width, height, x/y position)</li>
     *   <li>Author information</li>
     *   <li>Last edit timestamp</li>
     * </ul>
     * <p>     * The preferences are stored in a hierarchical structure:
     * <pre>
     * Root Configuration Preferences
     *   └── journals
     *       └── [journal_shortened-UUID]
     *           ├── Journal metadata (UUID, title, dimensions, position, etc.)
     *           └── Window states
     * </pre>
     */
    public void saveJournalWindowsToPreferences() {
        final KometPreferences appPreferences = KometPreferencesImpl.getConfigurationRootPreferences();
        final KometPreferences journalsPreferences = appPreferences.node(JOURNALS);

        // Non launched journal windows should be preserved.
        List<String> journalSubWindowFoldersFromPref = journalsPreferences.getList(JOURNAL_IDS);

        // launched (journal Controllers List) will overwrite existing window preferences.
        List<String> journalSubWindowFolders = new ArrayList<>(journalControllersList.size());
        for (JournalController controller : journalControllersList) {
            String journalSubWindowPrefFolder = controller.getJournalDirName();
            journalSubWindowFolders.add(journalSubWindowPrefFolder);

            final KometPreferences journalSubWindowPreferences = appPreferences.node(JOURNALS +
                    File.separator + journalSubWindowPrefFolder);
            controller.saveWindows(journalSubWindowPreferences);
        }

        // Make sure windows that are not summoned will not be deleted (not added to JOURNAL_NAMES)
        for (String x : journalSubWindowFolders) {
            if (!journalSubWindowFoldersFromPref.contains(x)) {
                journalSubWindowFoldersFromPref.add(x);
            }
        }
        journalsPreferences.putList(JOURNAL_IDS, journalSubWindowFoldersFromPref);

        try {
            journalsPreferences.flush();
            appPreferences.flush();
            appPreferences.sync();
        } catch (BackingStoreException e) {
            LOG.error("error writing journal window flag to preferences", e);
        }
    }

    private void appStateChangeListener(ObservableValue<? extends AppState> observable, AppState oldValue, AppState newValue) {
        LOG.info("App state transition: {} → {}", oldValue, newValue);

        // Prevent state transitions if shutdown is already in progress
        if (shutdownInProgress && newValue != SHUTDOWN) {
            LOG.warn("Ignoring state transition to {} because shutdown is in progress", newValue);
            return;
        }

        try {
            switch (newValue) {
                case SELECTED_DATA_SOURCE -> {
                    LOG.info("Transitioning to LOADING_DATA_SOURCE");
                    Platform.runLater(() -> state.set(LOADING_DATA_SOURCE));
                    TinkExecutor.threadPool().submit(new LoadDataSourceTask(state));
                }
                case SELECT_USER -> {
                    LOG.info("Launching login author screen");
                    appPages.launchLoginAuthor(primaryStage);
                    LOG.info("Login author screen launched successfully");
                }
                case RUNNING -> {
                    LOG.info("App entering RUNNING state");
                    if (userProperty.get() == null) {
                        //If user property is not set then use the KernelConcept.USER concept.
                        LOG.info("No user set, using KernelConcept.USER");
                        userProperty.set(KernelConcept.USER);
                    }
                    LOG.info("Launching landing page for user: {}", userProperty.get());
                    appPages.launchLandingPage(primaryStage, (ConceptFacade) userProperty.get());
                    LOG.info("Landing page launched successfully");
                    reopenWindowsOnce();
                }
                case SHUTDOWN -> {
                    LOG.info("App shutting down");
                    quit();
                }
            }
        } catch (Throwable e) {
            LOG.error("Error during state change from {} to {}", oldValue, newValue, e);
            // Perform critical data cleanup before exit (skip UI cleanup which may be unsafe)
            try {
                stopDataServices();
            } catch (Exception cleanupException) {
                LOG.error("Error during emergency data cleanup", cleanupException);
            }

            // Give background threads time to complete
            try {
                LOG.info("Waiting for background threads to settle");
                Thread.sleep(500);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            }

            // Don't call Platform.exit() - it can cause native crashes during error handling
            // Instead, call System.exit() to terminate cleanly without JavaFX shutdown
            LOG.info("Calling System.exit(1) - data already saved, skipping JavaFX shutdown");
            System.exit(1);
        }
    }

    /**
     * Stops data services (PrimitiveData and Preferences).
     * Safe to call multiple times.
     */
    private void stopDataServices() {
        // Use a local flag to determine if we should actually stop
        boolean shouldStop = false;

        // Synchronize ONLY for the flag check - don't hold lock during stop()
        synchronized (SHUTDOWN_LOCK) {
            if (!primitiveDataStopped) {
                primitiveDataStopped = true; // Set BEFORE calling stop()
                shouldStop = true;
            }
        }

        // Perform the actual stop OUTSIDE the synchronized block
        if (shouldStop) {
            LOG.info(">>> Stopping PrimitiveData");
            try {
                PrimitiveData.stop();
                LOG.info(">>> PrimitiveData stopped");
            } catch (Throwable t) {
                LOG.error(">>> Error stopping PrimitiveData", t);
            }
        } else {
            LOG.info(">>> PrimitiveData already stopped - skipping");
        }

        LOG.info(">>> Stopping Preferences");
        try {
            Preferences.stop();
            LOG.info(">>> Preferences stopped");
        } catch (Throwable t) {
            LOG.error(">>> Error stopping Preferences", t);
        }
    }

    public void quit() {
    LOG.info(">>> quit() called - thread: {}", Thread.currentThread().getName());

    // Prevent re-entrant calls using synchronized block
    synchronized (SHUTDOWN_LOCK) {
        if (shutdownInProgress) {
            LOG.warn(">>> quit() already in progress, ignoring duplicate call");
            return;
        }
        shutdownInProgress = true;
    }

    // UI-state persistence must run on the FX thread; the data-service shutdown must
    // not (ike-issues#1064) — a stalled provider close froze the app for 71 s on
    // 2026-08-21, and even a healthy close beachballs the UI for seconds.
    if (Platform.isFxApplicationThread()) {
        recordOpenWindows();
        saveJournalWindowsToPreferences();
        LOG.info(">>> Saved journal windows to preferences");
        showShutdownProgressWindow();
        Thread.ofPlatform().name("komet-shutdown").start(this::stopServicesThenExit);
    } else {
        CountDownLatch uiSaved = new CountDownLatch(1);
        Platform.runLater(() -> {
            recordOpenWindows();
            saveJournalWindowsToPreferences();
            LOG.info(">>> Saved journal windows to preferences");
            showShutdownProgressWindow();
            uiSaved.countDown();
        });
        try {
            if (!uiSaved.await(30, TimeUnit.SECONDS)) {
                LOG.warn(">>> FX thread did not persist journal windows within 30 s; continuing shutdown");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        stopServicesThenExit();
    }
}

    /**
     * Records the windows open at quit and the landing page's place, so the next launch on this
     * knowledge base reopens them where they were (ike-issues#1151). Before the landing page
     * there is nothing to record, and the previous record is kept.
     */
    private void recordOpenWindows() {
        if (IS_BROWSER || landingPageController == null) {
            return;
        }
        openWindowTracker.record();
        OpenWindowTracker.recordLandingPage(primaryStage);
    }

    /**
     * Reopens, back to front, the journals and KL editor windows that were open when Komet last
     * quit on this knowledge base (ike-issues#1151), unless the Startup setting is off or this
     * launch passed {@code --no-restore}. Each window reopens through the path a user's own open
     * takes; one that fails is logged and skipped, and the rest still reopen.
     */
    private void reopenWindowsOnce() {
        if (windowsReopened || IS_BROWSER) {
            return;
        }
        windowsReopened = true;
        if (LaunchOptions.current().noRestore()) {
            LOG.info("Not reopening the windows open at the last quit: {}", LaunchOptions.NO_RESTORE_ARGUMENT);
            return;
        }
        if (!KometSettings.get().isReopenWindowsAtLaunch()) {
            LOG.info("Not reopening the windows open at the last quit: the Startup setting is off");
            return;
        }
        List<OpenWindows.Entry> windows = OpenWindowTracker.recordedWindows();
        if (windows.isEmpty()) {
            return;
        }
        LOG.info("Reopening {} window(s) open at the last quit", windows.size());
        // After the landing page is showing, so the reopened windows open in front of it.
        Platform.runLater(() -> {
            for (OpenWindows.Entry window : windows) {
                try {
                    switch (window.kind()) {
                        case JOURNAL -> {
                            if (!landingPageController.openJournal(UUID.fromString(window.key()))) {
                                LOG.warn("Not reopening journal {}: it no longer exists", window.key());
                            }
                        }
                        case KL_EDITOR -> appPages.launchKLEditorViewPage(PrefX.create(), userProperty.get(),
                                window.key(), window.standard(), window.bounds());
                    }
                } catch (RuntimeException ex) {
                    LOG.error("Could not reopen {} {}", window.kind(), window.key(), ex);
                }
            }
        });
    }

    /**
     * Stops the data services off the FX thread, then exits the JavaFX platform and
     * stops the JPro server. A daemon watchdog forces process exit when the shutdown
     * exceeds {@link #DATA_SHUTDOWN_DEADLINE}, so a wedged provider close can never
     * leave a lingering, half-closed application.
     */
    private void stopServicesThenExit() {
        Thread watchdog = Thread.ofPlatform().name("komet-shutdown-watchdog").daemon().start(() -> {
            try {
                Thread.sleep(DATA_SHUTDOWN_DEADLINE.toMillis());
            } catch (InterruptedException e) {
                return; // shutdown completed within the deadline
            }
            LOG.error(">>> Data-service shutdown exceeded {} - forcing exit", DATA_SHUTDOWN_DEADLINE);
            System.exit(1);
        });

        stopDataServices();
        watchdog.interrupt();

        // Note: Removed explicit macOS MenuToolkit cleanup as it conflicts with
        // Platform.exit()'s own native shutdown, causing SIGSEGV in objc_msgSend.
        // Platform.exit() will handle all JavaFX/native cleanup automatically.

        LOG.info(">>> Scheduling Platform.exit() on FX thread");
        CountDownLatch exitLatch = new CountDownLatch(1);
        Platform.runLater(() -> {
            closeShutdownProgressWindow();
            LOG.info(">>> Platform.exit() executing on FX thread");
            Platform.exit();
            exitLatch.countDown();
        });

        // Wait for Platform.exit() to complete
        try {
            if (exitLatch.await(30, TimeUnit.SECONDS)) {
                LOG.info(">>> Platform.exit() completed");
            } else {
                LOG.warn(">>> Platform.exit() did not run within 30 s; continuing shutdown");
            }
            Thread.sleep(200); // Give it time to clean up
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        LOG.info(">>> Calling stopServer()");
        stopServer();
        LOG.info(">>> quit() method complete");
    }

    /**
     * Shows a small always-on-top, application-modal window while the data services
     * shut down in the background: the user sees that work is being saved, and modality
     * blocks further edits against the closing data store. Desktop only; must be called
     * on the FX thread.
     */
    private void showShutdownProgressWindow() {
        if (!IS_DESKTOP) {
            return;
        }
        ProgressIndicator indicator = new ProgressIndicator(ProgressIndicator.INDETERMINATE_PROGRESS);
        indicator.setPrefSize(28, 28);
        Label label = new Label("Saving your work…");
        HBox content = new HBox(12, indicator, label);
        content.setAlignment(Pos.CENTER);
        content.setPadding(new Insets(20, 28, 20, 28));
        shutdownProgressStage = new Stage(StageStyle.UNDECORATED);
        shutdownProgressStage.initModality(Modality.APPLICATION_MODAL);
        shutdownProgressStage.setAlwaysOnTop(true);
        shutdownProgressStage.setScene(new Scene(content));
        shutdownProgressStage.show();
        shutdownProgressStage.centerOnScreen();
    }

    /**
     * Closes the shutdown progress window if one is showing. Must be called on the
     * FX thread.
     */
    private void closeShutdownProgressWindow() {
        if (shutdownProgressStage != null) {
            shutdownProgressStage.close();
            shutdownProgressStage = null;
        }
    }

    /**
     * Stops the JPro server by running the stop script.
     */
    public void stopServer() {
        if (IS_BROWSER) {
            LOG.info("Stopping JPro server...");
            final String jproMode = WebAPI.getServerInfo().getJProMode();
            final String[] stopScriptArgs;
            final CommandRunner stopCommandRunner;
            final File workingDir;
            if ("dev".equalsIgnoreCase(jproMode)) {
                workingDir = new File(System.getProperty("user.dir")).getParentFile();
                stopScriptArgs = PlatformUtils.isWindows() ?
                        new String[]{"cmd", "/c", "mvnw.bat", "-f", "application", "-Pjpro", "jpro:stop"} :
                        new String[]{"bash", "./mvnw", "-f", "application", "-Pjpro", "jpro:stop"};
                stopCommandRunner = new CommandRunner(stopScriptArgs);
            } else {
                workingDir = new File("bin");
                final String scriptExtension = PlatformUtils.isWindows() ? ".bat" : ".sh";
                final String stopScriptName = "stop" + scriptExtension;
                stopScriptArgs = PlatformUtils.isWindows() ?
                        new String[]{"cmd", "/c", stopScriptName} : new String[]{"bash", stopScriptName};
                stopCommandRunner = new CommandRunner(stopScriptArgs);
            }
            try {
                stopCommandRunner.setPrintToConsole(true);
                final int exitCode = stopCommandRunner.run("jpro-stop", workingDir);
                if (exitCode == 0) {
                    LOG.info("JPro server stopped successfully.");
                } else {
                    LOG.error("Failed to stop JPro server. Exit code: {}", exitCode);
                }
            } catch (IOException | InterruptedException ex) {
                LOG.error("Error stopping the server", ex);
            }
        }
    }

    public enum AppKeys {
        APP_INITIALIZED
    }
}
