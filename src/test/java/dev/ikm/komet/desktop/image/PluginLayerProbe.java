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
package dev.ikm.komet.desktop.image;

import dev.ikm.tinkar.common.service.PluggableService;
import dev.ikm.tinkar.common.service.plugin.IkeServiceManager;

import java.lang.module.ModuleDescriptor;
import java.lang.module.ModuleFinder;
import java.lang.module.ModuleReference;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.ServiceLoader;

/**
 * The program {@link PluginLayerInImageIT} has the jlinked Komet image run. It loads the image's
 * {@code plugins/} folder as Komet does, through {@link IkeServiceManager#setPluginDirectory},
 * which resolves every jar there as one module layer over the boot layer. When that layer cannot
 * be defined Komet logs the error and runs without any plugin, so a plugin set that cannot load
 * shows only as missing cards; the tests of each plugin cannot see it, since they never meet the
 * image's own modules.
 *
 * <p>It runs as the only classes on the image's class path, as {@link RuleCompilationProbe} does,
 * and reports each case the same way: {@code BEGIN} and the case, then {@code RESULT}, the case,
 * {@code PASS} or {@code FAIL}, and a detail, separated by tabs. Its one argument is the
 * {@code plugins/} folder.
 */
public final class PluginLayerProbe {

    static final String BEGIN = "BEGIN";
    static final String RESULT = "RESULT";
    static final String PASS = "PASS";
    static final String FAIL = "FAIL";

    static final String EVERY_PLUGIN_JAR_IS_A_MODULE = "every-plugin-jar-is-a-module";
    static final String PLUGIN_LAYER_DEFINED = "plugin-layer-defined";
    static final String STAMPED_DOCUMENT_IN_LAYER = "stamped-document-in-layer";
    static final String LINE_BREAKS_IN_LAYER = "line-breaks-in-layer";
    static final String DOCUMENT_IMPORT_FOUND = "document-import-found";
    static final String KOURIER_CARD_IN_LAYER = "kourier-card-in-layer";

    /** What {@link #KOURIER_CARD_IN_LAYER} reports for an image the Kourier plugin is not staged into. */
    static final String KOURIER_NOT_STAGED = "not staged";

    /** A service the stamped document plugin provides, whose provider shows the plugin layer. */
    private static final String STORAGE_SERVICE = "dev.ikm.komet.layout.storage.KlStorageProvider";
    private static final String DOCUMENT_STORAGE = "network.ike.komet.document.DocumentStorage";
    /** The service the Import Dataset dialog asks for the kinds of file that plugins read, and the plugin's provider of it. */
    private static final String FILE_IMPORT_SERVICE = "dev.ikm.komet.layout.storage.KlFileImportProvider";
    private static final String DOCUMENT_FILE_IMPORT = "network.ike.komet.document.DocumentFileImport";
    private static final String LINE_BREAK_MODULE = "network.ike.docs.linebreak.asciidoctor";
    private static final List<String> ASCIIDOCTORJ_MODULES =
            List.of("org.asciidoctor.asciidoctorj.api", "org.asciidoctor.asciidoctorj.java");

    /** The Kourier plugin, the two Kourier modules its card shows, and the JSON library those require. */
    private static final String KOURIER_MODULE = "komet.kourier";
    private static final List<String> KOURIER_VIEW_MODULES = List.of("network.ike.kourier.plugin",
            "network.ike.kourier.curator.view", "tools.jackson.databind", "tools.jackson.core",
            "com.fasterxml.jackson.annotation");
    private static final String CARD_SERVICE = "dev.ikm.komet.layout_engine.host.KlCardProvider";
    private static final String KOURIER_CARD_PROVIDER = "network.ike.komet.kourier.KourierCard$Factory";

    private static ModuleLayer pluginLayer;

    private PluginLayerProbe() {
    }

    public static void main(String[] args) {
        Path plugins = Path.of(args[0]);
        report(EVERY_PLUGIN_JAR_IS_A_MODULE, () -> everyPluginJarIsAModule(plugins));
        report(PLUGIN_LAYER_DEFINED, () -> pluginLayerDefined(plugins));
        report(STAMPED_DOCUMENT_IN_LAYER, PluginLayerProbe::stampedDocumentInLayer);
        report(LINE_BREAKS_IN_LAYER, PluginLayerProbe::lineBreaksInLayer);
        report(DOCUMENT_IMPORT_FOUND, PluginLayerProbe::documentImportFound);
        report(KOURIER_CARD_IN_LAYER, PluginLayerProbe::kourierCardInLayer);
        // Does not wait for any thread a plugin left running.
        System.exit(0);
    }

