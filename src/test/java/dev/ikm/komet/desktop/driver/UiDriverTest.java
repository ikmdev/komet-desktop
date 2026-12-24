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

import javafx.application.Platform;
import javafx.geometry.Bounds;
import javafx.geometry.Insets;
import javafx.geometry.Point2D;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuBar;
import javafx.scene.control.MenuItem;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.VBox;
import javafx.scene.text.Text;
import javafx.scene.text.TextFlow;
import javafx.stage.Stage;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * The UI driver as a part of Komet: nothing without a port, a refusal that stops the launch when
 * the port cannot be had, the loopback address only, and commands that reach a real window. The
 * window is drawn with no screen, as the other tests of this module draw theirs.
 */
class UiDriverTest {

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
    void aLaunchThatGivesNoPortStartsNoDriver() {
        long before = driverThreads();
        List<String> reported = new ArrayList<>();
        assertEquals(OptionalInt.empty(), UiDriver.startIfAsked(name -> null, reported::add));
        assertEquals(OptionalInt.empty(), UiDriver.startIfAsked(name -> "  ", reported::add));
        assertEquals(before, driverThreads(), "no thread is started without a port");
        assertEquals(List.of(), reported, "and nothing is said");
    }

    @Test
    void whatIsNotAPortIsRefusedInWordsThatNameIt() {
        for (String given : new String[] {"abc", "0", "-1", "65536", "47777x"}) {
            IllegalStateException refused = assertThrows(IllegalStateException.class,
                    () -> UiDriver.startIfAsked(name -> given, line -> fail("a refused driver says nothing: " + line)), given);
            assertTrue(refused.getMessage().contains("-D" + UiDriver.PORT_PROPERTY + "=" + given), refused.getMessage());
            assertTrue(refused.getMessage().contains("Komet was not started"), refused.getMessage());
        }
        assertEquals(47777, UiDriver.port(" 47777 "));
    }

    @Test
    void aPortAnotherProgramHasIsRefused() throws IOException {
        long before = driverThreads();
        try (ServerSocket taken = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            String port = Integer.toString(taken.getLocalPort());
            IllegalStateException refused = assertThrows(IllegalStateException.class,
                    () -> UiDriver.startIfAsked(name -> port, line -> fail("a refused driver says nothing: " + line)));
            assertTrue(refused.getMessage().contains("cannot listen on port " + port), refused.getMessage());
            assertTrue(refused.getMessage().contains("Komet was not started"), refused.getMessage());
        }
        assertEquals(before, driverThreads(), "a refused driver leaves no thread");
    }

    @Test
    void theDriverListensOnTheLoopbackAddressOnly() throws IOException {
        try (ServerSocket server = UiDriver.listen(freePort())) {
            assertTrue(server.getInetAddress().isLoopbackAddress(), server.getInetAddress().toString());
            assertFalse(server.getInetAddress().isAnyLocalAddress(), "not every address of the computer");
        }
    }

    @Test
    void aLaunchThatGivesAPortGetsADriverThatAnswers() throws IOException {
        int port = freePort();
        List<String> reported = new ArrayList<>();
        assertEquals(OptionalInt.of(port), UiDriver.startIfAsked(name -> Integer.toString(port), reported::add));
        // the line goes to whoever started the driver, and not to the error output, where a build counts it as a warning
        assertEquals(List.of("[driver] listening on 127.0.0.1:" + port), reported, "the driver says where it listens");
        assertEquals("pong fx=false", send(port, "ping"));
        assertTrue(send(port, "no-such-command").startsWith("ERROR unknown command"), "an unknown command is an error");
    }

    @Test
    void commandsReachAWindow(@TempDir Path folder) throws Exception {
        Label pressed = onFx(() -> new Label("not pressed"));
        Stage stage = onFx(() -> {
            Button press = new Button("Press");
            press.setId("press");
            press.setOnAction(event -> pressed.setText("pressed"));
            Stage made = new Stage();
            made.setTitle("driver test window");
            made.setScene(new Scene(new VBox(press, pressed), 240, 120));
            made.show();
            return made;
        });
        ServerSocket server = UiDriver.listen(freePort());
        Thread thread = new Thread(() -> UiDriver.serve(server), "ui-driver-test");
        thread.setDaemon(true);
        thread.start();
        try {
            int port = server.getLocalPort();
            String windows = send(port, "windows");
            String row = windows.lines().filter(line -> line.contains("'driver test window'")).findFirst()
                    .orElseThrow(() -> new AssertionError("the window is not listed: " + windows));
            String index = row.substring(0, row.indexOf(':'));

            assertTrue(send(port, "dump " + index).contains("Button #press"), "the scene's nodes are listed");
            assertEquals("fired Button", send(port, "fire " + index + " #press"));
            onFx(() -> null);
            assertEquals("pressed", onFx(pressed::getText), "the button's action ran");

            Path picture = folder.resolve("window.png");
            assertTrue(send(port, "snap " + index + " " + picture).startsWith("wrote "), "a picture is written");
            BufferedImage image = ImageIO.read(picture.toFile());
            assertEquals(240, image.getWidth());
            assertEquals(120, image.getHeight());
        } finally {
            server.close();
            onFx(() -> {
                stage.close();
                return null;
            });
        }
        thread.join(TimeUnit.SECONDS.toMillis(10));
        assertFalse(thread.isAlive(), "closing the socket ends the driver");
        assertTrue(Files.size(folder.resolve("window.png")) > 0);
    }

