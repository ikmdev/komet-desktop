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

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.Filter;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.Property;
import org.apache.logging.log4j.core.filter.ThresholdFilter;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

/**
 * The warnings and errors Komet logged in this run, the latest last, for a problem report: Report a Problem…
 * offers to add them, and the person chooses. Only the newest {@value #KEPT} are kept, each on a line, with the
 * first line of what was thrown; nothing is written anywhere.
 */
final class RecentWarnings extends AbstractAppender {

    /** The appender's name in log4j's configuration. */
    static final String NAME = "komet-recent-warnings";

    /** How many lines are kept. */
    static final int KEPT = 40;

    /** The longest a message is kept, in characters. */
    static final int LONGEST = 400;

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final Deque<String> LINES = new ArrayDeque<>();
    private static boolean listening;

    private RecentWarnings() {
        super(NAME, ThresholdFilter.createFilter(Level.WARN, Filter.Result.ACCEPT, Filter.Result.DENY), null, true,
                Property.EMPTY_ARRAY);
    }

    /**
     * Starts keeping the warnings and errors logged from now on, and keeps on when log4j is configured again.
     * Called once log4j has its configuration; calling it again does nothing more.
     */
    static synchronized void install() {
        if (!(LogManager.getContext(false) instanceof LoggerContext context)) {
            return;
        }
        addTo(context);
        if (!listening) {
            listening = true;
            context.addPropertyChangeListener(change -> {
                if (LoggerContext.PROPERTY_CONFIG.equals(change.getPropertyName())) {
                    addTo(context);
                }
            });
        }
    }

    private static synchronized void addTo(LoggerContext context) {
        Configuration configuration = context.getConfiguration();
        if (configuration.getAppender(NAME) != null) {
            return;
        }
        RecentWarnings appender = new RecentWarnings();
        appender.start();
        configuration.addAppender(appender);
        configuration.getRootLogger().addAppender(appender, Level.WARN, null);
        context.updateLoggers();
    }

    /** @return the warnings and errors kept, the latest last */
    static List<String> lines() {
        synchronized (LINES) {
            return List.copyOf(LINES);
        }
    }

    @Override
    public void append(LogEvent event) {
        keep(line(event));
    }

    /** Keeps a line, dropping the oldest past {@value #KEPT}. */
    static void keep(String line) {
        synchronized (LINES) {
            LINES.addLast(line);
            while (LINES.size() > KEPT) {
                LINES.removeFirst();
            }
        }
    }

    /** Forgets every line, for a test. */
    static void forget() {
        synchronized (LINES) {
            LINES.clear();
        }
    }

    /**
     * An event as a line: its time, its level, the last part of its logger's name and its message, then the first
     * line of what was thrown.
     *
     * @param event the event
     * @return the line
     */
    static String line(LogEvent event) {
        String logger = event.getLoggerName() == null ? "" : event.getLoggerName();
        String message = event.getMessage() == null ? "" : event.getMessage().getFormattedMessage();
        message = message.strip().replace('\n', ' ');
        if (message.length() > LONGEST) {
            message = message.substring(0, LONGEST) + "…";
        }
        StringBuilder line = new StringBuilder()
                .append(TIME.format(Instant.ofEpochMilli(event.getTimeMillis()).atZone(ZoneId.systemDefault())))
                .append(' ').append(event.getLevel())
                .append(' ').append(logger.substring(logger.lastIndexOf('.') + 1))
                .append(" - ").append(message);
        Throwable thrown = event.getThrown();
        if (thrown != null) {
            String what = thrown.getMessage() == null ? "" : ": " + thrown.getMessage().strip().lines().findFirst().orElse("");
            line.append(" (").append(thrown.getClass().getName()).append(what).append(')');
        }
        return line.toString();
    }
}
