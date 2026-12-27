package in.vitasyn.api.assessment;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import in.vitasyn.api.config.AppProperties;
import in.vitasyn.api.data.DatabaseStore;
import in.vitasyn.api.error.ApiException;
import in.vitasyn.api.security.TokenService;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;

class AssessmentRequestValidationTest {
    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @Test
    void hairRequestRejectsMissingAnswers() {
        HairAnalysisRequest request = new HairAnalysisRequest(
                "dry", "medium", null, false, false, "none", "under1month",
                "2to3", "once", "normal", false, "normal", null,
                3, "Verified visual description", true, "verification-token", "en");

        assertFalse(validator.validate(request).isEmpty());
    }

    @Test
    void eyeRequestRejectsUnsupportedQuestionValues() {
        EyeAnalysisRequest request = new EyeAnalysisRequest(
                8, 80, 12, 4, 4, 4, false, false, "none", "unlimited",
                false, false, false, false, false, 0, "en");

        assertFalse(validator.validate(request).isEmpty());
    }

    @Test
    void eyeAnalysisRejectsInconsistentDerivedScores() {
        DatabaseStore store = mock(DatabaseStore.class);
        when(store.allowRequest(anyString(), anyInt(), anyInt())).thenReturn(true);
        AssessmentService service = new AssessmentService(
                store, mock(TokenService.class), new AppProperties(), new ObjectMapper());
        EyeAnalysisRequest request = new EyeAnalysisRequest(
                8, 70, 12, 4, 4, 4, false, false, "none", "1to3",
                false, false, false, false, false, 0, "en");

        assertThrows(ApiException.class, () -> service.analyzeEye(null, request, "127.0.0.1"));
        verify(store).allowRequest(anyString(), anyInt(), anyInt());
    }
}
