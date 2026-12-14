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

import dev.ikm.komet.layout.help.KlHelp;
import dev.ikm.komet.layout.help.KlHelpProvider;
import dev.ikm.komet.layout.help.KlResourceHelpProvider;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Using Komet, the user guide's book, as the build unpacks it into this module and Komet finds it. */
class UsingKometTest {

    private final UsingKomet book = new UsingKomet();

    @Test
    void theBookIsFoundAsAServiceByItsIdentifier() {
        assertEquals(KlHelp.USING_KOMET, book.bookId());
        assertEquals(List.of(UsingKomet.class), KlHelp.books().stream().map(Object::getClass).toList(),
                "the one book this module provides");
        assertTrue(KlHelp.book(KlHelp.USING_KOMET).isPresent());
    }

    @Test
    void everyTopicInItsContentsHasItsSourceAndATitle() {
        List<KlHelpProvider.Entry> contents = book.contents();
        assertFalse(contents.isEmpty(), "the unpacked book has its contents");
        assertEquals(1, contents.getFirst().depth(), "the contents begin at the top level");
        for (KlHelpProvider.Entry entry : contents) {
            String source = book.source(entry.topicId()).orElse("");
            assertTrue(entry.topicId().startsWith("komet-"), entry.topicId());
            assertEquals(KlResourceHelpProvider.documentTitle(source).orElse(""), entry.title(),
                    entry.topicId() + " is listed by its title");
            assertTrue(KlResourceHelpProvider.documentSummary(source).isPresent(), entry.topicId() + " says what it covers");
        }
    }

    @Test
    void everyPictureATopicShowsIsInTheBook() {
        Pattern image = Pattern.compile("(?m)^image::([^\\[]+)\\[");
        int pictures = 0;
        for (KlHelpProvider.Entry entry : book.contents()) {
            Matcher figure = image.matcher(book.source(entry.topicId()).orElse(""));
            while (figure.find()) {
                pictures++;
                String path = figure.group(1);
                assertTrue(path.startsWith("images/"), entry.topicId() + " names " + path + " within the book");
                assertTrue(book.resource(path).isPresent(), entry.topicId() + " shows " + path + ", which the book has");
            }
        }
        assertTrue(pictures > 0, "Using Komet shows pictures");
    }
}
