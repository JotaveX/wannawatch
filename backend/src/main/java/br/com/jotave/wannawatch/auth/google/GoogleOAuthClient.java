package br.com.jotave.wannawatch.auth.google;

import br.com.jotave.wannawatch.auth.UnauthorizedException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Base64;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Troca o código que o Google devolveu ao front pelo id_token e lê quem é a pessoa.
 *
 * <p>O id_token vem direto do endpoint de token do Google, por TLS, autenticado com o segredo do
 * cliente; por isso (OpenID Connect Core, 3.1.3.7) basta conferir emissor, audiência e validade,
 * sem baixar as chaves para checar a assinatura.
 */
@Component
public class GoogleOAuthClient {

    private static final Logger log = LoggerFactory.getLogger(GoogleOAuthClient.class);
    private static final Set<String> ISSUERS = Set.of("https://accounts.google.com", "accounts.google.com");

    private final RestClient http;
    private final GoogleProperties props;
    private final Clock clock;
    private final JsonMapper json = JsonMapper.builder().build();

    public GoogleOAuthClient(RestClient.Builder builder, GoogleProperties props, Clock clock) {
        this.http = builder.clone().defaultHeader(HttpHeaders.ACCEPT, "application/json").build();
        this.props = props;
        this.clock = clock;
    }

    public GoogleIdentity exchange(String code, String redirectUri, String codeVerifier) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "authorization_code");
        form.add("code", code);
        form.add("redirect_uri", redirectUri);
        form.add("code_verifier", codeVerifier);
        form.add("client_id", props.clientId());
        form.add("client_secret", props.clientSecret());

        String body;
        try {
            body = http.post().uri(props.tokenUrl())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(String.class);
        } catch (RestClientResponseException e) {
            // 400 = código vencido/usado ou redirect_uri diferente do cadastrado; o corpo não tem segredo
            log.warn("Google recusou o código: {} {}", e.getStatusCode(), e.getResponseBodyAsString());
            throw new UnauthorizedException("O Google não confirmou o login. Tente de novo.");
        } catch (RestClientException e) {
            log.warn("Falha falando com o Google", e);
            throw new IllegalStateException("Não deu para falar com o Google agora.", e);
        }
        JsonNode tokens = json.readTree(body);
        String idToken = tokens.path("id_token").asString(null);
        if (idToken == null) throw new UnauthorizedException("O Google não mandou quem é você. Tente de novo.");
        return identity(idToken);
    }

    /** Lê e confere o payload do id_token (emissor, audiência, validade). */
    GoogleIdentity identity(String idToken) {
        String[] parts = idToken.split("\\.");
        if (parts.length != 3) throw new UnauthorizedException("Resposta do Google inválida.");
        JsonNode claims = json.readTree(new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8));

        boolean issuerOk = ISSUERS.contains(claims.path("iss").asString(""));
        boolean audienceOk = props.clientId().equals(claims.path("aud").asString(""));
        boolean fresh = claims.path("exp").asLong(0) > clock.instant().getEpochSecond();
        String subject = claims.path("sub").asString("");
        if (!issuerOk || !audienceOk || !fresh || subject.isBlank())
            throw new UnauthorizedException("Resposta do Google inválida.");

        JsonNode verified = claims.path("email_verified");
        boolean emailVerified = verified.isBoolean() ? verified.asBoolean() : "true".equals(verified.asString(""));
        return new GoogleIdentity(subject, claims.path("email").asString(""), emailVerified,
                claims.path("name").asString(""));
    }
}
