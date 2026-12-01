package com.railway.discovery;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

/** Real HTTP (Eureka's REST API is a Jersey filter that MockMvc doesn't dispatch into). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "EUREKA_PASSWORD=registry-test-pass-1")
class RegistrySecurityIT {

    @LocalServerPort int port;

    private final HttpClient http = HttpClient.newHttpClient();

    private static final String ROGUE_INSTANCE = """
            {"instance":{"instanceId":"rogue","hostName":"evil.example","app":"DISPATCH-SERVICE","ipAddr":"6.6.6.6",
             "status":"UP","port":{"$":8083,"@enabled":"true"},"dataCenterInfo":{
             "@class":"com.netflix.appinfo.InstanceInfo$DefaultDataCenterInfo","name":"MyOwn"}}}""";

    private static String basic(String user, String password) {
        return "Basic " + Base64.getEncoder().encodeToString((user + ":" + password).getBytes(StandardCharsets.UTF_8));
    }

    private int register(String authorization) throws Exception {
        HttpRequest.Builder req = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/eureka/apps/DISPATCH-SERVICE"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(ROGUE_INSTANCE));
        if (authorization != null) {
            req.header("Authorization", authorization);
        }
        return http.send(req.build(), HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    private HttpResponse<String> listApps(String authorization) throws Exception {
        HttpRequest.Builder req = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/eureka/apps"))
                .header("Accept", "application/json");
        if (authorization != null) {
            req.header("Authorization", authorization);
        }
        return http.send(req.build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void anonymousClientCannotRegisterAFakeInstance() throws Exception {
        assertThat(register(null)).isEqualTo(401);
    }

    @Test
    void wrongPasswordIsRejected() throws Exception {
        assertThat(register(basic("eureka", "guess"))).isEqualTo(401);
    }

    @Test
    void anonymousClientCannotReadTheRegistry() throws Exception {
        assertThat(listApps(null).statusCode()).isEqualTo(401);
    }

    @Test
    void clientWithCredentialsCanUseTheRegistry() throws Exception {
        String auth = basic("eureka", "registry-test-pass-1");
        assertThat(register(auth)).isEqualTo(204); // accepted (vs 401 above)
        // (the listing itself is served from Eureka's 30s response cache, so we only check access here)
        assertThat(listApps(auth).statusCode()).isEqualTo(200);
    }
}
