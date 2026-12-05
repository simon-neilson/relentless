package app.relentless.admin;

import app.relentless.admin.AdminApi.AdminProblemsResponse;
import app.relentless.common.web.Problems;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * What the owner's investigation task reads (SPEC FR-ADM-19, D70): the console's Problems page,
 * notes' words and screenshots opened on the server, and nothing else. Read-only, reached only with
 * the investigator's key ({@link InvestigatorSecurity}), and read as the longest-standing admin,
 * whose role the database checks again on every read. Each read is audited as the investigator's.
 *
 * <p>Left out of the API spec: no app calls it.
 */
@Hidden
@RestController
class InvestigatorController {

    private final AdminProblems problems;
    private final EntityManager entityManager;

    InvestigatorController(AdminProblems problems, EntityManager entityManager) {
        this.problems = problems;
        this.entityManager = entityManager;
    }

    /** As {@code GET /api/v1/admin/problems}: notes with their words, then problems. */
    @GetMapping("/api/v1/investigator/problems")
    AdminProblemsResponse problems(
            @RequestParam(required = false) @Nullable LocalDate from,
            @RequestParam(required = false) @Nullable LocalDate to) {
        return problems.problems(admin(), from, to, "problems-investigator");
    }

    /** As {@code GET /api/v1/admin/problems/screenshots/{ref}}. */
    @GetMapping(value = "/api/v1/investigator/problems/screenshots/{ref}", produces = MediaType.IMAGE_JPEG_VALUE)
    ResponseEntity<byte[]> screenshot(@PathVariable String ref) {
        return problems.screenshot(admin(), ref, "problems-screenshot-investigator")
                .map(jpeg -> ResponseEntity.ok()
                        .contentType(MediaType.IMAGE_JPEG)
                        .cacheControl(CacheControl.noStore())
                        .body(jpeg))
                .orElseThrow(() -> Problems.notFound("No screenshot by that ref, or it's been erased."));
    }

    private UUID admin() {
        Object id =
                entityManager.createNativeQuery("select investigator_admin()").getSingleResult();
        if (id == null) {
            throw Problems.notFound("There's no admin to read as.");
        }
        return (UUID) id;
    }
}
