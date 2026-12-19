package com.talentus.scout.web.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.talentus.scout.domain.entity.Athlete;
import com.talentus.scout.domain.entity.User;
import com.talentus.scout.domain.enums.LegalVerificationStatus;
import com.talentus.scout.domain.enums.UserRole;
import com.talentus.scout.repository.AthleteRepository;
import com.talentus.scout.repository.UserRepository;
import com.talentus.scout.security.JwtService;
import com.talentus.scout.web.dto.CreateAthleteRequest;
import com.talentus.scout.web.dto.RegisterAdultAthleteRequest;
import com.talentus.scout.web.dto.UpdateAthleteRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@Transactional
class AthleteMultiSportIntegrationTest {

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private AthleteRepository athleteRepository;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ObjectMapper objectMapper;

    private MockMvc mockMvc;
    private String tutorToken;

    @BeforeEach
    void setUp() {
        this.mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .build();

        User tutor = userRepository.findByEmail("tutor.multisport.ts95@talentus.app")
                .orElseGet(() -> userRepository.save(User.builder()
                        .fullName("Tutor Multideporte TS95")
                        .email("tutor.multisport.ts95@talentus.app")
                        .passwordHash(passwordEncoder.encode("TutorPass123*"))
                        .role(UserRole.TUTOR)
                        .phoneNumber("+584149999095")
                        .build()));
        tutorToken = jwtService.generateToken(tutor);
    }

