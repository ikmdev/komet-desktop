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

import dev.ikm.komet.framework.KometVersion;
import network.ike.desktop.reports.ReportSettings;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * What a problem report from Komet says about the Komet it was sent from, and where it goes: the IKE Network's
 * issues on GitHub, labeled {@code from:komet}, through the {@code komet-report.yml} template.
 *
 * <p>A report says which Komet it is, on which system and Java, and which plugins it loaded. It never names the
 * knowledge base or its folder, who Komet is open as, or the files it runs from: those can be private.
 */
final class KometReports {

    /** The label of a report from Komet. */
    static final String LABEL = "from:komet";

    /** The issue template of a report from Komet. */
    static final String TEMPLATE = "komet-report.yml";

    private KometReports() {
    }

    /**
     * Where Komet's reports go and what they say about it.
     *
     * @param plugins the folder of Komet's plugins, if it has one
     * @return the settings
     */
    static ReportSettings settings(Supplier<Path> plugins) {
        return ReportSettings.of(ReportSettings.IKE_ISSUES, ReportSettings.IKE_REPORTS_APP,
                        new ReportSettings.Subject("Komet", LABEL, TEMPLATE, () -> facts(KometVersion.current(), plugins.get())))
                .withRecentLog(RecentWarnings::lines);
    }

    /**
     * The facts, as lines.
     *
     * @param komet   the Komet that is running
     * @param plugins the folder of its plugins; may be {@code null}
     * @return the facts
     */
    static String facts(KometVersion komet, Path plugins) {
        StringBuilder facts = new StringBuilder();
        if (komet.known()) {
            facts.append("Komet ").append(komet.version())
                    .append(komet.builtAt().isBlank() ? "" : ", built " + komet.builtAt()).append('\n');
        } else {
            facts.append("Komet, a development version that recorded no version\n");
        }
        facts.append(System.getProperty("os.name", "")).append(' ').append(System.getProperty("os.version", ""))
                .append(" on ").append(System.getProperty("os.arch", "")).append('\n');
        facts.append("Java ").append(System.getProperty("java.runtime.version", System.getProperty("java.version", "")));
        String javafx = System.getProperty("javafx.runtime.version", "");
        if (!javafx.isBlank()) {
            facts.append(", JavaFX ").append(javafx);
        }
        facts.append('\n');
        List<String> loaded = plugins(plugins);
        facts.append(loaded.isEmpty() ? "No plugins" : "Plugins: " + String.join(", ", loaded));
        return facts.toString();
    }

    /** The plugins in a folder, by file name without {@code .jar}: each names a plugin and its version. */
    static List<String> plugins(Path folder) {
        if (folder == null || !Files.isDirectory(folder)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(folder)) {
            return files.map(file -> file.getFileName().toString())
                    .filter(name -> name.endsWith(".jar"))
                    .map(name -> name.substring(0, name.length() - ".jar".length()))
                    .sorted()
                    .toList();
        } catch (IOException unreadable) {
            return List.of();
        }
    }
}
