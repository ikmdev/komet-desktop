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

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The tinkar-service a {@code --grpc} launch option names (IKE-Network/ike-issues#1488), and the
 * system properties that point komet-grpc-plugin at it.
 *
 * <p>The value is {@code <host>[:<port>]}, the port defaulting to {@value #DEFAULT_PORT}, the
 * plugin's own default. An IPv6 address is written in brackets, {@code [::1]:9095}. An optional
 * scheme selects the transport: {@code grpcs://} (or {@code https://}) is TLS, {@code grpc://} (or
 * {@code http://}) and no scheme leave the transport to the plugin's {@code komet.grpc.tls}
 * properties, plaintext by default.
 *
 * <p>The target reaches the plugin through the {@code komet.grpc.host} and {@code komet.grpc.port}
 * properties it already reads before its startup dialog's Service URL, so komet-desktop keeps no
 * compile dependency on the optional plugin.
 */
final class GrpcLaunchTarget {

    /** The port the plugin dials when none is named. */
    static final int DEFAULT_PORT = 9095;

    /** The {@code controllerName()} of komet-grpc-plugin's datastore, the picker's "Connect to gRPC service". */
    static final String CONTROLLER_NAME = "Connect to gRPC service";

    /** The plugin's host override. */
    static final String HOST_PROPERTY = "komet.grpc.host";

    /** The plugin's port override. */
    static final String PORT_PROPERTY = "komet.grpc.port";

    /** The plugin's switch to TLS against the JDK's trust store. */
    static final String TLS_PROPERTY = "komet.grpc.tls";

    private GrpcLaunchTarget() {
    }

    /** The outcome of reading a {@code --grpc} value. */
    sealed interface Resolution {
    }

    /**
     * A service to dial.
     *
     * @param host the host name or address, IPv6 without its brackets
     * @param port the port
     * @param tls  {@code true} when the value asked for TLS with {@code grpcs://}
     */
    record Target(String host, int port, boolean tls) implements Resolution {

        /**
         * The system properties that point the plugin at this service.
         *
         * @return {@value #HOST_PROPERTY} and {@value #PORT_PROPERTY}, and {@value #TLS_PROPERTY}
         *         when TLS was asked for
         */
        Map<String, String> systemProperties() {
            Map<String, String> properties = new LinkedHashMap<>();
            properties.put(HOST_PROPERTY, host);
            properties.put(PORT_PROPERTY, Integer.toString(port));
            if (tls) {
                properties.put(TLS_PROPERTY, "true");
            }
            return properties;
        }

        /**
         * The service as a person reads it.
         *
         * @return {@code host:port}, with {@code grpcs://} in front for TLS
         */
        String text() {
            String address = host.contains(":") ? "[" + host + "]" : host;
            return (tls ? "grpcs://" : "") + address + ":" + port;
        }
    }

    /**
     * The value names no service that can be dialed.
     *
     * @param message why, written for the person who launched Komet
     */
    record Unresolved(String message) implements Resolution {
    }

    /**
     * Reads a {@code --grpc} value.
     *
     * @param value the option's value, as given
     * @return the service, or why there is none
     */
    static Resolution resolve(String value) {
        String rest = value == null ? "" : value.strip();
        boolean tls = false;
        int schemeEnd = rest.indexOf("://");
        if (schemeEnd > 0) {
            String scheme = rest.substring(0, schemeEnd);
            if (scheme.equalsIgnoreCase("grpcs") || scheme.equalsIgnoreCase("https")) {
                tls = true;
            } else if (!scheme.equalsIgnoreCase("grpc") && !scheme.equalsIgnoreCase("http")) {
                return new Unresolved("--grpc=" + value + " names the scheme " + scheme
                        + "; use grpc:// or grpcs://, or none.");
            }
            rest = rest.substring(schemeEnd + 3);
        }
        int slash = rest.indexOf('/');
        if (slash >= 0) {
            rest = rest.substring(0, slash);
        }
        String host;
        String portText;
        if (rest.startsWith("[")) {
            int close = rest.indexOf(']');
            if (close < 0) {
                return new Unresolved("--grpc=" + value + " opens an IPv6 address with [ and never closes it.");
            }
            host = rest.substring(1, close);
            String after = rest.substring(close + 1);
            if (!after.isEmpty() && !after.startsWith(":")) {
                return new Unresolved("--grpc=" + value + " has " + after + " after the address, where a port belongs.");
            }
            portText = after.isEmpty() ? "" : after.substring(1);
        } else {
            int colon = rest.indexOf(':');
            if (colon >= 0 && rest.indexOf(':', colon + 1) >= 0) {
                return new Unresolved("--grpc=" + value + ": write an IPv6 address in brackets, as [::1]:9095.");
            }
            host = colon < 0 ? rest : rest.substring(0, colon);
            portText = colon < 0 ? "" : rest.substring(colon + 1);
        }
        host = host.strip();
        if (host.isEmpty()) {
            return new Unresolved("--grpc=" + value + " names no host.");
        }
        int port = DEFAULT_PORT;
        if (!portText.isBlank()) {
            try {
                port = Integer.parseInt(portText.strip());
            } catch (NumberFormatException e) {
                return new Unresolved("--grpc=" + value + ": " + portText.strip() + " is not a port number.");
            }
            if (port < 1 || port > 65535) {
                return new Unresolved("--grpc=" + value + ": " + port + " is not a port; a port is 1 to 65535.");
            }
        }
        return new Target(host, port, tls);
    }
}
