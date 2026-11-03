package tn.taxistes.account;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mock.env.MockEnvironment;

class MailConfigTest {

	private final ObjectProvider<JavaMailSender> sender =
			new StaticListableBeanFactory(Map.of("mailSender", new JavaMailSenderImpl())).getBeanProvider(JavaMailSender.class);

	@Test
	void aBlankHostSwitchesEmailRecoveryOff() {
		// Compose passes SPRING_MAIL_HOST= when the setting is left empty: Spring still builds a sender for localhost
		MockEnvironment env = new MockEnvironment().withProperty("spring.mail.host", " ");
		assertThat(new MailConfig().recoveryMailer(sender, null, null, env).available()).isFalse();
	}

	@Test
	void aRealHostSendsEmails() {
		MockEnvironment env = new MockEnvironment().withProperty("spring.mail.host", "smtp.example.org");
		assertThat(new MailConfig().recoveryMailer(sender, null, null, env).available()).isTrue();
	}
}
