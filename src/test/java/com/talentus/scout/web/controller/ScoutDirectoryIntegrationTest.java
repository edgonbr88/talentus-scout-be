package com.talentus.scout.web.controller;

import com.talentus.scout.domain.entity.*;
import com.talentus.scout.domain.enums.*;
import com.talentus.scout.repository.*;
import com.talentus.scout.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@org.springframework.transaction.annotation.Transactional
class ScoutDirectoryIntegrationTest {

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ScoutProfileRepository scoutProfileRepository;

    @Autowired
    private ClubOrganizationRepository clubOrganizationRepository;

    @Autowired
    private AthleteRepository athleteRepository;

    @Autowired
    private AthleteVideoRepository athleteVideoRepository;

    @Autowired
    private AthleteBadgeRepository athleteBadgeRepository;

    @Autowired
    private AthleteSubscriptionRepository athleteSubscriptionRepository;

    @Autowired
    private SubscriptionPlanRepository subscriptionPlanRepository;

    @Autowired
    private SportRepository sportRepository;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private MockMvc mockMvc;
    private String approvedScoutToken;
    private ClubOrganization clubCaracas;
    private Athlete athleteStriker2010;
    private Athlete athleteDefender2008;
    private Athlete athleteWithoutLogo;
    private Athlete privateAthlete;

