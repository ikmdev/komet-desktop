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
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.impl.Log4jLogEvent;
import org.apache.logging.log4j.message.SimpleMessage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The warnings and errors kept for a problem report. The events are made here and handed to the appender, so
 * the test logs no warning of its own.
 */
class RecentWarningsTest {

    private static final long AT = ZonedDateTime.of(2026, 12, 13, 10, 41, 2, 0, ZoneId.systemDefault())
            .toInstant().toEpochMilli();

    @AfterEach
    void forget() {
        RecentWarnings.forget();
    }

    @Test
    void aWarningIsALineWithItsTimeLevelLoggerAndMessage() {
        String line = RecentWarnings.line(Log4jLogEvent.newBuilder().setLevel(Level.WARN)
                .setLoggerName("dev.ikm.komet.search.SearchController").setTimeMillis(AT)
                .setMessage(new SimpleMessage("No results for the query\nsecond line")).build());
        assertEquals("10:41:02 WARN SearchController - No results for the query second line", line);
    }

    @Test
    void anErrorAddsTheFirstLineOfWhatWasThrownAndALongMessageIsCut() {
        String line = RecentWarnings.line(Log4jLogEvent.newBuilder().setLevel(Level.ERROR)
                .setLoggerName("Store").setTimeMillis(AT)
                .setMessage(new SimpleMessage("x".repeat(RecentWarnings.LONGEST + 10)))
                .setThrown(new IOException("Could not open the store\nat a place")).build());
        assertEquals("10:41:02 ERROR Store - " + "x".repeat(RecentWarnings.LONGEST)
                + "… (java.io.IOException: Could not open the store)", line);
    }

    @Test
    void onlyTheNewestLinesAreKept() {
        for (int i = 1; i <= RecentWarnings.KEPT + 5; i++) {
            RecentWarnings.keep("line " + i);
        }
        List<String> kept = RecentWarnings.lines();
        assertEquals(RecentWarnings.KEPT, kept.size());
        assertEquals("line 6", kept.getFirst());
        assertEquals("line " + (RecentWarnings.KEPT + 5), kept.getLast());
    }

    @Test
    void installingKeepsWarningsFromTheRootLoggerOnceHoweverOftenItIsCalled() {
        RecentWarnings.install();
        RecentWarnings.install();
        LoggerContext context = (LoggerContext) LogManager.getContext(false);
        assertNotNull(context.getConfiguration().getAppender(RecentWarnings.NAME));
        assertEquals(1, context.getConfiguration().getRootLogger().getAppenders().keySet().stream()
                .filter(RecentWarnings.NAME::equals).count());
    }
}