    @Test
    void aClickOnDrawnTextIsAimedAtTheTextInAFlowWithPadding() throws Exception {
        AtomicReference<Boolean> clicked = new AtomicReference<>(false);
        Text second = onFx(() -> new Text("second"));
        Stage stage = onFx(() -> {
            second.setOnMouseClicked(event -> clicked.set(true));
            TextFlow flow = new TextFlow(new Text("first "), second);
            flow.setPadding(new Insets(40));
            Stage made = new Stage();
            made.setTitle("driver text window");
            made.setScene(new Scene(new VBox(flow), 320, 160));
            made.show();
            made.getScene().getRoot().applyCss();
            made.getScene().getRoot().layout();
            return made;
        });
        ServerSocket server = UiDriver.listen(freePort());
        Thread thread = new Thread(() -> UiDriver.serve(server), "ui-driver-test");
        thread.setDaemon(true);
        thread.start();
        try {
            int port = server.getLocalPort();
            String windows = send(port, "windows");
            String row = windows.lines().filter(line -> line.contains("'driver text window'")).findFirst()
                    .orElseThrow(() -> new AssertionError("the window is not listed: " + windows));
            // The point a click is aimed at: the flow's padding is counted once, so it is on the text.
            Bounds drawn = onFx(() -> second.localToScene(second.getBoundsInLocal()));
            Point2D aimed = onFx(() -> UiDriver.headOf(second));
            assertTrue(drawn.contains(aimed), "the click is aimed at " + aimed + ", and the text is drawn at " + drawn);
            assertTrue(drawn.getMinX() >= 40 && drawn.getMinY() >= 40, "the text is drawn inside the padding: " + drawn);

            assertEquals("clicked text second", send(port, "click-text " + row.substring(0, row.indexOf(':')) + " second"));
            onFx(() -> null);
            assertTrue(clicked.get(), "the text's own handler heard the click");
        } finally {
            server.close();
            onFx(() -> {
                stage.close();
                return null;
            });
        }
    }

    @Test
    void keysAreTypedAndPressedWhereTheKeyboardIs() throws Exception {
        List<String> heard = new ArrayList<>();
        javafx.scene.control.TextField field = onFx(javafx.scene.control.TextField::new);
        Stage stage = onFx(() -> {
            field.addEventFilter(javafx.scene.input.KeyEvent.KEY_PRESSED, event -> heard.add(event.getCode()
                    + (event.isShiftDown() ? " shift" : "") + (event.isAltDown() ? " alt" : "") + (event.isShortcutDown() ? " shortcut" : "")));
            Stage made = new Stage();
            made.setTitle("driver key window");
            made.setScene(new Scene(new VBox(field), 240, 120));
            made.show();
            field.requestFocus();
            return made;
        });
        ServerSocket server = UiDriver.listen(freePort());
        Thread thread = new Thread(() -> UiDriver.serve(server), "ui-driver-test");
        thread.setDaemon(true);
        thread.start();
        try {
            int port = server.getLocalPort();
            String windows = send(port, "windows");
            String row = windows.lines().filter(line -> line.contains("'driver key window'")).findFirst()
                    .orElseThrow(() -> new AssertionError("the window is not listed: " + windows));
            String index = row.substring(0, row.indexOf(':'));

            assertEquals("typed 6 characters", send(port, "type " + index + " \"Hello \""));
            onFx(() -> null);
            assertEquals("Hello ", onFx(field::getText), "each character is typed where the keyboard is, the space at the end too");
            assertEquals("typed 5 characters", send(port, "type " + index + " there"));
            assertEquals("pressed BACK_SPACE", send(port, "key " + index + " BACK_SPACE"));
            onFx(() -> null);
            assertEquals("Hello ther", onFx(field::getText), "a key pressed does what the key does there");

            assertEquals("pressed LEFT with shift, alt", send(port, "key " + index + " LEFT shift alt"));
            assertEquals("pressed Z with shortcut", send(port, "key " + index + " Z shortcut"));
            onFx(() -> null);
            assertEquals(List.of("BACK_SPACE", "LEFT shift alt", "Z shortcut"), onFx(() -> List.copyOf(heard)),
                    "the keys named are held down, the shortcut key being the platform's own");
            assertTrue(send(port, "key " + index + " Z command").startsWith("ERROR"), "a word that names no modifier key is refused");
        } finally {
            server.close();
            onFx(() -> {
                stage.close();
                return null;
            });
        }
    }