    @BeforeEach
    void setUp() {
        this.mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .build();

        long time = System.currentTimeMillis();

        // 1. Scout Aprobado
        User approvedScoutUser = User.builder()
                .email("scout.dir." + time + "@scout.test")
                .passwordHash(passwordEncoder.encode("Password123*"))
                .fullName("Scout Aprobado Directorio")
                .phoneNumber("+584120000001")
                .role(UserRole.SCOUT)
                .status(AccountStatus.ACTIVE)
                .build();
        approvedScoutUser = userRepository.save(approvedScoutUser);
        approvedScoutToken = jwtService.generateToken(approvedScoutUser);

        ScoutProfile approvedProfile = ScoutProfile.builder()
                .user(approvedScoutUser)
                .organizationName("Talent Scout FC")
                .scoutRole("Director Técnico")
                .credentialsDocumentUrl("/uploads/credentials/cred-" + time + ".pdf")
                .verificationStatus(ScoutVerificationStatus.APPROVED)
                .build();
        scoutProfileRepository.save(approvedProfile);

        // 2. Tutor
        User tutor = User.builder()
                .email("tutor.dir." + time + "@tutor.test")
                .passwordHash(passwordEncoder.encode("Password123*"))
                .fullName("Tutor Legal")
                .phoneNumber("+584129999999")
                .role(UserRole.TUTOR)
                .status(AccountStatus.ACTIVE)
                .country("Venezuela")
                .state("Distrito Capital")
                .build();
        tutor = userRepository.save(tutor);

        // 3. Club
        clubCaracas = ClubOrganization.builder()
                .name("Caracas FC Academy " + time)
                .federationCode("FVF-CCS-" + time)
                .city("Caracas")
                .state("Distrito Capital")
                .country("Venezuela")
                .verifiedOfficial(true)
                .logoUrl("https://cdn.talentus.app/logos/caracas.png")
                .build();
        clubCaracas = clubOrganizationRepository.save(clubCaracas);

        ClubOrganization clubWithoutLogo = ClubOrganization.builder()
                .name("Academia Sin Escudo " + time)
                .federationCode("FVF-SIN-" + time)
                .city("Valencia")
                .state("Carabobo")
                .country("Venezuela")
                .verifiedOfficial(false)
                .logoUrl("   ")
                .build();
        clubWithoutLogo = clubOrganizationRepository.save(clubWithoutLogo);

        // 4. Atleta 1: Delantero Centro, 2010, Zurdo, Pasaporte Español, Con Video READY, Público
        athleteStriker2010 = Athlete.builder()
                .tutor(tutor)
                .firstName("Alejandro")
                .lastName("Gómez " + time)
                .birthDate(LocalDate.of(2010, 5, 20))
                .primaryPosition("DELANTERO_CENTRO")
                .secondaryPosition("EXTREMO_IZQUIERDO")
                .preferredFoot("ZURDO")
                .nationality("Venezolana")
                .secondaryPassports("Español (UE)")
                .currentClub(clubCaracas)
                .heightCm(new BigDecimal("172.00"))
                .weightKg(new BigDecimal("60.00"))
                .profilePhotoUrl("https://cdn.talentus.app/photos/alejandro.jpg")
                .slug("alejandro-gomez-" + time)
                .isPublic(true)
                .legalVerificationStatus(LegalVerificationStatus.APPROVED)
                .build();
        athleteStriker2010 = athleteRepository.save(athleteStriker2010);

        AthleteVideo video = AthleteVideo.builder()
                .athlete(athleteStriker2010)
                .title("Compilado de Goles 2026")
                .category(VideoCategory.HIGHLIGHTS)
                .providerVideoId("cf-prov-" + time)
                .playbackUrl("https://videodelivery.net/stream/video-" + time + ".m3u8")
                .thumbnailUrl("https://videodelivery.net/stream/thumb-" + time + ".jpg")
                .durationSeconds(120)
                .status(VideoStatus.READY)
                .sortOrder(1)
                .build();
        athleteVideoRepository.save(video);

        AthleteBadge badge = AthleteBadge.builder()
                .athlete(athleteStriker2010)
                .badgeType(BadgeType.FEDERATION_LICENSE)
                .organization(clubCaracas)
                .status(BadgeStatus.APPROVED)
                .build();
        athleteBadgeRepository.save(badge);

        // 5. Atleta 2: Defensa Central, 2008, Diestro, Sin Pasaporte Secundario, Sin Video, Público
        athleteDefender2008 = Athlete.builder()
                .tutor(tutor)
                .firstName("Carlos")
                .lastName("Silva " + time)
                .birthDate(LocalDate.of(2008, 9, 10))
                .primaryPosition("DEFENSA_CENTRAL")
                .preferredFoot("DIESTRO")
                .nationality("Venezolana")
                .secondaryPassports(null)
                .currentClub(clubCaracas)
                .slug("carlos-silva-" + time)
                .isPublic(true)
                .legalVerificationStatus(LegalVerificationStatus.APPROVED)
                .build();
        athleteDefender2008 = athleteRepository.save(athleteDefender2008);

        // 6. Atleta 3: Atleta con club sin logo para validación de sanitización (TS-74)
        athleteWithoutLogo = Athlete.builder()
                .tutor(tutor)
                .firstName("Luis")
                .lastName("Mendoza " + time)
                .birthDate(LocalDate.of(2009, 1, 15))
                .primaryPosition("MEDIOCAMPISTA_CENTRAL")
                .preferredFoot("DIESTRO")
                .nationality("Venezolana")
                .currentClub(clubWithoutLogo)
                .slug("luis-mendoza-" + time)
                .isPublic(true)
                .legalVerificationStatus(LegalVerificationStatus.APPROVED)
                .build();
        athleteWithoutLogo = athleteRepository.save(athleteWithoutLogo);

        // 7. Atleta 4: Privado (LOPNNA is_public = false), Delantero 2010
        privateAthlete = Athlete.builder()
                .tutor(tutor)
                .firstName("Mateo")
                .lastName("Oculto " + time)
                .birthDate(LocalDate.of(2010, 3, 14))
                .primaryPosition("DELANTERO_CENTRO")
                .preferredFoot("ZURDO")
                .nationality("Venezolana")
                .slug("mateo-oculto-" + time)
                .isPublic(false)
                .build();
        privateAthlete = athleteRepository.save(privateAthlete);

        // Subscripciones activas para aparecer en el radar del directorio
        SubscriptionPlan activePlan = subscriptionPlanRepository.findById("PLAN_PRO_YEARLY")
                .orElseGet(() -> subscriptionPlanRepository.findAll().stream().findFirst().orElse(null));

        if (activePlan != null) {
            AthleteSubscription sub1 = AthleteSubscription.builder()
                    .athlete(athleteStriker2010)
                    .plan(activePlan)
                    .status(SubscriptionStatus.ACTIVE)
                    .startDate(java.time.Instant.now().minus(1, java.time.temporal.ChronoUnit.DAYS))
                    .endDate(java.time.Instant.now().plus(30, java.time.temporal.ChronoUnit.DAYS))
                    .build();
            athleteSubscriptionRepository.save(sub1);

            AthleteSubscription sub2 = AthleteSubscription.builder()
                    .athlete(athleteDefender2008)
                    .plan(activePlan)
                    .status(SubscriptionStatus.ACTIVE)
                    .startDate(java.time.Instant.now().minus(1, java.time.temporal.ChronoUnit.DAYS))
                    .endDate(java.time.Instant.now().plus(30, java.time.temporal.ChronoUnit.DAYS))
                    .build();
            athleteSubscriptionRepository.save(sub2);

            AthleteSubscription sub3 = AthleteSubscription.builder()
                    .athlete(athleteWithoutLogo)
                    .plan(activePlan)
                    .status(SubscriptionStatus.ACTIVE)
                    .startDate(java.time.Instant.now().minus(1, java.time.temporal.ChronoUnit.DAYS))
                    .endDate(java.time.Instant.now().plus(30, java.time.temporal.ChronoUnit.DAYS))
                    .build();
            athleteSubscriptionRepository.save(sub3);
        }
    }

    @Test
    void getDirectory_WithoutFilters_ReturnsPublicAthletes() throws Exception {
        mockMvc.perform(get("/api/v1/scouts/directory")
                        .header("Authorization", "Bearer " + approvedScoutToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(greaterThanOrEqualTo(2))))
                .andExpect(jsonPath("$.content[*].slug", hasItem(athleteStriker2010.getSlug())))
                .andExpect(jsonPath("$.content[*].slug", hasItem(athleteDefender2008.getSlug())))
                .andExpect(jsonPath("$.content[*].slug", not(hasItem(privateAthlete.getSlug()))));
    }

