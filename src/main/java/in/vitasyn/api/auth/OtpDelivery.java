package in.vitasyn.api.auth;

import in.vitasyn.api.config.AppProperties;
import in.vitasyn.api.error.ApiException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

@Service
public class OtpDelivery {
    private final AppProperties properties;
    private final RestClient restClient;
    private final JavaMailSender mailSender;

    public OtpDelivery(
            AppProperties properties,
            RestClient.Builder restClientBuilder,
            org.springframework.beans.factory.ObjectProvider<JavaMailSender> mailSenderProvider) {
        this.properties = properties;
        this.restClient = restClientBuilder.build();
        this.mailSender = mailSenderProvider.getIfAvailable();
    }

    public void sendEmail(String email, String code, String context) {
        if (!properties.getMail().isEnabled() || mailSender == null) {
            throw new ApiException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Email OTP delivery is not configured on the server.");
        }
        SimpleMailMessage message = new SimpleMailMessage();
        message.setTo(email);
        message.setSubject("VitaSyn Free AI - " + context + " OTP");
        message.setText("Your VitaSyn verification code is " + code + ". It expires in 2 minutes.");
        mailSender.send(message);
    }

    public void sendSms(String phone, String code) {
        AppProperties.Twilio twilio = properties.getTwilio();
        if (blank(twilio.getAccountSid()) || blank(twilio.getAuthToken()) || blank(twilio.getFromNumber())) {
            throw new ApiException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Phone OTP delivery is not configured on the server.");
        }
        String endpoint = "https://api.twilio.com/2010-04-01/Accounts/"
                + twilio.getAccountSid() + "/Messages.json";
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("From", twilio.getFromNumber());
        form.add("To", phone);
        form.add("Body", "Your VitaSyn verification code is " + code + ". It expires in 2 minutes.");
        String credentials = Base64.getEncoder().encodeToString(
                (twilio.getAccountSid() + ":" + twilio.getAuthToken()).getBytes(StandardCharsets.UTF_8));
        try {
            restClient.post()
                    .uri(URI.create(endpoint))
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .header("Authorization", "Basic " + credentials)
                    .body(form)
                    .retrieve()
                    .toBodilessEntity();
        } catch (Exception exception) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "Could not send the phone OTP. Please try again.");
        }
    }

    private boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