    /**
     * Every jar in {@code plugins/} declares its module. An automatic module reads every module of
     * its layer and of the layers below, so it fails the whole layer as soon as any module is in
     * both the image and {@code plugins/}, as RocksDB, JNA and Lucene's analyzers are; a jar
     * without a descriptor is given one, as the {@code dev.ikm.jpms} jars and ike-docs'
     * AsciidoctorJ modules are.
     */
    private static String everyPluginJarIsAModule(Path plugins) {
        List<String> automatic = new ArrayList<>();
        int modules = 0;
        for (ModuleReference reference : ModuleFinder.of(plugins).findAll()) {
            modules++;
            ModuleDescriptor descriptor = reference.descriptor();
            if (descriptor.isAutomatic()) {
                automatic.add(descriptor.name() + " (" + reference.location().map(Object::toString).orElse("?") + ")");
            }
        }
        if (!automatic.isEmpty()) {
            throw new IllegalStateException("Automatic modules in plugins/: " + String.join(", ", automatic));
        }
        return modules + " modules, none automatic";
    }

    private static String pluginLayerDefined(Path plugins) {
        if (!Files.isDirectory(plugins)) {
            throw new IllegalStateException("No plugins folder at " + plugins);
        }
        IkeServiceManager.setPluginDirectory(plugins);
        return "defined from " + plugins;
    }

