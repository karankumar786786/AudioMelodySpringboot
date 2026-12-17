package me.one_org.melody.Admin.Common;

import java.time.Duration;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.Delete;
import software.amazon.awssdk.services.s3.model.ObjectIdentifier;
import software.amazon.awssdk.services.s3.model.S3Object;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

/**
 * S3 ke admin kaam (Django s3_service.py jaisa): temp bucket me upload ka presigned URL, aur files hatana.
 * Storage Neon Object Storage hai (S3Clients dekho); keys AWS_ACCESS_KEY_ID / AWS_SECRET_ACCESS_KEY env se. Client pehli baar use pe banta hai.
 * Delete fail ho to sirf warning (Django jaisa) - cleanup kabhi asli kaam nahi rokta.
 */
@Component
@Slf4j
public class S3Files {

    private final String region;
    private final String endpoint;
    private final String tempBucket;
    private final String productionBucket;
    private volatile S3Client client;
    private volatile S3Presigner presigner;

    public S3Files(@Value("${AWS_REGION:ap-southeast-1}") String region,
                   @Value("${AWS_ENDPOINT_URL_S3:}") String endpoint,
                   @Value("${S3_TEMP_BUCKET:audiomelodyspringboottemp}") String tempBucket,
                   @Value("${S3_PRODUCTION_BUCKET:audiomelodyspringboot}") String productionBucket) {
        this.region = region;
        this.endpoint = endpoint;
        this.tempBucket = tempBucket;
        this.productionBucket = productionBucket;
    }

    public String tempBucket() { return tempBucket; }
    public String productionBucket() { return productionBucket; }

    /** Temp bucket me key pe PUT karne ka URL (30 minute). */
    public String presignTempUpload(String key) {
        return presigner().presignPutObject(PutObjectPresignRequest.builder()
                .signatureDuration(Duration.ofMinutes(30))
                .putObjectRequest(b -> b.bucket(tempBucket).key(key))
                .build()).url().toString();
    }

    public void deleteObject(String key, String bucket) {
        if (key == null || key.isBlank()) return;
        try {
            client().deleteObject(b -> b.bucket(bucket).key(key));
            log.info("Deleted S3 object {} from {}", key, bucket);
        } catch (RuntimeException e) {
            log.warn("Could not delete S3 object {} from {}: {}", key, bucket, e.getMessage());
        }
    }

    /** Prefix ("folder") ki saari files. */
    public void deletePrefix(String prefix, String bucket) {
        if (prefix == null || prefix.isBlank()) return;
        try {
            for (var page : client().listObjectsV2Paginator(b -> b.bucket(bucket).prefix(prefix))) {
                List<S3Object> contents = page.contents();
                if (contents.isEmpty()) continue;
                List<ObjectIdentifier> ids = contents.stream().map(o -> ObjectIdentifier.builder().key(o.key()).build()).toList();
                client().deleteObjects(b -> b.bucket(bucket).delete(Delete.builder().objects(ids).build()));
                log.info("Deleted {} objects under {} from {}", ids.size(), prefix, bucket);
            }
        } catch (RuntimeException e) {
            log.warn("Could not delete S3 prefix {} from {}: {}", prefix, bucket, e.getMessage());
        }
    }

    private S3Client client() {
        if (client == null) {
            synchronized (this) {
                if (client == null) client = S3Clients.client(region, endpoint);
            }
        }
        return client;
    }

    private S3Presigner presigner() {
        if (presigner == null) {
            synchronized (this) {
                if (presigner == null) presigner = S3Clients.presigner(region, endpoint);
            }
        }
        return presigner;
    }

    @PreDestroy
    void close() {
        if (client != null) client.close();
        if (presigner != null) presigner.close();
    }
}
