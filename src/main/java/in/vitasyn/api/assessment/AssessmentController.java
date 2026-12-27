package in.vitasyn.api.assessment;

import java.util.List;
import java.util.Map;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
public class AssessmentController {
    private final AssessmentService assessments;

    public AssessmentController(AssessmentService assessments) {
        this.assessments = assessments;
    }

    @PostMapping(value = "/api/hair/verify", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, Object> verifyHair(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam("image") MultipartFile image) {
        return assessments.verifyHairImage(authorization, image);
    }

    @PostMapping("/api/hair/analyze")
    public Map<String, Object> analyzeHair(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @Valid @RequestBody HairAnalysisRequest body) {
        return assessments.analyzeHair(authorization, body);
    }

    @PostMapping("/api/eye/analyze")
    public Map<String, Object> analyzeEye(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @Valid @RequestBody EyeAnalysisRequest body,
            HttpServletRequest request) {
        return assessments.analyzeEye(authorization, body, request.getRemoteAddr());
    }

    @GetMapping("/api/history")
    public Map<String, Object> history(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam(defaultValue = "25") int limit) {
        List<Map<String, Object>> records = assessments.history(authorization, limit);
        return Map.of("success", true, "data", records);
    }

    @GetMapping("/api/history/{id}")
    public Map<String, Object> historyItem(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String id) {
        return Map.of("success", true, "data", assessments.historyItem(authorization, id));
    }
}
