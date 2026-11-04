package tn.taxistes.moderation;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import tn.taxistes.moderation.ModerationDtos.CreateStaffRequest;
import tn.taxistes.moderation.ModerationDtos.StaffDto;
import tn.taxistes.moderation.ModerationDtos.StaffSetupLink;

@RestController
@RequestMapping("/api/v1/admin/staff")
@Tag(name = "Staff")
class StaffAdminController {

	private final StaffAuthService staff;

	StaffAdminController(StaffAuthService staff) {
		this.staff = staff;
	}

	@GetMapping
	@Operation(summary = "All staff accounts (ADMIN)")
	List<StaffDto> list() {
		return staff.list();
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	@Operation(summary = "Create a staff account (ADMIN)", description = "Returns its single-use setup link token.")
	@ApiResponse(responseCode = "400", description = "A VERIFIED account without its organisation")
	@ApiResponse(responseCode = "409", description = "This e-mail already has an account")
	StaffSetupLink create(@Valid @RequestBody CreateStaffRequest body) {
		return staff.create(body.email(), body.role(), body.organisation());
	}

	@PostMapping("/{id}/reset")
	@Operation(summary = "Wipe password and authenticator, issue a new setup link (ADMIN)")
	@ApiResponse(responseCode = "404", description = "Unknown staff account")
	StaffSetupLink reset(@PathVariable UUID id) {
		return staff.reset(id);
	}

	@PostMapping("/{id}/disable")
	@Operation(summary = "Disable a staff account; its tokens stop working at once (ADMIN)")
	@ApiResponse(responseCode = "400", description = "An administrator cannot disable their own account")
	StaffDto disable(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
		return staff.setDisabled(id, true, UUID.fromString(jwt.getSubject()));
	}

	@PostMapping("/{id}/enable")
	@Operation(summary = "Enable a disabled staff account (ADMIN)")
	StaffDto enable(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
		return staff.setDisabled(id, false, UUID.fromString(jwt.getSubject()));
	}
}
