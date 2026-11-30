package br.com.jotave.wannawatch.auth.google;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.matchesPattern;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.jotave.wannawatch.TestcontainersConfiguration;
import br.com.jotave.wannawatch.auth.UnauthorizedException;
import br.com.jotave.wannawatch.signup.VerificationMailer;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.client.RestClient;

/** Entrar com o Google contra um Postgres real; a troca do código no Google fica num mock. */
@SpringBootTest(properties = {
        "wannawatch.google.client-id=cliente-teste",
        "wannawatch.google.client-secret=segredo-teste",
        "wannawatch.cors.allowed-origins=http://localhost:4200"})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class GoogleLoginIntegrationTest {

    static final String REDIRECT = "http://localhost:4200/entrar/google";
    static final String VERIFIER = "v".repeat(43);

    @Autowired MockMvc mvc;
    @Autowired JdbcClient jdbc;
    @MockitoBean GoogleOAuthClient google;
    @MockitoBean VerificationMailer mailer;

    /** As contas criadas aqui não podem vazar para os outros testes. */
    @AfterEach
    void cleanup() {
        jdbc.sql("DELETE FROM interaction_event WHERE user_id IN (SELECT id FROM app_user WHERE username NOT IN ('jotave', 'bia', 'caio'))").update();
        jdbc.sql("DELETE FROM app_user WHERE username NOT IN ('jotave', 'bia', 'caio')").update();
        jdbc.sql("UPDATE app_user SET google_sub = NULL").update();
    }

    @Test
    void contaNovaJaVemComEmailConfirmadoEVaiParaOsTitulos() throws Exception {
        googleSays("sub-1", "Ana.Lima+filmes@Gmail.com", true, "Ana Lima");
        login("codigo")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isString())
                .andExpect(jsonPath("$.user.username").value("ana.lima"))
                .andExpect(jsonPath("$.user.displayName").value("Ana Lima"))
                .andExpect(jsonPath("$.account.email").value("ana.lima+filmes@gmail.com"))
                .andExpect(jsonPath("$.account.emailVerified").value(true))
                .andExpect(jsonPath("$.account.titlesPicked").value(false))
                .andExpect(jsonPath("$.account.profileConfirmed").value(false));
        verify(mailer, never()).send(anyString(), anyString(), anyString());

        // segunda vez: mesma conta, nada novo
        login("outro-codigo").andExpect(status().isOk()).andExpect(jsonPath("$.user.username").value("ana.lima"));
        assertThat(count("google_sub = 'sub-1'")).isEqualTo(1);
    }

    @Test
    void contaNovaConfirmaOuTrocaONomeEOUsuario() throws Exception {
        googleSays("sub-6", "dani@gmail.com", true, "Dani");
        String token = JsonPath.read(login("codigo").andReturn().getResponse().getContentAsString(), "$.token");

        confirmProfile(token, "Dani", "bia").andExpect(status().isConflict());
        confirmProfile(token, "Dani", "a b").andExpect(status().isBadRequest());
        confirmProfile(token, "  Dani   Souza ", "Dani.Filmes")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.username").value("dani.filmes"))
                .andExpect(jsonPath("$.user.displayName").value("Dani Souza"))
                .andExpect(jsonPath("$.account.profileConfirmed").value(true))
                .andExpect(jsonPath("$.account.complete").value(false));
        // manter o mesmo usuário não conta como "já existe"
        confirmProfile(token, "Dani", "dani.filmes").andExpect(status().isOk());
        confirmProfile(null, "Dani", "dani").andExpect(status().isUnauthorized());
    }

    @Test
    void usuarioRepetidoGanhaNumero() throws Exception {
        googleSays("sub-2", "bia@gmail.com", true, "Outra Bia");
        login("codigo").andExpect(status().isOk())
                .andExpect(jsonPath("$.user.username").value(matchesPattern("bia\\d{4}")));
    }

    @Test
    void ligaAContaQueJaTinhaOMesmoEmail() throws Exception {
        googleSays("sub-3", "CAIO@exemplo.com", true, "Caio G");
        login("codigo").andExpect(status().isOk())
                .andExpect(jsonPath("$.user.username").value("caio"))
                .andExpect(jsonPath("$.account.complete").value(true));
        // e-mail já confirmado: a senha continua valendo
        assertThat(count("username = 'caio' AND google_sub = 'sub-3' AND password_hash IS NOT NULL")).isEqualTo(1);
    }

    @Test
    void contaComEmailNaoConfirmadoPerdeASenhaAntiga() throws Exception {
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"displayName":"Intruso","username":"intruso","email":"vitima@gmail.com","password":"senha-boa"}"""))
                .andExpect(status().isCreated());
        googleSays("sub-4", "vitima@gmail.com", true, "Vítima");
        login("codigo").andExpect(status().isOk())
                .andExpect(jsonPath("$.user.username").value("intruso"))
                .andExpect(jsonPath("$.account.emailVerified").value(true));
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"intruso\",\"password\":\"senha-boa\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void recusaEmailNaoConfirmadoNoGoogle() throws Exception {
        googleSays("sub-5", "x@exemplo.com", false, "X");
        login("codigo").andExpect(status().isBadRequest());
    }

    @Test
    void recusaRetornoParaOutroSite() throws Exception {
        mvc.perform(post("/api/auth/google").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"c\",\"redirectUri\":\"https://malvado.com/entrar/google\",\"codeVerifier\":\"" + VERIFIER + "\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void configDizQueEstaLigado() throws Exception {
        mvc.perform(get("/api/auth/google"))
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.clientId").value("cliente-teste"));
    }

    @Test
    void leOIdTokenConferindoEmissorAudienciaEValidade() {
        GoogleProperties props = new GoogleProperties("cliente-teste", "s", "http://x");
        Clock clock = Clock.fixed(Instant.ofEpochSecond(1_000), ZoneOffset.UTC);
        GoogleOAuthClient client = new GoogleOAuthClient(RestClient.builder(), props, clock);

        GoogleIdentity who = client.identity(jwt("""
                {"iss":"https://accounts.google.com","aud":"cliente-teste","exp":2000,"sub":"123",
                 "email":"a@gmail.com","email_verified":true,"name":"A"}"""));
        assertThat(who).isEqualTo(new GoogleIdentity("123", "a@gmail.com", true, "A"));

        for (String bad : new String[] {
                "{\"iss\":\"https://malvado.com\",\"aud\":\"cliente-teste\",\"exp\":2000,\"sub\":\"1\"}",
                "{\"iss\":\"accounts.google.com\",\"aud\":\"outro\",\"exp\":2000,\"sub\":\"1\"}",
                "{\"iss\":\"accounts.google.com\",\"aud\":\"cliente-teste\",\"exp\":999,\"sub\":\"1\"}"}) {
            assertThatThrownBy(() -> client.identity(jwt(bad))).isInstanceOf(UnauthorizedException.class);
        }
    }

    private void googleSays(String sub, String email, boolean verified, String name) {
        when(google.exchange(anyString(), eq(REDIRECT), eq(VERIFIER)))
                .thenReturn(new GoogleIdentity(sub, email, verified, name));
    }

    private ResultActions login(String code) throws Exception {
        return mvc.perform(post("/api/auth/google").contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"" + code + "\",\"redirectUri\":\"" + REDIRECT + "\",\"codeVerifier\":\"" + VERIFIER + "\"}"));
    }

    private ResultActions confirmProfile(String token, String name, String username) throws Exception {
        var request = put("/api/me/onboarding/profile").contentType(MediaType.APPLICATION_JSON)
                .content("{\"displayName\":\"" + name + "\",\"username\":\"" + username + "\"}");
        if (token != null) request.header("Authorization", "Bearer " + token);
        return mvc.perform(request);
    }

    private long count(String where) {
        return jdbc.sql("SELECT count(*) FROM app_user WHERE " + where).query(Long.class).single();
    }

    private static String jwt(String payload) {
        Base64.Encoder b64 = Base64.getUrlEncoder().withoutPadding();
        return b64.encodeToString("{\"alg\":\"RS256\"}".getBytes(StandardCharsets.UTF_8)) + "."
                + b64.encodeToString(payload.getBytes(StandardCharsets.UTF_8)) + ".assinatura";
    }
}