    private static String stampedDocumentInLayer() throws ClassNotFoundException {
        Class<?> service = Class.forName(STORAGE_SERVICE);
        ServiceLoader<?> loader = PluggableService.load(service);
        // The provider's type, which is not constructed: its layer is all that is wanted
        Class<?> storage = loader.stream()
                .map(ServiceLoader.Provider::type)
                .filter(type -> type.getName().equals(DOCUMENT_STORAGE))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No provider of " + STORAGE_SERVICE + " is "
                        + DOCUMENT_STORAGE + ": the stamped document plugin is not loaded"));
        pluginLayer = storage.getModule().getLayer();
        if (pluginLayer == null || pluginLayer == ModuleLayer.boot()) {
            throw new IllegalStateException(DOCUMENT_STORAGE + " is not in a plugin layer: " + storage.getModule());
        }
        return storage.getModule().getName() + " in a layer of " + pluginLayer.modules().size() + " modules";
    }

    /**
     * The stamped document's Semantic Line Breaks, run in the plugin layer: the one engine puts a
     * paragraph in the form, with Asciidoctor, on AsciidoctorJ 4's Java implementation, naming the
     * prose and confirming the render. The implementation looks up its registries through the
     * service loader, which in a layer only a module declaring those services may do.
     */
    private static String lineBreaksInLayer() throws Exception {
        if (pluginLayer == null) {
            throw new IllegalStateException("No plugin layer: see " + STAMPED_DOCUMENT_IN_LAYER);
        }
        for (String name : ASCIIDOCTORJ_MODULES) {
            Module module = pluginLayer.findModule(name)
                    .orElseThrow(() -> new IllegalStateException(name + " is not in the plugin layer"));
            if (module.getDescriptor().isAutomatic()) {
                throw new IllegalStateException(name + " is an automatic module");
            }
        }
        ClassLoader loader = pluginLayer.findLoader(LINE_BREAK_MODULE);
        Class<?> proseType = loader.loadClass("network.ike.docs.linebreak.asciidoctor.AsciidoctorProse");
        Class<?> authorityType = loader.loadClass("network.ike.docs.linebreak.ProseAuthority");
        Class<?> formType = loader.loadClass("network.ike.docs.linebreak.DocumentForm");

        List<String> lines = List.of(
                "= A Document",
                "",
                "The film wore through in patients, and the implant broke up in the joint, which the maker had"
                        + " not tested.");
        Path folder = Files.createTempDirectory("plugin-layer-probe");
        try (AutoCloseable prose = (AutoCloseable) proseType.getConstructor().newInstance()) {
            Object authority = invoke(proseType.getMethod("in", Path.class), prose, folder);
            Object result = invoke(formType.getMethod("apply", List.class, authorityType), null, lines, authority);
            List<?> formed = (List<?>) invoke(result.getClass().getMethod("lines"), result);
            int passages = (Integer) invoke(result.getClass().getMethod("passages"), result);
            int unconfirmed = (Integer) invoke(result.getClass().getMethod("unconfirmed"), result);
            if (passages != 1 || unconfirmed != 0 || formed.size() <= lines.size()) {
                throw new IllegalStateException("The paragraph was not put in the form: " + passages
                        + " passages, " + unconfirmed + " unconfirmed, lines " + formed);
            }
            return passages + " passage put in the form in " + formed.size() + " lines";
        }
    }

    /**
     * The Import Dataset dialog finds the stamped document plugin's import of IKE Documents: the
     * layout module declares that it uses the service, and the plugin, in its layer, provides it.
     * Without either declaration the dialog would take a library of documents for a data set.
     */
    private static String documentImportFound() throws ClassNotFoundException {
        Class<?> service = Class.forName(FILE_IMPORT_SERVICE);
        Class<?> provider = PluggableService.load(service).stream()
                .map(ServiceLoader.Provider::type)
                .filter(type -> type.getName().equals(DOCUMENT_FILE_IMPORT))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No provider of " + FILE_IMPORT_SERVICE + " is "
                        + DOCUMENT_FILE_IMPORT + ": File › Import Dataset… would not read an IKE Document"));
        return provider.getName() + " in " + provider.getModule().getName();
    }

    /**
     * The Kourier card, in an image its plugin is staged into (komet-desktop's kourier profile,
     * IKE-Network/ike-issues#1506): the plugin, the curator's view it shows and the JSON library
     * the view requires are modules of the plugin layer, and the provider the journal's add menu
     * lists the card by is found there. An image built without the profile has none of it, and
     * the case then reports {@link #KOURIER_NOT_STAGED}.
     */
    private static String kourierCardInLayer() throws ClassNotFoundException {
        if (pluginLayer == null) {
            throw new IllegalStateException("No plugin layer: see " + STAMPED_DOCUMENT_IN_LAYER);
        }
        if (pluginLayer.findModule(KOURIER_MODULE).isEmpty()) {
            return KOURIER_NOT_STAGED + ": the image has no " + KOURIER_MODULE + " module";
        }
        for (String name : KOURIER_VIEW_MODULES) {
            Module module = pluginLayer.findModule(name)
                    .orElseThrow(() -> new IllegalStateException(name + " is not in the plugin layer"));
            if (module.getDescriptor().isAutomatic()) {
                throw new IllegalStateException(name + " is an automatic module");
            }
        }
        Class<?> service = Class.forName(CARD_SERVICE);
        // The provider's type, which is not constructed: a card is made only in a journal
        Class<?> provider = PluggableService.load(service).stream()
                .map(ServiceLoader.Provider::type)
                .filter(type -> type.getName().equals(KOURIER_CARD_PROVIDER))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No provider of " + CARD_SERVICE + " is "
                        + KOURIER_CARD_PROVIDER + ": the journal's add menu would not list the Kourier card"));
        if (provider.getModule().getLayer() != pluginLayer) {
            throw new IllegalStateException(KOURIER_CARD_PROVIDER + " is not in the plugin layer: " + provider.getModule());
        }
        return provider.getModule().getName() + " and " + KOURIER_VIEW_MODULES.size()
                + " modules it shows the curator's view with are in the plugin layer";
    }

    /** Invokes a method, failing with what the method threw, such as a ServiceConfigurationError. */
    private static Object invoke(java.lang.reflect.Method method, Object target, Object... arguments)
            throws Exception {
        try {
            return method.invoke(target, arguments);
        } catch (InvocationTargetException thrown) {
            if (thrown.getCause() instanceof Error error) {
                throw error;
            }
            if (thrown.getCause() instanceof Exception exception) {
                throw exception;
            }
            throw thrown;
        }
    }

    private interface Check {
        String run() throws Exception;
    }

    private static void report(String probeCase, Check check) {
        System.out.println(BEGIN + "\t" + probeCase);
        String outcome;
        String detail;
        try {
            detail = check.run();
            outcome = PASS;
        } catch (Throwable thrown) {
            detail = messages(thrown);
            outcome = FAIL;
        }
        System.out.println(String.join("\t", RESULT, probeCase, outcome, detail.replaceAll("\\s+", " ")));
    }

    /** The messages of a throwable and its causes, since a layer's failure is the innermost one. */
    private static String messages(Throwable thrown) {
        List<String> messages = new ArrayList<>();
        for (Throwable cause = thrown; cause != null; cause = cause.getCause()) {
            messages.add(cause.getClass().getName() + ": " + cause.getMessage());
        }
        return String.join(" | ", messages);
    }
}
