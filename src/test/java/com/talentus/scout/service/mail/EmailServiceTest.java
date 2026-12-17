package com.talentus.scout.service.mail;

import com.resend.Resend;
import com.resend.services.emails.Emails;
import com.resend.services.emails.model.CreateEmailOptions;
import com.resend.services.emails.model.CreateEmailResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EmailServiceTest {

    @InjectMocks
    private EmailService emailService;

    @Mock
    private Resend resend;

    @Mock
    private Emails emails;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(emailService, "mailEnabled", false);
        ReflectionTestUtils.setField(emailService, "mailFrom", "contacto@talentusscout.com");
        ReflectionTestUtils.setField(emailService, "apiKey", "");
        ReflectionTestUtils.setField(emailService, "brandingLogoUrl", "https://talentusscout.com/assets/branding/ts-imagotipo-dark-email.png");
        ReflectionTestUtils.setField(emailService, "frontendBaseUrl", "https://talentusscout.com");
        emailService.init();
    }

    @Test
    @DisplayName("Debe cargar plantillas de correo y contener la variable dinámica ##LOGO_URL## sin logo obsoleto ni H1 redundante")
    void testTemplatesContainDynamicLogoPlaceholder() {
        String verificationTemplate = (String) ReflectionTestUtils.getField(emailService, "emailVerificationTemplate");
        String inviteTemplate = (String) ReflectionTestUtils.getField(emailService, "certificationInviteTemplate");

        assertThat(verificationTemplate).isNotNull();
        assertThat(verificationTemplate).contains("##LOGO_URL##");
        assertThat(verificationTemplate).doesNotContain("https://i.imgur.com/9j8oQ2B.png");
        assertThat(verificationTemplate).doesNotContain("<h1 class=\"brand-title\">TALENTUS <span>SCOUT</span></h1>");
        assertThat(verificationTemplate).contains("height=\"110\"");

        assertThat(inviteTemplate).isNotNull();
        assertThat(inviteTemplate).contains("##LOGO_URL##");
        assertThat(inviteTemplate).doesNotContain("https://i.imgur.com/9j8oQ2B.png");
        assertThat(inviteTemplate).doesNotContain("<h1 class=\"brand-title\">TALENTUS <span>SCOUT</span></h1>");
        assertThat(inviteTemplate).contains("height=\"110\"");
    }

    @Test
    @DisplayName("buildLogoHeaderHtml genera cabecera con nuevo logo y dimensiones optimizadas de 110px")
    void testBuildLogoHeaderHtml() {
        String headerHtml = emailService.buildLogoHeaderHtml();
        assertThat(headerHtml).contains("https://talentusscout.com/assets/branding/ts-imagotipo-dark-email.png");
        assertThat(headerHtml).contains("height='110'");
        assertThat(headerHtml).contains("max-height: 120px;");
    }

    @Test
    @DisplayName("sendEmailVerification debe retornar true en modo mock cuando mailEnabled=false")
    void testSendEmailVerificationMock() {
        boolean sent = emailService.sendEmailVerification("tutor@example.com", "Carlos Perez", "https://talentusscout.com/verify?token=123");
        assertThat(sent).isTrue();
        verifyNoInteractions(resend);
    }

    @Test
    @DisplayName("sendCertificationInvite debe retornar true en modo mock")
    void testSendCertificationInviteMock() {
        boolean sent = emailService.sendCertificationInvite(
                "coach@club.com", "Entrenador Luis", "Juan Perez",
                "Carlos Perez", "Acreditación Física", "Ficha Médica y Antropométrica",
                "https://talentusscout.com/certify/token-abc", 7
        );
        assertThat(sent).isTrue();
        verifyNoInteractions(resend);
    }

    @Test
    @DisplayName("sendPaymentStatusNotification debe procesar notificación aprobada y rechazada en modo mock")
    void testSendPaymentStatusNotificationMock() {
        boolean sentApproved = emailService.sendPaymentStatusNotification(
                "tutor@example.com", "Carlos Perez", "Juan Perez", "Plan Pro Trimestral", true, null
        );
        assertThat(sentApproved).isTrue();

        boolean sentRejected = emailService.sendPaymentStatusNotification(
                "tutor@example.com", "Carlos Perez", "Juan Perez", "Plan Pro Trimestral", false, "Referencia inválida"
        );
        assertThat(sentRejected).isTrue();
        verifyNoInteractions(resend);
    }

    @Test
    @DisplayName("sendLegalVerificationResolutionNotification debe procesar notificación en modo mock")
    void testSendLegalVerificationResolutionNotificationMock() {
        boolean sent = emailService.sendLegalVerificationResolutionNotification(
                "tutor@example.com", "Carlos Perez", "Juan Perez", true, null
        );
        assertThat(sent).isTrue();
        verifyNoInteractions(resend);
    }

    @Test
    @DisplayName("sendScoutVerificationResolutionNotification debe procesar notificación de acreditación en modo mock")
    void testSendScoutVerificationResolutionNotificationMock() {
        boolean sent = emailService.sendScoutVerificationResolutionNotification(
                "scout@club.com", "Mauricio Ojeador", true, null
        );
        assertThat(sent).isTrue();
        verifyNoInteractions(resend);
    }

    @Test
    @DisplayName("sendBadgeCertificationResolutionNotification debe procesar resolución de insignia en modo mock")
    void testSendBadgeCertificationResolutionNotificationMock() {
        boolean sent = emailService.sendBadgeCertificationResolutionNotification(
                "tutor@example.com", "Carlos Perez", "Juan Perez", "Goleador Torneo", "Mérito Deportivo", true, null
        );
        assertThat(sent).isTrue();
        verifyNoInteractions(resend);
    }

    @Test
    @DisplayName("Debe despachar correo real exitosamente vía Resend cuando mailEnabled=true y reemplazar ##LOGO_URL## por la URL oficial")
    void testDispatchEmailRealSuccess() throws Exception {
        ReflectionTestUtils.setField(emailService, "mailEnabled", true);
        ReflectionTestUtils.setField(emailService, "apiKey", "re_test_key_12345");

        CreateEmailResponse mockResponse = mock(CreateEmailResponse.class);
        when(mockResponse.getId()).thenReturn("resend_msg_test_abc123");
        when(resend.emails()).thenReturn(emails);
        ArgumentCaptor<CreateEmailOptions> captor = ArgumentCaptor.forClass(CreateEmailOptions.class);
        when(emails.send(captor.capture())).thenReturn(mockResponse);

        boolean sent = emailService.sendEmailVerification("destinatario@real.com", "Tutor Real", "https://talentusscout.com/verify?token=xyz");

        assertThat(sent).isTrue();
        verify(resend, times(1)).emails();
        verify(emails, times(1)).send(any(CreateEmailOptions.class));

        String renderedHtml = captor.getValue().getHtml();
        assertThat(renderedHtml).contains("https://talentusscout.com/assets/branding/ts-imagotipo-dark-email.png");
        assertThat(renderedHtml).doesNotContain("##LOGO_URL##");
        assertThat(renderedHtml).doesNotContain("9j8oQ2B.png");
        assertThat(renderedHtml).doesNotContain("<h1 class=\"brand-title\">");
        assertThat(renderedHtml).contains("height=\"110\"");
    }

    @Test
    @DisplayName("sendCertificationInvite debe despachar plantilla con el nuevo logo y sin tags redundantes")
    void testSendCertificationInviteRealSuccess() throws Exception {
        ReflectionTestUtils.setField(emailService, "mailEnabled", true);
        ReflectionTestUtils.setField(emailService, "apiKey", "re_test_key_12345");

        CreateEmailResponse mockResponse = mock(CreateEmailResponse.class);
        when(mockResponse.getId()).thenReturn("resend_msg_invite_123");
        when(resend.emails()).thenReturn(emails);
        ArgumentCaptor<CreateEmailOptions> captor = ArgumentCaptor.forClass(CreateEmailOptions.class);
        when(emails.send(captor.capture())).thenReturn(mockResponse);

        boolean sent = emailService.sendCertificationInvite(
                "coach@club.com", "Entrenador Luis", "Juan Perez",
                "Carlos Perez", "Acreditación Física", "Ficha Médica y Antropométrica",
                "https://talentusscout.com/certify/token-abc", 7
        );

        assertThat(sent).isTrue();
        String renderedHtml = captor.getValue().getHtml();
        assertThat(renderedHtml).contains("https://talentusscout.com/assets/branding/ts-imagotipo-dark-email.png");
        assertThat(renderedHtml).doesNotContain("##LOGO_URL##");
        assertThat(renderedHtml).doesNotContain("9j8oQ2B.png");
        assertThat(renderedHtml).doesNotContain("<h1 class=\"brand-title\">");
        assertThat(renderedHtml).contains("height=\"110\"");
    }

    @Test
    @DisplayName("Debe manejar excepciones de Resend retornando false sin propagar error")
    void testDispatchEmailHandlesResendException() throws Exception {
        ReflectionTestUtils.setField(emailService, "mailEnabled", true);
        ReflectionTestUtils.setField(emailService, "apiKey", "re_test_key_12345");

        when(resend.emails()).thenReturn(emails);
        when(emails.send(any(CreateEmailOptions.class))).thenThrow(new RuntimeException("Simulated Resend API 401 Unauthorized"));

        boolean sent = emailService.sendEmailVerification("destinatario@real.com", "Tutor Real", "https://talentusscout.com/verify?token=xyz");

        assertThat(sent).isFalse();
        verify(resend, times(1)).emails();
        verify(emails, times(1)).send(any(CreateEmailOptions.class));
    }

    @Test
    @DisplayName("sendScoutVerificationResolutionNotification debe incluir frontendBaseUrl dinámica y ningún dominio obsoleto")
    void testSendScoutVerificationResolutionNotificationDynamicLinks() throws Exception {
        ReflectionTestUtils.setField(emailService, "mailEnabled", true);
        ReflectionTestUtils.setField(emailService, "apiKey", "re_test_key_12345");
        ReflectionTestUtils.setField(emailService, "frontendBaseUrl", "https://talentusscout.com");

        CreateEmailResponse mockResponse = mock(CreateEmailResponse.class);
        when(mockResponse.getId()).thenReturn("resend_scout_123");
        when(resend.emails()).thenReturn(emails);
        when(emails.send(any(CreateEmailOptions.class))).thenReturn(mockResponse);

        ArgumentCaptor<CreateEmailOptions> captor = ArgumentCaptor.forClass(CreateEmailOptions.class);

        // Caso 1: Aprobado -> /scout/directory
        emailService.sendScoutVerificationResolutionNotification("scout@club.com", "Mauricio Ojeador", true, null);
        verify(emails, times(1)).send(captor.capture());
        String htmlApproved = captor.getValue().getHtml();

        assertThat(htmlApproved).contains("href='https://talentusscout.com/scout/directory'");
        assertThat(htmlApproved).contains("height='110'");
        assertThat(htmlApproved).contains("https://talentusscout.com/assets/branding/ts-imagotipo-dark-email.png");
        assertThat(htmlApproved).doesNotContain("talentus.app");

        // Caso 2: Rechazado / Subsanación -> /login
        emailService.sendScoutVerificationResolutionNotification("scout@club.com", "Mauricio Ojeador", false, "Credencial ilegible");
        verify(emails, times(2)).send(captor.capture());
        String htmlRejected = captor.getValue().getHtml();

        assertThat(htmlRejected).contains("href='https://talentusscout.com/login'");
        assertThat(htmlRejected).doesNotContain("talentus.app");
    }

    @Test
    @DisplayName("sendLegalVerificationResolutionNotification debe incluir frontendBaseUrl dinámica hacia /dashboard")
    void testSendLegalVerificationResolutionNotificationDynamicLinks() throws Exception {
        ReflectionTestUtils.setField(emailService, "mailEnabled", true);
        ReflectionTestUtils.setField(emailService, "apiKey", "re_test_key_12345");
        ReflectionTestUtils.setField(emailService, "frontendBaseUrl", "https://talentusscout.com");

        CreateEmailResponse mockResponse = mock(CreateEmailResponse.class);
        when(mockResponse.getId()).thenReturn("resend_legal_123");
        when(resend.emails()).thenReturn(emails);
        when(emails.send(any(CreateEmailOptions.class))).thenReturn(mockResponse);

        ArgumentCaptor<CreateEmailOptions> captor = ArgumentCaptor.forClass(CreateEmailOptions.class);

        // Aprobado
        emailService.sendLegalVerificationResolutionNotification("tutor@example.com", "Carlos", "Juan", true, null);
        verify(emails, times(1)).send(captor.capture());
        String htmlApproved = captor.getValue().getHtml();
        assertThat(htmlApproved).contains("href='https://talentusscout.com/dashboard'");
        assertThat(htmlApproved).doesNotContain("talentus.app");

        // Observado
        emailService.sendLegalVerificationResolutionNotification("tutor@example.com", "Carlos", "Juan", false, "Partida borrosa");
        verify(emails, times(2)).send(captor.capture());
        String htmlRejected = captor.getValue().getHtml();
        assertThat(htmlRejected).contains("href='https://talentusscout.com/dashboard'");
        assertThat(htmlRejected).doesNotContain("talentus.app");
    }

    @Test
    @DisplayName("sendBadgeCertificationResolutionNotification debe incluir frontendBaseUrl dinámica hacia /dashboard")
    void testSendBadgeCertificationResolutionNotificationDynamicLinks() throws Exception {
        ReflectionTestUtils.setField(emailService, "mailEnabled", true);
        ReflectionTestUtils.setField(emailService, "apiKey", "re_test_key_12345");
        ReflectionTestUtils.setField(emailService, "frontendBaseUrl", "https://talentusscout.com");

        CreateEmailResponse mockResponse = mock(CreateEmailResponse.class);
        when(mockResponse.getId()).thenReturn("resend_badge_123");
        when(resend.emails()).thenReturn(emails);
        when(emails.send(any(CreateEmailOptions.class))).thenReturn(mockResponse);

        ArgumentCaptor<CreateEmailOptions> captor = ArgumentCaptor.forClass(CreateEmailOptions.class);

        // Aprobado
        emailService.sendBadgeCertificationResolutionNotification("tutor@example.com", "Carlos", "Juan", "Velocidad", "Física", true, null);
        verify(emails, times(1)).send(captor.capture());
        assertThat(captor.getValue().getHtml()).contains("href='https://talentusscout.com/dashboard'");
        assertThat(captor.getValue().getHtml()).doesNotContain("talentus.app");

        // Observado
        emailService.sendBadgeCertificationResolutionNotification("tutor@example.com", "Carlos", "Juan", "Velocidad", "Física", false, "Sin firma");
        verify(emails, times(2)).send(captor.capture());
        assertThat(captor.getValue().getHtml()).contains("href='https://talentusscout.com/dashboard'");
        assertThat(captor.getValue().getHtml()).doesNotContain("talentus.app");
    }

    @Test
    @DisplayName("sendScoutClubRevocationNotification debe incluir frontendBaseUrl dinámica hacia /login")
    void testSendScoutClubRevocationNotificationDynamicLinks() throws Exception {
        ReflectionTestUtils.setField(emailService, "mailEnabled", true);
        ReflectionTestUtils.setField(emailService, "apiKey", "re_test_key_12345");
        ReflectionTestUtils.setField(emailService, "frontendBaseUrl", "https://talentusscout.com");

        CreateEmailResponse mockResponse = mock(CreateEmailResponse.class);
        when(mockResponse.getId()).thenReturn("resend_revocation_123");
        when(resend.emails()).thenReturn(emails);
        when(emails.send(any(CreateEmailOptions.class))).thenReturn(mockResponse);

        ArgumentCaptor<CreateEmailOptions> captor = ArgumentCaptor.forClass(CreateEmailOptions.class);

        emailService.sendScoutClubRevocationNotification("scout@club.com", "Mauricio Ojeador", "Academia Futuro", "Club disuelto");
        verify(emails, times(1)).send(captor.capture());
        assertThat(captor.getValue().getHtml()).contains("href='https://talentusscout.com/login'");
        assertThat(captor.getValue().getHtml()).doesNotContain("talentus.app");
        assertThat(captor.getValue().getHtml()).contains("normativas federativas deportivas internacionales aplicables");
        assertThat(captor.getValue().getHtml()).doesNotContain("LOPNNA / FIFA");
    }

    @Test
    @DisplayName("sendPaymentInvitationEmail y plantilla de verificación deben reflejar alcance multideporte")
    void testMultisportEmailCopyWithoutFootballOnlyPhrasing() throws Exception {
        ReflectionTestUtils.setField(emailService, "mailEnabled", true);
        ReflectionTestUtils.setField(emailService, "apiKey", "re_test_key_12345");

        CreateEmailResponse mockResponse = mock(CreateEmailResponse.class);
        when(mockResponse.getId()).thenReturn("resend_multisport_123");
        when(resend.emails()).thenReturn(emails);
        ArgumentCaptor<CreateEmailOptions> captor = ArgumentCaptor.forClass(CreateEmailOptions.class);
        when(emails.send(captor.capture())).thenReturn(mockResponse);

        String verificationTemplate = (String) ReflectionTestUtils.getField(emailService, "emailVerificationTemplate");
        assertThat(verificationTemplate).contains("talento deportivo formativo juvenil");
        assertThat(verificationTemplate).doesNotContain("fútbol formativo juvenil");

        boolean sent = emailService.sendPaymentInvitationEmail(
                "tutor@example.com",
                "Carlos Pérez",
                "Camila Pérez",
                "https://talentusscout.com/pagos/123",
                "CLUB20",
                "20% de descuento",
                "31/12/2026"
        );

        assertThat(sent).isTrue();
        String html = captor.getValue().getHtml();
        assertThat(html).contains("directorio deportivo digital multideporte");
        assertThat(html).contains("atletas en ninguna disciplina deportiva");
        assertThat(html).doesNotContain("futbolistas");
    }

    @Test
    @DisplayName("getBaseUrl debe normalizar trailing slash y usar fallback si está vacío")
    void testGetBaseUrlNormalization() {
        ReflectionTestUtils.setField(emailService, "frontendBaseUrl", "https://talentusscout.com/");
        assertThat(emailService.getBaseUrl()).isEqualTo("https://talentusscout.com");

        ReflectionTestUtils.setField(emailService, "frontendBaseUrl", "http://localhost:4200");
        assertThat(emailService.getBaseUrl()).isEqualTo("http://localhost:4200");

        ReflectionTestUtils.setField(emailService, "frontendBaseUrl", "   ");
        assertThat(emailService.getBaseUrl()).isEqualTo("https://talentusscout.com");

        ReflectionTestUtils.setField(emailService, "frontendBaseUrl", null);
        assertThat(emailService.getBaseUrl()).isEqualTo("https://talentusscout.com");
    }

    @Test
    @DisplayName("sendTutorBulkImportInvite debe retornar true en modo mock sin lanzar MissingFormatArgumentException")
    void testSendTutorBulkImportInviteMock() {
        boolean sent = emailService.sendTutorBulkImportInvite(
                "edelwis.pua@example.com",
                "Edelwis Púa",
                "Atleta Prueba",
                "Academia Cracks",
                "https://talentusscout.com/auth/activar-tutor?token=tok-123",
                "https://talentusscout.com/auth/rechazar-tutor?token=tok-123"
        );
        assertThat(sent).isTrue();
        verifyNoInteractions(resend);
    }

    @Test
    @DisplayName("sendTutorBulkImportInvite debe renderizar HTML balanceado con logo único y despachar vía Resend")
    void testSendTutorBulkImportInviteRealSuccess() throws Exception {
        ReflectionTestUtils.setField(emailService, "mailEnabled", true);
        ReflectionTestUtils.setField(emailService, "apiKey", "re_test_key_12345");

        CreateEmailResponse mockResponse = mock(CreateEmailResponse.class);
        when(mockResponse.getId()).thenReturn("resend_tutor_invite_123");
        when(resend.emails()).thenReturn(emails);
        ArgumentCaptor<CreateEmailOptions> captor = ArgumentCaptor.forClass(CreateEmailOptions.class);
        when(emails.send(captor.capture())).thenReturn(mockResponse);

        String activationLink = "https://talentusscout.com/auth/activar-tutor?token=uuid-token-abc";
        String rejectLink = "https://talentusscout.com/auth/rechazar-tutor?token=uuid-token-abc";

        boolean sent = emailService.sendTutorBulkImportInvite(
                "edelwis.pua@example.com",
                "Edelwis Púa",
                "Mateo Púa",
                "Academia Cracks",
                activationLink,
                rejectLink
        );

        assertThat(sent).isTrue();
        verify(resend, times(1)).emails();
        verify(emails, times(1)).send(any(CreateEmailOptions.class));

        CreateEmailOptions sentOptions = captor.getValue();
        assertThat(sentOptions.getSubject()).isEqualTo("Registro de Atleta por Academia Cracks — Talentus Scout");
        assertThat(sentOptions.getTo()).containsExactly("edelwis.pua@example.com");

        String html = sentOptions.getHtml();
        assertThat(html).contains("https://talentusscout.com/assets/branding/ts-imagotipo-dark-email.png");
        assertThat(html).containsOnlyOnce("<img ");
        assertThat(html).doesNotContain("max-height: 48px");
        assertThat(html).contains("Estimado(a) Edelwis Púa,");
        assertThat(html).contains("<strong>Academia Cracks</strong>");
        assertThat(html).contains("<strong>Mateo Púa</strong>");
        assertThat(html).contains("href='" + activationLink + "'");
        assertThat(html).contains("(edelwis.pua@example.com)");
        assertThat(html).contains("href='" + rejectLink + "'");

        int openDivs = html.split("<div", -1).length - 1;
        int closeDivs = html.split("</div>", -1).length - 1;
        assertThat(openDivs).isEqualTo(closeDivs);
    }

    @Test
    @DisplayName("sendPasswordResetEmail debe formatear plantilla y despachar vía Resend")
    void testSendPasswordResetEmailRealSuccess() throws Exception {
        ReflectionTestUtils.setField(emailService, "mailEnabled", true);
        ReflectionTestUtils.setField(emailService, "apiKey", "re_test_key_12345");

        CreateEmailResponse mockResponse = mock(CreateEmailResponse.class);
        when(mockResponse.getId()).thenReturn("resend_reset_123");
        when(resend.emails()).thenReturn(emails);
        ArgumentCaptor<CreateEmailOptions> captor = ArgumentCaptor.forClass(CreateEmailOptions.class);
        when(emails.send(captor.capture())).thenReturn(mockResponse);

        String resetLink = "https://talentusscout.com/auth/reset-password?token=reset-xyz";
        boolean sent = emailService.sendPasswordResetEmail("tutor@example.com", "Edelwis Púa", resetLink);

        assertThat(sent).isTrue();
        String html = captor.getValue().getHtml();
        assertThat(html).contains("Hola Edelwis Púa,");
        assertThat(html).contains("href='" + resetLink + "'");
        assertThat(html).containsOnlyOnce("<img ");
    }

    @Test
    @DisplayName("sendPaymentReversedNotification debe formatear plantilla y despachar vía Resend")
    void testSendPaymentReversedNotificationRealSuccess() throws Exception {
        ReflectionTestUtils.setField(emailService, "mailEnabled", true);
        ReflectionTestUtils.setField(emailService, "apiKey", "re_test_key_12345");

        CreateEmailResponse mockResponse = mock(CreateEmailResponse.class);
        when(mockResponse.getId()).thenReturn("resend_rev_123");
        when(resend.emails()).thenReturn(emails);
        ArgumentCaptor<CreateEmailOptions> captor = ArgumentCaptor.forClass(CreateEmailOptions.class);
        when(emails.send(captor.capture())).thenReturn(mockResponse);

        boolean sent = emailService.sendPaymentReversedNotification(
                "tutor@example.com", "Carlos Pérez", "Juan Pérez", "Plan Pro Mensual", "chargeback", "REF-999"
        );

        assertThat(sent).isTrue();
        String html = captor.getValue().getHtml();
        assertThat(html).contains("Hola Carlos Pérez,");
        assertThat(html).contains("REF-999");
        assertThat(html).contains("Plan Pro Mensual");
        assertThat(html).contains("Juan Pérez");
        assertThat(html).containsOnlyOnce("<img ");
    }
}
