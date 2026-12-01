package com.railway.security.test;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** Hand-crafted malicious tokens for negative tests. */
public final class ForgedTokens {

    /** The HS256 secret that used to be committed in application.yml. */
    public static final String OLD_DEFAULT_SECRET = "dev-only-secret-change-me-in-prod-0123456789";

    private static final Base64.Encoder B64 = Base64.getUrlEncoder().withoutPadding();

    private ForgedTokens() {
    }

    private static String payload(String roles) {
        long exp = Instant.now().plusSeconds(600).getEpochSecond();
        return B64.encodeToString(("{\"iss\":\"railway-gateway\",\"sub\":\"attacker\",\"roles\":[" + roles + "],\"exp\":" + exp + "}")
                .getBytes(StandardCharsets.UTF_8));
    }

    /** Admin token HMAC-signed with the old committed secret (the attack that worked before). */
    public static String hs256WithOldSecret() {
        try {
            String head = B64.encodeToString("{\"alg\":\"HS256\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
            String body = payload("\"ADMIN\"");
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(OLD_DEFAULT_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return "Bearer " + head + "." + body + "." + B64.encodeToString(mac.doFinal((head + "." + body).getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** Unsigned token ({@code alg: none}). */
    public static String algNone() {
        String head = B64.encodeToString("{\"alg\":\"none\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
        return "Bearer " + head + "." + payload("\"ADMIN\"") + ".";
    }
}
