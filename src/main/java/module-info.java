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

import dev.ikm.komet.framework.KometNodeFactory;
import dev.ikm.komet.framework.concurrent.TaskListsService;
import dev.ikm.tinkar.events.DefaultEvtBus;
import dev.ikm.tinkar.common.service.DataServiceController;
import dev.ikm.tinkar.common.service.DefaultDescriptionForNidService;
import dev.ikm.tinkar.common.service.PublicIdService;
import dev.ikm.tinkar.entity.ChangeSetWriterService;
import dev.ikm.tinkar.entity.EntityService;
import dev.ikm.tinkar.entity.StampService;

module dev.ikm.komet.desktop {

    exports dev.ikm.komet.desktop;
    exports dev.ikm.komet.desktop.util;
    opens dev.ikm.komet.desktop to javafx.fxml;
    opens dev.ikm.komet.desktop.aboutdialog to javafx.fxml;
    opens dev.ikm.komet.desktop.datasource.maven to javafx.fxml;
    requires java.net.http;
    requires java.xml;

    // TODO Not happy that I have to specify these here... Can't dynamically add modules?
    requires dev.ikm.tinkar.provider.spinedarray64;
    // dev.ikm.rocks.engine removed: loaded via plugin layer (see IkeServiceManager).
    // This is the first real-world test of the plugin system — rocks-kb-engine
    // stays as an <artifactItem> staged into plugins/, not as a compile dep.
    requires com.sun.jna;
    //requires com.sun.jna.platform;
    requires dev.ikm.rocksdb.jpms;
    // End not happy...

    // JPro related modules
    requires jpro.webapi;
    requires one.jpro.platform.auth.core;
    requires one.jpro.platform.file;
    requires one.jpro.platform.utils;

    // Markdown viewer for diagnostic reports — JavaFX 26 incubator RichTextArea
    // driven by a flexmark AST. Replaces the previous JPro mdfx dependency,
    // which transitively required javafx.web via jpro-youtube.
    requires jfx.incubator.richtext;
    requires org.commonmark;
    requires org.commonmark.ext.gfm.tables;
    requires org.commonmark.ext.gfm.strikethrough;
    requires dev.ikm.markdown.attributes;
    requires java.desktop;
    opens jpro.html;

    requires javafx.controls;
    // The UI driver takes a picture of a window through SwingFXUtils. It loads nothing of this
    // module unless a launch gives it a port (dev.ikm.komet.desktop.driver.UiDriver).
    requires javafx.swing;
    requires javafx.fxml;
    requires fr.brouillard.oss.cssfx;
    requires org.carlfx.cognitive;

    requires org.controlsfx.controls;
    requires dev.ikm.tinkar.provider.changeset;
    requires dev.ikm.komet.classification;
    requires dev.ikm.komet.details;
    requires dev.ikm.komet.builder;
    requires dev.ikm.komet.framework;
    requires dev.ikm.komet.kview;
    requires dev.ikm.komet.kleditorapp;
    requires dev.ikm.komet.artifact;
    requires dev.ikm.komet.executor;
    requires dev.ikm.komet.list;
    requires dev.ikm.komet.navigator;
    requires dev.ikm.komet.preferences;
    requires dev.ikm.komet.pluginresolver;
    requires dev.ikm.komet.progress;
    requires dev.ikm.komet.search;
    requires dev.ikm.tinkar.provider.search;
    requires org.apache.lucene.core;
    requires dev.ikm.tinkar.common;
    requires dev.ikm.tinkar.entity;
    requires dev.ikm.tinkar.importer;
    requires dev.ikm.tinkar.provider.entity;
    requires dev.ikm.tinkar.terms;
    // The standard menus, their glyphs, the Window menu and the macOS app menu (IKE-Network/ike-desktop).
    requires network.ike.desktop;
    requires org.kordamp.ikonli.core;
    requires org.kordamp.ikonli.javafx;
    requires org.kordamp.ikonli.unicons;
    requires jdk.jdwp.agent;
    requires transitive dev.ikm.komet.rules;
    requires jdk.management;
    requires dev.ikm.tinkar.reasoner.service;
    requires dev.ikm.jpms.jgit;

    // Logging related modules
    requires org.apache.logging.log4j;       // log4j-api
    requires org.apache.logging.log4j.core;
    requires org.apache.logging.log4j.slf4j2.impl;
    // JUL → log4j2 bridge (ike-issues#627): routes java.util.logging (Evrete engine,
    // org.evrete.*) into log4j2. Required so jlink includes it; activated at launch via
    // -Djava.util.logging.manager=org.apache.logging.log4j.jul.LogManager.
    requires org.apache.logging.log4j.jul;
    requires javafx.graphics;
    //requires org.scenicview.scenicview;

    // The journal sidebar's Warnings and Errors tray.
    provides dev.ikm.komet.layout.tray.KlSidebarTrayProvider
            with dev.ikm.komet.desktop.alerts.WarningsAndErrorsTrayProvider;
    provides dev.ikm.tinkar.common.service.ServiceLifecycle
            with dev.ikm.komet.desktop.MigrationRelaunchLifecycle;
    // Using Komet, the user guide's book the Help menu lists and every card's help opens.
    provides dev.ikm.komet.layout.help.KlHelpProvider
            with dev.ikm.komet.desktop.UsingKomet;

    uses DataServiceController;
    uses DefaultDescriptionForNidService;
    uses EntityService;
    uses KometNodeFactory;
    uses PublicIdService;
    uses StampService;
    uses TaskListsService;
    uses DefaultEvtBus;
    uses ChangeSetWriterService;

    // For ScenicView...
    //requires org.scenicview.scenicview;
}