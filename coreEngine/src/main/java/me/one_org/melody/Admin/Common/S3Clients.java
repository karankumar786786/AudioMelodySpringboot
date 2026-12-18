package me.one_org.melody.Admin.Common;

import java.net.URI;

import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

/**
 * S3 client / presigner banane ki ek jagah. Default AWS S3 virtual-hosted URLs use karta hai;
 * AWS_ENDPOINT_URL_S3 diya ho (jaise local S3 mock ya custom S3-compatible store) to endpoint override
 * aur path-style access lagta hai. Keys AWS default chain se (AWS_ACCESS_KEY_ID / AWS_SECRET_ACCESS_KEY env).
 */
public final class S3Clients {

    private static final S3Configuration PATH_STYLE = S3Configuration.builder().pathStyleAccessEnabled(true).build();

    private S3Clients() {}

    public static S3Client client(String region, String endpoint) {
        var b = S3Client.builder().region(Region.of(region));
        if (endpoint != null && !endpoint.isBlank()) {
            b.endpointOverride(URI.create(endpoint)).serviceConfiguration(PATH_STYLE);
        }
        return b.build();
    }

    public static S3Presigner presigner(String region, String endpoint) {
        var b = S3Presigner.builder().region(Region.of(region));
        if (endpoint != null && !endpoint.isBlank()) {
            b.endpointOverride(URI.create(endpoint)).serviceConfiguration(PATH_STYLE);
        }
        return b.build();
    }
}
