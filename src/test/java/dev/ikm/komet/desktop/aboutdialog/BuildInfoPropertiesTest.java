package dev.ikm.komet.desktop.aboutdialog;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * Which version a Komet says it is, and when it says it was built, from what its build
 * recorded. Until 2026-12-04 the file named the parent POM's version and two properties no
 * build set, so an installed Komet logged "Komet version: 230" and a build time of
 * {@code ${build.time}}.
 */
class BuildInfoPropertiesTest {

    @Test
    void aDevelopmentBuildIsTheVersionItsBuildClockGaveIt() {
        assertEquals("26.1204.1821", BuildInfoProperties.version("3.0.6-SNAPSHOT", "26.1204.1821"));
        assertEquals("26.1204.1821", BuildInfoProperties.version("3.0.6-assistant-about-komet-SNAPSHOT", " 26.1204.1821 "));
    }

    @Test
    void aReleasedBuildIsTheVersionItWasReleasedAs() {
        assertEquals("3.0.6", BuildInfoProperties.version("3.0.6", "26.1204.1821"));
    }

    @Test
    void aPlaceholderLeftInTheFileIsNotAVersion() {
        // a Komet run from a development tree whose build never set the build clock's properties
        assertEquals("3.0.6-SNAPSHOT", BuildInfoProperties.version("3.0.6-SNAPSHOT", "${build.year}.${build.monthday}.${build.hhmm}"));
        assertEquals("", BuildInfoProperties.version("${project.version}", "${build.year}.${build.monthday}.${build.hhmm}"));
        assertEquals("", BuildInfoProperties.version(null, null));
        assertEquals("", BuildInfoProperties.version(" ", ""));
    }

    @Test
    void theBuildTimeIsADayAndATimeInUtc() {
        assertEquals("2026-12-04 18:21 UTC", BuildInfoProperties.builtAt("2026-12-04", "1821"));
        // the build clock writes the time as one number, so the early hours have no leading zeros
        assertEquals("2026-12-04 00:05 UTC", BuildInfoProperties.builtAt("2026-12-04", "5"));
        assertEquals("2026-12-04 09:00 UTC", BuildInfoProperties.builtAt("2026-12-04", "900"));
    }

    @Test
    void aBuildTimeThatWasNotRecordedIsBlankOrTheDayAlone() {
        assertEquals("", BuildInfoProperties.builtAt("${build.display.date}", "${build.hhmm}"));
        assertEquals("", BuildInfoProperties.builtAt(null, "1821"));
        assertEquals("2026-12-04", BuildInfoProperties.builtAt("2026-12-04", "${build.hhmm}"));
        assertEquals("2026-12-04", BuildInfoProperties.builtAt("2026-12-04", "2475"));
        assertEquals("2026-12-04", BuildInfoProperties.builtAt("2026-12-04", "noon"));
    }

    @Test
    void theFileThisBuildWroteHasNoPlaceholderLeftInItsMavenVersion() {
        // the resources of this module are copied with the build's properties filled in
        String maven = new BuildInfoProperties().getMavenVersion();
        assertFalse(maven == null || maven.contains("${"), "mavenVersion as the build wrote it: " + maven);
    }
}
