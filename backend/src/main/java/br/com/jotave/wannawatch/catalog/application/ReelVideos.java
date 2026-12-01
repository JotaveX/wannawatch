package br.com.jotave.wannawatch.catalog.application;

import br.com.jotave.wannawatch.catalog.api.CatalogDtos.ReelVideo;
import java.sql.Types;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Vídeos aprovados que o Reels pode tocar: aprovados na revisão, que aceitam embed e não estão
 * bloqueados na região. Com mais de um aprovado, vale o mais bem colocado na busca do YouTube.
 *
 * <p>Com login, os vídeos que a pessoa já viu ({@code reel_video_view}) não contam: o título vem
 * com o próximo vídeo dele ou, sem nenhum novo, só com a sinopse (e sem o reforço na ordem).
 */
@Component
public class ReelVideos {

    /** Condição de "tocável" sobre {@code title_video v}. */
    static final String PLAYABLE = "v.status = 'APPROVED' AND v.embeddable AND NOT v.blocked_in_region";
    /** Tira os vídeos que {@code :uid} já viu (sem login, {@code :uid} é nulo e não tira nada). */
    private static final String NOT_VIEWED =
            " AND NOT EXISTS (SELECT 1 FROM reel_video_view w WHERE w.video_id = v.id AND w.user_id = :uid)";

    private final JdbcClient jdbc;

    public ReelVideos(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Ids dos títulos com algum vídeo tocável que a pessoa ainda não viu (para o reforço na ordem). */
    public Set<Long> titlesWithVideo(Long userId) {
        return new HashSet<>(jdbc.sql("SELECT DISTINCT v.title_id FROM title_video v WHERE " + PLAYABLE + NOT_VIEWED)
                .param("uid", userId, Types.BIGINT)
                .query(Long.class).list());
    }

    /** Um vídeo por título (o primeiro que a pessoa ainda não viu), só para os títulos que têm. */
    public Map<Long, ReelVideo> forTitles(List<Long> ids, Long userId) {
        Map<Long, ReelVideo> out = new HashMap<>();
        if (ids.isEmpty()) return out;
        jdbc.sql("SELECT DISTINCT ON (v.title_id) v.id, v.title_id, v.platform, v.external_key"
                        + " FROM title_video v WHERE v.title_id IN (:ids) AND " + PLAYABLE + NOT_VIEWED
                        + " ORDER BY v.title_id, v.search_rank NULLS LAST, v.id")
                .param("ids", ids)
                .param("uid", userId, Types.BIGINT)
                .query((rs, n) -> out.put(rs.getLong("title_id"),
                        new ReelVideo(rs.getLong("id"), rs.getString("platform"), rs.getString("external_key"))))
                .list();
        return out;
    }

    /** Marca o vídeo como visto pela pessoa (idempotente; vídeo que não existe é ignorado). */
    @Transactional
    public void markViewed(long userId, long videoId) {
        jdbc.sql("""
                INSERT INTO reel_video_view (user_id, video_id)
                SELECT :uid, id FROM title_video WHERE id = :vid
                ON CONFLICT DO NOTHING""")
                .param("uid", userId)
                .param("vid", videoId)
                .update();
    }
}