    @Test
    @DisplayName("Tutor registra atleta de Voleibol, edita a Béisbol y su perfil público Bento expone deporte y Perfil hábil")
    void createUpdateAndPublicProfileMultiSport_success() throws Exception {
        CreateAthleteRequest createRequest = CreateAthleteRequest.builder()
                .firstName("Valeria")
                .lastName("Rojas")
                .birthDate(LocalDate.of(2011, 4, 18))
                .gender("FEMALE")
                .sportCode("VOLLEYBALL")
                .primaryPosition("Líbero")
                .secondaryPosition("Levantador (Armador)")
                .preferredFoot("DERECHO")
                .nationality("Venezuela")
                .isPublic(true)
                .build();

        String createdJson = mockMvc.perform(post("/api/v1/athletes")
                        .header("Authorization", "Bearer " + tutorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createRequest)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sportCode", is("VOLLEYBALL")))
                .andExpect(jsonPath("$.sportName", is("Voleibol")))
                .andExpect(jsonPath("$.lateralityLabel", is("Perfil hábil")))
                .andExpect(jsonPath("$.primaryPosition", is("Líbero")))
                .andExpect(jsonPath("$.secondaryPosition", is("Levantador (Armador)")))
                .andReturn().getResponse().getContentAsString();

        UUID athleteId = UUID.fromString(objectMapper.readTree(createdJson).get("id").asText());
        String slug = objectMapper.readTree(createdJson).get("slug").asText();

        // Aprobar verificación legal para exponer el perfil público Bento
        Athlete entity = athleteRepository.findById(athleteId).orElseThrow();
        entity.setLegalVerificationStatus(LegalVerificationStatus.APPROVED);
        athleteRepository.saveAndFlush(entity);

        // Verificar perfil público Bento
        mockMvc.perform(get("/api/v1/athletes/public/" + slug))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sportCode", is("VOLLEYBALL")))
                .andExpect(jsonPath("$.sportName", is("Voleibol")))
                .andExpect(jsonPath("$.lateralityLabel", is("Perfil hábil")))
                .andExpect(jsonPath("$.primaryPosition", is("Líbero")));

        // Editar deporte a BASEBALL con posición válida de Béisbol
        UpdateAthleteRequest updateRequest = UpdateAthleteRequest.builder()
                .sportCode("BASEBALL")
                .primaryPosition("shortstop")
                .secondaryPosition("Segunda Base (2B)")
                .build();

        mockMvc.perform(put("/api/v1/athletes/" + athleteId)
                        .header("Authorization", "Bearer " + tutorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sportCode", is("BASEBALL")))
                .andExpect(jsonPath("$.sportName", is("Béisbol")))
                .andExpect(jsonPath("$.lateralityLabel", is("Perfil hábil")))
                .andExpect(jsonPath("$.primaryPosition", is("Campocorto (Shortstop)")))
                .andExpect(jsonPath("$.secondaryPosition", is("Segunda Base (2B)")));
    }

    @Test
    @DisplayName("Rechaza con 400 Bad Request una posición que no pertenece al deporte seleccionado")
    void createAndUpdateAthlete_crossSportPosition_returns400() throws Exception {
        CreateAthleteRequest invalidRequest = CreateAthleteRequest.builder()
                .firstName("Mateo")
                .lastName("Silva")
                .birthDate(LocalDate.of(2012, 7, 10))
                .gender("MALE")
                .sportCode("FOOTBALL")
                .primaryPosition("Lanzador (Pitcher)")
                .preferredFoot("DERECHO")
                .nationality("Venezuela")
                .build();

        mockMvc.perform(post("/api/v1/athletes")
                        .header("Authorization", "Bearer " + tutorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalidRequest)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Autoregistro de atleta mayor de edad acepta deporte BASKETBALL y rechaza posición incompatible")
    void registerAdultAthleteMultiSport_successAndValidation() throws Exception {
        String email = "adult.basket." + UUID.randomUUID().toString().substring(0, 6) + "@talentus.app";
        RegisterAdultAthleteRequest request = RegisterAdultAthleteRequest.builder()
                .fullName("Andrés Mendoza")
                .email(email)
                .password("Password123*")
                .phoneNumber("+584149998877")
                .birthDate(LocalDate.now().minusYears(19))
                .acceptTerms(true)
                .acceptInstitutionalDiffusion(true)
                .sportCode("BASKETBALL")
                .primaryPosition("Base (Armador)")
                .secondaryPosition("Escolta")
                .preferredFoot("DERECHO")
                .gender("MALE")
                .nationality("Venezolana")
                .build();

        mockMvc.perform(post("/api/v1/auth/register-athlete")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.athleteId", notNullValue()))
                .andExpect(jsonPath("$.slug", notNullValue()));

        // Intento con posición de Waterpolo bajo Básquetbol -> 400 Bad Request
        RegisterAdultAthleteRequest invalidRequest = RegisterAdultAthleteRequest.builder()
                .fullName("Carlos Ruiz")
                .email("invalid.basket." + UUID.randomUUID().toString().substring(0, 6) + "@talentus.app")
                .password("Password123*")
                .phoneNumber("+584149998878")
                .birthDate(LocalDate.now().minusYears(19))
                .acceptTerms(true)
                .acceptInstitutionalDiffusion(true)
                .sportCode("BASKETBALL")
                .primaryPosition("Boya (Centro Atacante)")
                .preferredFoot("DERECHO")
                .gender("MALE")
                .nationality("Venezolana")
                .build();

        mockMvc.perform(post("/api/v1/auth/register-athlete")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalidRequest)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Tutor crea atleta de TENNIS sin posición explícita con sportAttributes JSONB y el perfil público los expone")
    void createAndUpdateTennisAthlete_withSportAttributes_success() throws Exception {
        CreateAthleteRequest tennisRequest = CreateAthleteRequest.builder()
                .firstName("Camila")
                .lastName("Herrera")
                .birthDate(LocalDate.of(2010, 6, 15))
                .gender("FEMALE")
                .sportCode("TENNIS")
                .preferredFoot("DERECHO")
                .nationality("Venezuela")
                .sportAttributes(Map.of(
                        "backhandType", "Dos manos",
                        "preferredSurface", "Arcilla",
                        "utrRanking", 8.40,
                        "federationRanking", "ITF #412",
                        "playModality", "Singles",
                        "playStyle", "All-Court"
                ))
                .isPublic(true)
                .build();

        String createdJson = mockMvc.perform(post("/api/v1/athletes")
                        .header("Authorization", "Bearer " + tutorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(tennisRequest)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sportCode", is("TENNIS")))
                .andExpect(jsonPath("$.sportName", is("Tenis")))
                .andExpect(jsonPath("$.lateralityLabel", is("Mano hábil")))
                .andExpect(jsonPath("$.primaryPosition", is("Tennis")))
                .andExpect(jsonPath("$.sportAttributes.backhandType", is("DOS_MANOS")))
                .andExpect(jsonPath("$.sportAttributes.preferredSurface", is("ARCILLA")))
                .andExpect(jsonPath("$.sportAttributes.utrRanking", is(8.4)))
                .andReturn().getResponse().getContentAsString();

        UUID athleteId = UUID.fromString(objectMapper.readTree(createdJson).get("id").asText());
        String slug = objectMapper.readTree(createdJson).get("slug").asText();

        Athlete entity = athleteRepository.findById(athleteId).orElseThrow();
        entity.setLegalVerificationStatus(LegalVerificationStatus.APPROVED);
        athleteRepository.saveAndFlush(entity);

        mockMvc.perform(get("/api/v1/athletes/public/" + slug))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sportCode", is("TENNIS")))
                .andExpect(jsonPath("$.lateralityLabel", is("Mano hábil")))
                .andExpect(jsonPath("$.sportAttributes.federationRanking", is("ITF #412")));

        // Cambiar deporte a FOOTBALL limpia sportAttributes
        UpdateAthleteRequest switchToFootball = UpdateAthleteRequest.builder()
                .sportCode("FOOTBALL")
                .primaryPosition("Delantero Centro")
                .build();

        mockMvc.perform(put("/api/v1/athletes/" + athleteId)
                        .header("Authorization", "Bearer " + tutorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(switchToFootball)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sportCode", is("FOOTBALL")))
                .andExpect(jsonPath("$.sportAttributes", is(Map.of())));
    }
}
