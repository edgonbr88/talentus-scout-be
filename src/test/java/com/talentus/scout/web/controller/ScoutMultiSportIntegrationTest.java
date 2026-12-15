package com.talentus.scout.web.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.talentus.scout.domain.entity.Athlete;
import com.talentus.scout.domain.entity.AthleteSubscription;
import com.talentus.scout.domain.entity.ScoutProfile;
import com.talentus.scout.domain.entity.Sport;
import com.talentus.scout.domain.entity.SubscriptionPlan;
import com.talentus.scout.domain.entity.User;
import com.talentus.scout.domain.enums.AccountStatus;
import com.talentus.scout.domain.enums.LegalVerificationStatus;
import com.talentus.scout.domain.enums.ScoutVerificationStatus;
import com.talentus.scout.domain.enums.SubscriptionStatus;
import com.talentus.scout.domain.enums.UserRole;
import com.talentus.scout.repository.AthleteRepository;
import com.talentus.scout.repository.AthleteSubscriptionRepository;
import com.talentus.scout.repository.ScoutProfileRepository;
import com.talentus.scout.repository.SportRepository;
import com.talentus.scout.repository.SubscriptionPlanRepository;
import com.talentus.scout.repository.UserRepository;
import com.talentus.scout.security.JwtService;
import com.talentus.scout.web.dto.scoutnetwork.UpdateScoutSportsRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@Transactional
class ScoutMultiSportIntegrationTest {

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ScoutProfileRepository scoutProfileRepository;

    @Autowired
    private AthleteRepository athleteRepository;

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

    @Autowired
    private ObjectMapper objectMapper;

    private MockMvc mockMvc;
    private SubscriptionPlan activePlan;
    private User tutor;
    private String adminToken;

    @BeforeEach
    void setUp() {
        this.mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .build();

        activePlan = subscriptionPlanRepository.findAll().stream()
                .findFirst()
                .orElseGet(() -> subscriptionPlanRepository.save(SubscriptionPlan.builder()
                        .id("plan-ts96-test")
                        .name("Plan Test TS96")
                        .priceUsd(new BigDecimal("19.99"))
                        .durationDays(30)
                        .build()));

        tutor = userRepository.save(User.builder()
                .fullName("Tutor TS96")
                .email("tutor.ts96." + UUID.randomUUID().toString().substring(0, 6) + "@talentus.app")
                .passwordHash(passwordEncoder.encode("TutorPass123*"))
                .role(UserRole.TUTOR)
                .status(AccountStatus.ACTIVE)
                .phoneNumber("+584149999196")
                .country("Venezuela")
                .build());

        User admin = userRepository.save(User.builder()
                .fullName("Admin TS96")
                .email("admin.ts96." + UUID.randomUUID().toString().substring(0, 6) + "@talentus.app")
                .passwordHash(passwordEncoder.encode("AdminPass123*"))
                .role(UserRole.ADMIN)
                .status(AccountStatus.ACTIVE)
                .phoneNumber("+584149999296")
                .build());
        adminToken = jwtService.generateToken(admin);
    }

