package br.com.jotave.wannawatch.auth.google;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Login com o Google (OAuth2, fluxo "authorization code" com PKCE).
 *
 * @param clientId     ID do cliente OAuth (Google Cloud → APIs e serviços → Credenciais). Vazio = desligado.
 * @param clientSecret segredo do cliente; só o back conhece.
 * @param tokenUrl     endpoint que troca o código pelos tokens.
 */
@ConfigurationProperties("wannawatch.google")
public record GoogleProperties(String clientId, String clientSecret, String tokenUrl) {

    public boolean enabled() {
        return clientId != null && !clientId.isBlank() && clientSecret != null && !clientSecret.isBlank();
    }
}
