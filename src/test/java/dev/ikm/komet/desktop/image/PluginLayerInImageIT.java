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
package dev.ikm.komet.desktop.image;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The plugins Komet ships, loaded where Komet loads them: in the jlinked image, as one module
 * layer over the image's own modules. Each plugin's tests run on Maven's paths, which hold none of
 * the image's modules, so a plugin set that cannot load beside them passes every one of those
 * tests; Komet then logs the failure and starts with no plugin at all. That happened when
 * AsciidoctorJ 4's jars, automatic modules, came into {@code plugins/} (IKE-Network/ike-issues#1439).
 * This test has the image's own {@code java} run {@link PluginLayerProbe} on the image's
 * {@code plugins/} folder and reads back what it reports.
 *
 * <p>The probe runs with every module of the image resolved, which are the modules Komet's
 * launcher resolves, the image being linked from Komet's module and what it needs. The image is the
 * one {@code package} builds, at {@code target/kometRuntimeImage}; the {@code komet.image.directory}
 * system property names another. The test fails, rather than being skipped, when there is no image.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PluginLayerInImageIT {

    private static final String IMAGE_PROPERTY = "komet.image.directory";

    private final Map<String, String> outcomes = new HashMap<>();
    private String output = "";
    private boolean kourierStaged;

    @BeforeAll
    void runTheProbeInTheImage(@TempDir Path scratch) throws Exception {
        Path image = Path.of(System.getProperty(IMAGE_PROPERTY, "target/kometRuntimeImage")).toAbsolutePath();
        Path java = Stream.of("java", "java.exe")
                .map(image.resolve("bin")::resolve)
                .filter(Files::isRegularFile)
                .findFirst()
                .orElse(null);
        assertNotNull(java, () -> "No jlinked Komet image at " + image
                + ". The package phase of komet-desktop builds it; this test runs after that phase.");

        try (Stream<Path> jars = Files.list(image.resolve("plugins"))) {
            kourierStaged = jars.anyMatch(jar -> jar.getFileName().toString().startsWith("komet-kourier-plugin-"));
        }

        Path classPath = probeClassesAlone(scratch.resolve("classes"));
        // Komet copies the plugin jars to a temporary folder before it reads them: this test's own
        Path temporary = Files.createDirectories(scratch.resolve("tmp"));
        Path log = scratch.resolve("probe-output.txt");
        Process probe = new ProcessBuilder(List.of(java.toString(),
                "--enable-preview", "--add-modules", "ALL-SYSTEM",
                "-Djava.io.tmpdir=" + temporary,
                "-cp", classPath.toString(), PluginLayerProbe.class.getName(),
                image.resolve("plugins").toString()))
                .directory(scratch.toFile())
                .redirectErrorStream(true)
                .redirectOutput(log.toFile())
                .start();
        boolean ended = probe.waitFor(2, TimeUnit.MINUTES);
        if (!ended) {
            probe.destroyForcibly().waitFor();
        }
        output = Files.readString(log);
        assertTrue(ended, () -> "The probe did not end within two minutes. Its output:\n" + output);

        for (String line : output.lines().toList()) {
            String[] fields = line.split("\t", 4);
            if (fields.length == 4 && fields[0].equals(PluginLayerProbe.RESULT)) {
                outcomes.put(fields[1], fields[2] + " " + fields[3]);
            }
        }
    }

    @Test
    void everyJarInPluginsDeclaresItsModule() {
        assertPassed(PluginLayerProbe.EVERY_PLUGIN_JAR_IS_A_MODULE);
    }

    @Test
    void kometDefinesItsPluginLayerFromThePluginsFolder() {
        assertPassed(PluginLayerProbe.PLUGIN_LAYER_DEFINED);
    }

    @Test
    void theStampedDocumentPluginIsLoadedInThePluginLayer() {
        assertPassed(PluginLayerProbe.STAMPED_DOCUMENT_IN_LAYER);
    }

    @Test
    void semanticLineBreaksRunWithAsciidoctorInThePluginLayer() {
        assertPassed(PluginLayerProbe.LINE_BREAKS_IN_LAYER);
    }

    @Test
    void theImportDatasetDialogFindsTheImportOfIkeDocuments() {
        assertPassed(PluginLayerProbe.DOCUMENT_IMPORT_FOUND);
    }

    /**
     * The Kourier card is staged only by the {@code kourier} profile (IKE-Network/ike-issues#1506).
     * An image with its plugin jar must list the card; an image without the jar must have none of
     * the plugin's modules.
     */
    @Test
    void theKourierCardIsListedInAnImageItsPluginIsStagedInto() {
        assertPassed(PluginLayerProbe.KOURIER_CARD_IN_LAYER);
        String outcome = outcomes.get(PluginLayerProbe.KOURIER_CARD_IN_LAYER);
        assertEquals(!kourierStaged, outcome.contains(PluginLayerProbe.KOURIER_NOT_STAGED),
                () -> "plugins/ " + (kourierStaged ? "has" : "has no") + " komet-kourier-plugin jar, and the probe says: "
                        + outcome);
    }

    private void assertPassed(String probeCase) {
        String outcome = outcomes.get(probeCase);
        assertNotNull(outcome, () -> "The probe reported nothing for " + probeCase + ". Its output:\n" + output);
        assertTrue(outcome.startsWith(PluginLayerProbe.PASS),
                () -> probeCase + ": " + outcome + "\nThe probe's whole output:\n" + output);
    }

    /**
     * Copies the probe's class files, and no others, to a class path of their own, so nothing
     * else this module's tests bring along is there for the image to read.
     */
    private static Path probeClassesAlone(Path classPath) throws IOException, URISyntaxException {
        Class<?> probe = PluginLayerProbe.class;
        Path packagePath = Path.of(probe.getPackageName().replace('.', '/'));
        Path compiled = Path.of(probe.getProtectionDomain().getCodeSource().getLocation().toURI())
                .resolve(packagePath);
        Path target = Files.createDirectories(classPath.resolve(packagePath));
        try (Stream<Path> files = Files.list(compiled)) {
            for (Path file : files.toList()) {
                String name = file.getFileName().toString();
                if (name.startsWith(probe.getSimpleName()) && name.endsWith(".class")) {
                    Files.copy(file, target.resolve(name));
                }
            }
        }
        return classPath;
    }
}