    @Test
    void aMenuBarsCommandIsDoneByNameAndAWindowIsListedWithWhereItIs() throws Exception {
        AtomicReference<String> chosen = new AtomicReference<>("");
        Stage stage = onFx(() -> {
            MenuItem left = new MenuItem("Left");
            left.setOnAction(_ -> chosen.set("Left"));
            Menu moveAndResize = new Menu("Move & Resize", null, new MenuItem("Halves"), left);
            MenuBar menuBar = new MenuBar(new Menu("File", null, new MenuItem("Close Window")),
                    new Menu("Window", null, new MenuItem("Minimize"), moveAndResize));
            Stage made = new Stage();
            made.setTitle("driver menu window");
            made.setScene(new Scene(new VBox(menuBar, new Label("below the menus")), 320, 160));
            made.setX(140);
            made.setY(90);
            made.show();
            return made;
        });
        ServerSocket server = UiDriver.listen(freePort());
        Thread thread = new Thread(() -> UiDriver.serve(server), "ui-driver-test");
        thread.setDaemon(true);
        thread.start();
        try {
            int port = server.getLocalPort();
            String windows = send(port, "windows");
            String row = windows.lines().filter(line -> line.contains("'driver menu window'")).findFirst()
                    .orElseThrow(() -> new AssertionError("the window is not listed: " + windows));
            assertTrue(row.endsWith(" at 140,90"), row);
            String index = row.substring(0, row.indexOf(':'));

            // A command in a submenu of one of the bar's menus, by its name alone.
            assertEquals("fired menu item Left", send(port, "menu " + index + " .menu-bar Left"));
            onFx(() -> null);
            assertEquals("Left", chosen.get());
            assertEquals("ERROR no menu item Sideways", send(port, "menu " + index + " .menu-bar Sideways"));
        } finally {
            server.close();
            onFx(() -> {
                stage.close();
                return null;
            });
        }
    }

    /** One command to the driver, and its reply without the line that ends it. */
    @Test
    void aFileIsDroppedOnANodeAsAPersonDropsOne(@TempDir Path folder) throws Exception {
        Path file = Files.writeString(folder.resolve("dropped.adoc"), "= A document\n");
        Label taken = onFx(() -> new Label("nothing dropped"));
        Stage stage = onFx(() -> {
            VBox area = new VBox(new Label("Drop a file here"));
            area.setId("dropArea");
            area.setMinSize(300, 160);
            area.setOnDragOver(event -> {
                if (event.getDragboard().hasFiles()) {
                    event.acceptTransferModes(TransferMode.COPY);
                }
                event.consume();
            });
            area.setOnDragDropped(event -> {
                taken.setText(event.getDragboard().getFiles().getFirst().getName());
                event.setDropCompleted(true);
                event.consume();
            });
            Stage made = new Stage();
            made.setTitle("driver drop test window");
            made.setScene(new Scene(new VBox(area, taken), 320, 220));
            made.show();
            return made;
        });
        ServerSocket server = UiDriver.listen(freePort());
        Thread thread = new Thread(() -> UiDriver.serve(server), "ui-driver-test");
        thread.setDaemon(true);
        thread.start();
        try {
            int port = server.getLocalPort();
            String windows = send(port, "windows");
            String row = windows.lines().filter(line -> line.contains("'driver drop test window'")).findFirst()
                    .orElseThrow(() -> new AssertionError("the window is not listed: " + windows));
            String index = row.substring(0, row.indexOf(':'));

            Path missing = folder.resolve("missing.adoc");
            assertEquals("ERROR no file " + missing, send(port, "drop-file " + index + " #dropArea " + missing));
            assertEquals("nothing dropped", onFx(taken::getText));

            assertEquals("dropped dropped.adoc on VBox", send(port, "drop-file " + index + " #dropArea " + file));
            onFx(() -> null);
            assertEquals("dropped.adoc", onFx(taken::getText), "the node was given the file");
        } finally {
            server.close();
            onFx(() -> {
                stage.close();
                return null;
            });
        }
        thread.join(TimeUnit.SECONDS.toMillis(10));
        assertFalse(thread.isAlive(), "closing the socket ends the driver");
    }

    private static String send(int port, String command) throws IOException {
        try (Socket socket = new Socket(InetAddress.getLoopbackAddress(), port);
             PrintWriter out = new PrintWriter(socket.getOutputStream(), true, StandardCharsets.UTF_8);
             BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))) {
            out.println(command);
            StringBuilder reply = new StringBuilder();
            String line;
            while ((line = in.readLine()) != null && !line.equals("<<END>>")) {
                reply.append(reply.isEmpty() ? "" : "\n").append(line);
            }
            return reply.toString();
        }
    }

    /** A port no program has now: the operating system chooses it, as the dashboard asks it to. */
    private static int freePort() throws IOException {
        try (ServerSocket chosen = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            return chosen.getLocalPort();
        }
    }

    private static long driverThreads() {
        return Thread.getAllStackTraces().keySet().stream()
                .filter(thread -> thread.getName().equals(UiDriver.THREAD_NAME)).count();
    }

    private static <T> T onFx(Supplier<T> work) {
        CompletableFuture<T> done = new CompletableFuture<>();
        Platform.runLater(() -> {
            try {
                done.complete(work.get());
            } catch (Throwable thrown) {
                done.completeExceptionally(thrown);
            }
        });
        try {
            return done.get(20, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }
}
