package com.ems.audit;

import com.ems.common.PageResponse;
import com.ems.audit.AuditDtos.AuditLogResponse;
import com.ems.security.CurrentUser;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.node.StringNode;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Journal d'audit append-only. Les colonnes JSONB sont écrites via JdbcTemplate
 * et les valeurs sensibles (mots de passe, tokens, salaire) sont masquées avant écriture.
 */
@Service
public class AuditService {

    private static final Logger log = LoggerFactory.getLogger(AuditService.class);
    private static final Set<String> SENSITIVE_KEYS = Set.of(
            "password", "passwordhash", "currentpassword", "newpassword", "temporarypassword",
            "token", "tokenhash", "refreshtoken", "secret", "basesalary", "salary");

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public AuditService(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void log(String action, String entityType, Long entityId, Object oldValue, Object newValue) {
        try {
            Long actorId = null;
            String actorEmail = null;
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth instanceof JwtAuthenticationToken jwtAuth) {
                actorId = Long.valueOf(jwtAuth.getToken().getSubject());
                actorEmail = jwtAuth.getToken().getClaimAsString("email");
            } else if (auth != null && auth.isAuthenticated() && !"anonymousUser".equals(auth.getName())) {
                actorEmail = auth.getName();
            }
            String ip = null;
            String userAgent = null;
            if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
                HttpServletRequest request = attrs.getRequest();
                ip = request.getHeader("X-Forwarded-For");
                if (ip == null || ip.isBlank()) {
                    ip = request.getRemoteAddr();
                } else {
                    ip = ip.split(",")[0].trim();
                }
                userAgent = request.getHeader("User-Agent");
                if (userAgent != null && userAgent.length() > 255) {
                    userAgent = userAgent.substring(0, 255);
                }
            }
            jdbc.update("""
                            INSERT INTO audit_logs (actor_user_id, actor_email, action, entity_type, entity_id, old_value, new_value, ip_address, user_agent)
                            VALUES (?, ?, ?, ?, ?, ?::jsonb, ?::jsonb, ?, ?)
                            """,
                    actorId, actorEmail, action, entityType, entityId, toMaskedJson(oldValue), toMaskedJson(newValue), ip, userAgent);
        } catch (Exception ex) {
            // L'audit ne doit jamais faire échouer l'opération métier
            log.warn("Échec de l'écriture du journal d'audit (action={}) : {}", action, ex.getMessage());
        }
    }

    public void logAs(String actorEmail, Long actorUserId, String action, String entityType, Long entityId, Object newValue) {
        try {
            jdbc.update("""
                            INSERT INTO audit_logs (actor_user_id, actor_email, action, entity_type, entity_id, new_value)
                            VALUES (?, ?, ?, ?, ?, ?::jsonb)
                            """,
                    actorUserId, actorEmail, action, entityType, entityId, toMaskedJson(newValue));
        } catch (Exception ex) {
            log.warn("Échec de l'écriture du journal d'audit (action={}) : {}", action, ex.getMessage());
        }
    }

    public PageResponse<AuditLogResponse> search(String entityType, Long actorUserId, String action, int page, int size) {
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> params = new ArrayList<>();
        if (entityType != null && !entityType.isBlank()) {
            where.append(" AND entity_type = ?");
            params.add(entityType);
        }
        if (actorUserId != null) {
            where.append(" AND actor_user_id = ?");
            params.add(actorUserId);
        }
        if (action != null && !action.isBlank()) {
            where.append(" AND action ILIKE ?");
            params.add("%" + action.trim() + "%");
        }
        Long total = jdbc.queryForObject("SELECT count(*) FROM audit_logs" + where, Long.class, params.toArray());
        List<Object> pageParams = new ArrayList<>(params);
        pageParams.add(size);
        pageParams.add((long) page * size);
        List<AuditLogResponse> content = jdbc.query(
                "SELECT id, actor_user_id, actor_email, action, entity_type, entity_id, old_value::text AS old_value, new_value::text AS new_value, ip_address, user_agent, created_at FROM audit_logs"
                        + where + " ORDER BY created_at DESC, id DESC LIMIT ? OFFSET ?",
                (rs, i) -> {
                    long actor = rs.getLong("actor_user_id");
                    Long actorId = rs.wasNull() ? null : actor;
                    long entity = rs.getLong("entity_id");
                    Long entityId = rs.wasNull() ? null : entity;
                    Timestamp ts = rs.getTimestamp("created_at");
                    return new AuditLogResponse(rs.getLong("id"), actorId, rs.getString("actor_email"), rs.getString("action"),
                            rs.getString("entity_type"), entityId, rs.getString("old_value"), rs.getString("new_value"),
                            rs.getString("ip_address"), rs.getString("user_agent"), ts == null ? null : ts.toInstant());
                },
                pageParams.toArray());
        long totalElements = total == null ? 0 : total;
        int totalPages = size == 0 ? 0 : (int) Math.ceil((double) totalElements / size);
        return new PageResponse<>(content, page, size, totalElements, totalPages);
    }

    private String toMaskedJson(Object value) {
        if (value == null) {
            return null;
        }
        try {
            JsonNode tree = objectMapper.valueToTree(value);
            mask(tree);
            return objectMapper.writeValueAsString(tree);
        } catch (Exception ex) {
            return null;
        }
    }

    private void mask(JsonNode node) {
        if (node == null) {
            return;
        }
        if (node.isObject()) {
            ObjectNode object = (ObjectNode) node;
            List<String> toMask = new ArrayList<>();
            for (Map.Entry<String, JsonNode> field : object.properties()) {
                String normalized = field.getKey().toLowerCase(Locale.ROOT).replace("_", "");
                if (SENSITIVE_KEYS.contains(normalized)) {
                    toMask.add(field.getKey());
                } else {
                    mask(field.getValue());
                }
            }
            toMask.forEach(key -> object.set(key, StringNode.valueOf("***")));
        } else if (node.isArray()) {
            node.forEach(this::mask);
        }
    }

    public static Long currentUserIdOrNull() {
        try {
            return CurrentUser.get().id();
        } catch (Exception ex) {
            return null;
        }
    }
}
