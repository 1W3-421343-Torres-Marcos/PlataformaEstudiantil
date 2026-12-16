package com.codepath.engagement.infrastructure.persistence;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Repositorio exclusivo sobre db_surveys_anon (sin user_id, sin FK, sin timestamp exacto).
 */
@Repository
public class SurveysAnonRepository {

    private static final String INSERT_SQL = """
            INSERT INTO anonymous_survey_responses (
                id, survey_kind, target_scope_id, batch_window,
                dim_1_score, dim_2_score, dim_3_score, comment_text
            ) VALUES (
                :id, :surveyKind, :targetScopeId, :batchWindow,
                :dim1Score, :dim2Score, :dim3Score, :commentText
            )
            """;

    private final NamedParameterJdbcTemplate anonJdbcTemplate;

    public SurveysAnonRepository(
            @Qualifier("surveysAnonJdbcTemplate") NamedParameterJdbcTemplate anonJdbcTemplate
    ) {
        this.anonJdbcTemplate = anonJdbcTemplate;
    }

    public void insertBatch(List<AnonymousSurveyRow> rows) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        SqlParameterSource[] batch = rows.stream()
                .map(row -> new MapSqlParameterSource()
                        .addValue("id", UUID.randomUUID())
                        .addValue("surveyKind", row.surveyKind())
                        .addValue("targetScopeId", row.targetScopeId())
                        .addValue("batchWindow", row.batchWindow())
                        .addValue("dim1Score", row.dim1Score())
                        .addValue("dim2Score", row.dim2Score())
                        .addValue("dim3Score", row.dim3Score())
                        .addValue("commentText", row.commentText()))
                .toArray(SqlParameterSource[]::new);
        anonJdbcTemplate.batchUpdate(INSERT_SQL, batch);
    }

    public long countByKindAndScope(String surveyKind, String targetScopeId) {
        Long count = anonJdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM anonymous_survey_responses WHERE survey_kind = :surveyKind AND target_scope_id = :targetScopeId",
                Map.of("surveyKind", surveyKind, "targetScopeId", targetScopeId),
                Long.class
        );
        return count != null ? count : 0L;
    }

    public List<AnonymousSurveyRow> findByKindAndScope(String surveyKind, String targetScopeId) {
        return anonJdbcTemplate.query(
                """
                SELECT survey_kind, target_scope_id, batch_window, dim_1_score, dim_2_score, dim_3_score, comment_text
                FROM anonymous_survey_responses
                WHERE survey_kind = :surveyKind AND target_scope_id = :targetScopeId
                """,
                Map.of("surveyKind", surveyKind, "targetScopeId", targetScopeId),
                (rs, rowNum) -> mapRow(rs)
        );
    }

    public List<AnonymousSurveyRow> findByKinds(List<String> surveyKinds) {
        if (surveyKinds == null || surveyKinds.isEmpty()) {
            return List.of();
        }
        return anonJdbcTemplate.query(
                """
                SELECT survey_kind, target_scope_id, batch_window, dim_1_score, dim_2_score, dim_3_score, comment_text
                FROM anonymous_survey_responses
                WHERE survey_kind IN (:surveyKinds)
                """,
                Map.of("surveyKinds", surveyKinds),
                (rs, rowNum) -> mapRow(rs)
        );
    }

    private AnonymousSurveyRow mapRow(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new AnonymousSurveyRow(
                rs.getString("survey_kind"),
                rs.getString("target_scope_id"),
                rs.getString("batch_window"),
                rs.getInt("dim_1_score"),
                rs.getInt("dim_2_score"),
                rs.getInt("dim_3_score"),
                rs.getString("comment_text")
        );
    }

    public record AnonymousSurveyRow(
            String surveyKind,
            String targetScopeId,
            String batchWindow,
            int dim1Score,
            int dim2Score,
            int dim3Score,
            String commentText
    ) {
    }
}
