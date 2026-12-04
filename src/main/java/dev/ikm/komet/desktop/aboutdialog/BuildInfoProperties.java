package dev.ikm.komet.desktop.aboutdialog;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.Properties;

/**
 * What the build recorded about this Komet, read from {@code buildInfo.properties}. The build
 * fills that file in as it copies it: the application's own Maven version, and the build
 * clock's version and time, which the {@code ike:jpackage-props} goal sets before the
 * resources are copied. A Komet started from a development tree that did not run that goal
 * has the placeholders still in the file; a value with a placeholder in it is taken as not
 * recorded.
 */
public class BuildInfoProperties extends Properties {

    private static final Logger LOG = LoggerFactory.getLogger(BuildInfoProperties.class);

    public static final String PROPERTY_FILENMAME = "/buildInfo.properties";
    public static final String MAVERN_VERSION_PROP = "mavenVersion";
    public static final String BUILD_VERSION_PROP = "buildVersion";
    /** The day the application was built, in UTC, as {@code 2026-12-04}. */
    public static final String BUILD_DATE_PROP = "buildDate";
    /** The time of day the application was built, in UTC, as hours and minutes in one number: {@code 1821}, or {@code 5} for 00:05. */
    public static final String BUILD_HHMM_PROP = "buildHhmm";

    public BuildInfoProperties() {
        try {
            super.load(BuildInfoProperties.class.getResourceAsStream(PROPERTY_FILENMAME));
        } catch (IOException e) {
            LOG.error("IOException loading properties", e);
        }
    }

    public String getMavenVersion() {
        return getProperty(MAVERN_VERSION_PROP);
    }

    public String getBuildVersion() {
        return getProperty(BUILD_VERSION_PROP);
    }

    /**
     * When the application was built.
     *
     * @return {@link #builtAt()}
     */
    public String getBuildTime() {
        return builtAt();
    }

    /**
     * The version this Komet is: the one a person installs it as and reports a fault against.
     *
     * @return the version, or blank when the build recorded none
     */
    public String version() {
        return version(getMavenVersion(), getBuildVersion());
    }

    /**
     * When this Komet was built.
     *
     * @return the day and time in UTC, as {@code 2026-12-04 18:21 UTC}, or blank when not recorded
     */
    public String builtAt() {
        return builtAt(getProperty(BUILD_DATE_PROP), getProperty(BUILD_HHMM_PROP));
    }

    /**
     * The version of a Komet, from what its build recorded. A released Komet is the version it
     * was released as. A development build has no version of its own to go by, a
     * {@code -SNAPSHOT} one, so it is the version its build clock gave it, which is also what
     * its installer is named with and what the IKE Dashboard installs it as.
     *
     * @param mavenVersion the application's Maven version; may be {@code null} or not recorded
     * @param buildVersion the build clock's version, as {@code 26.1204.1821}; may be {@code null} or not recorded
     * @return the version, or blank when neither is recorded
     */
    static String version(String mavenVersion, String buildVersion) {
        boolean released = recorded(mavenVersion) && !mavenVersion.strip().endsWith("-SNAPSHOT");
        if (released) {
            return mavenVersion.strip();
        }
        if (recorded(buildVersion)) {
            return buildVersion.strip();
        }
        return recorded(mavenVersion) ? mavenVersion.strip() : "";
    }

    /**
     * When a Komet was built, from what its build recorded.
     *
     * @param date the day in UTC, as {@code 2026-12-04}; may be {@code null} or not recorded
     * @param hhmm the time of day in UTC as one number of hours and minutes, without leading zeros; may be {@code null} or not recorded
     * @return the day and time, as {@code 2026-12-04 18:21 UTC}; the day alone when the time is not a number; blank when the day is not recorded
     */
    static String builtAt(String date, String hhmm) {
        if (!recorded(date)) {
            return "";
        }
        if (recorded(hhmm)) {
            try {
                int time = Integer.parseInt(hhmm.strip());
                if (time >= 0 && time < 2400 && time % 100 < 60) {
                    return "%s %02d:%02d UTC".formatted(date.strip(), time / 100, time % 100);
                }
            } catch (NumberFormatException e) {
                // not a time: the day alone
            }
        }
        return date.strip();
    }

    /** Whether the build filled a value in: not missing, not blank, and with no placeholder left in it. */
    private static boolean recorded(String value) {
        return value != null && !value.isBlank() && !value.contains("${");
    }

}
