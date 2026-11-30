package br.com.jotave.wannawatch.auth.google;

/**
 * Quem é a pessoa segundo o Google (campos do id_token).
 *
 * @param subject       identificador fixo da conta Google
 * @param emailVerified o Google garante que o e-mail é dela
 * @param name          nome completo; pode vir vazio
 */
public record GoogleIdentity(String subject, String email, boolean emailVerified, String name) {}
