package in.vitasyn.api.report;

import in.vitasyn.api.error.ApiException;
import in.vitasyn.api.security.TokenService;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.http.client.SimpleClientHttpRequestFactory;

@Service
public class PdfRenderService {
    private static final Logger LOG = LoggerFactory.getLogger(PdfRenderService.class);
    private static final int MAX_HTML_BYTES = 1_200_000;

    private final TokenService tokens;
    private final RestClient renderer;
    private final String rendererUrl;
    private final String rendererToken;

    public PdfRenderService(
            TokenService tokens,
            @Value("${vitasyn.pdf-renderer.url:}") String rendererUrl,
            @Value("${vitasyn.pdf-renderer.token:}") String rendererToken) {
        this.tokens = tokens;
        this.rendererUrl = rendererUrl.replaceAll("/+$", "");
        this.rendererToken = rendererToken;
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(3));
        requestFactory.setReadTimeout(Duration.ofSeconds(45));
        this.renderer = RestClient.builder().requestFactory(requestFactory).build();
    }

    public byte[] render(String authorization, PdfRenderRequest request) {
        tokens.requireUserId(authorization);
        if (!StringUtils.hasText(rendererUrl) || !StringUtils.hasText(rendererToken)) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "PDF generation is temporarily unavailable.");
        }
        if (request.html().getBytes(StandardCharsets.UTF_8).length > MAX_HTML_BYTES) {
            throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "The report is too large to export.");
        }

        try {
            byte[] pdf = renderer.post()
                    .uri(rendererUrl + "/render")
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("Authorization", "Bearer " + rendererToken)
                    .body(request)
                    .retrieve()
                    .body(byte[].class);
            if (pdf == null || pdf.length < 5
                    || !"%PDF-".equals(new String(pdf, 0, 5, StandardCharsets.US_ASCII))) {
                throw new IllegalStateException("PDF renderer returned an invalid document.");
            }
            return pdf;
        } catch (RestClientResponseException exception) {
            LOG.warn("PDF renderer returned HTTP {}", exception.getStatusCode().value());
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "PDF generation is temporarily unavailable.");
        } catch (ResourceAccessException exception) {
            LOG.error("PDF renderer is unreachable.", exception);
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "PDF generation is temporarily unavailable.");
        }
    }
}
