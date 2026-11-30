package br.com.jotave.wannawatch.auth.google;

import br.com.jotave.wannawatch.auth.AuthService;
import br.com.jotave.wannawatch.shared.web.BadRequestException;
import br.com.jotave.wannawatch.shared.web.ConflictException;
import br.com.jotave.wannawatch.signup.SignupService;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.text.Normalizer;
import java.time.Clock;
import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Entrar com o Google. Três casos, pela ordem:
 * <ol>
 *   <li>já entrou com essa conta Google antes ({@code google_sub}) → só abre a sessão;</li>
 *   <li>já existe conta com o mesmo e-mail → liga o Google a ela e abre a sessão;</li>
 *   <li>senão cria a conta, com o e-mail já confirmado (o Google garante); o nome e o usuário vêm
 *       da conta Google e a pessoa confirma (ou troca) os dois antes dos títulos.</li>
 * </ol>
 */
@Service
@Transactional
public class GoogleLoginService {

    private final JdbcClient jdbc;
    private final AuthService auth;
    private final GoogleOAuthClient google;
    private final GoogleProperties props;
    private final Clock clock;
    private final String[] allowedOrigins;
    private final SecureRandom random = new SecureRandom();

    public GoogleLoginService(JdbcClient jdbc, AuthService auth, GoogleOAuthClient google, GoogleProperties props,
                              Clock clock, @Value("${wannawatch.cors.allowed-origins}") String[] allowedOrigins) {
        this.jdbc = jdbc;
        this.auth = auth;
        this.google = google;
        this.props = props;
        this.clock = clock;
        this.allowedOrigins = allowedOrigins;
    }

    public boolean enabled() {
        return props.enabled();
    }

    public String clientId() {
        return props.enabled() ? props.clientId() : null;
    }

    /** Devolve o id do usuário que entrou (já existente ou recém-criado). */
    public long login(String code, String redirectUri, String codeVerifier) {
        if (!props.enabled()) throw new BadRequestException("Entrar com o Google não está disponível.");
        if (!allowedRedirect(redirectUri)) throw new BadRequestException("Endereço de retorno inválido.");

        GoogleIdentity who = google.exchange(code, redirectUri, codeVerifier);
        String email = who.email() == null ? "" : who.email().strip().toLowerCase(Locale.ROOT);
        if (!who.emailVerified() || email.isEmpty() || email.length() > 254)
            throw new BadRequestException("O e-mail dessa conta Google não está confirmado.");

        Optional<Long> bySubject = jdbc.sql("SELECT id FROM app_user WHERE google_sub = :s")
                .param("s", who.subject()).query(Long.class).optional();
        if (bySubject.isPresent()) return bySubject.get();

        record Existing(long id, String googleSub, boolean verified) {}
        Optional<Existing> byEmail = jdbc.sql(
                        "SELECT id, google_sub, email_verified_at IS NOT NULL AS verified FROM app_user WHERE lower(email) = :e FOR UPDATE")
                .param("e", email)
                .query((rs, n) -> new Existing(rs.getLong("id"), rs.getString("google_sub"), rs.getBoolean("verified")))
                .optional();
        if (byEmail.isPresent()) {
            Existing user = byEmail.get();
            if (user.googleSub() != null)
                throw new ConflictException("Esse e-mail já está ligado a outra conta Google.");
            if (!user.verified()) {
                // Quem criou a conta não provou que o e-mail era dele: a senha e as sessões que existiam
                // podem ser de outra pessoa. A conta passa a ser só de quem provou pelo Google.
                jdbc.sql("UPDATE app_user SET password_hash = NULL WHERE id = :id").param("id", user.id()).update();
                jdbc.sql("DELETE FROM auth_session WHERE user_id = :id").param("id", user.id()).update();
                jdbc.sql("DELETE FROM email_verification WHERE user_id = :id").param("id", user.id()).update();
            }
            jdbc.sql("""
                    UPDATE app_user SET google_sub = :s, email_verified_at = coalesce(email_verified_at, :now)
                    WHERE id = :id""")
                    .param("s", who.subject()).param("now", now()).param("id", user.id()).update();
            return user.id();
        }
        return create(who, email);
    }

    private long create(GoogleIdentity who, String email) {
        String local = email.substring(0, email.indexOf('@'));
        String name = who.name() == null ? "" : who.name().strip().replaceAll("\\s+", " ");
        if (name.isEmpty()) name = local;
        if (name.length() > 40) name = name.substring(0, 40).strip();
        try {
            return jdbc.sql("""
                    INSERT INTO app_user (username, display_name, email, google_sub, color, email_verified_at,
                                          profile_confirmed_at)
                    VALUES (:u, :name, :email, :s, :color, :now, NULL)
                    RETURNING id""")
                    .param("u", freeUsername(local)).param("name", name).param("email", email)
                    .param("s", who.subject()).param("color", random.nextInt(SignupService.COLORS))
                    .param("now", now())
                    .query(Long.class).single();
        } catch (DuplicateKeyException e) {
            // dois logins da mesma conta ao mesmo tempo (ou o usuário sorteado foi pego no meio)
            throw new ConflictException("Não deu para criar a conta agora. Tente de novo.");
        }
    }

    /** "João.Silva+filmes" → "joao.silva"; se já existe, "joao.silva4821". */
    String freeUsername(String emailLocal) {
        String base = Normalizer.normalize(emailLocal, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("\\+.*$", "")
                .replaceAll("[^a-z0-9_.]", "")
                .replaceAll("^[_.]+", "");
        if (base.length() < 3) base = base + "filmes";
        if (base.length() > 20) base = base.substring(0, 20);
        String candidate = base;
        for (int i = 0; taken(candidate); i++) {
            if (i > 20) throw new ConflictException("Não deu para criar a conta agora. Tente de novo.");
            candidate = base.substring(0, Math.min(base.length(), 16)) + (1000 + random.nextInt(9000));
        }
        return candidate;
    }

    private boolean taken(String username) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM app_user WHERE username = :u)")
                .param("u", username).query(Boolean.class).single();
    }

    /** Só volta para a página de retorno do nosso próprio front. */
    private boolean allowedRedirect(String redirectUri) {
        return redirectUri != null && Arrays.stream(allowedOrigins)
                .map(String::strip)
                .anyMatch(origin -> redirectUri.equals(origin + GoogleAuthController.CALLBACK_PATH));
    }

    private Timestamp now() {
        return Timestamp.from(clock.instant());
    }
}
