package me.one_org.melody.Admin.Common;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import lombok.extern.slf4j.Slf4j;

/**
 * ImageKit (images aur canvas videos ki CDN) - Django imagekit_service.py jaisa.
 *  - uploadParams(): browser seedha ImageKit pe upload kare, uske liye signed token
 *  - delete(key): purani file hatao (song ki nayi image / video aane pe)
 */
@Component
@Slf4j
public class ImageKit {

    private static final String API = "https://api.imagekit.io/v1/files";

    private final String privateKey;
    private final RestClient http;

    public ImageKit(@Value("${IMAGEKIT_PRIVATE_KEY:}") String privateKey) {
        this.privateKey = privateKey == null ? "" : privateKey.trim();
        SimpleClientHttpRequestFactory f = new SimpleClientHttpRequestFactory();
        f.setConnectTimeout(Duration.ofSeconds(5));
        f.setReadTimeout(Duration.ofSeconds(5));
        this.http = RestClient.builder().requestFactory(f).build();
    }

    /** {"key": uuid, "param": {"token", "expire", "signature"}} - signature = HMAC-SHA1(privateKey, token + expire). */
    public Map<String, Object> uploadParams() {
        if (privateKey.isEmpty()) throw AdminApiException.serverError("ImageKit is not configured");
        String token = UUID.randomUUID().toString();
        long expire = System.currentTimeMillis() / 1000 + 1800;
        Map<String, Object> param = new LinkedHashMap<>();
        param.put("token", token);
        param.put("expire", expire);
        param.put("signature", hmacSha1(privateKey, token + expire));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("key", UUID.randomUUID().toString());
        out.put("param", param);
        return out;
    }

    /** File naam se dhoondh ke delete karo; na mile to key ko hi file id maan ke try. Fail ho to sirf warning. */
    public void delete(String key) {
        if (key == null || key.isBlank() || privateKey.isEmpty()) return;
        String auth = "Basic " + Base64.getEncoder().encodeToString((privateKey + ":").getBytes(StandardCharsets.UTF_8));
        String fileName = key.contains("/") ? key.substring(key.lastIndexOf('/') + 1) : key;
        try {
            List<?> found = http.get()
                    .uri(API + "?searchQuery={q}", "name = \"" + fileName + "\"")
                    .header(HttpHeaders.AUTHORIZATION, auth)
                    .retrieve().body(List.class);
            if (found != null && !found.isEmpty()) {
                for (Object item : found) {
                    if (item instanceof Map<?, ?> m && m.get("fileId") instanceof String id) {
                        http.delete().uri(API + "/{id}", id).header(HttpHeaders.AUTHORIZATION, auth)
                                .retrieve().toBodilessEntity();
                        log.info("Deleted ImageKit file {} for key {}", id, key);
                    }
                }
                return;
            }
            http.delete().uri(API + "/{id}", key).header(HttpHeaders.AUTHORIZATION, auth).retrieve().toBodilessEntity();
        } catch (RuntimeException e) {
            log.warn("Could not delete ImageKit file for key {}: {}", key, e.getMessage());
        }
    }

    static String hmacSha1(String key, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA1"));
            return HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("HmacSHA1 unavailable", e);
        }
    }
}
