package in.vitasyn.api.report;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record PdfRenderRequest(
        @NotBlank
        @Size(max = 1_200_000)
        String html) {
}
