package br.com.jotave.wannawatch.auth.google;

import br.com.jotave.wannawatch.auth.AuthController.LoginResponse;
import br.com.jotave.wannawatch.auth.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Entrar com o Google (OAuth2, "authorization code" com PKCE). O front manda a pessoa ao Google, que
 * volta para {@value #CALLBACK_PATH} com um código; o front entrega o código aqui e recebe a sessão.
 */
@RestController
@RequestMapping("/api/auth/google")
@Tag(name = "Login")
public class GoogleAuthController {

    /** Página do front para onde o Google volta (precisa estar cadastrada no Google Cloud). */
    public static final String CALLBACK_PATH = "/entrar/google";

    private final GoogleLoginService google;
    private final AuthService auth;

    public GoogleAuthController(GoogleLoginService google, AuthService auth) {
        this.google = google;
        this.auth = auth;
    }

    /** @param clientId null quando o login com o Google está desligado */
    public record GoogleConfig(boolean enabled, String clientId) {}

    /**
     * @param redirectUri  o mesmo endereço de retorno usado na ida ao Google
     * @param codeVerifier o segredo do PKCE que gerou o code_challenge
     */
    public record GoogleLoginRequest(@NotBlank @Size(max = 2048) String code,
                                     @NotBlank @Size(max = 512) String redirectUri,
                                     @NotBlank @Size(min = 43, max = 128) String codeVerifier) {}

    @GetMapping
    @Operation(summary = "Se dá para entrar com o Google e com qual client_id")
    public GoogleConfig config() {
        return new GoogleConfig(google.enabled(), google.clientId());
    }

    @PostMapping
    @Operation(summary = "Troca o código do Google pela sessão; cria a conta (com o e-mail já confirmado) se for nova")
    public LoginResponse login(@Valid @RequestBody GoogleLoginRequest body) {
        long id = google.login(body.code(), body.redirectUri(), body.codeVerifier());
        return new LoginResponse(auth.startSession(id), auth.ref(id), auth.status(id));
    }
}
