-- Vídeos do Reels que cada pessoa já viu: o mesmo vídeo não volta no feed dela (o título pode
-- voltar, com outro vídeo ou só com a sinopse).
CREATE TABLE reel_video_view (
    user_id   BIGINT      NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    video_id  BIGINT      NOT NULL REFERENCES title_video (id) ON DELETE CASCADE,
    viewed_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, video_id)
);
