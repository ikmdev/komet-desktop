package dev.ikm.komet.desktop;

import com.sun.glass.ui.Application;
import com.sun.glass.ui.Menu;
import com.sun.glass.ui.MenuItem;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Method;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The application menu on macOS, the one beside the Apple menu that is named after the app: About Komet
 * and Settings… go there, and its Quit is Komet's Quit, as on every Mac app. JavaFX makes that menu itself,
 * with Hide, Hide Others, Show All and a Quit that asks each window to close in turn, and has no public API
 * for it. So this reaches it through JavaFX's internal glass classes, which every Komet launcher makes
 * reachable:
 * <pre>
 * --add-exports javafx.graphics/com.sun.glass.ui=dev.ikm.komet.desktop
 * --add-opens javafx.graphics/com.sun.glass.ui.mac=dev.ikm.komet.desktop
 * </pre>
 * The second is for the app menu itself, which only the package-private {@code MacApplication} hands out.
 * JavaFX names its Hide and Quit after the app bundle, so in a run without one (a dev run) they said
 * "Hide java" and "Quit java"; they say Komet now. Each command of the menu has a glyph beside it, as the
 * commands of Komet's own menus have ({@link MenuGlyph}).
 *
 * <p>JavaFX makes the app menu with the first window it shows, and keeps it when the window in front
 * changes: it rebuilds only the menus after it. So the items go in once, after the first window is shown,
 * and stay. Until then, and on every other platform, About stays in Help and Settings and Quit in File.
 * They stay there too when the app menu cannot be reached, because a launcher lacks the flags or a JavaFX
 * release has changed what this relies on; that is logged as a warning on macOS.
 */
final class MacAppMenu {

    private static final Logger LOG = LoggerFactory.getLogger(MacAppMenu.class);

    /** The glass package of {@code Application}, {@code Menu} and {@code MenuItem}. */
    private static final String GLASS = "com.sun.glass.ui";

    /** The glass package of {@code MacApplication}, whose {@code getAppleMenu()} gives the app menu. */
    private static final String GLASS_MAC = "com.sun.glass.ui.mac";

    /** Glass's ⌘ modifier, {@code com.sun.glass.events.KeyEvent.MODIFIER_COMMAND}. */
    private static final int COMMAND = 16;

    /** Where the app menu is: not reached yet, holding Komet's commands, or out of reach. */
    private enum State { PENDING, INSTALLED, UNAVAILABLE }

    private static State state;

    /** What the menu bars built before the app menu got Komet's commands do once it has them. */
    private static final List<Runnable> whenInstalled = new ArrayList<>();

    private MacAppMenu() {
    }

    /**
     * Runs {@code action} once the app menu holds About, Settings and Quit: now if it does, later if it may,
     * never if it cannot. A menu bar gives it the removal of its own About, Settings and Quit.
     *
     * @param action what to do, on the JavaFX application thread
     */
    static void whenInstalled(Runnable action) {
        switch (state()) {
            case INSTALLED -> action.run();
            case PENDING -> whenInstalled.add(action);
            case UNAVAILABLE -> {
            }
        }
    }

    /**
     * Puts About, Settings and Quit in the app menu once {@code stage} is showing, if they are not there
     * yet and can be.
     *
     * @param stage    a window that is or will be shown
     * @param about    what About Komet does
     * @param settings what Settings… does
     * @param quit     what Quit Komet does
     */
    static void installWhenShown(Stage stage, Runnable about, Runnable settings, Runnable quit) {
        if (stage == null || state() != State.PENDING) {
            return;
        }
        if (stage.isShowing()) {
            Platform.runLater(() -> install(about, settings, quit));
            return;
        }
        stage.showingProperty().addListener(new ChangeListener<>() {
            @Override
            public void changed(ObservableValue<? extends Boolean> showing, Boolean was, Boolean now) {
                if (now) {
                    showing.removeListener(this);
                    Platform.runLater(() -> install(about, settings, quit));
                }
            }
        });
    }

    /**
     * Whether the app menu may be reached: on macOS, with JavaFX's glass packages made reachable to Komet.
     * Without them Komet runs as before, its About in Help and its Settings and Quit in File.
     *
     * @return whether the app menu may take About, Settings and Quit
     */
    static boolean reachable() {
        Module graphics = Window.class.getModule();
        Module komet = MacAppMenu.class.getModule();
        return macGlass() && graphics.isExported(GLASS, komet) && graphics.isOpen(GLASS_MAC, komet);
    }

    /**
     * Whether JavaFX draws with its macOS glass, which makes the app menu. The headless toolkit the tests
     * run on, Monocle, is chosen by {@code glass.platform} and has no app menu, on a Mac or not.
     */
    private static boolean macGlass() {
        return App.IS_MAC && !"Monocle".equalsIgnoreCase(System.getProperty("glass.platform"));
    }

    private static State state() {
        if (state == null) {
            state = reachable() ? State.PENDING : State.UNAVAILABLE;
            if (state == State.UNAVAILABLE && macGlass()) {
                LOG.warn("The macOS app menu cannot be reached: Komet was started without --add-exports "
                        + "javafx.graphics/{}=dev.ikm.komet.desktop and --add-opens javafx.graphics/{}="
                        + "dev.ikm.komet.desktop, so About stays in Help and Settings and Quit in File", GLASS, GLASS_MAC);
            }
        }
        return state;
    }

