package tn.taxistes.common;

import java.util.List;
import java.util.Map;

import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.stereotype.Component;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;

/**
 * Makes the exported contract usable by generated clients. springdoc copies the method's return type
 * onto every {@code @ApiResponse} that declares no content, so errors would look like success bodies and
 * endpoints that only document their errors would have no 200 at all. This:
 * <ul>
 * <li>types every 4xx/5xx response as {@code application/problem+json} {@link #PROBLEM};</li>
 * <li>strips the body of 204 and 304 responses;</li>
 * <li>adds the missing 200 (with the inferred body) when an operation documents no 2xx response.</li>
 * </ul>
 */
@Component
class ContractCustomizer implements OpenApiCustomizer {

	static final String PROBLEM = "Problem";

	@Override
	public void customise(OpenAPI openApi) {
		openApi.getComponents().addSchemas(PROBLEM, problemSchema());
		Content problem = new Content().addMediaType("application/problem+json",
				new MediaType().schema(new Schema<>().$ref("#/components/schemas/" + PROBLEM)));
		openApi.getPaths().values().forEach(path -> path.readOperations().forEach(op -> {
			ApiResponses responses = op.getResponses();
			if (responses == null) {
				return;
			}
			Content inferred = null;
			boolean hasSuccess = false;
			for (Map.Entry<String, ApiResponse> e : responses.entrySet()) {
				String code = e.getKey();
				ApiResponse r = e.getValue();
				if (code.startsWith("2") && !code.equals("204")) {
					hasSuccess = true;
				}
				if (r.getContent() != null && inferred == null) {
					inferred = r.getContent();
				}
				if (code.startsWith("4") || code.startsWith("5")) {
					r.setContent(problem);
				}
				else if (code.equals("204") || code.equals("304")) {
					r.setContent(null);
				}
			}
			if (!hasSuccess && !responses.containsKey("204") && !responses.containsKey("202") && inferred != null) {
				responses.addApiResponse("200", new ApiResponse().description("OK").content(inferred));
			}
		}));
	}

	private static Schema<?> problemSchema() {
		Schema<?> fieldError = new ObjectSchema()
				.addProperty("field", new StringSchema())
				.addProperty("message", new StringSchema());
		return new ObjectSchema()
				.description("RFC 9457 problem detail. `code` is a stable key (e.g. `report.area.unknown`); "
						+ "`detail` is already translated into the Accept-Language language.")
				.addProperty("type", new StringSchema())
				.addProperty("title", new StringSchema())
				.addProperty("status", new IntegerSchema())
				.addProperty("detail", new StringSchema())
				.addProperty("instance", new StringSchema())
				.addProperty("code", new StringSchema())
				.addProperty("errors", new ArraySchema().items(fieldError).description("Validation errors, per field"))
				.required(List.of("status"));
	}
}
