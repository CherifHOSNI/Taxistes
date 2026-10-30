package tn.taxistes.attestation;

import java.io.StringWriter;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.security.cert.X509Certificate;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Map;

import org.bouncycastle.asn1.ASN1ObjectIdentifier;
import org.bouncycastle.asn1.DEROctetString;
import org.bouncycastle.asn1.DERSequence;
import org.bouncycastle.asn1.DERTaggedObject;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x509.BasicConstraints;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.KeyUsage;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.openssl.jcajce.JcaPEMWriter;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;

import tools.jackson.dataformat.cbor.CBORMapper;

/**
 * Plays Apple's part in App Attest for tests: a root CA standing in for Apple's, and devices whose
 * attestations and assertions are built exactly like {@code DCAppAttestService} builds them.
 */
final class FakeAppAttest {

	private static final CBORMapper CBOR = new CBORMapper();

	private final KeyPair rootKey = ec();
	private final X509Certificate root;
	private final String appId;

	FakeAppAttest(String appId) {
		this.appId = appId;
		Instant now = Instant.now();
		try {
			X500Name name = new X500Name("CN=Fake App Attestation Root CA");
			var builder = new JcaX509v3CertificateBuilder(name, BigInteger.ONE, Date.from(now.minus(Duration.ofDays(1))),
					Date.from(now.plus(Duration.ofDays(30))), name, rootKey.getPublic())
					.addExtension(Extension.basicConstraints, true, new BasicConstraints(true))
					.addExtension(Extension.keyUsage, true, new KeyUsage(KeyUsage.keyCertSign));
			this.root = new JcaX509CertificateConverter()
					.getCertificate(builder.build(new JcaContentSignerBuilder("SHA256withECDSA").build(rootKey.getPrivate())));
		}
		catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}

	String rootPem() {
		StringWriter out = new StringWriter();
		try (JcaPEMWriter pem = new JcaPEMWriter(out)) {
			pem.writeObject(root);
		}
		catch (Exception e) {
			throw new IllegalStateException(e);
		}
		return out.toString();
	}

	Device newDevice() {
		return new Device(appId);
	}

	/** A device whose app is signed with another team or bundle id. */
	Device newDevice(String otherAppId) {
		return new Device(otherAppId);
	}

	/** One App Attest key on one phone. */
	final class Device {

		private final String deviceAppId;
		private final KeyPair key = ec();
		final String keyId = Base64.getEncoder().encodeToString(
				AppAttestVerifier.sha256(AppAttestVerifier.uncompressedPoint((ECPublicKey) key.getPublic())));

		private Device(String deviceAppId) {
			this.deviceAppId = deviceAppId;
		}

		String attestation(byte[] clientDataHash, byte[] aaguid) {
			byte[] credentialId = Base64.getDecoder().decode(keyId);
			byte[] authData = ByteBuffer.allocate(32 + 1 + 4 + 16 + 2 + credentialId.length + 4)
					.put(rpIdHash()).put((byte) 0x40).putInt(0).put(aaguid)
					.putShort((short) credentialId.length).put(credentialId)
					.put(new byte[] { (byte) 0xA1, 0x01, 0x02, 0x00 }) // stand-in for the COSE key, not read
					.array();
			byte[] nonce = AppAttestVerifier.sha256(concat(authData, clientDataHash));
			X509Certificate leaf = leaf(nonce);
			try {
				return Base64.getEncoder().encodeToString(CBOR.writeValueAsBytes(Map.of(
						"fmt", "apple-appattest",
						"attStmt", Map.of("x5c", List.of(leaf.getEncoded()), "receipt", new byte[] { 1, 2, 3 }),
						"authData", authData)));
			}
			catch (GeneralSecurityException e) {
				throw new IllegalStateException(e);
			}
		}

		String assertion(byte[] clientDataHash, int counter) {
			byte[] authData = ByteBuffer.allocate(37).put(rpIdHash()).put((byte) 0x00).putInt(counter).array();
			byte[] nonce = AppAttestVerifier.sha256(concat(authData, clientDataHash));
			try {
				Signature signer = Signature.getInstance("SHA256withECDSA");
				signer.initSign(key.getPrivate());
				signer.update(nonce);
				return Base64.getEncoder().encodeToString(CBOR.writeValueAsBytes(Map.of(
						"signature", signer.sign(), "authenticatorData", authData)));
			}
			catch (GeneralSecurityException e) {
				throw new IllegalStateException(e);
			}
		}

		private byte[] rpIdHash() {
			return AppAttestVerifier.sha256(deviceAppId.getBytes(StandardCharsets.UTF_8));
		}

		private X509Certificate leaf(byte[] nonce) {
			Instant now = Instant.now();
			try {
				var builder = new JcaX509v3CertificateBuilder(new X500Name("CN=Fake App Attestation Root CA"),
						BigInteger.valueOf(now.toEpochMilli()), Date.from(now.minus(Duration.ofHours(1))),
						Date.from(now.plus(Duration.ofDays(1))), new X500Name("CN=Fake App Attest key"), key.getPublic())
						.addExtension(new ASN1ObjectIdentifier(AppAttestVerifier.NONCE_EXTENSION_OID), false,
								new DERSequence(new DERTaggedObject(true, 1, new DEROctetString(nonce))));
				return new JcaX509CertificateConverter().getCertificate(
						builder.build(new JcaContentSignerBuilder("SHA256withECDSA").build(rootKey.getPrivate())));
			}
			catch (Exception e) {
				throw new IllegalStateException(e);
			}
		}
	}

	private static byte[] concat(byte[] a, byte[] b) {
		return ByteBuffer.allocate(a.length + b.length).put(a).put(b).array();
	}

	private static KeyPair ec() {
		try {
			KeyPairGenerator gen = KeyPairGenerator.getInstance("EC");
			gen.initialize(new ECGenParameterSpec("secp256r1"));
			return gen.generateKeyPair();
		}
		catch (GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}
}
