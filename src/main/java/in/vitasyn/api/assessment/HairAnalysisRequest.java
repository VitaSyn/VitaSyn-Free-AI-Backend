package in.vitasyn.api.assessment;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record HairAnalysisRequest(
        @NotBlank @Pattern(regexp = "dry|normal|oily") String dryness,
        @NotBlank @Pattern(regexp = "fast|medium|slow") String growthRate,
        @NotNull Boolean itching,
        @NotNull Boolean dandruff,
        @NotNull Boolean headLice,
        @NotBlank @Pattern(regexp = "none|mild|moderate|severe") String hairFallIntensity,
        @NotBlank @Pattern(regexp = "under1month|1to3months|3to6months|over6months") String hairFallDuration,
        @NotBlank @Pattern(regexp = "0to1|2to3|4to5|6to7") String washFrequency,
        @NotBlank @Pattern(regexp = "never|once|2to3|4plus") String oilFrequency,
        @NotBlank @Pattern(regexp = "dry|normal|oily|unsure") String scalpType,
        @NotNull Boolean recentTrigger,
        @NotBlank @Pattern(regexp = "cold|normal|hot") String rinseTemperature,
        @Size(max = 1000) String imageDescription,
        @NotNull @Min(1) @Max(7) Integer hairStage,
        @NotBlank @Size(max = 1000) String hairStageDescription,
        @NotNull @AssertTrue Boolean isHairDetected,
        @NotBlank @Size(max = 4096) String verificationToken,
        @Pattern(regexp = "en|ta") String language) {

    public HairAnalysisRequest {
        imageDescription = imageDescription == null ? "" : imageDescription.trim();
        language = language == null || language.isBlank() ? "en" : language.trim();
    }
}
