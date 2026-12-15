package pl.srm.emailservice.email.service;

import org.springframework.stereotype.Service;
import pl.srm.emailservice.email.domain.EmailMessage;
import pl.srm.emailservice.email.domain.EmailSender;
import pl.srm.emailservice.email.template.TemplateRenderer;

import java.util.Map;

@Service
public class EmailDispatchService {

    private static final Map<String, String> SUBJECTS = Map.of(
            "registration-confirmation-participant", "Potwierdzenie zgłoszenia uczestnika",
            "registration-confirmation-staff", "Potwierdzenie zgłoszenia kadry",
            "status-update", "Aktualizacja statusu Twojego zgłoszenia",
            "deposit-received", "Potwierdzenie odnotowania wpłaty zaliczki"
    );

    private final EmailSender emailSender;
    private final TemplateRenderer templateRenderer;

    public EmailDispatchService(EmailSender emailSender,
                                TemplateRenderer templateRenderer) {
        this.emailSender = emailSender;
        this.templateRenderer = templateRenderer;
    }

    public boolean sendEmail(String to, String templateName, Map<String, String> variables) {
        String subject = SUBJECTS.get(templateName);
        if (subject == null) {
            throw new IllegalArgumentException("Unknown template: " + templateName);
        }

        String htmlBody = templateRenderer.render(templateName, variables == null ? Map.of() : variables);
        return emailSender.send(new EmailMessage(to, subject, htmlBody, templateName,
                variables == null ? null : variables.get("registrationCode")));
    }
}
