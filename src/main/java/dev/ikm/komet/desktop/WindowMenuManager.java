package dev.ikm.komet.desktop;

import javafx.application.Platform;
import javafx.collections.ListChangeListener;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.stage.WindowEvent;
import javafx.util.Subscription;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Tracks application windows and keeps each window's "Window" menu synchronized with
 * the list of open stages. Automatically removes stages when their windows close.
 * <p>Usage: call {@link #addStage(Stage, MenuBar)} after creating each tracked window's menu bar.
 * The Window menu is inserted before "Help" (or appended if no Help menu exists).
 *
 * <p>The menu follows the Window menu of macOS: Close, Minimize, Zoom, Fill and Center, then Move &amp;
 * Resize with the halves and quarters of the screen, the arrangements of several windows and Return to
 * Previous Size, then Bring All to Front, and last the open windows. macOS gives an app these commands when
 * the app's Window menu is the system's own; JavaFX's menus are not, so Komet's Window menu has them as
 * commands of its own ({@link WindowPlacer}), and has them on Windows and Linux as well. Two of the system's
 * are left out, Full Screen Tile and Remove Window from Set, which act on Spaces and Stage Manager and so
 * are the system's alone.
 */
public class WindowMenuManager implements ListChangeListener<Window> {

    private static final Logger LOG = LoggerFactory.getLogger(WindowMenuManager.class);
    /** Key under which each window CheckMenuItem stores its focus Subscription for later release. */
    private static final String FOCUS_SUBSCRIPTION = "windowMenu.focusSubscription";
    /** The key a heading in Move &amp; Resize is marked with: a line that names a group and is no command. */
    static final String HEADING = "windowMenu.heading";
    private static final WindowMenuManager INSTANCE = new WindowMenuManager();

    private final ConcurrentHashMap<Stage, MenuBar> managedMenus = new ConcurrentHashMap<>();

    /** The listed windows, the one used last first: the order an arrangement gives them their places in. */
    private final List<Stage> lastUsedFirst = new ArrayList<>();

    /** What keeps {@link #lastUsedFirst} in order, by window, released when the window closes. */
    private final Map<Stage, Subscription> focusOrder = new HashMap<>();

    private WindowMenuManager() {
        Window.getWindows().addListener(this);
    }

    public static WindowMenuManager getInstance() {
        return INSTANCE;
    }

    /**
     * Registers a stage and its menu bar. Triggers a rebuild of Window menus across all
     * registered stages to include the newly added stage.
     */
    public static void addStage(Stage stage, MenuBar menuBar) {
        INSTANCE.managedMenus.put(stage, menuBar);
        INSTANCE.followFocus(stage);
        updateMenus();
    }

    /** Keeps the window's place in {@link #lastUsedFirst}: first each time it takes the focus. */
    private void followFocus(Stage stage) {
        if (focusOrder.containsKey(stage)) {
            return;
        }
        lastUsedFirst.add(stage);
        focusOrder.put(stage, stage.focusedProperty().subscribe(focused -> {
            if (focused) {
                lastUsedFirst.remove(stage);
                lastUsedFirst.addFirst(stage);
            }
        }));
    }

    /**
     * Removes closed stages from the registry and rebuilds Window menus.
     */
    @Override
    public void onChanged(Change<? extends Window> c) {
        boolean changed = false;
        while (c.next()) {
            for (Window removed : c.getRemoved()) {
                if (removed instanceof Stage stage && INSTANCE.managedMenus.containsKey(stage)) {
                    LOG.info("Stage removed: {}", stage.getTitle());
                    // The closed stage's own Window menu follows every other stage's focus; released, the
                    // stages that stay open no longer hold the closed one (a closed journal, and all on it).
                    INSTANCE.managedMenus.remove(stage).getMenus().stream()
                            .filter(m -> "Window".equals(m.getText()))
                            .forEach(WindowMenuManager::releaseWindowMenuItems);
                    Subscription order = INSTANCE.focusOrder.remove(stage);
                    if (order != null) {
                        order.unsubscribe();
                    }
                    INSTANCE.lastUsedFirst.remove(stage);
                    changed = true;
                }
            }
        }
        if (changed) {
            updateMenus();
        }
    }

    /**
     * Rebuilds the "Window" menu in every registered menu bar. If a menu bar has no
     * "Window" menu, one is inserted before "Help" (or appended if no Help menu exists).
     */
    static void updateMenus() {
        INSTANCE.managedMenus.forEach((stage, menuBar) ->
                menuBar.getMenus().stream()
                        .filter(m -> "Window".equals(m.getText()))
                        .findFirst()
                        .ifPresentOrElse(
                                windowMenu -> addWindowMenuItems(stage, windowMenu),
                                () -> Platform.runLater(() -> {
                                    // Windows registered together each ask for the menu before the first
                                    // request has run; the later requests find it and fill it again.
                                    Optional<Menu> added = menuBar.getMenus().stream()
                                            .filter(m -> "Window".equals(m.getText()))
                                            .findFirst();
                                    if (added.isPresent()) {
                                        addWindowMenuItems(stage, added.get());
                                        return;
                                    }
                                    Menu windowMenu = new Menu("Window");
                                    int insertAt = menuBar.getMenus().size();
                                    for (int i = 0; i < menuBar.getMenus().size(); i++) {
                                        if ("Help".equals(menuBar.getMenus().get(i).getText())) {
                                            insertAt = i;
                                            break;
                                        }
                                    }
                                    menuBar.getMenus().add(insertAt, windowMenu);
                                    addWindowMenuItems(stage, windowMenu);
                                })
                        )
        );
    }

    /** Releases the items' title bindings and focus subscriptions on other stages, then removes the items. */
    private static void releaseWindowMenuItems(Menu windowMenu) {
        windowMenu.getItems().forEach(item -> {
            if (item instanceof CheckMenuItem checkItem) {
                checkItem.textProperty().unbind();
            }
            if (item.getProperties().get(FOCUS_SUBSCRIPTION) instanceof Subscription subscription) {
                subscription.unsubscribe();
            }
        });
        windowMenu.setOnShowing(null);
        windowMenu.getItems().clear();
    }

    private static void addWindowMenuItems(Stage windowStage, Menu windowMenu) {
        // Release the previous build's title bindings and focus subscriptions before discarding
        // the old items, so listeners do not accumulate on each stage's properties across rebuilds.
        releaseWindowMenuItems(windowMenu);

        // Close has no shortcut here: File's Close Window has Command-W, and one shortcut names one command.
        MenuItem close = MenuGlyph.CLOSE.on(new MenuItem("Close"));
        close.setOnAction(_ -> windowStage.fireEvent(new WindowEvent(windowStage, WindowEvent.WINDOW_CLOSE_REQUEST)));
        close.setDisable(App.IS_BROWSER);

        MenuItem minimize = MenuGlyph.MINIMIZE.on(new MenuItem("Minimize"));
        minimize.setAccelerator(new KeyCodeCombination(KeyCode.M, KeyCombination.SHORTCUT_DOWN));
        minimize.setOnAction(e -> windowStage.setIconified(true));
        minimize.setDisable(App.IS_BROWSER);

        MenuItem zoom = MenuGlyph.ZOOM.on(new MenuItem("Zoom"));
        zoom.setOnAction(_ -> windowStage.setMaximized(!windowStage.isMaximized()));

        // The commands that give the window a place, which a full-screen window cannot take.
        List<MenuItem> placements = new ArrayList<>();
        MenuItem fill = placement(windowStage, WindowPlace.FILL, placements);
        MenuItem center = placement(windowStage, WindowPlace.CENTER, placements);

        Menu moveAndResize = MenuGlyph.MOVE_AND_RESIZE.on(new Menu("Move & Resize"));
        moveAndResize.getItems().add(heading("Halves"));
        WindowPlace.HALVES.forEach(place -> moveAndResize.getItems().add(placement(windowStage, place, placements)));
        moveAndResize.getItems().addAll(new SeparatorMenuItem(), heading("Quarters"));
        WindowPlace.QUARTERS.forEach(place -> moveAndResize.getItems().add(placement(windowStage, place, placements)));
        moveAndResize.getItems().addAll(new SeparatorMenuItem(), heading("Arrange"));
        List<MenuItem> arrangements = new ArrayList<>();
        for (WindowPlace.Arrangement arrangement : WindowPlace.Arrangement.values()) {
            MenuItem item = MenuGlyph.of(arrangement).on(new MenuItem(arrangement.title()));
            item.setOnAction(_ -> WindowPlacer.arrange(frontFirst(windowStage), arrangement));
            arrangements.add(item);
        }
        moveAndResize.getItems().addAll(arrangements);
        MenuItem returnToPreviousSize = MenuGlyph.RETURN_TO_PREVIOUS_SIZE.on(new MenuItem("Return to Previous Size"));
        returnToPreviousSize.setOnAction(_ -> WindowPlacer.returnToPreviousSize(windowStage));
        moveAndResize.getItems().addAll(new SeparatorMenuItem(), returnToPreviousSize);

        MenuItem bringAll = MenuGlyph.BRING_ALL_TO_FRONT.on(new MenuItem("Bring All to Front"));
        bringAll.setOnAction(e -> {
            // The window used longest ago first, so the windows keep their order and this one stays in front.
            INSTANCE.lastUsedFirst.reversed().stream().filter(stage -> stage != windowStage).forEach(Stage::toFront);
            windowStage.toFront();
        });
        bringAll.setDisable(App.IS_BROWSER);

        MenuItem cycle = MenuGlyph.CYCLE.on(new MenuItem("Cycle Through Windows"));
        cycle.setAccelerator(new KeyCodeCombination(KeyCode.BACK_QUOTE, KeyCombination.SHORTCUT_DOWN));
        cycle.setOnAction(e -> {
            List<Stage> sorted = INSTANCE.managedMenus.keySet().stream()
                    .sorted(Comparator.comparing(Stage::getTitle,
                            Comparator.nullsFirst(Comparator.naturalOrder())))
                    .collect(Collectors.toList());
            int idx = sorted.indexOf(windowStage);
            sorted.get((idx + 1) % sorted.size()).toFront();
        });
        cycle.setDisable(App.IS_BROWSER);

        windowMenu.getItems().addAll(close, minimize, zoom, fill, center, new SeparatorMenuItem(),
                moveAndResize, new SeparatorMenuItem(), bringAll, cycle, new SeparatorMenuItem());

        // What applies depends on the window as it is when the menu opens: a full-screen window has no place
        // to take, there is a size to go back to only after a place was chosen, and an arrangement needs a
        // second window.
        Runnable whatApplies = () -> {
            boolean fixed = App.IS_BROWSER || windowStage.isFullScreen();
            zoom.setDisable(fixed || !windowStage.isResizable());
            placements.forEach(item -> item.setDisable(fixed));
            boolean alone = frontFirst(windowStage).size() < 2;
            arrangements.forEach(item -> item.setDisable(fixed || alone));
            returnToPreviousSize.setDisable(fixed || !WindowPlacer.canReturn(windowStage));
        };
        whatApplies.run();
        windowMenu.setOnShowing(_ -> whatApplies.run());

        // One CheckMenuItem per open stage, checked when that stage is focused
        INSTANCE.managedMenus.entrySet().stream()
                .sorted(Comparator.comparing(e -> e.getKey().getTitle(),
                        Comparator.nullsFirst(Comparator.naturalOrder())))
                .forEach(entry -> {
                    Stage s = entry.getKey();
                    CheckMenuItem item = new CheckMenuItem();
                    // Bind the label to the live stage title so the entry is correct even if the
                    // title is set after the stage is registered, and tracks later title changes.
                    item.textProperty().bind(s.titleProperty());
                    // subscribe(...) sets the initial checked state and tracks focus; the returned
                    // Subscription is released on the next rebuild (see the top of this method).
                    item.getProperties().put(FOCUS_SUBSCRIPTION,
                            s.focusedProperty().subscribe(item::setSelected));
                    item.setOnAction(e -> s.toFront());
                    windowMenu.getItems().add(item);
                });
    }

    /** A command that puts the window in a place, with the place's name and glyph. */
    private static MenuItem placement(Stage windowStage, WindowPlace place, List<MenuItem> placements) {
        MenuItem item = MenuGlyph.of(place).on(new MenuItem(place.title()));
        item.setOnAction(_ -> WindowPlacer.place(windowStage, place));
        placements.add(item);
        return item;
    }

    /**
     * A heading in Move &amp; Resize, as the system's menu has them: the name of the group of commands
     * below it. JavaFX has no heading for a menu, so it is a line that is never enabled.
     */
    private static MenuItem heading(String name) {
        MenuItem heading = new MenuItem(name);
        heading.setDisable(true);
        heading.getProperties().put(HEADING, true);
        return heading;
    }

    /**
     * The windows an arrangement places: the window whose menu it is, then the other listed windows that are
     * on the screen, the one used last first. A minimized or full-screen window takes no place.
     */
    private static List<Stage> frontFirst(Stage front) {
        List<Stage> stages = new ArrayList<>();
        stages.add(front);
        for (Stage stage : INSTANCE.lastUsedFirst) {
            if (stage != front && stage.isShowing() && !stage.isIconified() && !stage.isFullScreen()) {
                stages.add(stage);
            }
        }
        return stages;
    }
}
