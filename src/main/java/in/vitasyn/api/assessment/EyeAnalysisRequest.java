package in.vitasyn.api.assessment;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record EyeAnalysisRequest(
        @NotNull @Min(0) @Max(10) Integer colorStagesPassed,
        @NotNull @Min(0) @Max(100) Integer colorPoints,
        @NotNull @Min(0) @Max(15) Integer acuityScore,
        @NotNull @Min(0) @Max(5) Integer leftEyeScore,
        @NotNull @Min(0) @Max(5) Integer rightEyeScore,
        @NotNull @Min(0) @Max(5) Integer bothEyesScore,
        @NotNull Boolean dryEyes,
        @NotNull Boolean havePower,
        @NotBlank @Pattern(regexp = "none|positive|negative") String powerType,
        @NotBlank @Pattern(regexp = "below1|1to3|above3") String screenTime,
        @NotNull Boolean usingPhoneAtNight,
        @NotNull Boolean eyeIrritationDuringTest,
        @NotNull Boolean wateryEyesDuringTest,
        @NotNull Boolean headacheAfterScreenUse,
        @NotNull Boolean blurryVisionAfterProlongedUse,
        @NotNull @Min(0) @Max(5) Integer symptomCount,
        @Pattern(regexp = "en|ta") String language) {

    public EyeAnalysisRequest {
        powerType = powerType == null || powerType.isBlank() ? "none" : powerType.trim();
        language = language == null || language.isBlank() ? "en" : language.trim();
    }
}
