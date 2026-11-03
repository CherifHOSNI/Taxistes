package tn.taxistes.taxi;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "The taxi a public report is about: enough to recognise it and open its page")
public record TaxiRefDto(
		UUID id,
		@Schema(example = "123TU4567") String plate,
		@Schema(example = "42") String taxiNumber) {

	public static TaxiRefDto of(Taxi taxi) {
		return new TaxiRefDto(taxi.getId(), taxi.getPlateNormalized(), taxi.getTaxiNumber());
	}
}
