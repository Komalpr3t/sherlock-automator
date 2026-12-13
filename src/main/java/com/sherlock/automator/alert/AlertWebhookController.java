package com.sherlock.automator.alert;

import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AlertWebhookController {

    private final AlertIngestionService ingestionService;

    public AlertWebhookController(AlertIngestionService ingestionService) {
        this.ingestionService = ingestionService;
    }

    @PostMapping({"/api/v1/alerts/webhook", "/alert"})
    public ResponseEntity<AlertIngestionResult> receiveAlertmanagerWebhook(
            @Valid @RequestBody AlertmanagerWebhookPayload payload,
            @RequestParam(defaultValue = "false") boolean sync
    ) {
        AlertIngestionResult result = ingestionService.ingest(payload, sync);
        return ResponseEntity.ok(result);
    }
}
