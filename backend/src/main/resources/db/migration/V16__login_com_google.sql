-- Entrar com o Google (OAuth2 / OpenID Connect).
--
-- google_sub:    o identificador fixo da conta Google ("sub" do id_token); o e-mail pode mudar, ele não.
-- password_hash: quem entrou só pelo Google não tem senha. NULL nunca bate no crypt(), então o login
--                por senha simplesmente recusa essas contas.

ALTER TABLE app_user
    ADD COLUMN google_sub VARCHAR(255) UNIQUE,
    ALTER COLUMN password_hash DROP NOT NULL;
