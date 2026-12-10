package com.codepath.academic.api;

import com.codepath.academic.domain.service.RosterService;
import com.codepath.academic.domain.service.RosterService.CourseView;
import com.codepath.academic.domain.service.RosterService.CsvImportReport;
import com.codepath.academic.domain.service.RosterService.InviteCodeView;
import com.codepath.academic.domain.service.RosterService.RosterEntryView;
import com.codepath.academic.security.AuthenticatedUser;
import com.codepath.academic.security.GatewayAuthFilter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/academic")
public class RosterController {

    private final RosterService rosterService;

    public RosterController(RosterService rosterService) {
        this.rosterService = rosterService;
    }

    @GetMapping("/health")
    public Map<String, String> health() {
        return Map.of("status", "UP", "service", "ms-academic");
    }

    @PostMapping("/courses")
    public ResponseEntity<CourseView> createCourseDraft(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @Valid @RequestBody CreateCourseRequest request
    ) {
        CourseView created = rosterService.createCourseDraft(
                actor, request.code(), request.title(), request.description(), request.templateCode());
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/courses/mine")
    public List<CourseView> listMyCourses(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return rosterService.listManageableCourses(actor);
    }

    @GetMapping("/courses/{courseId}/roster")
    public List<RosterEntryView> listRoster(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID courseId
    ) {
        return rosterService.listRoster(courseId, actor);
    }

    @PostMapping("/courses/{courseId}/roster")
    public ResponseEntity<RosterEntryView> addRosterEntry(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID courseId,
            @Valid @RequestBody RosterEntryRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(rosterService.addRosterEntry(courseId, request.legajo(), request.email(), actor));
    }

    @PutMapping("/courses/{courseId}/roster/{entryId}")
    public RosterEntryView updateRosterEntry(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID courseId,
            @PathVariable UUID entryId,
            @Valid @RequestBody RosterEntryRequest request
    ) {
        return rosterService.updateRosterEntry(courseId, entryId, request.legajo(), request.email(), actor);
    }

    @DeleteMapping("/courses/{courseId}/roster/{entryId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deactivateRosterEntry(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID courseId,
            @PathVariable UUID entryId
    ) {
        rosterService.deactivateRosterEntry(courseId, entryId, actor);
    }

    @PostMapping(value = "/courses/{courseId}/roster/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public CsvImportReport importCsvMultipart(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID courseId,
            @RequestParam("file") MultipartFile file
    ) throws IOException {
        String content = new String(file.getBytes(), StandardCharsets.UTF_8);
        return rosterService.importRosterCsv(courseId, content, actor);
    }

    @PostMapping("/courses/{courseId}/roster/import-text")
    public CsvImportReport importCsvText(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID courseId,
            @Valid @RequestBody CsvTextImportRequest request
    ) {
        return rosterService.importRosterCsv(courseId, request.csvContent(), actor);
    }

    @PostMapping("/courses/{courseId}/invite-code/regenerate")
    public InviteCodeView regenerateInviteCode(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID courseId
    ) {
        return rosterService.regenerateInviteCode(courseId, actor);
    }

    public record CreateCourseRequest(
            @Size(max = 64) String code,
            @NotBlank @Size(max = 200) String title,
            String description,
            @Size(max = 64) String templateCode
    ) {
    }

    public record RosterEntryRequest(
            @NotBlank @Size(max = 64) String legajo,
            @NotBlank @Email String email
    ) {
    }

    public record CsvTextImportRequest(@NotBlank String csvContent) {
    }
}
