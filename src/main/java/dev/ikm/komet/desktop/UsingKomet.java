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
import dev.ikm.komet.layout.help.KlResourceHelpProvider;

/**
 * <em>Using Komet</em>, the book of the IKE user guide that the Help menu lists and that every card's help
 * opens. Its topics are written in the user guide (IKE-Network/ike-user-guide), never here: the build unpacks
 * the released book, {@code network.ike.guides:using-komet} with the {@code komet-help} classifier, into this
 * module's own classes under {@code META-INF/komet-help/using-komet/}, where this book reads them.
 * <p>
 * Unpacked rather than a dependency: a jar with no classes would be an automatic module, which jlink refuses,
 * and Komet's runtime is linked.
 */
public final class UsingKomet extends KlResourceHelpProvider {

    /** The book's title, which its Help command and its window carry. */
    public static final String TITLE = "Using Komet";

    /** Creates the book; called by the service loader. */
    public UsingKomet() {
        super(KlHelp.USING_KOMET, TITLE);
    }
}
