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

import dev.ikm.komet.desktop.GrpcLaunchTarget.Resolution;
import dev.ikm.komet.desktop.GrpcLaunchTarget.Target;
import dev.ikm.komet.desktop.GrpcLaunchTarget.Unresolved;
import dev.ikm.komet.desktop.LaunchOptions.Option;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GrpcLaunchTargetTest {

    @Test
    void hostAndPortAreRead() {
        assertEquals(new Target("localhost", 9096, false), GrpcLaunchTarget.resolve("localhost:9096"));
    }

    @Test
    void theDefaultPortIsThePlugins() {
        assertEquals(new Target("10.0.0.5", 9095, false), GrpcLaunchTarget.resolve("10.0.0.5"));
        assertEquals(new Target("10.0.0.5", 9095, false), GrpcLaunchTarget.resolve(" 10.0.0.5: "));
    }

    @Test
    void grpcsAsksForTls() {
        Target target = assertInstanceOf(Target.class, GrpcLaunchTarget.resolve("grpcs://svc.example.com:443"));

        assertEquals(new Target("svc.example.com", 443, true), target);
        assertEquals(Map.of("komet.grpc.host", "svc.example.com", "komet.grpc.port", "443", "komet.grpc.tls", "true"),
                target.systemProperties());
        assertEquals("grpcs://svc.example.com:443", target.text());
    }

    @Test
    void grpcAndNoSchemeLeaveTheTransportAlone() {
        Target target = assertInstanceOf(Target.class, GrpcLaunchTarget.resolve("grpc://host:9095/ignored/path"));

        assertEquals(new Target("host", 9095, false), target);
        assertEquals(Map.of("komet.grpc.host", "host", "komet.grpc.port", "9095"), target.systemProperties());
    }

    @Test
    void anIpv6AddressIsWrittenInBrackets() {
        Target target = assertInstanceOf(Target.class, GrpcLaunchTarget.resolve("[::1]:9097"));

        assertEquals(new Target("::1", 9097, false), target);
        assertEquals("[::1]:9097", target.text());
        assertEquals(new Target("::1", 9095, false), GrpcLaunchTarget.resolve("[::1]"));
    }

    @Test
    void whatCannotBeDialedIsRefusedWithAReason() {
        assertRefused("", "names no host");
        assertRefused(":9095", "names no host");
        assertRefused("host:port", "is not a port number");
        assertRefused("host:70000", "1 to 65535");
        assertRefused("host:0", "1 to 65535");
        assertRefused("ftp://host", "names the scheme ftp");
        assertRefused("::1", "in brackets");
        assertRefused("[::1", "never closes");
        assertRefused("[::1]x", "where a port belongs");
    }

    @Test
    void theOptionIsReadAsAProgramArgumentOrItsProperty() {
        assertEquals(Optional.of("host:9095"),
                LaunchOptions.fromArguments(new String[]{"--grpc=host:9095"}, name -> null).get(Option.GRPC));
        assertEquals(Optional.of("other:1"),
                LaunchOptions.resolve(Map.of(), List.of(), Map.of("komet.grpc", "other:1")::get).get(Option.GRPC));
    }

    private static void assertRefused(String value, String reason) {
        Resolution resolution = GrpcLaunchTarget.resolve(value);
        Unresolved unresolved = assertInstanceOf(Unresolved.class, resolution, () -> value + " was accepted");
        assertTrue(unresolved.message().contains(reason), () -> value + ": " + unresolved.message());
    }
}
