package com.talentus.scout.service.bulkimport;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.resend.Resend;
import com.resend.services.emails.Emails;
import com.resend.services.emails.model.CreateEmailOptions;
import com.resend.services.emails.model.CreateEmailResponse;
import com.talentus.scout.domain.entity.*;
import com.talentus.scout.domain.enums.*;
import com.talentus.scout.repository.*;
import com.talentus.scout.service.SlugService;
import com.talentus.scout.service.mail.EmailService;
import com.talentus.scout.web.dto.bulkimport.BulkImportRowDto;
import com.talentus.scout.web.dto.bulkimport.ScoutIndividualAthleteResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class BulkImportProcessorTest {

    private BulkImportJobRepository jobRepository;
    private UserRepository userRepository;
    private AthleteRepository athleteRepository;
    private TutorActivationTokenRepository tokenRepository;
    private SlugService slugService;
    private EmailService emailService;
    private PasswordEncoder passwordEncoder;
    private ObjectMapper objectMapper;

    private BulkImportProcessor processor;

    @BeforeEach
    void setUp() {
        jobRepository = mock(BulkImportJobRepository.class);
        userRepository = mock(UserRepository.class);
        athleteRepository = mock(AthleteRepository.class);
        tokenRepository = mock(TutorActivationTokenRepository.class);
        slugService = mock(SlugService.class);
        emailService = mock(EmailService.class);
        passwordEncoder = mock(PasswordEncoder.class);
        objectMapper = new ObjectMapper();

        when(emailService.getBaseUrl()).thenReturn("http://localhost:4200");
        when(emailService.sendTutorBulkImportInvite(
                anyString(), anyString(), anyString(), anyString(), anyString(), anyString()
        )).thenReturn(true);
        when(passwordEncoder.encode(anyString())).thenReturn("$2a$10$encodedPasswordHash");
        when(slugService.generateUniqueSlug(anyString(), anyString())).thenReturn("carlos-santana");

        processor = new BulkImportProcessor(
                jobRepository, userRepository, athleteRepository, tokenRepository,
                slugService, emailService, passwordEncoder, objectMapper
        );
    }

    @Test
    void testProcessImportJobSuccessWithDuplicatesOmitted() {
        UUID jobId = UUID.randomUUID();
        User scout = User.builder().id(UUID.randomUUID()).email("scout@club.com").fullName("Scout Master").build();
        BulkImportJob job = BulkImportJob.builder()
                .id(jobId)
                .scout(scout)
                .organizationName("Caracas FC")
                .sourceType(BulkImportSourceType.FILE_CSV)
                .status(BulkImportStatus.PENDING)
                .build();

        when(jobRepository.findById(jobId)).thenReturn(Optional.of(job));
        when(jobRepository.save(any(BulkImportJob.class))).thenAnswer(inv -> inv.getArgument(0));

        // Mock cédula duplicada para la primera fila
        when(athleteRepository.existsByIdentityDocumentNumberAndDeletedAtIsNull("V-30111222")).thenReturn(true);
        when(athleteRepository.existsByIdentityDocumentNumberAndDeletedAtIsNull("V-31999888")).thenReturn(false);

        when(userRepository.findByEmail("maria@ejemplo.com")).thenReturn(Optional.empty());
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(UUID.randomUUID());
            return u;
        });

        BulkImportRowDto row1Duplicate = BulkImportRowDto.builder()
                .rowNumber(2)
                .primerNombre("Carlos")
                .primerApellido("Santana")
                .cedulaIdentidadAtleta("V-30111222")
                .fechaNacimiento(LocalDate.of(2011, 4, 12))
                .posicionPrincipal("Mediocentro")
                .nombreCompletoTutor("Roberto Santana")
                .correoTutor("roberto@ejemplo.com")
                .build();

        BulkImportRowDto row2Success = BulkImportRowDto.builder()
                .rowNumber(3)
                .primerNombre("Gabriel")
                .primerApellido("Mendoza")
                .cedulaIdentidadAtleta("V-31999888")
                .fechaNacimiento(LocalDate.of(2012, 8, 15))
                .posicionPrincipal("Portero")
                .nombreCompletoTutor("Maria Mendoza")
                .correoTutor("maria@ejemplo.com")
                .build();

        processor.processImportJob(jobId, List.of(row1Duplicate, row2Success));

        // Verificamos que se guardó 1 solo atleta (el duplicado se omitió)
        verify(athleteRepository, times(1)).save(any(Athlete.class));
        verify(tokenRepository, times(1)).save(any(TutorActivationToken.class));
        verify(emailService, times(1)).sendTutorBulkImportInvite(
                eq("maria@ejemplo.com"),
                eq("Maria Mendoza"),
                eq("Gabriel Mendoza"),
                eq("Caracas FC"),
                anyString(),
                anyString()
        );

        assertEquals(BulkImportStatus.COMPLETED, job.getStatus());
        assertEquals(1, job.getSuccessfulRows());
        assertEquals(1, job.getFailedRows());
    }

    @Test
    void testRowWithValidationErrorIsOmittedAndValidTutorReceivesCountry() {
        UUID jobId = UUID.randomUUID();
        User scout = User.builder().id(UUID.randomUUID()).email("scout@club.com").fullName("Scout Master").build();
        BulkImportJob job = BulkImportJob.builder()
                .id(jobId)
                .scout(scout)
                .organizationName("Academia Test")
                .sourceType(BulkImportSourceType.FILE_EXCEL)
                .status(BulkImportStatus.PENDING)
                .build();

        when(jobRepository.findById(jobId)).thenReturn(Optional.of(job));
        when(jobRepository.save(any(BulkImportJob.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userRepository.findByEmail("tutor.valido@ejemplo.com")).thenReturn(Optional.empty());
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(UUID.randomUUID());
            return u;
        });

        BulkImportRowDto invalidRow = BulkImportRowDto.builder()
                .rowNumber(2)
                .primerNombre("Pedro")
                .primerApellido("Error")
                .validationError("Posición inválida: 'Inventada'")
                .build();

        BulkImportRowDto validRow = BulkImportRowDto.builder()
                .rowNumber(3)
                .primerNombre("Mateo")
                .primerApellido("Valido")
                .fechaNacimiento(LocalDate.of(2011, 6, 1))
                .genero("MALE")
                .posicionPrincipal("Delantero Centro")
                .pieDominante("DERECHO")
                .nacionalidad("Chile")
                .nombreCompletoTutor("Laura Valida")
                .correoTutor("tutor.valido@ejemplo.com")
                .build();

        processor.processImportJob(jobId, List.of(invalidRow, validRow));

        ArgumentCaptor<User> tutorCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository, times(1)).save(tutorCaptor.capture());
        assertEquals("Chile", tutorCaptor.getValue().getCountry());

        ArgumentCaptor<Athlete> athleteCaptor = ArgumentCaptor.forClass(Athlete.class);
        verify(athleteRepository, times(1)).save(athleteCaptor.capture());
        assertEquals("DERECHO", athleteCaptor.getValue().getPreferredFoot());
        assertEquals("Chile", athleteCaptor.getValue().getNationality());

        assertEquals(1, job.getSuccessfulRows());
        assertEquals(1, job.getFailedRows());
        assertTrue(job.getErrorReportJson().contains("Posición inválida"));
    }

    @Test
    void testRowWithFutureBirthDateIsOmittedAndRecordedInWarnings() {
        UUID jobId = UUID.randomUUID();
        User scout = User.builder().id(UUID.randomUUID()).email("scout@club.com").fullName("Scout Master").build();
        BulkImportJob job = BulkImportJob.builder()
                .id(jobId)
                .scout(scout)
                .organizationName("Academia Test")
                .sourceType(BulkImportSourceType.FILE_CSV)
                .status(BulkImportStatus.PENDING)
                .build();

        when(jobRepository.findById(jobId)).thenReturn(Optional.of(job));
        when(jobRepository.save(any(BulkImportJob.class))).thenAnswer(inv -> inv.getArgument(0));

        BulkImportRowDto futureRow = BulkImportRowDto.builder()
                .rowNumber(2)
                .primerNombre("Futuro")
                .primerApellido("Atleta")
                .fechaNacimiento(LocalDate.now().plusYears(10))
                .genero("MALE")
                .posicionPrincipal("Delantero Centro")
                .nombreCompletoTutor("Tutor")
                .correoTutor("tutor@ejemplo.com")
                .build();

        processor.processImportJob(jobId, List.of(futureRow));

        verify(athleteRepository, never()).save(any(Athlete.class));
        assertEquals(0, job.getSuccessfulRows());
        assertEquals(1, job.getFailedRows());
        assertTrue(job.getErrorReportJson().contains("La fecha de nacimiento no puede ser futura"));
    }

    @Test
    void testRegisterIndividualAthleteDispatchesRealInviteEmailViaResend() throws Exception {
        Resend resendMock = mock(Resend.class);
        Emails emailsMock = mock(Emails.class);
        CreateEmailResponse resendResponse = mock(CreateEmailResponse.class);
        when(resendResponse.getId()).thenReturn("resend_individual_001");
        when(resendMock.emails()).thenReturn(emailsMock);
        ArgumentCaptor<CreateEmailOptions> emailCaptor = ArgumentCaptor.forClass(CreateEmailOptions.class);
        when(emailsMock.send(emailCaptor.capture())).thenReturn(resendResponse);

        EmailService realEmailService = new EmailService();
        ReflectionTestUtils.setField(realEmailService, "resend", resendMock);
        ReflectionTestUtils.setField(realEmailService, "mailEnabled", true);
        ReflectionTestUtils.setField(realEmailService, "mailFrom", "contacto@talentusscout.com");
        ReflectionTestUtils.setField(realEmailService, "apiKey", "re_test_key");
        ReflectionTestUtils.setField(realEmailService, "brandingLogoUrl", "https://talentusscout.com/assets/branding/ts-imagotipo-dark-email.png");
        ReflectionTestUtils.setField(realEmailService, "frontendBaseUrl", "https://talentusscout.com");

        BulkImportProcessor processorWithRealEmail = new BulkImportProcessor(
                jobRepository, userRepository, athleteRepository, tokenRepository,
                slugService, realEmailService, passwordEncoder, objectMapper
        );

        ClubOrganization club = ClubOrganization.builder()
                .id(UUID.randomUUID())
                .name("Academia Cracks")
                .country("Venezuela")
                .build();

        when(userRepository.findByEmail("edelwis.pua@ejemplo.com")).thenReturn(Optional.empty());
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(UUID.randomUUID());
            return u;
        });
        when(athleteRepository.save(any(Athlete.class))).thenAnswer(inv -> {
            Athlete a = inv.getArgument(0);
            a.setId(UUID.randomUUID());
            return a;
        });

        BulkImportRowDto row = BulkImportRowDto.builder()
                .rowNumber(1)
                .primerNombre("Mateo")
                .primerApellido("Púa")
                .fechaNacimiento(LocalDate.of(2012, 5, 10))
                .genero("MALE")
                .posicionPrincipal("Delantero Centro")
                .pieDominante("DERECHO")
                .nacionalidad("Venezuela")
                .nombreCompletoTutor("Edelwis Púa")
                .correoTutor("edelwis.pua@ejemplo.com")
                .telefonoTutor("+584121234567")
                .build();

        ScoutIndividualAthleteResponse response = processorWithRealEmail.registerIndividualAthlete(row, club, "Academia Cracks");

        assertNotNull(response);
        assertEquals("edelwis.pua@ejemplo.com", response.getTutorEmail());
        assertTrue(response.isNewTutor());

        ArgumentCaptor<TutorActivationToken> tokenCaptor = ArgumentCaptor.forClass(TutorActivationToken.class);
        verify(tokenRepository, times(1)).save(tokenCaptor.capture());
        String savedToken = tokenCaptor.getValue().getTokenHash();

        verify(emailsMock, times(1)).send(any(CreateEmailOptions.class));
        CreateEmailOptions sent = emailCaptor.getValue();
        assertEquals(List.of("edelwis.pua@ejemplo.com"), sent.getTo());
        assertTrue(sent.getHtml().contains("https://talentusscout.com/auth/activar-tutor?token=" + savedToken));
        assertTrue(sent.getHtml().contains("https://talentusscout.com/auth/rechazar-tutor?token=" + savedToken));
        assertTrue(sent.getHtml().contains("Academia Cracks"));
        assertTrue(sent.getHtml().contains("Edelwis Púa"));
        assertTrue(sent.getHtml().contains("Mateo Púa"));
    }

    @Test
    void testProcessImportJobMultiSportPersistsSportCodeAndSkipsIncompatiblePosition() {
        UUID jobId = UUID.randomUUID();
        User scout = User.builder().id(UUID.randomUUID()).email("scout@multi.com").fullName("Scout Multi").build();
        BulkImportJob job = BulkImportJob.builder()
                .id(jobId)
                .scout(scout)
                .organizationName("Club Polideportivo")
                .sourceType(BulkImportSourceType.FILE_EXCEL)
                .status(BulkImportStatus.PENDING)
                .build();

        when(jobRepository.findById(jobId)).thenReturn(Optional.of(job));
        when(jobRepository.save(any(BulkImportJob.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userRepository.findByEmail(anyString())).thenReturn(Optional.empty());
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(UUID.randomUUID());
            return u;
        });

        BulkImportRowDto baseballRow = BulkImportRowDto.builder()
                .rowNumber(2)
                .primerNombre("Miguel")
                .primerApellido("Cabrera")
                .fechaNacimiento(LocalDate.of(2010, 4, 18))
                .genero("MALE")
                .sportCode("BASEBALL")
                .posicionPrincipal("Lanzador (Pitcher)")
                .pieDominante("DERECHO")
                .nacionalidad("Venezuela")
                .nombreCompletoTutor("Tutor Beisbol")
                .correoTutor("beisbol@ejemplo.com")
                .build();

        BulkImportRowDto incompatibleRow = BulkImportRowDto.builder()
                .rowNumber(3)
                .primerNombre("Error")
                .primerApellido("Posicion")
                .fechaNacimiento(LocalDate.of(2011, 5, 12))
                .genero("MALE")
                .sportCode("FOOTBALL")
                .posicionPrincipal("Líbero")
                .pieDominante("DERECHO")
                .nacionalidad("Venezuela")
                .nombreCompletoTutor("Tutor Err")
                .correoTutor("err@ejemplo.com")
                .build();

        processor.processImportJob(jobId, List.of(baseballRow, incompatibleRow));

        ArgumentCaptor<Athlete> captor = ArgumentCaptor.forClass(Athlete.class);
        verify(athleteRepository, times(1)).save(captor.capture());
        assertEquals("BASEBALL", captor.getValue().getSportCode());
        assertEquals("Lanzador (Pitcher)", captor.getValue().getPrimaryPosition());

        assertEquals(BulkImportStatus.COMPLETED, job.getStatus());
        assertEquals(1, job.getSuccessfulRows());
        assertEquals(1, job.getFailedRows());
        assertTrue(job.getErrorReportJson().contains("Fila 3: la posición 'Líbero' no es válida para Fútbol"));
    }
}
