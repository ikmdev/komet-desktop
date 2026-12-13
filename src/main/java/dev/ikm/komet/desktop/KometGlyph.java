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

import javafx.scene.Node;
import javafx.scene.paint.Color;
import network.ike.desktop.Glyph;
import network.ike.desktop.StandardGlyph;
import org.kordamp.ikonli.Ikon;
import org.kordamp.ikonli.unicons.UniconsLine;

/**
 * The picture beside each of Komet's own commands in its menus, as the menus of macOS have one beside each
 * of theirs. The commands every IKE desktop application has take theirs from {@link StandardGlyph}; these
 * are for the commands only Komet has, from the same Unicons line set, so the two look alike.
 */
enum KometGlyph implements Glyph {

    // View
    LANDING_PAGE(UniconsLine.ESTATE),
    CLASSIC_KOMET(UniconsLine.WINDOW),
    RESOURCE_USAGE(UniconsLine.TACHOMETER_FAST),
    WARNINGS(UniconsLine.EXCLAMATION_TRIANGLE),
    STORAGE(UniconsLine.DATABASE),

    // Tools
    VALIDATE(UniconsLine.CHECK_CIRCLE),
    SUMMARIZE(UniconsLine.LIST_UL),
    INSPECT(UniconsLine.SEARCH),
    VERIFY(UniconsLine.SHIELD_CHECK),
    EXPAND(UniconsLine.EXPAND_ARROWS_ALT),
    COMPACT(UniconsLine.COMPRESS_ARROWS),
    UPGRADE(UniconsLine.ARROW_CIRCLE_UP),
    ANALYZE(UniconsLine.ANALYSIS),

    // Exchange
    INFO(UniconsLine.INFO_CIRCLE),
    PULL(UniconsLine.ARROW_CIRCLE_DOWN),
    SYNC(UniconsLine.SYNC),

    // Help
    HELP_BOOK(UniconsLine.BOOK_OPEN);

    /** The icon as the library draws one, in the size and colour of the standard glyphs. */
    private final Glyph drawn;

    KometGlyph(Ikon ikon) {
        this.drawn = Glyph.of(name(), ikon);
    }

    @Override
    public Node draw(Color color) {
        return drawn.draw(color);
    }
}
