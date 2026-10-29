package tn.taxistes.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.security.KeyPairGenerator;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;

import org.junit.jupiter.api.Test;

import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;

import tn.taxistes.common.ApiException;
import tn.taxistes.support.TestDeviceKey;

class DeviceKeysTest {

	final TestDeviceKey device = new TestDeviceKey();

	@Test
	void acceptsRawAndDerSignaturesOverThePrefixedChallenge() {
		DeviceKeys.PublicKey key = DeviceKeys.parse(device.publicJwk());

		assertThat(DeviceKeys.verify(key.key(), "nonce-1", device.signRaw("nonce-1"))).isTrue();
		assertThat(DeviceKeys.verify(key.key(), "nonce-1", device.signDer("nonce-1"))).isTrue();
		assertThat(DeviceKeys.verify(key.key(), "nonce-1", device.signRaw("nonce-1") + "==")).isTrue();
	}

	@Test
	void rejectsWrongChallengeOtherKeyAndGarbage() {
		DeviceKeys.PublicKey key = DeviceKeys.parse(device.publicJwk());

		assertThat(DeviceKeys.verify(key.key(), "nonce-2", device.signRaw("nonce-1"))).isFalse();
		assertThat(DeviceKeys.verify(key.key(), "nonce-1", new TestDeviceKey().signRaw("nonce-1"))).isFalse();
		assertThat(DeviceKeys.verify(key.key(), "nonce-1", "not base64 !")).isFalse();
		assertThat(DeviceKeys.verify(key.key(), "nonce-1", "AAAA")).isFalse();
	}

	@Test
	void thumbprintIsStableAndIgnoresJsonFormatting() {
		DeviceKeys.PublicKey a = DeviceKeys.parse(device.publicJwk());
		DeviceKeys.PublicKey b = DeviceKeys.parse(device.publicJwk().replace(",", " , "));
		assertThat(a.thumbprint()).isEqualTo(b.thumbprint()).hasSize(43);
	}

	@Test
	void refusesPrivateKeysOtherCurvesAndNonsense() throws Exception {
		KeyPairGenerator gen = KeyPairGenerator.getInstance("EC");
		gen.initialize(new ECGenParameterSpec("secp256r1"));
		var pair = gen.generateKeyPair();
		String privateJwk = new ECKey.Builder(Curve.P_256, (ECPublicKey) pair.getPublic())
				.privateKey((ECPrivateKey) pair.getPrivate()).build().toJSONString();

		gen.initialize(new ECGenParameterSpec("secp384r1"));
		String p384 = new ECKey.Builder(Curve.P_384, (ECPublicKey) gen.generateKeyPair().getPublic()).build()
				.toJSONString();

		for (String jwk : new String[] { privateJwk, p384, "{}", "nonsense" }) {
			assertThatThrownBy(() -> DeviceKeys.parse(jwk))
					.isInstanceOf(ApiException.class)
					.hasMessage("auth.key.invalid");
		}
	}
}
