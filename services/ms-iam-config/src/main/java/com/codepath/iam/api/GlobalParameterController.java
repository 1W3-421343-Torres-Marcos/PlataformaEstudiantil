package com.codepath.iam.api;

import com.codepath.iam.domain.service.GlobalParameterService;
import com.codepath.iam.domain.service.GlobalParameterService.ParameterHistoryView;
import com.codepath.iam.domain.service.GlobalParameterService.ParameterView;
import com.codepath.iam.security.AuthenticatedUser;
import com.codepath.iam.security.GatewayAuthFilter;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Lectura y gestion exclusiva ADMIN del catalogo global PAR-01..18 (RF-CFG-01..06).
 */
@RestController
@RequestMapping("/api/v1/iam")
public class GlobalParameterController {

    private final GlobalParameterService parameterService;

    public GlobalParameterController(GlobalParameterService parameterService) {
        this.parameterService = parameterService;
    }

    @GetMapping("/parameters")
    public List<ParameterView> listAll() {
        return parameterService.listAll();
    }

    @GetMapping("/parameters/{code}")
    public ParameterView getByCode(@PathVariable String code) {
        return parameterService.getByCode(code);
    }

    @PutMapping("/admin/parameters/{code}")
    public ParameterView updateParameter(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable String code,
            @Valid @RequestBody UpdateParameterRequest request
    ) {
        return parameterService.updateParameter(actor, code, request.value());
    }

    @GetMapping("/admin/parameters/{code}/history")
    public List<ParameterHistoryView> getHistory(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable String code
    ) {
        return parameterService.getHistory(actor, code);
    }

    public record UpdateParameterRequest(@NotNull JsonNode value) {
    }
}
