package com.pgmangement1.pg_manager;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Starts the real embedded Tomcat on a random port and checks the session cookie the way Cloudflare
 * would see it: Secure when the request was forwarded as HTTPS, normal on plain local http.
 * The first-time /setup page is used because the test database has no users (so /login redirects there)
 * and its form carries a CSRF token, which starts the session. It uses its own throw-away database file so it cannot disturb the other tests.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.datasource.url=jdbc:h2:file:./target/test-db/cookietest")
class SecureSessionCookieTests {

    @Value("${local.server.port}")
    private int port;

    /** The production value of the forwarding setting, so this test fails if the real file loses it. */
    @DynamicPropertySource
    static void productionForwardingSetting(DynamicPropertyRegistry registry) {
        registry.add("server.forward-headers-strategy", () -> MainProperties.get("server.forward-headers-strategy"));
    }

    @Test
    void cookieIsSecureWhenCloudflareForwardsHttps() throws Exception {
        String cookie = sessionCookie("X-Forwarded-Proto", "https");
        assertTrue(hasAttribute(cookie, "Secure"), "Cookie must be Secure over HTTPS: " + cookie);
        assertTrue(hasAttribute(cookie, "HttpOnly"), "Cookie must be HttpOnly: " + cookie);
    }

    @Test
    void cookieStillWorksOnPlainLocalHttp() throws Exception {
        String cookie = sessionCookie(null, null);
        assertFalse(hasAttribute(cookie, "Secure"), "Local http must not get a Secure cookie: " + cookie);
        assertTrue(hasAttribute(cookie, "HttpOnly"), "Cookie must be HttpOnly: " + cookie);
    }

    private String sessionCookie(String header, String value) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/setup")).GET();
        if (header != null) {
            request.header(header, value);
        }
        HttpResponse<String> response = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build().send(request.build(), HttpResponse.BodyHandlers.ofString());
        String cookie = response.headers().allValues("set-cookie").stream()
                .filter(c -> c.startsWith("JSESSIONID")).findFirst().orElse(null);
        assertNotNull(cookie, "The setup page is expected to start a session (CSRF token). Status "
                + response.statusCode() + ", cookies " + response.headers().allValues("set-cookie"));
        return cookie;
    }

    private static boolean hasAttribute(String cookie, String name) {
        return Arrays.stream(cookie.split(";")).map(String::trim).anyMatch(part -> part.equalsIgnoreCase(name));
    }
}
