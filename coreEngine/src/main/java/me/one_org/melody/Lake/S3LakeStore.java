package me.one_org.melody.Lake;

import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import jakarta.annotation.PreDestroy;
import me.one_org.melody.Admin.Common.S3Clients;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;

/**
 * Lake files apne private bucket me (one-melody-lake, Neon Object Storage). Production bucket public_read hai,
 * wahan listening history daalna = sabke liye khula. Client pehli baar use pe banta hai.
 */
@Component
public class S3LakeStore implements LakeStore {

    private final String region;
    private final String endpoint;
    private final String bucket;
    private volatile S3Client client;

    public S3LakeStore(@Value("${AWS_REGION:ap-southeast-1}") String region,
                       @Value("${AWS_ENDPOINT_URL_S3:}") String endpoint,
                       @Value("${S3_LAKE_BUCKET:one-melody-lake}") String bucket) {
        this.region = region;
        this.endpoint = endpoint;
        this.bucket = bucket;
    }

    @Override
    public void put(String key, byte[] gzippedJsonLines) {
        client().putObject(b -> b.bucket(bucket).key(key).contentType("application/gzip"),
                RequestBody.fromBytes(gzippedJsonLines));
    }

    @Override
    public List<String> list(String prefix, String startAfter) {
        List<String> keys = new ArrayList<>();
        // Paginator khud agle page maangta hai (1000 keys ek page)
        client().listObjectsV2Paginator(b -> {
            b.bucket(bucket).prefix(prefix);
            if (startAfter != null) b.startAfter(startAfter);
        }).contents().forEach(o -> keys.add(o.key()));
        return keys;
    }

    @Override
    public byte[] get(String key) {
        return client().getObjectAsBytes(b -> b.bucket(bucket).key(key)).asByteArray();
    }

    private S3Client client() {
        S3Client c = client;
        if (c == null) {
            synchronized (this) {
                if (client == null) client = S3Clients.client(region, endpoint);
                c = client;
            }
        }
        return c;
    }

    @PreDestroy
    void close() {
        if (client != null) client.close();
    }
}