    @Test
    @DisplayName("Registro de scout exige al menos 1 deporte de interés (400 sin deportes; 201 con BASKETBALL)")
    void registerScout_requiresAtLeastOneInterestedSport() throws Exception {
        MockMultipartFile cred = new MockMultipartFile("credentialsFile", "cred.pdf", "application/pdf", "pdf".getBytes());
        MockMultipartFile idDoc = new MockMultipartFile("idDocumentFile", "id.pdf", "application/pdf", "pdf".getBytes());
        MockMultipartFile selfie = new MockMultipartFile("selfieFile", "selfie.jpg", "image/jpeg", "jpg".getBytes());

        // Sin interestedSportCodes -> 400 Bad Request
        mockMvc.perform(multipart("/api/v1/auth/register-scout")
                        .file(cred)
                        .file(idDoc)
                        .file(selfie)
                        .param("fullName", "Scout Sin Deporte")
                        .param("email", "scout.nodep." + UUID.randomUUID().toString().substring(0, 5) + "@talentus.app")
                        .param("password", "Password123*")
                        .param("phoneNumber", "+584141112233")
                        .param("organizationName", "Club Demo")
                        .param("scoutRole", "Reclutador")
                        .param("idDocumentType", "V")
                        .param("idDocumentNumber", "12345678")
                        .param("acceptTerms", "true"))
                .andExpect(status().isBadRequest());

        // Con interestedSportCodes=BASKETBALL -> 201 Created
        String email = "scout.basket." + UUID.randomUUID().toString().substring(0, 5) + "@talentus.app";
        String body = mockMvc.perform(multipart("/api/v1/auth/register-scout")
                        .file(cred)
                        .file(idDoc)
                        .file(selfie)
                        .param("fullName", "Scout Básquetbol")
                        .param("email", email)
                        .param("password", "Password123*")
                        .param("phoneNumber", "+584141112234")
                        .param("organizationName", "Academia Basket")
                        .param("scoutRole", "Director Técnico")
                        .param("idDocumentType", "V")
                        .param("idDocumentNumber", "12345679")
                        .param("acceptTerms", "true")
                        .param("interestedSportCodes", "BASKETBALL"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        String token = objectMapper.readTree(body).get("token").asText();

        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.interestedSportCodes", contains("BASKETBALL")))
                .andExpect(jsonPath("$.interestedSportNames", contains("Básquetbol")));
    }

    @Test
    @DisplayName("Directorio acota atletas a los deportes del scout, bloquea 403 deportes ajenos, permite editar deportes y ADMIN ve todo")
    void directoryScopingAndSportUpdate_endToEnd() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 6);
        Athlete basketAthlete = createVisibleAthlete("Lucas", "Basket" + tag, "BASKETBALL", "Base (Armador)");
        Athlete volleyAthlete = createVisibleAthlete("Sofía", "Volley" + tag, "VOLLEYBALL", "Líbero");

        Sport basketSport = sportRepository.findById("BASKETBALL").orElseThrow();
        User scoutUser = userRepository.save(User.builder()
                .fullName("Scout Basket Only")
                .email("scout.only.basket." + tag + "@talentus.app")
                .passwordHash(passwordEncoder.encode("ScoutPass123*"))
                .role(UserRole.SCOUT)
                .status(AccountStatus.ACTIVE)
                .phoneNumber("+584142223344")
                .country("Venezuela")
                .build());
        scoutProfileRepository.save(ScoutProfile.builder()
                .user(scoutUser)
                .organizationName("Club Basket " + tag)
                .scoutRole("Reclutador")
                .credentialsDocumentUrl("/uploads/cred.pdf")
                .verificationStatus(ScoutVerificationStatus.APPROVED)
                .showInNetwork(true)
                .interestedSports(new LinkedHashSet<>(Set.of(basketSport)))
                .build());
        String scoutToken = jwtService.generateToken(scoutUser);

        // 1. Scout de solo BASKETBALL ve al atleta de BASKETBALL y NO al de VOLLEYBALL
        mockMvc.perform(get("/api/v1/scouts/directory")
                        .header("Authorization", "Bearer " + scoutToken)
                        .param("query", tag))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id", hasItem(basketAthlete.getId().toString())))
                .andExpect(jsonPath("$.content[*].id", not(hasItem(volleyAthlete.getId().toString()))))
                .andExpect(jsonPath("$.content[0].sportCode").value("BASKETBALL"))
                .andExpect(jsonPath("$.content[0].lateralityLabel").value("Perfil hábil"));

        // 2. Intentar consultar VOLLEYBALL explícitamente -> 403 Forbidden
        mockMvc.perform(get("/api/v1/scouts/directory")
                        .header("Authorization", "Bearer " + scoutToken)
                        .param("sportCode", "VOLLEYBALL"))
                .andExpect(status().isForbidden());

        // 3. Agregar VOLLEYBALL a los deportes de interés del scout vía PUT /api/v1/scout/profile/sports
        UpdateScoutSportsRequest updateSports = UpdateScoutSportsRequest.builder()
                .interestedSportCodes(List.of("BASKETBALL", "VOLLEYBALL"))
                .build();

        mockMvc.perform(put("/api/v1/scout/profile/sports")
                        .header("Authorization", "Bearer " + scoutToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateSports)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.interestedSportCodes", contains("VOLLEYBALL", "BASKETBALL")));

        // 4. Ahora sí puede consultar VOLLEYBALL y ver a Sofía
        mockMvc.perform(get("/api/v1/scouts/directory")
                        .header("Authorization", "Bearer " + scoutToken)
                        .param("sportCode", "VOLLEYBALL")
                        .param("query", tag))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id", hasItem(volleyAthlete.getId().toString())));

        // 5. ADMIN mantiene visibilidad completa sobre todos los deportes
        mockMvc.perform(get("/api/v1/scouts/directory")
                        .header("Authorization", "Bearer " + adminToken)
                        .param("query", tag))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id", hasItem(basketAthlete.getId().toString())))
                .andExpect(jsonPath("$.content[*].id", hasItem(volleyAthlete.getId().toString())));

        // 6. Red de Scouts filtra colegas por sportCode y expone interestedSportCodes
        mockMvc.perform(get("/api/v1/scouts/network")
                        .header("Authorization", "Bearer " + adminToken)
                        .param("sportCode", "BASKETBALL")
                        .param("query", "Scout Basket Only"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].interestedSportCodes", hasItem("BASKETBALL")));
    }

    private Athlete createVisibleAthlete(String firstName, String lastName, String sportCode, String primaryPosition) {
        Athlete athlete = athleteRepository.save(Athlete.builder()
                .tutor(tutor)
                .firstName(firstName)
                .lastName(lastName)
                .birthDate(LocalDate.of(2010, 5, 10))
                .gender("MALE")
                .sportCode(sportCode)
                .primaryPosition(primaryPosition)
                .preferredFoot("DERECHO")
                .nationality("Venezuela")
                .slug((firstName + "-" + lastName + "-" + UUID.randomUUID().toString().substring(0, 5)).toLowerCase())
                .isPublic(true)
                .legalVerificationStatus(LegalVerificationStatus.APPROVED)
                .build());

        athleteSubscriptionRepository.save(AthleteSubscription.builder()
                .athlete(athlete)
                .plan(activePlan)
                .status(SubscriptionStatus.ACTIVE)
                .startDate(Instant.now().minus(1, ChronoUnit.DAYS))
                .endDate(Instant.now().plus(29, ChronoUnit.DAYS))
                .build());

        return athlete;
    }
}
