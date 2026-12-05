package com.bookworm;


import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.autoconfigure.flyway.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Integration tests run against a real local PostgreSQL ({@code bookworm_test}, see application-test.yml). The
 * database is cleaned and migrated from {@code ../db/migrations} once per Spring context; every test uses its own
 * guest/member so tests do not depend on each other's data.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(AbstractApiIT.CleanMigrate.class)
public abstract class AbstractApiIT {

    @TestConfiguration
    static class CleanMigrate {
        @Bean
        FlywayMigrationStrategy cleanThenMigrate() {
            return flyway -> {
                flyway.clean();
                flyway.migrate();
            };
        }
    }

    protected static final String BASE = "/api/v1";

    @Autowired
    protected MockMvc mvc;
    @Autowired
    protected ObjectMapper json;
    @Autowired
    protected JdbcTemplate jdbc;

    // ---------------------------------------------------------------- plumbing

    protected MockHttpServletRequestBuilder withAuth(MockHttpServletRequestBuilder b, String token) {
        return token == null ? b : b.header("Authorization", "Bearer " + token);
    }

    protected MvcResult call(MockHttpServletRequestBuilder b) throws Exception {
        return mvc.perform(b).andReturn();
    }

    protected JsonNode body(MvcResult r) throws Exception {
        String s = r.getResponse().getContentAsString();
        return s.isEmpty() ? null : json.readTree(s);
    }

    protected MvcResult get(String token, String path) throws Exception {
        return call(withAuth(MockMvcRequestBuilders.get(BASE + path), token));
    }

    protected MvcResult post(String token, String path, Object payload) throws Exception {
        MockHttpServletRequestBuilder b = MockMvcRequestBuilders.post(BASE + path).contentType(MediaType.APPLICATION_JSON);
        if (payload != null) {
            b.content(payload instanceof String s ? s : json.writeValueAsString(payload));
        }
        return call(withAuth(b, token));
    }

    protected MvcResult put(String token, String path, Object payload) throws Exception {
        return call(withAuth(MockMvcRequestBuilders.put(BASE + path).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(payload)), token));
    }

    protected MvcResult patch(String token, String path, Object payload) throws Exception {
        return call(withAuth(MockMvcRequestBuilders.patch(BASE + path).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(payload)), token));
    }

    protected MvcResult delete(String token, String path) throws Exception {
        return call(withAuth(MockMvcRequestBuilders.delete(BASE + path), token));
    }

    protected MvcResult pay(String token, long orderId, String key, Object payload) throws Exception {
        return call(withAuth(MockMvcRequestBuilders.post(BASE + "/orders/" + orderId + "/payments")
                .contentType(MediaType.APPLICATION_JSON).header("Idempotency-Key", key)
                .content(json.writeValueAsString(payload)), token));
    }

    // ----------------------------------------------------------------- helpers

    protected static String unique(String prefix) {
        return prefix + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }

    protected String guestToken() throws Exception {
        return body(post(null, "/auth/guest", null)).get("accessToken").asText();
    }

    protected String login(String email, String password) throws Exception {
        MvcResult r = post(null, "/auth/login", java.util.Map.of("email", email, "password", password));
        return body(r).get("accessToken").asText();
    }

    protected String registerMember() throws Exception {
        String email = unique("m") + "@example.com";
        MvcResult r = post(null, "/auth/register", java.util.Map.of("email", email, "password", "Passw0rd!x",
                "firstName", "Test", "lastName", "User"));
        return body(r).get("accessToken").asText();
    }

    protected long createAddress(String token, String state) throws Exception {
        MvcResult r = post(token, "/members/me/addresses", java.util.Map.ofEntries(
                java.util.Map.entry("firstName", "Asha"), java.util.Map.entry("lastName", "Rao"),
                java.util.Map.entry("line1", "12 MG Road"), java.util.Map.entry("city", "Bengaluru"),
                java.util.Map.entry("state", state), java.util.Map.entry("country", "India"),
                java.util.Map.entry("postalCode", "560038"), java.util.Map.entry("phone", "9876543210"),
                java.util.Map.entry("email", "asha@example.com")));
        return body(r).get("id").asLong();
    }

    protected static java.util.Map<String, Object> goodCard() {
        return java.util.Map.of("method", "CREDIT_CARD", "cardNumber", "4111111111111111", "nameOnCard", "Asha Rao",
                "cvv", "123", "expiryMonth", 12, "expiryYear", 2099);
    }

    protected static java.util.Map<String, Object> declinedCard() {
        return java.util.Map.of("method", "CREDIT_CARD", "cardNumber", "4111111111110000", "nameOnCard", "Asha Rao",
                "cvv", "123", "expiryMonth", 12, "expiryYear", 2099);
    }
}
