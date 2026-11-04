package tn.taxistes.evidence;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Path;

import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;

import tn.taxistes.common.TaxistesProperties;

/**
 * Production store: any S3-compatible host (Garage, MinIO, Scaleway, OVH, AWS…), kept apart from the API
 * and the database. Credentials should only allow get, put and delete on this one bucket.
 */
class S3EvidenceStore implements EvidenceStore, AutoCloseable {

	private final S3Client s3;
	private final String bucket;

	S3EvidenceStore(TaxistesProperties.Evidence.S3 config) {
		var builder = S3Client.builder()
				.httpClient(UrlConnectionHttpClient.create())
				.region(Region.of(config.region()))
				.credentialsProvider(StaticCredentialsProvider.create(
						AwsBasicCredentials.create(config.accessKey(), config.secretKey())))
				.serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(config.pathStyle()).build());
		if (config.endpoint() != null && !config.endpoint().isBlank()) {
			builder.endpointOverride(URI.create(config.endpoint().strip()));
		}
		this.s3 = builder.build();
		this.bucket = config.bucket();
	}

	@Override
	public void put(String key, Path encryptedFile) throws IOException {
		try {
			s3.putObject(r -> r.bucket(bucket).key(key).contentType("application/octet-stream"),
					RequestBody.fromFile(encryptedFile));
		}
		catch (SdkException e) {
			throw new IOException("Evidence store refused " + key, e);
		}
	}

	@Override
	public InputStream get(String key) throws IOException {
		try {
			return s3.getObject(r -> r.bucket(bucket).key(key));
		}
		catch (NoSuchKeyException e) {
			throw new FileNotFoundException(key);
		}
		catch (SdkException e) {
			throw new IOException("Evidence store unreachable for " + key, e);
		}
	}

	@Override
	public void delete(String key) throws IOException {
		try {
			s3.deleteObject(r -> r.bucket(bucket).key(key));
		}
		catch (SdkException e) {
			throw new IOException("Evidence store refused to delete " + key, e);
		}
	}

	@Override
	public void close() {
		s3.close();
	}
}
