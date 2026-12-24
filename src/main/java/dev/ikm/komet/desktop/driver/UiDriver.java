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
package dev.ikm.komet.desktop.driver;

import dev.ikm.komet.desktop.App;
import dev.ikm.komet.desktop.AppState;
import dev.ikm.komet.layout_engine.host.KlCardProvider;
import dev.ikm.tinkar.common.service.PluggableService;
import javafx.application.Platform;
import javafx.embed.swing.SwingFXUtils;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Control;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Labeled;
import javafx.scene.control.ListView;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuBar;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.TextInputControl;
import javafx.scene.image.WritableImage;
import javafx.stage.Stage;
import javafx.stage.Window;

import javax.imageio.ImageIO;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.reflect.Method;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Komet's UI driver: a command server on the loopback address, through which a program on the same
 * computer drives the JavaFX scene graph by its own API (no synthesized OS input, no accessibility
 * permission). It is for a developer's trial of a build: a session presses a button in a running
 * Komet and takes a picture of a window.
 *
 * <p>It does nothing unless the launch gives it a port, as the system property
 * {@value #PORT_PROPERTY} (addition 5 of decision 25 of the {@code dev-ike-dashboard} topic;
 * IKE-Network/ike-issues#1430). With
 * no such property no thread is started and no socket is opened. With one, {@link #startIfAsked}
 * binds the port before Komet's window opens, and a port that cannot be had stops the launch: a
 * session that asked for a driver must not be given a Komet it cannot drive.
 *
 * <p>Only the loopback address is bound, so only a program on the same computer reaches it. It asks
 * for no sign-in: a program that runs as this person on this computer can already drive the window.
 * A request from the IKE Dashboard or from a link never comes this way; those use the request inbox.
 *
 * <p>A command is one line, and the reply ends with a line that reads {@code <<END>>}. Mutations
 * are queued on the FX thread and return at once; queries run synchronously.
 */
public final class UiDriver {

    /** The system property that gives the driver its port. Without it there is no driver. */
    public static final String PORT_PROPERTY = "driver.port";

    /** The name of the thread that answers the commands. */
    static final String THREAD_NAME = "ui-driver";

    /** The head of the line that says where the driver listens; the port follows it. */
    public static final String LISTENING = "[driver] listening on 127.0.0.1:";

    private UiDriver() {
    }

    /**
     * Starts the driver when the launch asked for one.
     *
     * @param property reads a system property; {@code System::getProperty} in the application
     * @param report   takes the line that says where the driver listens, {@code [driver] listening on
     *                 127.0.0.1:<port>}: Komet's output in the application, which a session reads, and
     *                 the test itself in a test, where a line on the error output is a warning of the build
     * @return the port the driver listens on, or empty when the launch gave no port
     * @throws IllegalStateException when what was given is not a port, or the port cannot be
     *                               listened on; the message is for the person who started Komet
     */
    public static OptionalInt startIfAsked(Function<String, String> property, Consumer<String> report) {
        String given = property.apply(PORT_PROPERTY);
        if (given == null || given.isBlank()) {
            return OptionalInt.empty();
        }
        ServerSocket server = listen(port(given));
        Thread thread = new Thread(() -> serve(server), THREAD_NAME);
        thread.setDaemon(true);
        thread.start();
        report.accept(LISTENING + server.getLocalPort());
        return OptionalInt.of(server.getLocalPort());
    }

    /**
     * The port a launch gave. Zero is refused: the operating system would choose a port, and
     * whoever started Komet would not know which.
     *
     * @param given the value of {@value #PORT_PROPERTY}
     * @return the port, from 1 to 65535
     * @throws IllegalStateException when it is not such a number
     */
    static int port(String given) {
        try {
            int port = Integer.parseInt(given.strip());
            if (port >= 1 && port <= 65535) {
                return port;
            }
        } catch (NumberFormatException e) {
            // refused below, with the value as it was given
        }
        throw new IllegalStateException("The UI driver's port, -D" + PORT_PROPERTY + "=" + given.strip()
                + ", is not a port from 1 to 65535. Komet was not started.");
    }

    /**
     * Takes a port of this computer's loopback address.
     *
     * @param port the port
     * @return the socket that listens on it; closing it ends the driver
     * @throws IllegalStateException when the port cannot be listened on
     */
    static ServerSocket listen(int port) {
        try {
            return new ServerSocket(port, 5, InetAddress.getLoopbackAddress());
        } catch (IOException e) {
            throw new IllegalStateException("The UI driver cannot listen on port " + port
                    + " of this computer (" + e.getMessage() + "). Komet was not started.", e);
        }
    }

    private static void mins(Node node, int depth, double least, StringBuilder out) {
        if (node instanceof javafx.scene.Parent parent) {
            double min = node.minWidth(-1);
            if (min >= least) {
                out.append("  ".repeat(depth)).append(node.getClass().getSimpleName())
                        .append(node.getId() == null ? "" : " #" + node.getId())
                        .append(' ').append(node.getStyleClass())
                        .append(" min=").append(Math.round(min)).append(" pref=").append(Math.round(node.prefWidth(-1)))
                        .append(node.isVisible() ? "" : " hidden").append(node.isManaged() ? "" : " unmanaged").append('\n');
                for (Node child : parent.getChildrenUnmodifiable()) {
                    mins(child, depth + 1, least, out);
                }
            }
        }
    }

    /**
     * Answers commands until the socket is closed: one command to a connection.
     *
     * @param listening the socket {@link #listen} gave
     */
    static void serve(ServerSocket listening) {
        try (ServerSocket server = listening) {
            while (!server.isClosed()) {
                try (Socket socket = server.accept();
                     BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
                     PrintWriter out = new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8), true)) {
                    String line = in.readLine();
                    String result;
                    if (line != null && line.endsWith(" <<END")) {
                        // a here-document: the command's text continues on the following lines, up to a line
                        // reading END alone, so a message keeps its line breaks (assistant-ask <<END ... END)
                        StringBuilder text = new StringBuilder(line.substring(0, line.length() - " <<END".length()));
                        String next;
                        while ((next = in.readLine()) != null && !next.equals("END")) {
                            text.append('\n').append(next);
                        }
                        line = text.toString();
                    }
                    if (line == null) {
                        result = "ERROR empty";
                    } else {
                        try {
                            result = run(line.trim());
                        } catch (Throwable t) {
                            StringWriter w = new StringWriter();
                            t.printStackTrace(new PrintWriter(w));
                            result = "ERROR " + w;
                        }
                    }
                    out.println(result);
                    out.println("<<END>>");
                } catch (IOException e) {
                    if (!server.isClosed()) {
                        System.err.println("[driver] " + e);
                    }
                }
            }
        } catch (IOException e) {
            System.err.println("[driver] stopped: " + e);
        }
    }

    // ── commands ─────────────────────────────────────────────────────────────

    private static String run(String command) throws Exception {
        String[] p = command.split("\\s+", 2);
        String verb = p[0];
        String rest = p.length > 1 ? p[1] : "";
        return switch (verb) {
            case "ping" -> "pong fx=" + Platform.isFxApplicationThread();
            case "windows" -> fx(UiDriver::windows);
            case "dump" -> {
                String[] a = rest.split("\\s+");
                int w = Integer.parseInt(a[0]);
                int depth = a.length > 1 ? Integer.parseInt(a[1]) : 40;
                yield fx(() -> dump(window(w).getScene().getRoot(), 0, depth, new StringBuilder()).toString());
            }
            case "find" -> {
                String[] a = rest.split("\\s+", 2);
                int w = Integer.parseInt(a[0]);
                yield fx(() -> findText(window(w).getScene().getRoot(), a[1]));
            }
            case "fire" -> {
                String[] a = rest.split("\\s+", 2);
                int w = Integer.parseInt(a[0]);
                Node n = fx(() -> node(window(w).getScene(), a[1]));
                Platform.runLater(() -> {
                    if (n instanceof ButtonBase b) {
                        b.fire();
                    } else {
                        n.fireEvent(new javafx.event.ActionEvent(n, n));
                    }
                });
                yield "fired " + n.getClass().getSimpleName();
            }
            case "menu" -> {
                // menu <w> <selector> <item>, or menu <w> <selector with spaces> :: <item>; the selector names
                // a menu button, a node with a context menu, or a menu bar
                String[] a = rest.contains(" :: ")
                        ? new String[]{rest.split("\\s+", 2)[0], rest.split("\\s+", 2)[1].split(" :: ", 2)[0], rest.split(" :: ", 2)[1]}
                        : rest.split("\\s+", 3);
                int w = Integer.parseInt(a[0]);
                Node n = fx(() -> node(window(w).getScene(), a[1]));
                MenuItem item = fx(() -> menuItem(n, a[2]));
                if (item == null) {
                    yield "ERROR no menu item " + a[2];
                }
                Platform.runLater(() -> {
                    // a click on a check item toggles it in the menu's skin before the action fires; fire() alone does not
                    if (item instanceof javafx.scene.control.CheckMenuItem check) {
                        check.setSelected(!check.isSelected());
                    }
                    item.fire();
                });
                yield "fired menu item " + item.getText();
            }
            case "select" -> {
                String[] a = rest.split("\\s+", 3);
                int w = Integer.parseInt(a[0]);
                Node n = fx(() -> node(window(w).getScene(), a[1]));
                yield fx(() -> select(n, a[2]));
            }
            case "check" -> {
                String[] a = rest.split("\\s+", 3);
                int w = Integer.parseInt(a[0]);
                Node n = fx(() -> node(window(w).getScene(), a[1]));
                boolean v = Boolean.parseBoolean(a[2]);
                Platform.runLater(() -> {
                    if (n instanceof javafx.scene.control.TitledPane pane) {
                        pane.setExpanded(v);                    // a titled pane: expanded or collapsed
                    } else {
                        ((CheckBox) n).setSelected(v);
                    }
                });
                yield "set " + v;
            }
            case "scroll" -> {
                // scroll <w> <selector> <vvalue 0..1>: scrolls a ScrollPane to a fraction of its height
                String[] a = rest.split("\\s+", 3);
                int w = Integer.parseInt(a[0]);
                Node n = fx(() -> node(window(w).getScene(), a[1]));
                double v = Double.parseDouble(a[2]);
                Platform.runLater(() -> ((javafx.scene.control.ScrollPane) n).setVvalue(v));
                yield "scrolled to " + v;
            }
            case "text" -> {
                String[] a = rest.split("\\s+", 3);
                int w = Integer.parseInt(a[0]);
                Node n = fx(() -> node(window(w).getScene(), a[1]));
                Platform.runLater(() -> ((TextInputControl) n).setText(a.length > 2 ? a[2] : ""));
                yield "typed";
            }
            case "snap-node" -> {
                // snap-node <w> <selector>[^N] <png>: a snapshot of one node (or its Nth ancestor, or with
                // ^ScrollPane the nearest ScrollPane above it), wherever the window has scrolled it
                String[] a = rest.split("\\s+", 3);
                int w = Integer.parseInt(a[0]);
                String[] up = a[1].split("\\^", 2);
                Node found = fx(() -> node(window(w).getScene(), up[0]));
                yield fx(() -> {
                    Node n = found;
                    if (up.length > 1 && up[1].equals("ScrollPane")) {
                        while (n != null && !(n instanceof javafx.scene.control.ScrollPane)) {
                            n = n.getParent();
                        }
                    } else if (up.length > 1) {
                        for (int i = Integer.parseInt(up[1]); i > 0 && n.getParent() != null; i--) {
                            n = n.getParent();
                        }
                    }
                    WritableImage image = n.snapshot(null, null);
                    File file = new File(a[2]);
                    ImageIO.write(SwingFXUtils.fromFXImage(image, null), "png", file);
                    return "wrote " + file + " " + (int) image.getWidth() + "x" + (int) image.getHeight();
                });
            }
            case "snap" -> {
                String[] a = rest.split("\\s+", 2);
                int w = Integer.parseInt(a[0]);
                yield fx(() -> {
                    Scene scene = window(w).getScene();
                    WritableImage image = scene.snapshot(null);
                    File file = new File(a[1]);
                    ImageIO.write(SwingFXUtils.fromFXImage(image, null), "png", file);
                    return "wrote " + file + " " + (int) image.getWidth() + "x" + (int) image.getHeight();
                });
            }
            case "dialog" -> {
                DialogPane pane = fx(UiDriver::dialogPane);
                if (pane == null) {
                    yield "ERROR no dialog showing";
                }
                ButtonType type = pane.getButtonTypes().stream()
                        .filter(t -> t.getText().equals(rest)).findFirst().orElse(null);
                if (type == null) {
                    yield "ERROR dialog has " + pane.getButtonTypes().stream().map(ButtonType::getText).toList();
                }
                Node b = pane.lookupButton(type);
                Platform.runLater(() -> ((Button) b).fire());
                yield "fired dialog button " + type.getText() + " (header: " + pane.getHeaderText() + ")";
            }
            case "assistant-ask" -> {
                // assistant-ask <text>: sends a message in the most recent Komet Assistant card, as typed
                Object card = assistant();
                if (card == null) {
                    yield "ERROR no Komet Assistant card realized";
                }
                Method ask = card.getClass().getMethod("ask", String.class);
                Platform.runLater(() -> {
                    try {
                        ask.invoke(card, rest);
                    } catch (Exception e) {
                        System.err.println("[driver] ask failed: " + e);
                        Throwable cause = e instanceof java.lang.reflect.InvocationTargetException ite && ite.getCause() != null ? ite.getCause() : e;
                        cause.printStackTrace(System.err);
                    }
                });
                yield "asked";
            }
            case "assistant-busy" -> {
                Object card = assistant();
                yield card == null ? "ERROR no Komet Assistant card realized" : String.valueOf(fx(() -> card.getClass().getMethod("busy").invoke(card)));
            }
            case "assistant-transcript" -> {
                Object card = assistant();
                yield card == null ? "ERROR no Komet Assistant card realized" : String.valueOf(fx(() -> card.getClass().getMethod("transcript").invoke(card)));
            }
            case "card-open" -> {
                Object card = card();
                if (card == null) {
                    yield "ERROR no STAMP Provenance card realized";
                }
                Method open = card.getClass().getMethod("open", Path.class);
                Path path = Path.of(rest);
                Platform.runLater(() -> {
                    try {
                        open.invoke(card, path);
                    } catch (Exception e) {
                        System.err.println("[driver] open failed: " + e);
                    }
                });
                yield "opening " + path;
            }
            case "card-propose" -> {
                // card-propose <AFFIRMATION|REFUTATION|COMMENT> <from-to,...> [text]
                String[] a = rest.split("\\s+", 3);
                Object card = card();
                if (card == null) {
                    yield "ERROR no STAMP Provenance card realized";
                }
                List<int[]> ranges = new ArrayList<>();
                for (String r : a[1].split(",")) {
                    String[] ft = r.split("-");
                    ranges.add(new int[]{Integer.parseInt(ft[0]), Integer.parseInt(ft[ft.length - 1])});
                }
                @SuppressWarnings({"unchecked", "rawtypes"})
                Class<Enum> kinds = (Class<Enum>) Class.forName("design.knowledge.stamp.adoc.model.AnnotationKind", true, card.getClass().getClassLoader());
                Object kind = Enum.valueOf(kinds, a[0]);
                Method propose = card.getClass().getMethod("proposeAnnotation", kinds, List.class, String.class);
                propose.invoke(card, kind, ranges, a.length > 2 ? a[2] : null);
                yield "proposed " + a[0] + " " + a[1];
            }
            case "doc-export" -> {
                Object card = documentCard();
                if (card == null) {
                    yield "ERROR no IKE Document card realized";
                }
                Method export = card.getClass().getMethod("exportTo", Path.class);
                Path root = Path.of(rest);
                Platform.runLater(() -> {
                    try {
                        export.invoke(card, root);
                    } catch (Exception e) {
                        System.err.println("[driver] export failed: " + e);
                    }
                });
                yield "exporting to " + root;
            }
            case "doc-print" -> {
                // doc-print <file.pdf>: Print to PDF without the menu's save dialog; the PDF opens in the system's reader
                Object card = documentCard();
                if (card == null) {
                    yield "ERROR no IKE Document card realized";
                }
                Method print = card.getClass().getMethod("printToPdf", Path.class);
                Path target = Path.of(rest);
                Platform.runLater(() -> {
                    try {
                        print.invoke(card, target);
                    } catch (Exception e) {
                        System.err.println("[driver] print failed: " + e);
                    }
                });
                yield "printing to " + target;
            }
            case "load-pb" -> {
                // load-pb <protobuf zip>: load a starter set into the open store, for a store older than the terminology a card needs
                Object count = new dev.ikm.tinkar.entity.load.LoadEntitiesFromProtobufFile(new File(rest)).compute();
                yield "loaded " + count;
            }
            case "doc-materialize" -> {
                // doc-materialize <working tree root> <relative path>: write the file's history into the store,
                // with every file it includes, each as its own document, as opening the file on the card does
                // (synchronously, on this thread), then show it on the most recent IKE Document card
                String[] a = rest.split("\\s+", 2);
                Object card = documentCard();
                if (card == null) {
                    yield "ERROR no IKE Document card realized";
                }
                ClassLoader loader = card.getClass().getClassLoader();
                Class<?> materializer = documentClass(loader, "GitDocumentMaterializer");
                Path root = Path.of(a[0]);
                Object assembly = materializer.getMethod("materializeAssembly", Path.class, Path.class).invoke(null, root, root.resolve(a[1]));
                Object result = assembly.getClass().getMethod("assembly").invoke(assembly);
                Object anchor = result.getClass().getMethod("anchor").invoke(result);
                Object summary = assembly.getClass().getMethod("summary").invoke(assembly);
                Object unresolved = assembly.getClass().getMethod("unresolved").invoke(assembly);
                // the card did not open the tree itself: tell the lift where the document's file is
                documentClass(loader, "DocumentNarratives").getMethod("workingTreeOpened", Path.class).invoke(null, root);
                Method open = card.getClass().getMethod("open", loader.loadClass("dev.ikm.tinkar.common.id.PublicId"));
                Platform.runLater(() -> {
                    try {
                        open.invoke(card, anchor);
                    } catch (Exception e) {
                        System.err.println("[driver] open failed: " + e);
                    }
                });
                yield "materialized " + summary + (((java.util.List<?>) unresolved).isEmpty() ? "" : "; not resolved: " + unresolved);
            }
            case "doc-open" -> {
                // doc-open <file>: what Open file… does after its chooser, on the most recent IKE Document card:
                // the file and every file it includes are materialized while the card's strip shows the progress
                Object card = documentCard();
                if (card == null) {
                    yield "ERROR no IKE Document card realized";
                }
                Method open = card.getClass().getMethod("open", Path.class);
                Path file = Path.of(rest);
                Platform.runLater(() -> {
                    try {
                        open.invoke(card, file);
                    } catch (Exception e) {
                        System.err.println("[driver] open failed: " + e);
                    }
                });
                yield "opening " + file;
            }
            case "doc-command" -> {
                // doc-command <id> [answer]: a command that another plugin adds to the Documents tray or to the card's
                // More menu, by the id of its menu item, run on the most recent IKE Document card with the answer to
                // what it would ask (an identifier, a file or a folder), so that no dialog and no file chooser shows
                Object card = documentCard();
                if (card == null) {
                    yield "ERROR no IKE Document card realized";
                }
                String[] a = rest.trim().split("\\s+", 2);
                Method run = card.getClass().getMethod("runCommand", String.class, String.class);
                Object found = fx(() -> run.invoke(card, a[0], a.length > 1 ? a[1] : ""));
                yield Boolean.TRUE.equals(found) ? "running " + a[0] : "ERROR no plugin provides a document command " + a[0];
            }
            case "doc-run" -> {
                // doc-run <state|pause|resume|stop>: the run of the most recent card's materialization, as its strip's
                // Pause, Resume and Stop work it; state replies with the run's state, whether it is still going, and
                // the strip's text
                Object card = documentCard();
                if (card == null) {
                    yield "ERROR no IKE Document card realized";
                }
                Object run = ((java.util.Optional<?>) card.getClass().getMethod("materializationRun").invoke(card)).orElse(null);
                if (run == null) {
                    yield "ERROR the card has not materialized a file with includes";
                }
                String action = rest.trim();
                if (!action.equals("state")) {
                    run.getClass().getMethod(action).invoke(run);
                }
                Object state = run.getClass().getMethod("state").invoke(run);
                Object going = card.getClass().getMethod("materializing").invoke(card);
                Object report = card.getClass().getMethod("materializationReport").invoke(card);
                yield state + " going=" + going + " | " + String.valueOf(report).replace('\n', ' ');
            }
            case "doc-rebuild" -> {
                // doc-rebuild <working tree root> <relative path> <anchor uuid>: what the card's Rebuild from Git does,
                // without its file chooser: drop the ephemeral document (DocumentScopes.dropForRebuild) and materialize
                // it again from git, synchronously, then show it on the most recent IKE Document card
                String[] a = rest.split("\\s+", 3);
                Object card = documentCard();
                if (card == null) {
                    yield "ERROR no IKE Document card realized";
                }
                ClassLoader loader = card.getClass().getClassLoader();
                Class<?> publicIdClass = loader.loadClass("dev.ikm.tinkar.common.id.PublicId");
                Object anchorId = loader.loadClass("dev.ikm.tinkar.common.id.PublicIds").getMethod("of", java.util.UUID[].class)
                        .invoke(null, (Object) new java.util.UUID[]{java.util.UUID.fromString(a[2])});
                Object dropped = documentClass(loader, "DocumentScopes")
                        .getMethod("dropForRebuild", publicIdClass).invoke(null, anchorId);
                Class<?> materializer = documentClass(loader, "GitDocumentMaterializer");
                Path root = Path.of(a[0]);
                Object result = materializer.getMethod("materialize", Path.class, Path.class, boolean.class).invoke(null, root, root.resolve(a[1]), true);
                Object anchor = result.getClass().getMethod("anchor").invoke(result);
                Method open = card.getClass().getMethod("open", publicIdClass);
                Platform.runLater(() -> {
                    try {
                        open.invoke(card, anchor);
                    } catch (Exception e) {
                        System.err.println("[driver] open failed: " + e);
                    }
                });
                yield "dropped " + dropped + "; materialized " + result;
            }
            case "doc-time" -> {
                // doc-time <ISO instant | latest>: move the most recent IKE Document card's view to a time, as its
                // coordinates menu does; the card reads the document again as it stood then
                Object card = documentCard();
                if (card == null) {
                    yield "ERROR no IKE Document card realized";
                }
                long time = rest.strip().equals("latest") ? Long.MAX_VALUE : java.time.Instant.parse(rest.strip()).toEpochMilli();
                Method set = card.getClass().getMethod("setViewTime", long.class);
                fx(() -> set.invoke(card, time));
                yield "view time " + rest.strip();
            }
            case "set-hover" -> {
                // set-hover <w> <selector> true|false: a node's hover state, for what shows only under the pointer,
                // with no real pointer to move; the launch needs --add-opens=javafx.graphics/javafx.scene=ALL-UNNAMED
                String[] a = rest.split("\\s+", 3);
                int w = Integer.parseInt(a[0]);
                boolean on = Boolean.parseBoolean(a[2]);
                yield fx(() -> {
                    Node n = node(window(w).getScene(), a[1]);
                    Method set = Node.class.getDeclaredMethod("setHover", boolean.class);
                    set.setAccessible(true);
                    set.invoke(n, on);
                    return "hover " + n.isHover();
                });
            }
            case "doc-select" -> {
                // doc-select <relative path> <from> <to>: select a member file's committed lines (1-based, inclusive) on the
                // most recent IKE Document card; every view shows the selection, the Graph view by expanding and scrolling to it
                String[] a = rest.split("\\s+", 3);
                Object card = documentCard();
                if (card == null) {
                    yield "ERROR no IKE Document card realized";
                }
                Method select = card.getClass().getMethod("selectLines", Path.class, int.class, int.class);
                yield "selected " + fx(() -> select.invoke(card, Path.of(a[0]), Integer.parseInt(a[1]), Integer.parseInt(a[2])));
            }
            case "mins" -> {
                // mins <w> <selector> <px>: under a node, the regions whose computed minimum width is at least px
                String[] a = rest.split("\\s+", 3);
                int w = Integer.parseInt(a[0]);
                double least = Double.parseDouble(a[2]);
                yield fx(() -> {
                    StringBuilder out = new StringBuilder();
                    mins(node(window(w).getScene(), a[1]), 0, least, out);
                    return out.length() == 0 ? "(none)" : out.toString();
                });
            }
            case "card-info" -> {
                Object card = card();
                if (card == null) {
                    yield "no card";
                }
                yield "root=" + card.getClass().getMethod("repoRoot").invoke(card)
                        + " file=" + card.getClass().getMethod("currentFile").invoke(card);
            }
            case "click" -> {
                String[] a = rest.split("\\s+", 2);
                int w = Integer.parseInt(a[0]);
                Node n = fx(() -> node(window(w).getScene(), a[1]));
                Platform.runLater(() -> {
                    javafx.geometry.Bounds b = n.localToScreen(n.getBoundsInLocal());
                    double lx = n.getBoundsInLocal().getCenterX(), ly = n.getBoundsInLocal().getCenterY();
                    javafx.geometry.Point2D sc = n.localToScene(lx, ly);
                    for (javafx.event.EventType<javafx.scene.input.MouseEvent> type : List.of(
                            javafx.scene.input.MouseEvent.MOUSE_PRESSED, javafx.scene.input.MouseEvent.MOUSE_RELEASED, javafx.scene.input.MouseEvent.MOUSE_CLICKED)) {
                        // scene coordinates: dispatch recomputes the handler's local x and y from them
                        // with a pick result naming the node, as a real click has: handlers read its intersected node
                        n.fireEvent(new javafx.scene.input.MouseEvent(type, sc.getX(), sc.getY(), b.getCenterX(), b.getCenterY(),
                                javafx.scene.input.MouseButton.PRIMARY, 1, false, false, false, false, true, false, false, true, false, true,
                                new javafx.scene.input.PickResult(n, sc.getX(), sc.getY())));
                    }
                });
                yield "clicked " + n.getClass().getSimpleName();
            }
            case "key" -> {
                // key <w> <KeyCode> [shift] [alt] [shortcut]: a key pressed and released in a window, at its focus owner or
                // else its root, with the modifier keys named held down; shortcut is the platform's own, Command on a Mac
                String[] a = rest.strip().split("\\s+");
                int w = Integer.parseInt(a[0]);
                javafx.scene.input.KeyCode code = javafx.scene.input.KeyCode.valueOf(a[1]);
                List<String> held = new ArrayList<>();
                for (int i = 2; i < a.length; i++) {
                    String modifier = a[i].toLowerCase(java.util.Locale.ROOT);
                    if (!List.of("shift", "alt", "shortcut").contains(modifier)) {
                        throw new IllegalArgumentException("not a modifier key: " + a[i] + "; shift, alt or shortcut");
                    }
                    held.add(modifier);
                }
                boolean shift = held.contains("shift");
                boolean alt = held.contains("alt");
                boolean shortcut = held.contains("shortcut");
                // which key the platform's shortcut is: the one a key event with it down reports as the shortcut
                boolean meta = shortcut && new javafx.scene.input.KeyEvent(javafx.scene.input.KeyEvent.KEY_PRESSED, "", "", code,
                        false, false, false, true).isShortcutDown();
                Platform.runLater(() -> {
                    Scene scene = window(w).getScene();
                    Node target = scene.getFocusOwner() != null ? scene.getFocusOwner() : scene.getRoot();
                    for (javafx.event.EventType<javafx.scene.input.KeyEvent> type : List.of(
                            javafx.scene.input.KeyEvent.KEY_PRESSED, javafx.scene.input.KeyEvent.KEY_RELEASED)) {
                        javafx.event.Event.fireEvent(target, new javafx.scene.input.KeyEvent(type, "", "", code,
                                shift, shortcut && !meta, alt, meta));
                    }
                });
                yield "pressed " + code + (held.isEmpty() ? "" : " with " + String.join(", ", held));
            }
            case "type" -> {
                // type <w> <text>: characters typed in a window, one key each, at its focus owner or else its root.
                // Text between double quotes is typed without them, which keeps a space at its start or end.
                String[] a = rest.split("\\s+", 2);
                int w = Integer.parseInt(a[0]);
                String given = a.length > 1 ? a[1] : "";
                String typed = given.length() >= 2 && given.startsWith("\"") && given.endsWith("\"") ? given.substring(1, given.length() - 1) : given;
                Platform.runLater(() -> {
                    Scene scene = window(w).getScene();
                    Node target = scene.getFocusOwner() != null ? scene.getFocusOwner() : scene.getRoot();
                    typed.codePoints().forEach(point -> {
                        String character = Character.toString(point);
                        javafx.event.Event.fireEvent(target, new javafx.scene.input.KeyEvent(javafx.scene.input.KeyEvent.KEY_TYPED,
                                character, character, javafx.scene.input.KeyCode.UNDEFINED, false, false, false, false));
                    });
                });
                yield "typed " + typed.codePointCount(0, typed.length()) + " characters";
            }
            case "nodes" -> {
                // nodes <w> <selector>: every match, numbered for selector@N, with its screen bounds
                String[] a = rest.split("\\s+", 2);
                int w = Integer.parseInt(a[0]);
                yield fx(() -> {
                    StringBuilder out = new StringBuilder();
                    int i = 0;
                    for (Node n : window(w).getScene().getRoot().lookupAll(a[1])) {
                        out.append(i++).append(": ").append(n.getClass().getSimpleName()).append(' ')
                                .append(n.localToScreen(n.getBoundsInLocal())).append('\n');
                    }
                    return out.isEmpty() ? "(none)" : out.toString().strip();
                });
            }
            case "context" -> {
                // context <w> <selector>: a context-menu request at the node's centre, as a right-click makes it
                String[] a = rest.split("\\s+", 2);
                int w = Integer.parseInt(a[0]);
                Node n = fx(() -> node(window(w).getScene(), a[1]));
                Platform.runLater(() -> {
                    javafx.geometry.Bounds b = n.localToScreen(n.getBoundsInLocal());
                    javafx.geometry.Point2D sc = n.localToScene(n.getBoundsInLocal().getCenterX(), n.getBoundsInLocal().getCenterY());
                    n.fireEvent(new javafx.scene.input.ContextMenuEvent(javafx.scene.input.ContextMenuEvent.CONTEXT_MENU_REQUESTED,
                            sc.getX(), sc.getY(), b.getCenterX(), b.getCenterY(), false, null));
                });
                yield "context menu requested on " + n.getClass().getSimpleName();
            }
            case "hover" -> {
                // hover <w> <selector>: the pointer enters the node (MOUSE_ENTERED at its centre, scene coordinates)
                String[] a = rest.split("\\s+", 2);
                int w = Integer.parseInt(a[0]);
                Node n = fx(() -> node(window(w).getScene(), a[1]));
                yield fx(() -> {
                    javafx.geometry.Bounds b = n.localToScreen(n.getBoundsInLocal());
                    javafx.geometry.Point2D sc = n.localToScene(n.getBoundsInLocal().getCenterX(), n.getBoundsInLocal().getCenterY());
                    for (javafx.event.EventType<javafx.scene.input.MouseEvent> type : java.util.List.of(
                            javafx.scene.input.MouseEvent.MOUSE_ENTERED, javafx.scene.input.MouseEvent.MOUSE_MOVED)) {
                        // a Tooltip arms on MOUSE_MOVED, a hover handler on MOUSE_ENTERED: fire both
                        n.fireEvent(new javafx.scene.input.MouseEvent(type, sc.getX(), sc.getY(),
                                b.getCenterX(), b.getCenterY(), javafx.scene.input.MouseButton.NONE, 0, false, false, false, false,
                                false, false, false, false, false, false, null));
                    }
                    return "hovered " + n.getClass().getSimpleName();
                });
            }
            case "slider" -> {
                // slider <w> <selector> <value>: sets a Slider's value, as a drag to there would
                String[] a = rest.split("\\s+", 3);
                int w = Integer.parseInt(a[0]);
                Node n = fx(() -> node(window(w).getScene(), a[1]));
                double v = Double.parseDouble(a[2]);
                yield fx(() -> {
                    ((javafx.scene.control.Slider) n).setValue(v);
                    return "slider at " + ((javafx.scene.control.Slider) n).getValue();
                });
            }
            case "texts" -> {
                // texts <w> <text>: every drawn text run containing the text, with its scene bounds and whether it shows
                String[] a = rest.split("\\s+", 2);
                int w = Integer.parseInt(a[0]);
                yield fx(() -> {
                    StringBuilder out = new StringBuilder();
                    walk(window(w).getScene().getRoot(), n -> {
                        if (n instanceof javafx.scene.text.Text t && t.getText() != null && t.getText().contains(a[1])) {
                            out.append('"').append(t.getText()).append("\" shown=").append(shows(t))
                                    .append(' ').append(t.localToScene(t.getBoundsInLocal())).append('\n');
                        }
                    });
                    return out.length() == 0 ? "(none)" : out.toString().strip();
                });
            }
            case "text-pos" -> {
                // text-pos <w> <text>: where click-text would click, as the enclosing RichTextArea resolves it
                String[] a = rest.split("\\s+", 2);
                int w = Integer.parseInt(a[0]);
                yield fx(() -> {
                    javafx.scene.text.Text[] found = new javafx.scene.text.Text[1];
                    walk(window(w).getScene().getRoot(), n -> {
                        if (found[0] == null && n instanceof javafx.scene.text.Text t && a[1].equals(t.getText()) && shows(t)) {
                            found[0] = t;
                        }
                    });
                    if (found[0] == null) {
                        return "no text run " + a[1];
                    }
                    javafx.geometry.Point2D at = headOf(found[0]);
                    javafx.geometry.Point2D screen = found[0].getScene().getWindow() == null ? at
                            : new javafx.geometry.Point2D(at.getX() + found[0].getScene().getX() + found[0].getScene().getWindow().getX(),
                                    at.getY() + found[0].getScene().getY() + found[0].getScene().getWindow().getY());
                    Node area = found[0];
                    while (area != null && !area.getClass().getSimpleName().equals("RichTextArea")) {
                        area = area.getParent();
                    }
                    if (area == null) {
                        return "not in a RichTextArea; scene " + at;
                    }
                    Object pos = area.getClass().getMethod("getTextPosition", double.class, double.class).invoke(area, screen.getX(), screen.getY());
                    return "scene " + at + " screen " + screen + " -> " + pos;
                });
            }
            case "click-text" -> {
                // click-text <w> <text>: a primary click on the first characters of the first drawn text run (a javafx Text,
                // as a RichTextArea or a label draws it) whose text is exactly the given text, fired on that run
                String[] a = rest.split("\\s+", 2);
                int w = Integer.parseInt(a[0]);
                yield fx(() -> {
                    javafx.scene.text.Text[] found = new javafx.scene.text.Text[1];
                    walk(window(w).getScene().getRoot(), n -> {
                        if (found[0] == null && n instanceof javafx.scene.text.Text t && a[1].equals(t.getText()) && shows(t)) {
                            found[0] = t;
                        }
                    });
                    if (found[0] == null) {
                        return "no text run " + a[1];
                    }
                    javafx.geometry.Point2D at = headOf(found[0]);
                    mouse(found[0], javafx.scene.input.MouseEvent.MOUSE_MOVED, at, false);
                    mouse(found[0], javafx.scene.input.MouseEvent.MOUSE_PRESSED, at, true);
                    mouse(found[0], javafx.scene.input.MouseEvent.MOUSE_RELEASED, at, false);
                    mouse(found[0], javafx.scene.input.MouseEvent.MOUSE_CLICKED, at, false);
                    return "clicked text " + a[1];
                });
            }
            case "drag" -> {
                // drag <w> <selector> <x1> <y1> <x2> <y2>: a primary-button drag between two points given as fractions
                // of the node's bounds, fired on the deepest node under each point (a RichTextArea filters on its inner flow)
                String[] a = rest.split("\\s+", 6);
                int w = Integer.parseInt(a[0]);
                Node n = fx(() -> node(window(w).getScene(), a[1]));
                double[] f = {Double.parseDouble(a[2]), Double.parseDouble(a[3]), Double.parseDouble(a[4]), Double.parseDouble(a[5])};
                yield fx(() -> {
                    javafx.geometry.Bounds local = n.getBoundsInLocal();
                    javafx.geometry.Point2D from = n.localToScene(local.getMinX() + f[0] * local.getWidth(), local.getMinY() + f[1] * local.getHeight());
                    javafx.geometry.Point2D to = n.localToScene(local.getMinX() + f[2] * local.getWidth(), local.getMinY() + f[3] * local.getHeight());
                    Node target = deepest(n, from);
                    mouse(target, javafx.scene.input.MouseEvent.MOUSE_PRESSED, from, true);
                    mouse(target, javafx.scene.input.MouseEvent.MOUSE_DRAGGED, to, true);
                    mouse(target, javafx.scene.input.MouseEvent.MOUSE_RELEASED, to, false);
                    return "dragged on " + target.getClass().getSimpleName();
                });
            }
            case "drop-file" -> {
                // drop-file <w> <selector> <file>: drops a file on the node, as a person drops one out of a folder
                // window. It is done with the pointer of the screen that Komet draws on when it is started with no
                // display: a drag that starts near the node's upper left corner carries the file and ends at the
                // node's centre (that screen keeps a drag in the window it started in). With a display the command
                // is refused: there the pointer is the person's.
                String[] a = rest.split("\\s+", 3);
                if (a.length < 3) {
                    yield "ERROR drop-file <w> <selector> <file>";
                }
                if (!"Monocle".equals(System.getProperty("glass.platform"))) {
                    yield "ERROR drop-file needs a Komet started with no display";
                }
                java.io.File file = new java.io.File(a[2]);
                if (!file.isFile()) {
                    yield "ERROR no file " + file;
                }
                int w = Integer.parseInt(a[0]);
                Node n = fx(() -> node(window(w).getScene(), a[1]));
                yield dropFile(n, file);
            }
            case "rta-select" -> {
                // rta-select <w> <selector> <index> <offset> <index> <offset>: a RichTextArea selection by paragraph positions
                String[] a = rest.split("\\s+", 6);
                int w = Integer.parseInt(a[0]);
                Node n = fx(() -> node(window(w).getScene(), a[1]));
                Class<?> textPos = Class.forName("jfx.incubator.scene.control.richtext.TextPos");
                Method of = textPos.getMethod("ofLeading", int.class, int.class);
                Object from = of.invoke(null, Integer.parseInt(a[2]), Integer.parseInt(a[3]));
                Object to = of.invoke(null, Integer.parseInt(a[4]), Integer.parseInt(a[5]));
                yield "selected " + fx(() -> {
                    n.getClass().getMethod("select", textPos, textPos).invoke(n, from, to);
                    return n.getClass().getMethod("getSelection").invoke(n);
                });
            }
            case "copy" -> {
                // copy <w> <selector>: the control's own copy() (a text input or RichTextArea), as Cmd-C would run it
                String[] a = rest.split("\\s+", 2);
                int w = Integer.parseInt(a[0]);
                Node n = fx(() -> node(window(w).getScene(), a[1]));
                Object selection = fx(() -> {
                    n.getClass().getMethod("copy").invoke(n);
                    return n.getClass().getMethod("getSelection").invoke(n);
                });
                yield "copied from " + n.getClass().getSimpleName() + ", selection " + selection;
            }
            case "close" -> {
                Window w = fx(() -> window(Integer.parseInt(rest)));
                Platform.runLater(() -> w.fireEvent(new javafx.stage.WindowEvent(w, javafx.stage.WindowEvent.WINDOW_CLOSE_REQUEST)));
                yield "close requested";
            }
            case "quit" -> {
                // The app's own shutdown: saves journal windows, stops the data store, then exits.
                Platform.runLater(() -> App.state.set(AppState.SHUTDOWN));
                yield "shutting down through App.state";
            }
            case "exit" -> {
                Platform.runLater(Platform::exit);
                yield "exiting without the app's shutdown";
            }
            default -> "ERROR unknown command " + verb;
        };
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private static <T> T fx(Callable<T> call) throws Exception {
        if (Platform.isFxApplicationThread()) {
            return call.call();
        }
        FutureTask<T> task = new FutureTask<>(call);
        Platform.runLater(task);
        return task.get(30, TimeUnit.SECONDS);
    }

    private static List<Window> windowList() {
        return new ArrayList<>(Window.getWindows());
    }

    private static Window window(int index) {
        return windowList().get(index);
    }

    private static String windows() {
        StringBuilder sb = new StringBuilder();
        List<Window> list = windowList();
        for (int i = 0; i < list.size(); i++) {
            Window w = list.get(i);
            String title = w instanceof Stage s ? s.getTitle() : "";
            String root = w.getScene() == null || w.getScene().getRoot() == null ? "-" : w.getScene().getRoot().getClass().getSimpleName();
            sb.append(i).append(": ").append(w.getClass().getSimpleName()).append(" '").append(title).append("' root=").append(root)
                    .append(" showing=").append(w.isShowing()).append(" focused=").append(w.isFocused())
                    .append(" ").append((int) w.getWidth()).append("x").append((int) w.getHeight())
                    .append(" at ").append((int) w.getX()).append(",").append((int) w.getY()).append('\n');
        }
        return sb.toString();
    }

    private static StringBuilder dump(Node n, int depth, int max, StringBuilder sb) {
        if (depth > max) {
            return sb;
        }
        sb.append("  ".repeat(depth)).append(n.getClass().getSimpleName());
        if (n.getId() != null) {
            sb.append(" #").append(n.getId());
        }
        if (!n.getStyleClass().isEmpty()) {
            sb.append(" .").append(String.join(".", n.getStyleClass()));
        }
        if (n instanceof Labeled l && l.getText() != null && !l.getText().isBlank()) {
            sb.append(" \"").append(l.getText().replace('\n', ' ')).append('"');
        }
        if (n instanceof TextInputControl t && t.getText() != null && !t.getText().isBlank()) {
            sb.append(" text=\"").append(t.getText().replace('\n', ' ')).append('"');
        }
        if (!n.isVisible()) {
            sb.append(" hidden");
        }
        sb.append('\n');
        if (n instanceof Parent p) {
            for (Node c : p.getChildrenUnmodifiable()) {
                dump(c, depth + 1, max, sb);
            }
        }
        return sb;
    }

    private static String findText(Node root, String text) {
        StringBuilder sb = new StringBuilder();
        walk(root, n -> {
            if (n instanceof Labeled l && l.getText() != null && l.getText().contains(text)) {
                sb.append(n.getClass().getSimpleName()).append(n.getId() == null ? "" : " #" + n.getId())
                        .append(" \"").append(l.getText().replace('\n', ' ')).append("\"\n");
            }
        });
        return sb.length() == 0 ? "(none)" : sb.toString();
    }

    private static void walk(Node n, java.util.function.Consumer<Node> visit) {
        visit.accept(n);
        if (n instanceof Parent p) {
            for (Node c : p.getChildrenUnmodifiable()) {
                walk(c, visit);
            }
        }
    }

    /** The deepest visible descendant of {@code node} whose bounds hold the scene point, else {@code node}. */
    private static Node deepest(Node node, javafx.geometry.Point2D scenePoint) {
        if (node instanceof Parent parent) {
            List<Node> children = parent.getChildrenUnmodifiable();
            for (int i = children.size() - 1; i >= 0; i--) {
                Node child = children.get(i);
                if (child.isVisible() && child.localToScene(child.getBoundsInLocal()).contains(scenePoint)) {
                    return deepest(child, scenePoint);
                }
            }
        }
        return node;
    }

    /**
     * The scene point of a text run's first characters. A run that wraps has its bounds' centre between its
     * lines, and inside a TextFlow its own range shape is not in its local coordinates, so the characters are
     * located through the flow, by the run's offset among the flow's children (an inline node counts as one).
     */
    static javafx.geometry.Point2D headOf(javafx.scene.text.Text run) {
        int length = Math.max(1, Math.min(2, run.getText().length()));
        if (run.getParent() instanceof javafx.scene.text.TextFlow flow) {
            int offset = 0;
            for (Node child : flow.getChildren()) {
                if (child == run) {
                    break;
                }
                offset += child instanceof javafx.scene.text.Text t ? t.getText().length() : 1;
            }
            // The range's first rectangle only: a range that crosses a line break has one per line.
            // getRangeShape counts the flow's padding, which is how a paragraph's space above is drawn.
            javafx.scene.shape.PathElement[] shape = flow.getRangeShape(offset, offset + 1, false);
            javafx.geometry.Bounds b = new javafx.scene.shape.Path(java.util.Arrays.copyOf(shape, Math.min(5, shape.length))).getBoundsInLocal();
            return flow.localToScene(b.getCenterX(), b.getCenterY());
        }
        javafx.geometry.Bounds b = new javafx.scene.shape.Path(run.rangeShape(0, length)).getBoundsInLocal();
        return run.localToScene(b.getCenterX(), b.getCenterY());
    }

    /** Whether a node and every ancestor are visible. */
    private static boolean shows(Node node) {
        for (Node n = node; n != null; n = n.getParent()) {
            if (!n.isVisible()) {
                return false;
            }
        }
        return true;
    }

    /**
     * Drops a file on a node with the pointer of a screen that has no display. The scene starts a
     * drag that carries the file when the pointer's own drag is detected, so the node hears the drag
     * and the drop as it hears a file dragged out of a folder window.
     */
    private static String dropFile(Node node, java.io.File file) throws Exception {
        Scene scene = fx(node::getScene);
        java.util.concurrent.atomic.AtomicBoolean carried = new java.util.concurrent.atomic.AtomicBoolean();
        javafx.event.EventHandler<javafx.scene.input.MouseEvent> carry = event -> {
            javafx.scene.input.ClipboardContent content = new javafx.scene.input.ClipboardContent();
            content.putFiles(List.of(file));
            scene.startDragAndDrop(javafx.scene.input.TransferMode.COPY).setContent(content);
            carried.set(true);
            event.consume();
        };
        javafx.scene.robot.Robot pointer = fx(javafx.scene.robot.Robot::new);
        javafx.geometry.Bounds on = fx(() -> node.localToScreen(node.getBoundsInLocal()));
        double toX = on.getCenterX();
        double toY = on.getCenterY();
        double fromX = toX - Math.max(16, on.getWidth() / 2 - 6);       // far enough for a drag to be detected
        double fromY = toY - Math.max(0, on.getHeight() / 2 - 6);
        fx(() -> {
            scene.addEventFilter(javafx.scene.input.MouseEvent.DRAG_DETECTED, carry);
            return null;
        });
        try {
            // Each step is queued and not waited for: the step in which the drag starts does not return until the
            // drop, because the toolkit runs a drag in an event loop of its own.
            Platform.runLater(() -> {
                pointer.mouseMove(fromX, fromY);
                pointer.mousePress(javafx.scene.input.MouseButton.PRIMARY);
            });
            Thread.sleep(150);
            int steps = 12;
            for (int i = 1; i <= steps; i++) {
                double x = fromX + (toX - fromX) * i / steps;
                double y = fromY + (toY - fromY) * i / steps;
                Platform.runLater(() -> pointer.mouseMove(x, y));
                Thread.sleep(40);
            }
            Platform.runLater(() -> pointer.mouseMove(toX + 1, toY));
            Thread.sleep(60);
            Platform.runLater(() -> pointer.mouseMove(toX, toY));
            Thread.sleep(60);
        } finally {
            Platform.runLater(() -> pointer.mouseRelease(javafx.scene.input.MouseButton.PRIMARY));
            Thread.sleep(300);
            fx(() -> {
                scene.removeEventFilter(javafx.scene.input.MouseEvent.DRAG_DETECTED, carry);
                return null;
            });
        }
        String name = node.getClass().getSimpleName();
        return carried.get() ? "dropped " + file.getName() + " on " + name : "ERROR no drag started on " + name;
    }

    private static void mouse(Node target, javafx.event.EventType<javafx.scene.input.MouseEvent> type,
                              javafx.geometry.Point2D scenePoint, boolean primaryDown) {
        if (target.getScene() == null) {
            return;                                               // an earlier event of the gesture redrew the text: the run it began on is gone
        }
        javafx.geometry.Point2D local = target.sceneToLocal(scenePoint);
        javafx.geometry.Point2D screen = target.localToScreen(local);
        target.fireEvent(new javafx.scene.input.MouseEvent(type, local.getX(), local.getY(), screen.getX(), screen.getY(),
                javafx.scene.input.MouseButton.PRIMARY, 1, false, false, false, false, primaryDown, false, false, true, false, true, null));
    }

    /** {@code #id}, {@code .styleClass} or {@code text=Exact label}. */
    private static Node node(Scene scene, String selector) {
        // selector@N: the Nth match (from 0) in scene order, as `nodes` lists them
        java.util.regex.Matcher nth = java.util.regex.Pattern.compile("^(.*)@(\\d+)$").matcher(selector);
        if (nth.matches() && !selector.startsWith("text=")) {
            List<Node> all = new ArrayList<>(scene.getRoot().lookupAll(nth.group(1)));
            int index = Integer.parseInt(nth.group(2));
            if (index >= all.size()) {
                throw new IllegalArgumentException("only " + all.size() + " nodes match " + nth.group(1));
            }
            return all.get(index);
        }
        if (selector.startsWith("text=")) {
            String text = selector.substring(5);
            Node[] found = new Node[1];
            walk(scene.getRoot(), n -> {
                if (found[0] == null && n instanceof Labeled l && text.equals(l.getText())) {
                    found[0] = n;
                }
            });
            if (found[0] == null) {
                throw new IllegalArgumentException("no node with text " + text);
            }
            return found[0];
        }
        Node n = scene.lookup(selector);
        if (n == null) {
            throw new IllegalArgumentException("no node " + selector);
        }
        return n;
    }

    private static MenuItem menuItem(Node n, String text) {
        List<MenuItem> items = new ArrayList<>();
        if (n instanceof MenuButton mb) {
            items.addAll(mb.getItems());
        }
        // A window's menu bar, which on macOS is shown in the screen's menu bar and stays in the scene: its
        // menus' commands by name, the first of that name (menu 1 .menu-bar Left & Right).
        if (n instanceof MenuBar bar) {
            items.addAll(bar.getMenus());
        }
        // The nearest context menu on the node or an ancestor: a label in a list cell reaches its list's menu.
        for (Node at = n; at != null; at = at.getParent()) {
            if (at instanceof Control c && c.getContextMenu() != null) {
                items.addAll(c.getContextMenu().getItems());
                break;
            }
        }
        for (Window w : windowList()) {
            if (w instanceof ContextMenu cm) {
                items.addAll(cm.getItems());
            }
        }
        return findItem(items, text);
    }

    private static MenuItem findItem(List<MenuItem> items, String text) {
        for (MenuItem item : items) {
            if (text.equals(item.getText())) {
                return item;
            }
            if (item instanceof Menu m) {
                MenuItem inner = findItem(m.getItems(), text);
                if (inner != null) {
                    return inner;
                }
            }
        }
        return null;
    }

    private static String select(Node n, String text) {
        if (n instanceof ListView<?> lv) {
            for (Object item : lv.getItems()) {
                if (String.valueOf(item).equals(text) || String.valueOf(item).contains(text)) {
                    @SuppressWarnings("unchecked") ListView<Object> l = (ListView<Object>) lv;
                    l.getSelectionModel().select(item);
                    return "selected " + item;
                }
            }
            return "ERROR not in list: " + lv.getItems();
        }
        if (n instanceof ChoiceBox<?> cb) {
            for (Object item : cb.getItems()) {
                if (String.valueOf(item).contains(text)) {
                    @SuppressWarnings("unchecked") ChoiceBox<Object> c = (ChoiceBox<Object>) cb;
                    c.getSelectionModel().select(item);
                    return "selected " + item;
                }
            }
            return "ERROR not in choice box: " + cb.getItems();
        }
        if (n instanceof ComboBox<?> cb) {
            for (Object item : cb.getItems()) {
                if (String.valueOf(item).contains(text)) {
                    @SuppressWarnings("unchecked") ComboBox<Object> c = (ComboBox<Object>) cb;
                    c.getSelectionModel().select(item);
                    return "selected " + item;
                }
            }
            return "ERROR not in combo box: " + cb.getItems();
        }
        return "ERROR not selectable: " + n.getClass();
    }

    private static DialogPane dialogPane() {
        for (Window w : windowList()) {
            if (w.isShowing() && w.getScene() != null && w.getScene().getRoot() instanceof DialogPane pane) {
                return pane;
            }
        }
        return null;
    }

    /**
     * A class of the stamped document, in komet-stamped-document-plugin (network.ike.komet.document)
     * or, in an image from before that plugin (ike-issues#1351), in komet-claude-plugin's claude.stamp.
     */
    private static Class<?> documentClass(ClassLoader loader, String simpleName) throws ClassNotFoundException {
        try {
            return loader.loadClass("network.ike.komet.document." + simpleName);
        } catch (ClassNotFoundException moved) {
            return loader.loadClass("network.ike.komet.claude.stamp." + simpleName);
        }
    }

    /** The most recently realized IKE Document card, found through the plugin layer. */
    private static Object documentCard() throws Exception {
        for (KlCardProvider provider : PluggableService.load(KlCardProvider.class)) {
            if (provider.getClass().getName().endsWith(".StampedDocumentCard$Factory")) {
                Class<?> cardClass = documentClass(provider.getClass().getClassLoader(), "StampedDocumentCard");
                return cardClass.getMethod("mostRecent").invoke(null);
            }
        }
        throw new IllegalStateException("StampedDocumentCard$Factory is not among the loaded card providers");
    }

    /** The most recently realized STAMP Provenance card, found through the plugin layer. */
    /** The most recently realized Komet Assistant card, through its plugin's card provider. */
    private static Object assistant() throws Exception {
        for (KlCardProvider provider : PluggableService.load(KlCardProvider.class)) {
            if (provider.getClass().getName().equals("network.ike.komet.claude.ClaudeCard$Factory")) {
                Class<?> cardClass = provider.getClass().getClassLoader().loadClass("network.ike.komet.claude.ClaudeCard");
                return cardClass.getMethod("mostRecent").invoke(null);
            }
        }
        throw new IllegalStateException("ClaudeCard$Factory is not among the loaded card providers");
    }

    private static Object card() throws Exception {
        for (KlCardProvider provider : PluggableService.load(KlCardProvider.class)) {
            if (provider.getClass().getName().equals("network.ike.komet.claude.stamp.StampProvenanceCard$Factory")) {
                Class<?> cardClass = provider.getClass().getClassLoader().loadClass("network.ike.komet.claude.stamp.StampProvenanceCard");
                return cardClass.getMethod("mostRecent").invoke(null);
            }
        }
        throw new IllegalStateException("StampProvenanceCard$Factory is not among the loaded card providers");
    }
}
