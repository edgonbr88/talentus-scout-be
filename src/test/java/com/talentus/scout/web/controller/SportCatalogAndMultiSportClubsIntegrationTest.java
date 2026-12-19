package com.talentus.scout.web.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.talentus.scout.domain.entity.User;
import com.talentus.scout.domain.enums.UserRole;
import com.talentus.scout.repository.UserRepository;
import com.talentus.scout.security.JwtService;
import com.talentus.scout.web.dto.admin.club.CreateClubRequest;
import com.talentus.scout.web.dto.admin.club.UpdateClubRequest;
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

import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@Transactional
class SportCatalogAndMultiSportClubsIntegrationTest {

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ObjectMapper objectMapper;

    private MockMvc mockMvc;
    private String adminToken;

    @BeforeEach
    void setUp() {
        this.mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .build();

        User admin = userRepository.findByEmail("admin.multisport@talentus.app")
                .orElseGet(() -> userRepository.save(User.builder()
                        .fullName("Admin Multideporte")
                        .email("admin.multisport@talentus.app")
                        .passwordHash(passwordEncoder.encode("AdminPass123*"))
                        .role(UserRole.ADMIN)
                        .phoneNumber("+584149999094")
                        .build()));
        adminToken = jwtService.generateToken(admin);
    }

    @Test
    @DisplayName("GET /api/v1/sports es público y devuelve los 7 deportes activos ordenados incluyendo TENNIS")
    void getActiveSports_publicEndpoint_returnsSevenSportsWithOrderedPositions() throws Exception {
        mockMvc.perform(get("/api/v1/sports"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(7)))
                .andExpect(jsonPath("$[*].code", contains(
                        "FOOTBALL", "FUTSAL", "VOLLEYBALL", "BASKETBALL", "BASEBALL", "WATER_POLO", "TENNIS"
                )))
                .andExpect(jsonPath("$[0].lateralityLabel", is("Pierna hábil")))
                .andExpect(jsonPath("$[0].positions", hasSize(10)))
                .andExpect(jsonPath("$[1].lateralityLabel", is("Pierna hábil")))
                .andExpect(jsonPath("$[1].positions", hasSize(6)))
                .andExpect(jsonPath("$[2].lateralityLabel", is("Perfil hábil")))
                .andExpect(jsonPath("$[2].positions", hasSize(5)))
                .andExpect(jsonPath("$[3].lateralityLabel", is("Perfil hábil")))
                .andExpect(jsonPath("$[3].positions", hasSize(5)))
                .andExpect(jsonPath("$[4].lateralityLabel", is("Perfil hábil")))
                .andExpect(jsonPath("$[4].positions", hasSize(10)))
                .andExpect(jsonPath("$[5].lateralityLabel", is("Perfil hábil")))
                .andExpect(jsonPath("$[5].positions", hasSize(6)))
                .andExpect(jsonPath("$[6].lateralityLabel", is("Mano hábil")))
                .andExpect(jsonPath("$[6].positions", hasSize(1)));
    }

    @Test
    @DisplayName("Admin crea y actualiza club polideportivo, y tanto /api/v1/clubs como /api/v1/admin/clubs filtran por sportCode")
    void createUpdateAndFilterMultiSportClub_endToEnd_success() throws Exception {
        String clubName = "Polideportivo Altamira " + UUID.randomUUID().toString().substring(0, 6);

        CreateClubRequest createRequest = CreateClubRequest.builder()
                .name(clubName)
                .federationCode("POLI-94")
                .city("Caracas")
                .state("Miranda")
                .country("Venezuela")
                .verifiedOfficial(true)
                .sportCodes(List.of("BASKETBALL", "VOLLEYBALL"))
                .build();

        String createdJson = mockMvc.perform(post("/api/v1/admin/clubs")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createRequest)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name", is(clubName)))
                .andExpect(jsonPath("$.sportCodes", contains("VOLLEYBALL", "BASKETBALL")))
                .andExpect(jsonPath("$.sportNames", contains("Voleibol", "Básquetbol")))
                .andReturn().getResponse().getContentAsString();

        UUID clubId = UUID.fromString(objectMapper.readTree(createdJson).get("id").asText());

        // Endpoint público GET /api/v1/clubs?sportCode=BASKETBALL incluye el club polideportivo
        mockMvc.perform(get("/api/v1/clubs").param("sportCode", "BASKETBALL"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", hasItem(clubId.toString())))
                .andExpect(jsonPath("$[?(@.id == '" + clubId + "')].sportCodes[0]", hasItem("VOLLEYBALL")));

        // Endpoint público GET /api/v1/clubs?sportCode=BASEBALL NO incluye este club
        mockMvc.perform(get("/api/v1/clubs").param("sportCode", "BASEBALL"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", not(hasItem(clubId.toString()))));

        // Endpoint admin GET /api/v1/admin/clubs?sportCode=BASKETBALL lo retorna
        mockMvc.perform(get("/api/v1/admin/clubs")
                        .header("Authorization", "Bearer " + adminToken)
                        .param("sportCode", "BASKETBALL")
                        .param("search", clubName))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].id", is(clubId.toString())))
                .andExpect(jsonPath("$.content[0].sportCodes", contains("VOLLEYBALL", "BASKETBALL")));

        // Actualizar disciplinas del club agregando BASEBALL y quitando VOLLEYBALL
        UpdateClubRequest updateRequest = UpdateClubRequest.builder()
                .name(clubName)
                .federationCode("POLI-94")
                .city("Caracas")
                .state("Miranda")
                .country("Venezuela")
                .verifiedOfficial(true)
                .sportCodes(List.of("BASKETBALL", "BASEBALL"))
                .build();

        mockMvc.perform(put("/api/v1/admin/clubs/" + clubId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sportCodes", contains("BASKETBALL", "BASEBALL")))
                .andExpect(jsonPath("$.sportNames", contains("Básquetbol", "Béisbol")));

        // Ahora aparece en BASEBALL y ya no en VOLLEYBALL
        mockMvc.perform(get("/api/v1/clubs").param("sportCode", "BASEBALL"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", hasItem(clubId.toString())));

        mockMvc.perform(get("/api/v1/clubs").param("sportCode", "VOLLEYBALL"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", not(hasItem(clubId.toString()))));
    }

    @Test
    @DisplayName("Crear club sin sportCodes asigna FOOTBALL por retrocompatibilidad; código inválido retorna 400")
    void createClubDefaultFootballAndInvalidSportValidation() throws Exception {
        String clubName = "Academia Retro " + UUID.randomUUID().toString().substring(0, 6);
        CreateClubRequest defaultRequest = CreateClubRequest.builder()
                .name(clubName)
                .city("Valencia")
                .state("Carabobo")
                .country("Venezuela")
                .verifiedOfficial(false)
                .build();

        mockMvc.perform(post("/api/v1/admin/clubs")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(defaultRequest)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sportCodes", contains("FOOTBALL")))
                .andExpect(jsonPath("$.sportNames", contains("Fútbol")));

        CreateClubRequest invalidRequest = CreateClubRequest.builder()
                .name("Club Inválido " + UUID.randomUUID().toString().substring(0, 6))
                .city("Caracas")
                .state("Distrito Capital")
                .country("Venezuela")
                .sportCodes(List.of("INVALID_SPORT"))
                .build();

        mockMvc.perform(post("/api/v1/admin/clubs")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalidRequest)))
                .andExpect(status().isBadRequest());

        // Filtro con sportCode inválido también retorna 400
        mockMvc.perform(get("/api/v1/clubs").param("sportCode", "INVALID_SPORT"))
                .andExpect(status().isBadRequest());
    }
}
