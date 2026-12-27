package in.vitasyn.api.report;

import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PdfRenderController {
    private final PdfRenderService pdfRenderService;

    public PdfRenderController(PdfRenderService pdfRenderService) {
        this.pdfRenderService = pdfRenderService;
    }

    @PostMapping(value = "/api/reports/pdf", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<byte[]> render(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @Valid @RequestBody PdfRenderRequest request) {
        byte[] pdf = pdfRenderService.render(authorization, request);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"assessment-report.pdf\"")
                .body(pdf);
    }
}
