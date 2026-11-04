package tn.taxistes.evidence;

import java.io.IOException;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import tn.taxistes.evidence.EvidenceDtos.EvidenceUploaded;

@RestController
@Tag(name = "Evidence", description = "Photos, videos and PDF documents attached to a report by the app that sent it")
class EvidenceController {

	static final String TOKEN_HEADER = "X-Evidence-Token";

	private final EvidenceService evidence;

	EvidenceController(EvidenceService evidence) {
		this.evidence = evidence;
	}

	@PostMapping("/api/v1/reports/{id}/evidence")
	@ResponseStatus(HttpStatus.CREATED)
	@Operation(summary = "Attach one file to a report",
			description = "The raw bytes of one file, with its type in `Content-Type`, and the token returned with "
					+ "the new report (`evidenceUpload.token`) in `X-Evidence-Token`. Only attested Android and iOS "
					+ "apps receive a token. Photos (JPEG, PNG, WebP, HEIC) and PDFs up to 5 MB, videos up to 30 MB "
					+ "and 30 s, 3 files per report. The file is kept as sent, metadata included (date, GPS position, "
					+ "device: part of the evidence), with its SHA-256, and encrypted. It is never public: verified "
					+ "profiles see it once accepted. Send it without an Authorization header.",
			requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true, content = {
					@Content(mediaType = "image/jpeg", schema = @Schema(type = "string", format = "binary")),
					@Content(mediaType = "image/png", schema = @Schema(type = "string", format = "binary")),
					@Content(mediaType = "image/webp", schema = @Schema(type = "string", format = "binary")),
					@Content(mediaType = "image/heic", schema = @Schema(type = "string", format = "binary")),
					@Content(mediaType = "video/mp4", schema = @Schema(type = "string", format = "binary")),
					@Content(mediaType = "video/quicktime", schema = @Schema(type = "string", format = "binary")),
					@Content(mediaType = "application/pdf", schema = @Schema(type = "string", format = "binary")) }))
	@ApiResponse(responseCode = "201", description = "Stored")
	@ApiResponse(responseCode = "400", description = "Empty body (`evidence.empty`)")
	@ApiResponse(responseCode = "403", description = "Token missing, wrong or expired (`evidence.token.*`)")
	@ApiResponse(responseCode = "409", description = "The report already has its maximum of files (`evidence.limit`)")
	@ApiResponse(responseCode = "413", description = "File too large (`evidence.tooLarge`)")
	@ApiResponse(responseCode = "415", description = "Not a JPEG, PNG, WebP, HEIC, MP4, MOV or PDF, or not what Content-Type says")
	@ApiResponse(responseCode = "422", description = "Damaged or encrypted file, or a video longer than 30 s")
	@ApiResponse(responseCode = "503", description = "Evidence is switched off (`evidence.disabled`) or its store is unreachable")
	EvidenceUploaded upload(@PathVariable UUID id,
			@Parameter(description = "From evidenceUpload.token of the new report") @RequestHeader(value = TOKEN_HEADER, required = false) String token,
			HttpServletRequest request) throws IOException {
		return evidence.upload(id, token, request.getContentType(), request.getContentLengthLong(),
				request.getInputStream());
	}
}
