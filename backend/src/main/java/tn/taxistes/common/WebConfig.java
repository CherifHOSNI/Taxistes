package tn.taxistes.common;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.LocaleResolver;
import org.springframework.web.servlet.i18n.AcceptHeaderLocaleResolver;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.security.SecurityScheme;

@Configuration
class WebConfig {

	/** Language comes from {@code Accept-Language}; unsupported languages fall back to English. */
	@Bean
	LocaleResolver localeResolver() {
		AcceptHeaderLocaleResolver resolver = new AcceptHeaderLocaleResolver();
		resolver.setDefaultLocale(SupportedLocales.ENGLISH);
		resolver.setSupportedLocales(SupportedLocales.ALL);
		return resolver;
	}

	@Bean
	OpenAPI openApi() {
		return new OpenAPI()
				.components(new Components().addSecuritySchemes("bearer", new SecurityScheme()
						.type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")
						.description("ES256 access token from /api/v1/auth (15 minutes)")))
				.info(new Info()
						.title("Taxistes API")
						.version("v1")
						.description("""
								Public API for reporting abusive taxi drivers in Tunisia.

								* Reporting and browsing the map need **no account**.
								* Send `Accept-Language: en | fr | ar-TN` to get localized labels and error messages.
								* Send `X-Install-Id` (a random id generated once per app install) so abuse limits \
								apply per device instead of per network. It is only ever stored as a keyed hash.
								* Send `X-Client-Platform: IOS | ANDROID | WEB` for aggregate statistics.
								* Accounts are optional and anonymous: a device key pair and a random pseudonym, \
								never a password, phone number or name (see the Auth endpoints).
								""")
						.license(new License().name("AGPL-3.0-or-later").identifier("AGPL-3.0-or-later")));
	}
}
