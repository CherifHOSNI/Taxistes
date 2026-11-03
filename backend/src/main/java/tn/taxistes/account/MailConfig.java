package tn.taxistes.account;

import java.util.Locale;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.MessageSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.util.StringUtils;

import tn.taxistes.common.TaxistesProperties;

@Configuration
class MailConfig {

	private static final Logger log = LoggerFactory.getLogger(MailConfig.class);

	/**
	 * SMTP when {@code spring.mail.host} is set, otherwise e-mail recovery is switched off. A blank host counts as
	 * unset: Compose passes {@code SPRING_MAIL_HOST=} when the setting is left empty, and Spring would then send
	 * to localhost.
	 */
	@Bean
	RecoveryMailer recoveryMailer(ObjectProvider<JavaMailSender> sender, MessageSource messages,
			TaxistesProperties props, Environment env) {
		JavaMailSender smtp = sender.getIfAvailable();
		if (smtp == null || !StringUtils.hasText(env.getProperty("spring.mail.host"))) {
			log.info("No spring.mail.host configured — e-mail recovery is disabled; recovery codes still work.");
			return RecoveryMailer.UNAVAILABLE;
		}
		return new RecoveryMailer() {
			@Override
			public boolean available() {
				return true;
			}

			@Override
			public void send(String to, String code, Purpose purpose, Locale locale) {
				String prefix = "mail." + purpose.name().toLowerCase(Locale.ROOT);
				SimpleMailMessage mail = new SimpleMailMessage();
				mail.setFrom(props.auth().mailFrom());
				mail.setTo(to);
				mail.setSubject(messages.getMessage(prefix + ".subject", null, locale));
				mail.setText(messages.getMessage(prefix + ".body", new Object[] { code }, locale));
				try {
					smtp.send(mail);
				}
				catch (MailException e) {
					// never log the address
					log.error("Recovery e-mail could not be sent: {}", e.getClass().getSimpleName());
				}
			}
		};
	}
}