    private static void install(Runnable about, Runnable settings, Runnable quit) {
        if (state() != State.PENDING) {
            return;
        }
        try {
            if (!Glass.install(about, settings, quit)) {
                // JavaFX had not made the app menu yet; the next window shown tries again.
                return;
            }
            state = State.INSTALLED;
            whenInstalled.forEach(Runnable::run);
        } catch (ReflectiveOperationException | RuntimeException failure) {
            state = State.UNAVAILABLE;
            LOG.warn("The macOS app menu could not take About, Settings and Quit; they stay in Help and File", failure);
        } finally {
            if (state != State.PENDING) {
                whenInstalled.clear();
            }
        }
    }

    /** The calls into glass, in a class of their own so that nothing loads them where they cannot run. */
    private static final class Glass {

        /**
         * Puts About Komet and Settings… at the top of the app menu and makes its Quit Komet's.
         *
         * @return whether it did; {@code false} when JavaFX has not made the app menu yet
         * @throws ReflectiveOperationException when this JavaFX hands out the app menu differently
         */
        static boolean install(Runnable about, Runnable settings, Runnable quit) throws ReflectiveOperationException {
            Application application = Application.GetApplication();
            Method appleMenu = application.getClass().getMethod("getAppleMenu");
            appleMenu.setAccessible(true);
            if (!(appleMenu.invoke(application) instanceof Menu menu)) {
                return false;
            }
            MenuItem javaFxQuit = commandItem(menu, 'q');
            MenuItem javaFxHide = commandItem(menu, 'h');
            javaFxQuit.setCallback(new Action(quit));
            // JavaFX names them after the bundle, which is "java" when Komet runs without one (a dev run).
            javaFxQuit.setTitle("Quit Komet");
            javaFxHide.setTitle("Hide Komet");
            MenuItem komets = application.createMenuItem("About Komet", new Action(about));
            MenuItem kometsSettings = application.createMenuItem("Settings…", new Action(settings), ',', COMMAND);
            menu.insert(komets, 0);
            menu.insert(MenuItem.Separator, 1);
            menu.insert(kometsSettings, 2);
            menu.insert(MenuItem.Separator, 3);
            LOG.info("The macOS app menu holds {}", titles(menu));

            Map<MenuItem, MenuGlyph> glyphs = new LinkedHashMap<>();
            glyphs.put(komets, MenuGlyph.ABOUT);
            glyphs.put(kometsSettings, MenuGlyph.SETTINGS);
            glyphs.put(javaFxHide, MenuGlyph.HIDE);
            titled(menu, "Hide Others").ifPresent(item -> glyphs.put(item, MenuGlyph.HIDE_OTHERS));
            titled(menu, "Show All").ifPresent(item -> glyphs.put(item, MenuGlyph.SHOW_ALL));
            glyphs.put(javaFxQuit, MenuGlyph.QUIT);
            showGlyphs(glyphs);
            MenuIcons.whenAppearanceChanges(() -> showGlyphs(glyphs));
            return true;
        }

        /**
         * Shows each item's glyph beside it, as Komet's own menus show theirs ({@link MenuIcons}), drawn for
         * the system's appearance as it is now. The app menu works without them: a failure is logged and
         * the items stay as they are.
         */
        private static void showGlyphs(Map<MenuItem, MenuGlyph> glyphs) {
            if (!MenuIcons.inMenus()) {
                return;
            }
            try {
                int scale = MenuIcons.scale();
                int side = MenuIcons.SIZE * scale;
                boolean dark = MenuIcons.dark();
                glyphs.forEach((item, glyph) -> item.setPixels(Application.GetApplication().createPixels(side, side,
                        IntBuffer.wrap(MenuIcons.pixels(glyph, dark, scale)), scale, scale)));
            } catch (RuntimeException | LinkageError failure) {
                LOG.warn("The macOS app menu is shown without pictures", failure);
            }
        }

        /** The app menu's item with a title: JavaFX's Hide Others or Show All. */
        private static Optional<MenuItem> titled(Menu menu, String title) {
            return menu.getItems().stream()
                    .filter(item -> item instanceof MenuItem candidate && title.equals(candidate.getTitle()))
                    .map(MenuItem.class::cast)
                    .findFirst();
        }

        /** The app menu's item with the shortcut ⌘ and {@code key}: JavaFX's Quit (⌘Q) or Hide (⌘H). */
        private static MenuItem commandItem(Menu menu, char key) {
            return menu.getItems().stream()
                    .filter(item -> item instanceof MenuItem candidate
                            && candidate.getShortcutKey() == key && candidate.getShortcutModifiers() == COMMAND)
                    .map(MenuItem.class::cast)
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException(
                            "The app menu has no ⌘" + Character.toUpperCase(key) + " item: " + titles(menu)));
        }

        private static List<String> titles(Menu menu) {
            return menu.getItems().stream()
                    .map(item -> item instanceof MenuItem menuItem ? menuItem.getTitle() : "—")
                    .toList();
        }

        /** A glass menu item's action: glass asks it to validate before the menu opens, and these need not. */
        private record Action(Runnable run) implements MenuItem.Callback {
            @Override
            public void action() {
                run.run();
            }

            @Override
            public void validate() {
            }
        }
    }
}