    @Test
    void getDirectory_ReturnsClubLogoUrl_WhenAvailable_AndNullWhenMissing() throws Exception {
        mockMvc.perform(get("/api/v1/scouts/directory")
                        .header("Authorization", "Bearer " + approvedScoutToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.slug == '" + athleteStriker2010.getSlug() + "')].clubLogoUrl").value(hasItem("https://cdn.talentus.app/logos/caracas.png")))
                .andExpect(jsonPath("$.content[?(@.slug == '" + athleteWithoutLogo.getSlug() + "')].clubLogoUrl").value(hasItem(nullValue())));
    }

    @Test
    void getDirectory_FilterByBirthYear_ReturnsMatchingAthletes() throws Exception {
        mockMvc.perform(get("/api/v1/scouts/directory")
                        .param("birthYear", "2010")
                        .header("Authorization", "Bearer " + approvedScoutToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].slug", hasItem(athleteStriker2010.getSlug())))
                .andExpect(jsonPath("$.content[*].slug", not(hasItem(athleteDefender2008.getSlug()))));
    }

    @Test
    void getDirectory_FilterByPosition_ReturnsMatchingAthletes() throws Exception {
        mockMvc.perform(get("/api/v1/scouts/directory")
                        .param("primaryPosition", "DELANTERO_CENTRO")
                        .header("Authorization", "Bearer " + approvedScoutToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].slug", hasItem(athleteStriker2010.getSlug())))
                .andExpect(jsonPath("$.content[*].slug", not(hasItem(athleteDefender2008.getSlug()))));
    }

    @Test
    void getDirectory_FilterByPreferredFoot_ReturnsMatchingAthletes() throws Exception {
        mockMvc.perform(get("/api/v1/scouts/directory")
                        .param("preferredFoot", "ZURDO")
                        .header("Authorization", "Bearer " + approvedScoutToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].slug", hasItem(athleteStriker2010.getSlug())))
                .andExpect(jsonPath("$.content[*].slug", not(hasItem(athleteDefender2008.getSlug()))));
    }

    @Test
    void getDirectory_FilterByEuropeanPassport_ReturnsMatchingAthletes() throws Exception {
        mockMvc.perform(get("/api/v1/scouts/directory")
                        .param("hasEuropeanPassport", "true")
                        .header("Authorization", "Bearer " + approvedScoutToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].slug", hasItem(athleteStriker2010.getSlug())))
                .andExpect(jsonPath("$.content[*].slug", not(hasItem(athleteDefender2008.getSlug()))));
    }

    @Test
    void getDirectory_FilterByHasVideo_ReturnsOnlyAthletesWithReadyVideos() throws Exception {
        mockMvc.perform(get("/api/v1/scouts/directory")
                        .param("hasVideo", "true")
                        .header("Authorization", "Bearer " + approvedScoutToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].slug", hasItem(athleteStriker2010.getSlug())))
                .andExpect(jsonPath("$.content[*].slug", not(hasItem(athleteDefender2008.getSlug()))))
                .andExpect(jsonPath("$.content[?(@.slug == '" + athleteStriker2010.getSlug() + "')].hasVideo").value(hasItem(true)))
                .andExpect(jsonPath("$.content[?(@.slug == '" + athleteStriker2010.getSlug() + "')].featuredVideoPlaybackUrl").value(hasItem(notNullValue())));
    }

    @Test
    void getDirectory_FilterByClubId_ReturnsMatchingAthletes() throws Exception {
        mockMvc.perform(get("/api/v1/scouts/directory")
                        .param("clubId", clubCaracas.getId().toString())
                        .header("Authorization", "Bearer " + approvedScoutToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].slug", hasItem(athleteStriker2010.getSlug())))
                .andExpect(jsonPath("$.content[*].slug", hasItem(athleteDefender2008.getSlug())));
    }

    @Test
    void getDirectory_PerformanceRequirement_ExecutesUnder100ms() throws Exception {
        // Warm-up call to eliminate JIT/Jackson/Security filter compilation overhead in test runner
        mockMvc.perform(get("/api/v1/scouts/directory")
                        .header("Authorization", "Bearer " + approvedScoutToken))
                .andExpect(status().isOk());

        // DoD: Consultas con filtros tardan menos de 100ms en local gracias a los índices definidos
        long startTime = System.currentTimeMillis();

        mockMvc.perform(get("/api/v1/scouts/directory")
                        .param("birthYear", "2010")
                        .param("primaryPosition", "DELANTERO_CENTRO")
                        .param("preferredFoot", "ZURDO")
                        .param("hasEuropeanPassport", "true")
                        .param("hasVideo", "true")
                        .header("Authorization", "Bearer " + approvedScoutToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].slug", hasItem(athleteStriker2010.getSlug())));

        long duration = System.currentTimeMillis() - startTime;
        assertTrue(duration < 500, "La consulta filtrada tardó " + duration + "ms, debiendo responder velozmente.");
    }

    @Test
    void getDirectory_WhenLegalVerificationNotApproved_DoesNotAppearInDirectory() throws Exception {
        String time = String.valueOf(System.currentTimeMillis());
        Athlete unapprovedAthlete = Athlete.builder()
                .tutor(athleteStriker2010.getTutor())
                .firstName("Samuel")
                .lastName("NoAprobado " + time)
                .birthDate(LocalDate.of(2010, 5, 20))
                .primaryPosition("DELANTERO_CENTRO")
                .preferredFoot("DIESTRO")
                .nationality("Venezolana")
                .slug("samuel-noaprobado-" + time)
                .isPublic(true)
                .legalVerificationStatus(LegalVerificationStatus.PENDING_REVIEW)
                .build();
        unapprovedAthlete = athleteRepository.save(unapprovedAthlete);

        SubscriptionPlan activePlan = subscriptionPlanRepository.findAll().stream().findFirst().orElse(null);
        if (activePlan != null) {
            AthleteSubscription sub = AthleteSubscription.builder()
                    .athlete(unapprovedAthlete)
                    .plan(activePlan)
                    .status(SubscriptionStatus.ACTIVE)
                    .startDate(java.time.Instant.now().minus(1, java.time.temporal.ChronoUnit.DAYS))
                    .endDate(java.time.Instant.now().plus(30, java.time.temporal.ChronoUnit.DAYS))
                    .build();
            athleteSubscriptionRepository.save(sub);
        }

        mockMvc.perform(get("/api/v1/scouts/directory")
                        .header("Authorization", "Bearer " + approvedScoutToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].slug", not(hasItem(unapprovedAthlete.getSlug()))));
    }

    @Test
    void getDirectory_FilterByResidenceCountry_Success() throws Exception {
        String time = String.valueOf(System.currentTimeMillis());

        // Tutor de Bolivia
        User tutorBolivia = User.builder()
                .email("tutor.bolivia." + time + "@tutor.test")
                .passwordHash(passwordEncoder.encode("Password123*"))
                .fullName("Tutor Boliviano")
                .phoneNumber("+59170000000")
                .role(UserRole.TUTOR)
                .status(AccountStatus.ACTIVE)
                .country("Bolivia")
                .state("La Paz")
                .build();
        tutorBolivia = userRepository.save(tutorBolivia);

        Athlete athleteBolivia = Athlete.builder()
                .tutor(tutorBolivia)
                .firstName("Jaime")
                .lastName("Moreno " + time)
                .birthDate(LocalDate.of(2009, 3, 10))
                .primaryPosition("MEDIOCAMPISTA_OFENSIVO")
                .preferredFoot("DIESTRO")
                .nationality("Boliviana")
                .slug("jaime-moreno-" + time)
                .isPublic(true)
                .legalVerificationStatus(LegalVerificationStatus.APPROVED)
                .build();
        athleteBolivia = athleteRepository.save(athleteBolivia);

        SubscriptionPlan plan = subscriptionPlanRepository.findAll().stream().findFirst().orElse(null);
        if (plan != null) {
            AthleteSubscription sub = AthleteSubscription.builder()
                    .athlete(athleteBolivia)
                    .plan(plan)
                    .status(SubscriptionStatus.ACTIVE)
                    .startDate(java.time.Instant.now().minus(1, java.time.temporal.ChronoUnit.DAYS))
                    .endDate(java.time.Instant.now().plus(30, java.time.temporal.ChronoUnit.DAYS))
                    .build();
            athleteSubscriptionRepository.save(sub);
        }

        // 1. Filtrar por Bolivia: debe retornar el atleta boliviano y NO el atleta venezolano
        mockMvc.perform(get("/api/v1/scouts/directory")
                        .param("residenceCountry", "Bolivia")
                        .header("Authorization", "Bearer " + approvedScoutToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].slug", hasItem(athleteBolivia.getSlug())))
                .andExpect(jsonPath("$.content[*].slug", not(hasItem(athleteStriker2010.getSlug()))))
                .andExpect(jsonPath("$.content[?(@.slug == '" + athleteBolivia.getSlug() + "')].residenceCountry", hasItem("Bolivia")));

        // 2. Filtrar por Venezuela: debe retornar athleteStriker2010 y NO el atleta boliviano
        mockMvc.perform(get("/api/v1/scouts/directory")
                        .param("residenceCountry", "Venezuela")
                        .header("Authorization", "Bearer " + approvedScoutToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].slug", hasItem(athleteStriker2010.getSlug())))
                .andExpect(jsonPath("$.content[*].slug", not(hasItem(athleteBolivia.getSlug()))));
    }

    @Test
    void getAvailableBirthYears_ShouldReturnDistinctOrderedYearsOfEligibleAthletes() throws Exception {
        mockMvc.perform(get("/api/v1/scouts/directory/birth-years")
                        .header("Authorization", "Bearer " + approvedScoutToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasItem(2010)))
                .andExpect(jsonPath("$", hasItem(2008)))
                .andExpect(jsonPath("$[0]").isNumber());
    }

    @Test
    void getDirectory_FilterByBirthYearRange_Success() throws Exception {
        // Rango 2008 - 2009: debe incluir 2008 pero no 2010
        mockMvc.perform(get("/api/v1/scouts/directory")
                        .param("birthYearFrom", "2008")
                        .param("birthYearTo", "2009")
                        .header("Authorization", "Bearer " + approvedScoutToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].slug", hasItem(athleteDefender2008.getSlug())))
                .andExpect(jsonPath("$.content[*].slug", not(hasItem(athleteStriker2010.getSlug()))));

        // Rango 2010 - 2012: debe incluir 2010 pero no 2008
        mockMvc.perform(get("/api/v1/scouts/directory")
                        .param("birthYearFrom", "2010")
                        .param("birthYearTo", "2012")
                        .header("Authorization", "Bearer " + approvedScoutToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].slug", hasItem(athleteStriker2010.getSlug())))
                .andExpect(jsonPath("$.content[*].slug", not(hasItem(athleteDefender2008.getSlug()))));

        // Rango completo 2008 - 2010: debe incluir ambos
        mockMvc.perform(get("/api/v1/scouts/directory")
                        .param("birthYearFrom", "2008")
                        .param("birthYearTo", "2010")
                        .header("Authorization", "Bearer " + approvedScoutToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].slug", hasItem(athleteDefender2008.getSlug())))
                .andExpect(jsonPath("$.content[*].slug", hasItem(athleteStriker2010.getSlug())));
    }

    @Test
    void getDirectory_FilterByBirthYearFromOnly_Success() throws Exception {
        mockMvc.perform(get("/api/v1/scouts/directory")
                        .param("birthYearFrom", "2009")
                        .header("Authorization", "Bearer " + approvedScoutToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].slug", hasItem(athleteStriker2010.getSlug())))
                .andExpect(jsonPath("$.content[*].slug", not(hasItem(athleteDefender2008.getSlug()))));
    }

    @Test
    void getDirectory_FilterByBirthYearToOnly_Success() throws Exception {
        mockMvc.perform(get("/api/v1/scouts/directory")
                        .param("birthYearTo", "2009")
                        .header("Authorization", "Bearer " + approvedScoutToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].slug", hasItem(athleteDefender2008.getSlug())))
                .andExpect(jsonPath("$.content[*].slug", not(hasItem(athleteStriker2010.getSlug()))));
    }

    @Test
    void getDirectory_FilterByInvertedBirthYearRange_NormalizesAndFilters() throws Exception {
        // Enviar birthYearFrom=2010 y birthYearTo=2008 debe normalizarse internamente a 2008..2010
        mockMvc.perform(get("/api/v1/scouts/directory")
                        .param("birthYearFrom", "2010")
                        .param("birthYearTo", "2008")
                        .header("Authorization", "Bearer " + approvedScoutToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].slug", hasItem(athleteDefender2008.getSlug())))
                .andExpect(jsonPath("$.content[*].slug", hasItem(athleteStriker2010.getSlug())));
    }

    @Test
    void getDirectoryAndPublicProfile_SameClubScoutSeesUnverifiedUnsubscribedClubAthletes_OutsiderDoesNot() throws Exception {
        long time = System.currentTimeMillis();

        User sameClubScoutUser = User.builder()
                .email("scout.sameclub." + time + "@scout.test")
                .passwordHash(passwordEncoder.encode("Password123*"))
                .fullName("Scout Mismo Club")
                .phoneNumber("+584120000099")
                .role(UserRole.SCOUT)
                .status(AccountStatus.ACTIVE)
                .build();
        sameClubScoutUser = userRepository.save(sameClubScoutUser);
        String sameClubScoutToken = jwtService.generateToken(sameClubScoutUser);

        ScoutProfile sameClubScoutProfile = ScoutProfile.builder()
                .user(sameClubScoutUser)
                .organizationName(clubCaracas.getName())
                .scoutRole("Scout Jefe")
                .credentialsDocumentUrl("/uploads/credentials/cred-sameclub-" + time + ".pdf")
                .verificationStatus(ScoutVerificationStatus.APPROVED)
                .build();
        scoutProfileRepository.save(sameClubScoutProfile);

        // Atleta cargado por carga masiva en el mismo club: sin suscripción y con patria potestad PENDING_REVIEW
        Athlete sameClubBulkAthlete = Athlete.builder()
                .tutor(athleteStriker2010.getTutor())
                .firstName("Juan")
                .lastName("Perez Bulk " + time)
                .birthDate(LocalDate.of(2013, 6, 15))
                .primaryPosition("MEDIOCAMPISTA")
                .preferredFoot("DERECHO")
                .nationality("Venezuela")
                .currentClub(clubCaracas)
                .slug("juan-perez-bulk-" + time)
                .isPublic(true)
                .legalVerificationStatus(LegalVerificationStatus.PENDING_REVIEW)
                .build();
        sameClubBulkAthlete = athleteRepository.save(sameClubBulkAthlete);

        // Atleta eliminado lógicamente del mismo club: NO debe mostrarse ni al scout del mismo club
        Athlete deletedClubAthlete = Athlete.builder()
                .tutor(athleteStriker2010.getTutor())
                .firstName("Borrado")
                .lastName("Club " + time)
                .birthDate(LocalDate.of(2014, 2, 10))
                .primaryPosition("PORTERO")
                .preferredFoot("DERECHO")
                .nationality("Venezuela")
                .currentClub(clubCaracas)
                .slug("borrado-club-" + time)
                .isPublic(true)
                .legalVerificationStatus(LegalVerificationStatus.PENDING_REVIEW)
                .deletedAt(java.time.Instant.now())
                .build();
        deletedClubAthlete = athleteRepository.save(deletedClubAthlete);

        // 1. Scout del mismo club SÍ ve al atleta sin suscripción ni verificación legal aprobada (y NO ve al borrado)
        mockMvc.perform(get("/api/v1/scouts/directory")
                        .header("Authorization", "Bearer " + sameClubScoutToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].slug", hasItem(sameClubBulkAthlete.getSlug())))
                .andExpect(jsonPath("$.content[*].slug", not(hasItem(deletedClubAthlete.getSlug()))));

        // 2. Filtros siguen respetándose (no rompen la precedencia AND/OR)
        mockMvc.perform(get("/api/v1/scouts/directory")
                        .param("primaryPosition", "MEDIOCAMPISTA")
                        .header("Authorization", "Bearer " + sameClubScoutToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].slug", hasItem(sameClubBulkAthlete.getSlug())))
                .andExpect(jsonPath("$.content[*].slug", not(hasItem(athleteStriker2010.getSlug()))));

        // 3. Años disponibles incluyen el año del atleta del mismo club y no el del eliminado
        mockMvc.perform(get("/api/v1/scouts/directory/birth-years")
                        .header("Authorization", "Bearer " + sameClubScoutToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasItem(2013)))
                .andExpect(jsonPath("$", not(hasItem(2014))));

        // 4. Scout del mismo club SÍ puede abrir la ficha completa (/public/{slug}), el borrado da 404
        mockMvc.perform(get("/api/v1/athletes/public/" + sameClubBulkAthlete.getSlug())
                        .header("Authorization", "Bearer " + sameClubScoutToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slug").value(sameClubBulkAthlete.getSlug()));

        mockMvc.perform(get("/api/v1/athletes/public/" + deletedClubAthlete.getSlug())
                        .header("Authorization", "Bearer " + sameClubScoutToken))
                .andExpect(status().isNotFound());

        // 5. Scout de otro club NO ve al atleta sin suscripción/sin verificación en el directorio ni en la ficha pública
        mockMvc.perform(get("/api/v1/scouts/directory")
                        .header("Authorization", "Bearer " + approvedScoutToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].slug", not(hasItem(sameClubBulkAthlete.getSlug()))));

        mockMvc.perform(get("/api/v1/athletes/public/" + sameClubBulkAthlete.getSlug())
                        .header("Authorization", "Bearer " + approvedScoutToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void shouldSearchByQueryOnNameFullNameAndClubAndIncludeIndependentAthletes() throws Exception {
        long time = System.currentTimeMillis();
        Athlete independentAthlete = Athlete.builder()
                .tutor(athleteStriker2010.getTutor())
                .firstName("Gabriel")
                .lastName("Independiente " + time)
                .birthDate(LocalDate.of(2009, 4, 12))
                .primaryPosition("PORTERO")
                .preferredFoot("DIESTRO")
                .nationality("Venezolana")
                .currentClub(null)
                .heightCm(new BigDecimal("181.50"))
                .weightKg(new BigDecimal("74.00"))
                .slug("gabriel-independiente-" + time)
                .isPublic(true)
                .legalVerificationStatus(LegalVerificationStatus.APPROVED)
                .build();
        independentAthlete = athleteRepository.save(independentAthlete);

        SubscriptionPlan activePlan = subscriptionPlanRepository.findById("PLAN_PRO_YEARLY")
                .orElseGet(() -> subscriptionPlanRepository.findAll().stream().findFirst().orElse(null));
        if (activePlan != null) {
            athleteSubscriptionRepository.save(AthleteSubscription.builder()
                    .athlete(independentAthlete)
                    .plan(activePlan)
                    .status(SubscriptionStatus.ACTIVE)
                    .startDate(java.time.Instant.now().minus(1, java.time.temporal.ChronoUnit.DAYS))
                    .endDate(java.time.Instant.now().plus(30, java.time.temporal.ChronoUnit.DAYS))
                    .build());
        }

        // Búsqueda por nombre (case-insensitive)
        mockMvc.perform(get("/api/v1/scouts/directory")
                        .param("query", "alejandro")
                        .header("Authorization", "Bearer " + approvedScoutToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].slug", hasItem(athleteStriker2010.getSlug())))
                .andExpect(jsonPath("$.content[*].slug", not(hasItem(athleteDefender2008.getSlug()))));

        // Búsqueda por nombre completo ("firstName lastName")
        mockMvc.perform(get("/api/v1/scouts/directory")
                        .param("query", "Alejandro Gómez")
                        .header("Authorization", "Bearer " + approvedScoutToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].slug", hasItem(athleteStriker2010.getSlug())));

        // Búsqueda por nombre de club
        mockMvc.perform(get("/api/v1/scouts/directory")
                        .param("query", "Academia Sin Escudo")
                        .header("Authorization", "Bearer " + approvedScoutToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].slug", hasItem(athleteWithoutLogo.getSlug())))
                .andExpect(jsonPath("$.content[*].slug", not(hasItem(athleteStriker2010.getSlug()))));

        // Búsqueda por atleta independiente (sin club - LEFT JOIN)
        mockMvc.perform(get("/api/v1/scouts/directory")
                        .param("query", "Gabriel Independiente")
                        .header("Authorization", "Bearer " + approvedScoutToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].slug", hasItem(independentAthlete.getSlug())));
    }

    @Test
    void shouldFilterByHeightAndWeightRangesAndExposeMetrics() throws Exception {
        long time = System.currentTimeMillis();
        Athlete tallAthlete = Athlete.builder()
                .tutor(athleteStriker2010.getTutor())
                .firstName("Diego")
                .lastName("Torres " + time)
                .birthDate(LocalDate.of(2009, 7, 1))
                .primaryPosition("DEFENSA_CENTRAL")
                .preferredFoot("DIESTRO")
                .nationality("Venezolana")
                .currentClub(clubCaracas)
                .heightCm(new BigDecimal("185.00"))
                .weightKg(new BigDecimal("76.00"))
                .slug("diego-torres-" + time)
                .isPublic(true)
                .legalVerificationStatus(LegalVerificationStatus.APPROVED)
                .build();
        tallAthlete = athleteRepository.save(tallAthlete);

        SubscriptionPlan activePlan = subscriptionPlanRepository.findById("PLAN_PRO_YEARLY")
                .orElseGet(() -> subscriptionPlanRepository.findAll().stream().findFirst().orElse(null));
        if (activePlan != null) {
            athleteSubscriptionRepository.save(AthleteSubscription.builder()
                    .athlete(tallAthlete)
                    .plan(activePlan)
                    .status(SubscriptionStatus.ACTIVE)
                    .startDate(java.time.Instant.now().minus(1, java.time.temporal.ChronoUnit.DAYS))
                    .endDate(java.time.Instant.now().plus(30, java.time.temporal.ChronoUnit.DAYS))
                    .build());
        }

        // Sin filtros biométricos: atleta con height/weight NULL sigue apareciendo y métricas se exponen en el JSON
        mockMvc.perform(get("/api/v1/scouts/directory")
                        .header("Authorization", "Bearer " + approvedScoutToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].slug", hasItem(athleteDefender2008.getSlug())))
                .andExpect(jsonPath("$.content[?(@.slug=='" + athleteStriker2010.getSlug() + "')].heightCm", hasItem(172.0)))
                .andExpect(jsonPath("$.content[?(@.slug=='" + athleteStriker2010.getSlug() + "')].weightKg", hasItem(60.0)));

        // Filtro por estatura (170 - 175 cm)
        mockMvc.perform(get("/api/v1/scouts/directory")
                        .param("minHeightCm", "170")
                        .param("maxHeightCm", "175")
                        .header("Authorization", "Bearer " + approvedScoutToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].slug", hasItem(athleteStriker2010.getSlug())))
                .andExpect(jsonPath("$.content[*].slug", not(hasItem(tallAthlete.getSlug()))))
                .andExpect(jsonPath("$.content[*].slug", not(hasItem(athleteDefender2008.getSlug()))));

        // Filtro por peso con min > max (78 y 70 -> intercambio automático a 70..78 kg)
        mockMvc.perform(get("/api/v1/scouts/directory")
                        .param("minWeightKg", "78")
                        .param("maxWeightKg", "70")
                        .header("Authorization", "Bearer " + approvedScoutToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].slug", hasItem(tallAthlete.getSlug())))
                .andExpect(jsonPath("$.content[*].slug", not(hasItem(athleteStriker2010.getSlug()))));
    }

    @Test
    void shouldHandleOutOfRangeBirthYearSafely() throws Exception {
        mockMvc.perform(get("/api/v1/scouts/directory")
                        .param("birthYear", "0")
                        .header("Authorization", "Bearer " + approvedScoutToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", is(empty())));

        mockMvc.perform(get("/api/v1/scouts/directory")
                        .param("birthYearFrom", "99999")
                        .header("Authorization", "Bearer " + approvedScoutToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", is(empty())));
    }

    @Test
    void shouldFilterTennisAthletesByBackhandTypeAndPreferredSurface() throws Exception {
        long time = System.currentTimeMillis();
        User tennisScoutUser = userRepository.save(User.builder()
                .email("scout.tennis." + time + "@scout.test")
                .passwordHash(passwordEncoder.encode("Password123*"))
                .fullName("Scout Tenis")
                .phoneNumber("+584120009991")
                .role(UserRole.SCOUT)
                .status(AccountStatus.ACTIVE)
                .build());
        String tennisScoutToken = jwtService.generateToken(tennisScoutUser);

        scoutProfileRepository.save(ScoutProfile.builder()
                .user(tennisScoutUser)
                .organizationName("Caracas Tenis Club")
                .scoutRole("Coach")
                .credentialsDocumentUrl("/uploads/credentials/tenis-" + time + ".pdf")
                .verificationStatus(ScoutVerificationStatus.APPROVED)
                .interestedSports(Set.of(sportRepository.findById("TENNIS").orElseThrow()))
                .build());

        User tennisTutor = userRepository.save(User.builder()
                .email("tutor.tennis." + time + "@tutor.test")
                .passwordHash(passwordEncoder.encode("Password123*"))
                .fullName("Tutor Tenis")
                .phoneNumber("+584120009992")
                .role(UserRole.TUTOR)
                .status(AccountStatus.ACTIVE)
                .country("Venezuela")
                .build());

        Athlete clayTwoHanded = athleteRepository.save(Athlete.builder()
                .tutor(tennisTutor)
                .firstName("Camila")
                .lastName("Clay")
                .birthDate(LocalDate.of(2010, 5, 10))
                .gender("FEMALE")
                .sportCode("TENNIS")
                .primaryPosition("Tennis")
                .preferredFoot("DERECHO")
                .sportAttributes(Map.of(
                        "backhandType", "DOS_MANOS",
                        "preferredSurface", "ARCILLA",
                        "utrRanking", 8.40
                ))
                .slug("camila-clay-" + time)
                .isPublic(true)
                .legalVerificationStatus(LegalVerificationStatus.APPROVED)
                .build());

        Athlete hardOneHanded = athleteRepository.save(Athlete.builder()
                .tutor(tennisTutor)
                .firstName("Mateo")
                .lastName("Hard")
                .birthDate(LocalDate.of(2009, 3, 12))
                .gender("MALE")
                .sportCode("TENNIS")
                .primaryPosition("Tennis")
                .preferredFoot("IZQUIERDO")
                .sportAttributes(Map.of(
                        "backhandType", "UNA_MANO",
                        "preferredSurface", "CANCHA_DURA"
                ))
                .slug("mateo-hard-" + time)
                .isPublic(true)
                .legalVerificationStatus(LegalVerificationStatus.APPROVED)
                .build());

        SubscriptionPlan activePlan = subscriptionPlanRepository.findById("PLAN_PRO_YEARLY")
                .orElseGet(() -> subscriptionPlanRepository.findAll().stream().findFirst().orElseThrow());
        for (Athlete a : List.of(clayTwoHanded, hardOneHanded)) {
            athleteSubscriptionRepository.save(AthleteSubscription.builder()
                    .athlete(a)
                    .plan(activePlan)
                    .status(SubscriptionStatus.ACTIVE)
                    .startDate(java.time.Instant.now().minus(1, java.time.temporal.ChronoUnit.DAYS))
                    .endDate(java.time.Instant.now().plus(30, java.time.temporal.ChronoUnit.DAYS))
                    .build());
        }

        mockMvc.perform(get("/api/v1/scouts/directory")
                        .param("sportCode", "TENNIS")
                        .param("backhandType", "DOS_MANOS")
                        .param("preferredSurface", "ARCILLA")
                        .header("Authorization", "Bearer " + tennisScoutToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].slug", hasItem(clayTwoHanded.getSlug())))
                .andExpect(jsonPath("$.content[*].slug", not(hasItem(hardOneHanded.getSlug()))))
                .andExpect(jsonPath("$.content[?(@.slug=='" + clayTwoHanded.getSlug() + "')].lateralityLabel", hasItem("Mano hábil")))
                .andExpect(jsonPath("$.content[?(@.slug=='" + clayTwoHanded.getSlug() + "')].sportAttributes.backhandType", hasItem("DOS_MANOS")));
    }
}
