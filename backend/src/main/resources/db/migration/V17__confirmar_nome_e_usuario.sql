-- Quem cria a conta pelo Google recebe o nome e um usuário tirados da conta Google; antes dos títulos
-- a pessoa confirma (ou troca) os dois.
--
-- profile_confirmed_at: quando confirmou o nome e o usuário; NULL = ainda não confirmou. O cadastro
--                       normal já escolhe os dois, então o padrão é now() e só o Google grava NULL.
-- As contas que já existem contam como confirmadas, menos as do Google que ainda estão no cadastro.

ALTER TABLE app_user ADD COLUMN profile_confirmed_at TIMESTAMPTZ DEFAULT now();

UPDATE app_user SET profile_confirmed_at = NULL WHERE google_sub IS NOT NULL AND titles_picked_at IS NULL;
