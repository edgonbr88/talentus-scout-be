package com.talentus.scout.web.controller;

import com.talentus.scout.service.bulkimport.TutorActivationService;
import com.talentus.scout.web.dto.bulkimport.TutorActivationRequestDto;
import com.talentus.scout.web.dto.bulkimport.TutorRejectionRequestDto;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/auth/tutor")
@RequiredArgsConstructor
@Slf4j
public class TutorActivationController {

    private final TutorActivationService tutorActivationService;

    @PostMapping("/activate")
    public ResponseEntity<Map<String, String>> activateTutorAccount(
            @Valid @RequestBody TutorActivationRequestDto request,
            HttpServletRequest httpRequest
    ) {
        String clientIp = extractClientIp(httpRequest);
        String userAgent = extractUserAgent(httpRequest);
        tutorActivationService.activateTutorAccount(request, clientIp, userAgent);
        return ResponseEntity.ok(Map.of(
                "message",
                "Cuenta activada y consentimiento LOPNNA registrado exitosamente. Ya puedes iniciar sesión con tu nueva contraseña."
        ));
    }

    @PostMapping("/reject")
    public ResponseEntity<Map<String, String>> rejectTutorRegistration(
            @Valid @RequestBody TutorRejectionRequestDto request
    ) {
        tutorActivationService.rejectTutorRegistration(request);
        return ResponseEntity.ok(Map.of("message", "El registro ha sido rechazado y los datos del representado han sido eliminados de la plataforma."));
    }

    private String extractClientIp(HttpServletRequest httpRequest) {
        if (httpRequest == null) {
            return "127.0.0.1";
        }
        String cfIp = httpRequest.getHeader("CF-Connecting-IP");
        if (cfIp != null && !cfIp.isBlank()) {
            return cfIp.trim();
        }
        String xff = httpRequest.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            return xff.split(",")[0].trim();
        }
        String remoteAddr = httpRequest.getRemoteAddr();
        return (remoteAddr != null && !remoteAddr.isBlank()) ? remoteAddr.trim() : "127.0.0.1";
    }

    private String extractUserAgent(HttpServletRequest httpRequest) {
        if (httpRequest == null) {
            return "UNKNOWN";
        }
        String userAgent = httpRequest.getHeader("User-Agent");
        return (userAgent != null && !userAgent.isBlank()) ? userAgent.trim() : "UNKNOWN";
    }
}
