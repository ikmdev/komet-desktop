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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What a problem report from Komet says about Komet, and where it goes. */
class KometReportsTest {

    @Test
    void theFactsNameKometTheSystemJavaAndThePlugins(@TempDir Path plugins) throws IOException {
        Files.createFile(plugins.resolve("komet-claude-plugin-26.1213.1500.jar"));
        Files.createFile(plugins.resolve("rocks-kb-engine-0.1.5.jar"));
        Files.createFile(plugins.resolve("README.txt"));
        String facts = KometReports.facts(new KometVersion("26.1213.1500", "2026-12-13 15:00 UTC"), plugins);
        List<String> lines = facts.lines().toList();
        assertEquals("Komet 26.1213.1500, built 2026-12-13 15:00 UTC", lines.get(0));
        assertTrue(lines.get(1).startsWith(System.getProperty("os.name")), lines.get(1));
        assertTrue(lines.get(2).startsWith("Java " + Runtime.version().feature()), lines.get(2));
        assertEquals("Plugins: komet-claude-plugin-26.1213.1500, rocks-kb-engine-0.1.5", lines.get(3));
        assertFalse(facts.contains(System.getProperty("user.home")), "no folder of the person's is named");
        assertFalse(facts.contains(plugins.toString()));
    }

    @Test
    void aDevelopmentKometSaysSoAndAKometWithoutPluginsToo() {
        String facts = KometReports.facts(new KometVersion("", ""), null);
        assertTrue(facts.startsWith("Komet, a development version that recorded no version\n"));
        assertTrue(facts.endsWith("No plugins"));
    }

    @Test
    void reportsGoToTheIkeNetworksIssuesLabeledFromKometWithRecentWarnings() {
        ReportSettings settings = KometReports.settings(() -> null);
        assertEquals(ReportSettings.IKE_ISSUES, settings.repository());
        assertEquals(1, settings.subjects().size());
        ReportSettings.Subject komet = settings.subjects().getFirst();
        assertEquals("Komet", komet.name());
        assertEquals("from:komet", komet.label());
        assertEquals("komet-report.yml", komet.template());
        RecentWarnings.keep("10:41:02 WARN Store - slow");
        try {
            assertEquals(List.of("10:41:02 WARN Store - slow"), settings.recentLog().get());
        } finally {
            RecentWarnings.forget();
        }
    }
}
